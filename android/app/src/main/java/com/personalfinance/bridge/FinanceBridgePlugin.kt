package com.personalfinance.bridge

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.result.ActivityResult
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import com.personalfinance.ai.LocalAiConfig
import com.personalfinance.ai.LocalAiNotificationWorker
import com.personalfinance.ai.LocalAiSettings
import com.personalfinance.ai.ModelDownloadManager
import com.personalfinance.database.FinanceDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.personalfinance.domain.classification.RuleMatchType
import com.personalfinance.importers.StatementFormat
import com.personalfinance.integrations.BankParserRegistry
import com.personalfinance.integrations.cajasocial.CajaSocialParser
import com.personalfinance.integrations.nequi.NequiParser
import com.personalfinance.integrations.nu.NuParser
import com.personalfinance.integrations.wallet.GoogleWalletNotificationParser
import com.personalfinance.notifications.AssistedNotificationManager
import com.personalfinance.notifications.AuthorizedBankRegistry
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.BankNotificationListenerService
import com.personalfinance.notifications.CaptureHealthEvaluator
import com.personalfinance.notifications.NotificationDiagnosticsStore
import com.personalfinance.notifications.SampleCaptureSession
import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.AutomationRepository
import com.personalfinance.repositories.CategoryRecord
import com.personalfinance.repositories.CategoryType
import com.personalfinance.repositories.CreateAccountInput
import com.personalfinance.repositories.CreateCategoryInput
import com.personalfinance.repositories.CreateTransactionInput
import com.personalfinance.repositories.DashboardQuery
import com.personalfinance.repositories.FinanceRepository
import com.personalfinance.repositories.PendingNotificationEventView
import com.personalfinance.repositories.PendingResolutionResult
import com.personalfinance.repositories.RoomFinanceRepository
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionQuery
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import com.personalfinance.repositories.UpdateAccountInput
import com.personalfinance.repositories.UpdateCategoryInput
import com.personalfinance.repositories.UpdateTransactionInput
import com.personalfinance.security.BackupDatabaseCodec
import com.personalfinance.security.EncryptedBackupCrypto
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Native Capacitor bridge backed by encrypted Room/SQLite (SQLCipher + Android Keystore).
 * All DB operations execute off the main thread. Never logs sensitive financial payloads.
 */
@CapacitorPlugin(
    name = "FinanceBridge",
    permissions = [
        Permission(
            alias = "postNotifications",
            strings = [Manifest.permission.POST_NOTIFICATIONS],
        ),
    ],
)
class FinanceBridgePlugin : Plugin() {

    private lateinit var registry: AuthorizedBankRegistry
    private lateinit var parserRegistry: BankParserRegistry
    private lateinit var diagnostics: NotificationDiagnosticsStore
    private lateinit var repository: FinanceRepository
    private lateinit var automation: AutomationRepository
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private val pendingBackupPassphrases = ConcurrentHashMap<String, CharArray>()

    override fun load() {
        super.load()
        registry = AuthorizedBankRegistry.createDefault(context)
        parserRegistry = BankParserRegistry(
            listOf(NequiParser(), NuParser(), CajaSocialParser()),
        )
        diagnostics = NotificationDiagnosticsStore(context)
        val db = FinanceDatabase.getInstance(context)
        val roomRepo = RoomFinanceRepository(db)
        repository = roomRepo
        automation = AutomationRepository(db, roomRepo)
        activeInstances.add(WeakReference(this))
    }

    override fun handleOnDestroy() {
        pendingBackupPassphrases.values.forEach { it.fill('\u0000') }
        pendingBackupPassphrases.clear()
        activeInstances.removeAll { it.get() == null || it.get() === this }
        dbExecutor.shutdown()
        super.handleOnDestroy()
    }

    @PluginMethod
    fun getNotificationAccessStatus(call: PluginCall) {
        val granted = BankNotificationListenerService.isNotificationAccessGranted(context)
        if (granted && !BankNotificationListenerService.isConnected()) {
            BankNotificationListenerService.requestRebindIfNeeded(context)
        }
        val connected = granted && BankNotificationListenerService.isConnected()
        val postGranted = AssistedNotificationManager.hasPostNotificationsPermission(context)
        call.resolve(
            JSObject()
                .put("granted", granted)
                .put("connected", connected)
                .put("postNotificationsGranted", postGranted)
                .put("isSimulated", false),
        )
    }

    @PluginMethod
    fun requestPostNotificationsPermission(call: PluginCall) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            AssistedNotificationManager.hasPostNotificationsPermission(context)
        ) {
            call.resolve(JSObject().put("granted", true))
            return
        }
        requestPermissionForAlias("postNotifications", call, "onPostNotificationsPermissionResult")
    }

    @PermissionCallback
    private fun onPostNotificationsPermissionResult(call: PluginCall) {
        val granted = AssistedNotificationManager.hasPostNotificationsPermission(context)
        call.resolve(JSObject().put("granted", granted))
    }

    @PluginMethod
    fun getPendingNotificationEvents(call: PluginCall) {
        runDb(call) {
            val arr = JSArray()
            automation.getPendingNotificationEvents().forEach { arr.put(it.toJsObject()) }
            JSObject().put("events", arr)
        }
    }

    @PluginMethod
    fun getPendingNotificationEventById(call: PluginCall) {
        runDb(call) {
            val id = call.requireString("id")
            val ev = automation.getPendingNotificationEventById(id)
            JSObject().put("event", ev?.toJsObject())
        }
    }

    @PluginMethod
    fun getOpenPendingCount(call: PluginCall) {
        runDb(call) {
            JSObject().put("count", automation.getOpenPendingCount())
        }
    }

    @PluginMethod
    fun getCajaSocialSmsConfig(call: PluginCall) {
        val sendersArr = JSArray()
        AuthorizedBankRegistry.loadCajaSocialSmsSenders(context).forEach { sendersArr.put(it) }
        val appsArr = JSArray()
        AuthorizedBankRegistry.DEFAULT_SMS_PACKAGES.forEach { pkg ->
            appsArr.put(
                JSObject()
                    .put("packageName", pkg)
                    .put("installed", AuthorizedBankRegistry.isPackageInstalled(context, pkg)),
            )
        }
        call.resolve(
            JSObject()
                .put("enabled", AuthorizedBankRegistry.isCajaSocialSmsEnabled(context))
                .put("smsPackage", AuthorizedBankRegistry.loadCajaSocialSmsApp(context))
                .put("senders", sendersArr)
                .put("availableApps", appsArr)
                .put("formatValidated", false),
        )
    }

    @PluginMethod
    fun setCajaSocialSmsConfig(call: PluginCall) {
        runCatching {
            val enabled = call.getBoolean("enabled", false) ?: false
            val smsPackage = call.getString("smsPackage") ?: ""
            val sendersArr = call.getArray("senders")
            val senders = mutableSetOf<String>()
            if (sendersArr != null) {
                for (i in 0 until sendersArr.length()) {
                    val s = sendersArr.optString(i, "").trim()
                    if (s.isNotEmpty()) senders.add(s)
                }
            }
            AuthorizedBankRegistry.saveCajaSocialSmsApp(context, smsPackage)
            AuthorizedBankRegistry.saveCajaSocialSmsSenders(context, senders)
            AuthorizedBankRegistry.setCajaSocialSmsEnabled(context, enabled)
            getCajaSocialSmsConfig(call)
        }.onFailure { err ->
            call.reject(err.message ?: "Invalid SMS configuration")
        }
    }

    @PluginMethod
    fun getGoogleWalletConfig(call: PluginCall) {
        call.resolve(buildGoogleWalletConfig())
    }

    @PluginMethod
    fun setGoogleWalletConfig(call: PluginCall) {
        runCatching {
            val enabled = call.getBoolean("enabled", false) ?: false
            AuthorizedBankRegistry.setGoogleWalletEnabled(context, enabled)
            call.resolve(buildGoogleWalletConfig())
        }.onFailure { err ->
            call.reject(err.message ?: "Invalid Google Wallet configuration")
        }
    }

    private fun buildGoogleWalletConfig(): JSObject =
        JSObject()
            .put("enabled", AuthorizedBankRegistry.isGoogleWalletEnabled(context))
            .put("packageName", AuthorizedBankRegistry.GOOGLE_WALLET_PACKAGE)
            .put("installed", AuthorizedBankRegistry.isGoogleWalletInstalled(context))
            .put("formatValidated", GoogleWalletNotificationParser.FORMAT_VALIDATED)

    @PluginMethod
    fun resolvePendingNotificationEvent(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val eventId = call.requireString("id")
            val amountMinor = call.optionalLong("amountMinor")
            val accountId = call.getString("accountId")
            val direction = call.getString("direction")?.let { TransactionDirection.valueOf(it.uppercase()) }
            val type = call.getString("type")?.let { TransactionType.valueOf(it.uppercase()) }
            val hasCategoryKey = call.data.has("categoryId") && !call.data.isNull("categoryId")
            val rawCategoryId = if (hasCategoryKey) call.getString("categoryId") else null
            val explicitNoCategory = hasCategoryKey && rawCategoryId.isNullOrBlank()
            val description = call.getString("description")

            when (
                val res = automation.resolvePendingNotificationEvent(
                    eventId = eventId,
                    amountMinor = amountMinor,
                    accountId = accountId,
                    direction = direction,
                    type = type,
                    categoryId = rawCategoryId,
                    explicitNoCategory = explicitNoCategory,
                    description = description,
                )
            ) {
                is PendingResolutionResult.Resolved -> {
                    AssistedNotificationManager.cancelNotification(context, res.event.notificationId)
                    JSObject()
                        .put("status", "RESOLVED")
                        .put("transactionId", res.transactionId)
                        .put("event", res.event.toJsObject())
                }
                is PendingResolutionResult.StillMissingFields -> {
                    AssistedNotificationManager.showPendingEventNotification(context, res.event)
                    val missingArr = JSArray()
                    res.missingFields.forEach { missingArr.put(it) }
                    JSObject()
                        .put("status", "STILL_MISSING_FIELDS")
                        .put("event", res.event.toJsObject())
                        .put("missingFields", missingArr)
                }
                is PendingResolutionResult.InvalidInput -> throw IllegalArgumentException(res.message)
                is PendingResolutionResult.NotFoundOrClosed ->
                    throw NoSuchElementException("Pending event not found or already closed: ${res.eventId}")
            }
        }
    }

    @PluginMethod
    fun dismissPendingNotificationEvent(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val id = call.requireString("id")
            val dismissed = automation.dismissPendingNotificationEvent(id)
                ?: throw NoSuchElementException("Pending event not found: $id")
            AssistedNotificationManager.cancelNotification(context, dismissed.notificationId)
            JSObject().put("ok", true)
        }
    }

    @PluginMethod
    fun consumePendingLaunchEvent(call: PluginCall) {
        val eventId = consumeQueuedPendingEventId()
        call.resolve(JSObject().put("eventId", eventId))
    }

    @PluginMethod
    fun openNotificationSettings(call: PluginCall) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        call.resolve()
    }

    @PluginMethod
    fun getCaptureHealth(call: PluginCall) {
        val granted = BankNotificationListenerService.isNotificationAccessGranted(context)
        if (granted && !BankNotificationListenerService.isConnected()) {
            BankNotificationListenerService.requestRebindIfNeeded(context)
        }
        val connected = granted && BankNotificationListenerService.isConnected()
        val postGranted = AssistedNotificationManager.hasPostNotificationsPermission(context)
        val pm = context.getSystemService(PowerManager::class.java)
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        val enabledBanks = AuthorizedBankRegistry.loadEnabledBanks(context)
        val hasEnabledCaptureSources = enabledBanks.isNotEmpty() ||
            AuthorizedBankRegistry.isGoogleWalletEnabled(context)
        val lastAt = diagnostics.readLastAnyEventAtUtcMillis()
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val report = CaptureHealthEvaluator.evaluate(
            granted = granted,
            connected = connected,
            postNotificationsGranted = postGranted,
            ignoringBatteryOptimizations = ignoringBattery,
            hasEnabledBanks = hasEnabledCaptureSources,
            lastNotificationAtUtcMillis = lastAt,
            nowUtcMillis = System.currentTimeMillis(),
            manufacturer = manufacturer,
        )
        call.resolve(
            JSObject()
                .put("granted", granted)
                .put("connected", connected)
                .put("postNotificationsGranted", postGranted)
                .put("ignoringBatteryOptimizations", ignoringBattery)
                .put("manufacturer", manufacturer)
                .put("lastNotificationAtUtcMillis", lastAt)
                .put("daysSinceLastNotification", report.daysSinceLastNotification)
                .put("status", report.status)
                .put("batteryGuideTitle", report.batteryGuideTitle)
                .put("batteryGuideSteps", report.batteryGuideSteps)
                .put("isSimulated", false),
        )
    }

    @PluginMethod
    fun openBatteryOptimizationSettings(call: PluginCall) {
        runCatching {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
        call.resolve()
    }

    @PluginMethod
    fun getSampleCaptureStatus(call: PluginCall) {
        call.resolve(buildSampleCaptureStatus())
    }

    @PluginMethod
    fun setSampleCaptureEnabled(call: PluginCall) {
        val enabled = call.getBoolean("enabled", false) ?: false
        SampleCaptureSession.setEnabled(enabled)
        call.resolve(buildSampleCaptureStatus())
    }

    @PluginMethod
    fun clearSampleCapture(call: PluginCall) {
        SampleCaptureSession.clear()
        call.resolve(JSObject().put("ok", true))
    }

    @PluginMethod
    fun recordPendingCalibrationSample(call: PluginCall) {
        runCatching {
            val packageName = call.requireString("packageName")
            val bankHint = call.getString("bankHint")
            val redactedSummary = call.requireString("redactedSummary")
            val classifiedAs = call.requireString("classifiedAs")
            val postedAtUtcMillis = call.optionalLong("postedAtUtcMillis") ?: System.currentTimeMillis()
            val saved = SampleCaptureSession.recordPendingCalibration(
                packageName = packageName,
                bankHint = bankHint,
                redactedSummary = redactedSummary,
                classifiedAs = classifiedAs,
                postedAtUtcMillis = postedAtUtcMillis,
            )
            call.resolve(JSObject().put("ok", saved != null).put("count", SampleCaptureSession.snapshot().size))
        }.onFailure { err ->
            call.reject(err.message ?: "No se pudo guardar la muestra ofuscada.")
        }
    }

    @PluginMethod
    fun exportEncryptedBackup(call: PluginCall) {
        val passChars = call.getString("passphrase").orEmpty().toCharArray()
        call.data.remove("passphrase")
        if (passChars.size < EncryptedBackupCrypto.MIN_PASSPHRASE_LENGTH) {
            passChars.fill('\u0000')
            call.reject("La contraseña debe tener al menos ${EncryptedBackupCrypto.MIN_PASSPHRASE_LENGTH} caracteres.")
            return
        }
        pendingBackupPassphrases.put(call.callbackId, passChars)?.fill('\u0000')
        val today = LocalDate.now(ZoneId.of("America/Bogota")).toString()
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, "personal-finance-$today.pfbackup")
        }
        startActivityForResult(call, intent, "onExportBackupFilePicked")
    }

    @ActivityCallback
    private fun onExportBackupFilePicked(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        val passChars = pendingBackupPassphrases.remove(call.callbackId) ?: CharArray(0)
        if (result.resultCode != Activity.RESULT_OK) {
            passChars.fill('\u0000')
            call.resolve(JSObject().put("cancelled", true))
            return
        }
        val uri = result.data?.data
        if (uri == null) {
            passChars.fill('\u0000')
            call.reject("No se seleccionó una ubicación para guardar el respaldo.")
            return
        }
        dbExecutor.execute {
            try {
                val db = FinanceDatabase.getInstance(context)
                val encrypted = BackupDatabaseCodec.exportEncrypted(db, passChars)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(encrypted)
                    out.flush()
                } ?: throw IllegalStateException("No se pudo abrir el archivo destino.")
                val fileName = resolveDocumentName(uri) ?: "respaldo.pfbackup"
                val now = System.currentTimeMillis()
                db.settingDao().upsert(
                    com.personalfinance.database.entities.SettingEntity(
                        key = SETTING_LAST_BACKUP_AT,
                        value = now.toString(),
                        updatedAt = now,
                    ),
                )
                db.settingDao().upsert(
                    com.personalfinance.database.entities.SettingEntity(
                        key = SETTING_LAST_BACKUP_SCHEMA_VERSION,
                        value = FinanceDatabase.SCHEMA_VERSION.toString(),
                        updatedAt = now,
                    ),
                )
                call.resolve(
                    JSObject()
                        .put("ok", true)
                        .put("cancelled", false)
                        .put("fileName", fileName)
                        .put("byteSize", encrypted.size)
                        .put("lastBackupAtUtcMillis", now),
                )
            } catch (err: Exception) {
                call.reject(err.message ?: "Error al generar el respaldo cifrado.")
            } finally {
                passChars.fill('\u0000')
            }
        }
    }

    @PluginMethod
    fun importEncryptedBackup(call: PluginCall) {
        val passChars = call.getString("passphrase").orEmpty().toCharArray()
        call.data.remove("passphrase")
        if (passChars.isEmpty()) {
            call.reject("Ingresa la contraseña del respaldo.")
            return
        }
        pendingBackupPassphrases.put(call.callbackId, passChars)?.fill('\u0000')
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(call, intent, "onImportBackupFilePicked")
    }

    @ActivityCallback
    private fun onImportBackupFilePicked(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        val passChars = pendingBackupPassphrases.remove(call.callbackId) ?: CharArray(0)
        if (result.resultCode != Activity.RESULT_OK) {
            passChars.fill('\u0000')
            call.resolve(JSObject().put("cancelled", true))
            return
        }
        val uri = result.data?.data
        if (uri == null) {
            passChars.fill('\u0000')
            call.reject("No se seleccionó un archivo de respaldo.")
            return
        }
        dbExecutor.execute {
            try {
                val bytes = readUriBytesBounded(uri, maxBytes = 64 * 1024 * 1024)
                val db = FinanceDatabase.getInstance(context)
                val summary = BackupDatabaseCodec.restoreEncrypted(db, bytes, passChars)
                emitTransactionsChanged()
                call.resolve(
                    JSObject()
                        .put("ok", true)
                        .put("cancelled", false)
                        .put("exportedAtUtcMillis", summary.exportedAtUtcMillis)
                        .put("accountsRestored", summary.accountsRestored)
                        .put("transactionsRestored", summary.transactionsRestored)
                        .put("categoriesRestored", summary.categoriesRestored)
                        .put("pendingEventsRestored", summary.pendingEventsRestored),
                )
            } catch (err: Exception) {
                call.reject(err.message ?: "Error al restaurar el respaldo cifrado.")
            } finally {
                passChars.fill('\u0000')
            }
        }
    }

    private fun buildSampleCaptureStatus(): JSObject {
        val arr = JSArray()
        SampleCaptureSession.snapshot().forEach { s ->
            val lines = JSArray()
            s.textLinesTemplates.forEach { lines.put(it) }
            arr.put(
                JSObject()
                    .put("id", s.id)
                    .put("packageName", s.packageName)
                    .put("sourceType", s.sourceType)
                    .put("bankHint", s.bankHint)
                    .put("titleTemplate", s.titleTemplate)
                    .put("textTemplate", s.textTemplate)
                    .put("subTextTemplate", s.subTextTemplate)
                    .put("textLinesTemplates", lines)
                    .put("isGroupSummary", s.isGroupSummary)
                    .put("capturedAtUtcMillis", s.capturedAtUtcMillis)
                    .put("classifiedAs", s.classifiedAs ?: org.json.JSONObject.NULL),
            )
        }
        return JSObject()
            .put("enabled", SampleCaptureSession.isEnabled())
            .put("samples", arr)
    }

    private fun readUriBytesBounded(uri: Uri, maxBytes: Int): ByteArray {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")
        return input.use { stream ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(chunk)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException("El archivo excede el tamaño máximo permitido.")
                }
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        }
    }

    private fun resolveDocumentName(uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()

    @PluginMethod
    fun getLocalAiStatus(call: PluginCall) {
        call.resolve(buildLocalAiStatusJson(LocalAiConfig.load(context)))
    }

    @PluginMethod
    fun updateLocalAiSettings(call: PluginCall) {
        val aiEnabled = if (call.hasOption("aiEnabled")) call.getBoolean("aiEnabled") else null
        val autoConfirm = if (call.hasOption("autoConfirmClearMovements")) {
            call.getBoolean("autoConfirmClearMovements")
        } else {
            null
        }
        val confidence = if (call.hasOption("confidenceThreshold")) {
            call.getDouble("confidenceThreshold")
        } else {
            null
        }
        val wifiOnly = if (call.hasOption("wifiOnlyDownload")) {
            call.getBoolean("wifiOnlyDownload")
        } else {
            null
        }
        val updated = LocalAiConfig.updateUserSettings(
            context = context,
            aiEnabled = aiEnabled,
            autoConfirmClearMovements = autoConfirm,
            confidenceThreshold = confidence,
            wifiOnlyDownload = wifiOnly,
        )
        call.resolve(buildLocalAiStatusJson(updated))
    }

    @PluginMethod
    fun downloadLocalAiModel(call: PluginCall) {
        val wifiOnly = call.getBoolean("wifiOnly") ?: LocalAiConfig.load(context).wifiOnlyDownload
        ModelDownloadManager.enqueueDownload(context, wifiOnly = wifiOnly)
        call.resolve(buildLocalAiStatusJson(LocalAiConfig.load(context)))
    }

    @PluginMethod
    fun cancelLocalAiDownload(call: PluginCall) {
        ModelDownloadManager.cancelDownload(context)
        call.resolve(buildLocalAiStatusJson(LocalAiConfig.load(context)))
    }

    @PluginMethod
    fun importLocalAiModel(call: PluginCall) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(call, intent, "handleImportLocalAiModelResult")
    }

    @ActivityCallback
    private fun handleImportLocalAiModelResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        val uri: Uri? = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (uri == null) {
            call.resolve(
                buildLocalAiStatusJson(LocalAiConfig.load(context))
                    .put("cancelled", true),
            )
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            val updated = ModelDownloadManager.importFromUri(context, uri)
            notifyTransactionsChanged()
            call.resolve(buildLocalAiStatusJson(updated))
        }
    }

    @PluginMethod
    fun deleteLocalAiModel(call: PluginCall) {
        CoroutineScope(Dispatchers.IO).launch {
            val updated = ModelDownloadManager.deleteModel(context)
            notifyTransactionsChanged()
            call.resolve(buildLocalAiStatusJson(updated))
        }
    }

    @PluginMethod
    fun analyzePendingWithLocalAi(call: PluginCall) {
        val eventId = call.getString("eventId")?.trim().orEmpty()
        if (eventId.isEmpty()) {
            call.reject("Missing eventId")
            return
        }
        if (!LocalAiConfig.isAiAnalysisReady(context)) {
            call.reject("El modelo de IA local no está listo o está desactivado.")
            return
        }
        runDb(call) {
            val entity = automation.getPendingEventRawEntity(eventId)
                ?: throw IllegalArgumentException("Movimiento pendiente no encontrado.")
            LocalAiNotificationWorker.enqueue(context, eventId, entity.redactedSummary)
            JSObject().put("ok", true).put("queued", true)
        }
    }

    private fun buildLocalAiStatusJson(settings: LocalAiSettings): JSObject = JSObject()
        .put("aiEnabled", settings.aiEnabled)
        .put("autoConfirmClearMovements", settings.autoConfirmClearMovements)
        .put("confidenceThreshold", settings.confidenceThreshold)
        .put("wifiOnlyDownload", settings.wifiOnlyDownload)
        .put("modelState", settings.modelState.name)
        .put("modelFileName", LocalAiSettings.DEFAULT_MODEL_FILE_NAME)
        .put("modelFileSizeBytes", settings.modelFileSizeBytes)
        .put("approxSizeMb", LocalAiSettings.APPROX_MODEL_SIZE_MB)
        .put("downloadProgress", settings.downloadProgress)
        .put("hasSha256", !settings.modelSha256.isNullOrBlank())
        .put("lastError", settings.lastError)

    @PluginMethod
    fun getIntegrationStatus(call: PluginCall) {
        call.resolve(buildIntegrationStatus())
    }

    @PluginMethod
    fun setEnabledBanks(call: PluginCall) {
        val banksArray = call.getArray("banks")
        if (banksArray == null) {
            call.reject("Missing required array parameter: banks")
            return
        }
        val parsed = mutableSetOf<BankCode>()
        for (i in 0 until banksArray.length()) {
            val raw = banksArray.optString(i, "")
            val code = BankCode.fromCode(raw)
            if (code == null) {
                call.reject("Invalid bank code: $raw")
                return
            }
            parsed.add(code)
        }
        AuthorizedBankRegistry.saveEnabledBanks(context, parsed)
        call.resolve(buildIntegrationStatus())
    }

    @PluginMethod
    fun getAccounts(call: PluginCall) {
        val includeArchived = call.getBoolean("includeArchived", false) ?: false
        runDb(call) {
            val arr = JSArray()
            repository.getAccounts(includeArchived).forEach { arr.put(it.toJsObject()) }
            JSObject().put("accounts", arr)
        }
    }

    @PluginMethod
    fun createAccount(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val input = CreateAccountInput(
                bankCode = call.requireString("bankCode"),
                name = call.requireString("name"),
                type = AccountType.valueOf(call.requireString("type").uppercase()),
                initialBalanceMinor = call.requireLong("initialBalanceMinor"),
                cutoffDate = call.requireLong("cutoffDate"),
                currency = call.getString("currency") ?: "COP",
                billingClosingDay = call.getInt("billingClosingDay"),
                paymentDueDay = call.getInt("paymentDueDay"),
                gmfEnabled = call.getBoolean("gmfEnabled", false) ?: false,
            )
            repository.createAccount(input).toJsObject()
        }
    }

    @PluginMethod
    fun updateAccount(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val input = UpdateAccountInput(
                id = call.requireString("id"),
                bankCode = call.getString("bankCode"),
                name = call.getString("name"),
                type = call.getString("type")?.let { AccountType.valueOf(it.uppercase()) },
                initialBalanceMinor = call.optionalLong("initialBalanceMinor"),
                cutoffDate = call.optionalLong("cutoffDate"),
                archived = call.getBoolean("archived"),
                billingClosingDay = call.getInt("billingClosingDay"),
                paymentDueDay = call.getInt("paymentDueDay"),
                gmfEnabled = call.getBoolean("gmfEnabled"),
            )
            repository.updateAccount(input).toJsObject()
        }
    }

    @PluginMethod
    fun archiveAccount(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val id = call.requireString("id")
            val archived = call.getBoolean("archived", true) ?: true
            repository.archiveAccount(id, archived).toJsObject()
        }
    }

    @PluginMethod
    fun getCategories(call: PluginCall) {
        val type = call.getString("type")?.let { CategoryType.valueOf(it.uppercase()) }
        runDb(call) {
            val arr = JSArray()
            repository.getCategories(type).forEach { arr.put(it.toJsObject()) }
            JSObject().put("categories", arr)
        }
    }

    @PluginMethod
    fun createCategory(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val input = CreateCategoryInput(
                name = call.requireString("name"),
                type = CategoryType.valueOf(call.requireString("type").uppercase()),
                icon = call.requireString("icon"),
                color = call.requireString("color"),
            )
            repository.createCategory(input).toJsObject()
        }
    }

    @PluginMethod
    fun updateCategory(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val input = UpdateCategoryInput(
                id = call.requireString("id"),
                name = call.getString("name"),
                icon = call.getString("icon"),
                color = call.getString("color"),
            )
            repository.updateCategory(input).toJsObject()
        }
    }

    @PluginMethod
    fun deleteCategory(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            repository.deleteCategory(call.requireString("id"))
            JSObject().put("ok", true)
        }
    }

    @PluginMethod
    fun getTransactions(call: PluginCall) {
        runDb(call) {
            val query = TransactionQuery(
                bankCode = call.getString("bankCode"),
                accountId = call.getString("accountId"),
                categoryId = call.getString("categoryId"),
                type = call.getString("type")?.let { TransactionType.valueOf(it.uppercase()) },
                status = call.getString("status")?.let { TransactionStatus.valueOf(it.uppercase()) },
                fromUtcMillis = call.optionalLong("fromUtcMillis"),
                toUtcMillis = call.optionalLong("toUtcMillis"),
                search = call.getString("search"),
                includeArchivedAccounts = call.getBoolean("includeArchivedAccounts", false) ?: false,
                limit = call.getInt("limit"),
                offset = call.getInt("offset", 0) ?: 0,
            )
            val arr = JSArray()
            repository.getTransactions(query).forEach { arr.put(it.toJsObject()) }
            JSObject().put("transactions", arr)
        }
    }

    @PluginMethod
    fun createTransaction(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val statusRaw = call.getString("status") ?: TransactionStatus.CONFIRMED.name
            val input = CreateTransactionInput(
                accountId = call.requireString("accountId"),
                categoryId = call.getString("categoryId"),
                direction = TransactionDirection.valueOf(call.requireString("direction").uppercase()),
                type = TransactionType.valueOf(call.requireString("type").uppercase()),
                amountMinor = call.requireLong("amountMinor"),
                currency = call.getString("currency") ?: "COP",
                description = call.requireString("description"),
                reference = call.getString("reference"),
                transactionAt = call.requireLong("transactionAt"),
                status = TransactionStatus.valueOf(statusRaw.uppercase()),
                sourceType = call.getString("sourceType") ?: "MANUAL",
                sourceIdentifier = call.getString("sourceIdentifier"),
            )
            repository.createTransaction(input).toJsObject()
        }
    }

    @PluginMethod
    fun updateTransaction(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val input = UpdateTransactionInput(
                id = call.requireString("id"),
                accountId = call.getString("accountId"),
                categoryId = call.getString("categoryId"),
                direction = call.getString("direction")?.let { TransactionDirection.valueOf(it.uppercase()) },
                type = call.getString("type")?.let { TransactionType.valueOf(it.uppercase()) },
                description = call.getString("description"),
                status = call.getString("status")?.let { TransactionStatus.valueOf(it.uppercase()) },
                amountMinor = call.optionalLong("amountMinor"),
                reference = call.getString("reference"),
                transactionAt = call.optionalLong("transactionAt"),
            )
            repository.updateTransaction(input).toJsObject()
        }
    }

    @PluginMethod
    fun voidTransaction(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            repository.voidTransaction(call.requireString("id")).toJsObject()
        }
    }

    @PluginMethod
    fun getClassificationRules(call: PluginCall) {
        runDb(call) {
            val arr = JSArray()
            automation.getClassificationRules().forEach {
                arr.put(
                    JSObject()
                        .put("id", it.id)
                        .put("pattern", it.pattern)
                        .put("matchType", it.matchType.name)
                        .put("categoryId", it.categoryId)
                        .put("priority", it.priority)
                        .put("enabled", it.enabled),
                )
            }
            JSObject().put("rules", arr)
        }
    }

    @PluginMethod
    fun createClassificationRule(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val matchType = call.getString("matchType")?.let { RuleMatchType.valueOf(it.uppercase()) }
                ?: RuleMatchType.CONTAINS
            val priority = call.getInt("priority", 95) ?: 95
            val created = automation.createClassificationRule(
                pattern = call.requireString("pattern"),
                matchType = matchType,
                categoryId = call.requireString("categoryId"),
                priority = priority,
            )
            JSObject()
                .put("id", created.id)
                .put("pattern", created.pattern)
                .put("matchType", created.matchType.name)
                .put("categoryId", created.categoryId)
                .put("priority", created.priority)
                .put("enabled", created.enabled)
        }
    }

    @PluginMethod
    fun updateClassificationRule(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val updated = automation.updateClassificationRule(
                id = call.requireString("id"),
                pattern = call.getString("pattern"),
                matchType = call.getString("matchType")?.let { RuleMatchType.valueOf(it.uppercase()) },
                categoryId = call.getString("categoryId"),
                priority = call.getInt("priority"),
                enabled = call.getBoolean("enabled"),
            )
            JSObject()
                .put("id", updated.id)
                .put("pattern", updated.pattern)
                .put("matchType", updated.matchType.name)
                .put("categoryId", updated.categoryId)
                .put("priority", updated.priority)
                .put("enabled", updated.enabled)
        }
    }

    @PluginMethod
    fun deleteClassificationRule(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            automation.deleteClassificationRule(call.requireString("id"))
            JSObject().put("ok", true)
        }
    }

    @PluginMethod
    fun getSuggestedTransfers(call: PluginCall) {
        runDb(call) {
            val arr = JSArray()
            automation.getSuggestedTransfers().forEach {
                arr.put(
                    JSObject()
                        .put("id", it.id)
                        .put("debitTransactionId", it.debitTransactionId)
                        .put("creditTransactionId", it.creditTransactionId)
                        .put("debitAccountId", it.debitAccountId)
                        .put("creditAccountId", it.creditAccountId)
                        .put("debitAccountName", it.debitAccountName)
                        .put("creditAccountName", it.creditAccountName)
                        .put("amountMinor", it.amountMinor)
                        .put("transactionAt", it.transactionAt)
                        .put("isCreditCardPayment", it.isCreditCardPayment)
                        .put("confidence", it.confidence)
                        .put("status", it.status),
                )
            }
            JSObject().put("transfers", arr)
        }
    }

    @PluginMethod
    fun confirmTransfer(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            automation.confirmTransfer(call.requireString("id"))
            JSObject().put("ok", true)
        }
    }

    @PluginMethod
    fun dismissTransfer(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            automation.dismissTransfer(call.requireString("id"))
            JSObject().put("ok", true)
        }
    }

    @PluginMethod
    fun previewStatementImport(call: PluginCall) {
        runDb(call) {
            val preview = automation.previewStatementImport(
                accountId = call.requireString("accountId"),
                fileName = call.requireString("fileName"),
                format = StatementFormat.valueOf(call.requireString("format").uppercase()),
                contentBase64 = call.requireString("contentBase64"),
            )
            JSObject()
                .put("fileName", preview.fileName)
                .put("format", preview.format.name)
                .put("fileHashSha256", preview.fileHashSha256)
                .put("alreadyImported", preview.alreadyImported)
                .put("supported", preview.supported)
                .put("errorMessage", preview.errorMessage)
                .put("totalFound", preview.totalFound)
                .put("newCount", preview.newCount)
                .put("duplicateCount", preview.duplicateCount)
                .put("pendingCount", preview.pendingCount)
                .put("newIncomeMinor", preview.newIncomeMinor)
                .put("newExpenseMinor", preview.newExpenseMinor)
        }
    }

    @PluginMethod
    fun confirmStatementImport(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val record = automation.confirmStatementImport(
                accountId = call.requireString("accountId"),
                fileName = call.requireString("fileName"),
                format = StatementFormat.valueOf(call.requireString("format").uppercase()),
                contentBase64 = call.requireString("contentBase64"),
            )
            JSObject()
                .put("id", record.id)
                .put("accountId", record.accountId)
                .put("fileName", record.fileName)
                .put("fileFormat", record.fileFormat)
                .put("fileHashSha256", record.fileHashSha256)
                .put("status", record.status)
                .put("importedCount", record.importedCount)
                .put("createdAt", record.createdAt)
        }
    }

    @PluginMethod
    fun getImportHistory(call: PluginCall) {
        runDb(call) {
            val arr = JSArray()
            automation.getImportHistory().forEach {
                arr.put(
                    JSObject()
                        .put("id", it.id)
                        .put("accountId", it.accountId)
                        .put("fileName", it.fileName)
                        .put("fileFormat", it.fileFormat)
                        .put("fileHashSha256", it.fileHashSha256)
                        .put("status", it.status)
                        .put("importedCount", it.importedCount)
                        .put("createdAt", it.createdAt),
                )
            }
            JSObject().put("imports", arr)
        }
    }

    @PluginMethod
    fun previewReconciliation(call: PluginCall) {
        runDb(call) {
            val p = automation.previewReconciliation(
                accountId = call.requireString("accountId"),
                realBalanceMinor = call.requireLong("realBalanceMinor"),
            )
            JSObject()
                .put("accountId", p.accountId)
                .put("accountName", p.accountName)
                .put("realBalanceMinor", p.realBalanceMinor)
                .put("calculatedBalanceMinor", p.calculatedBalanceMinor)
                .put("differenceMinor", p.differenceMinor)
                .put("pendingTransactionsCount", p.pendingTransactionsCount)
                .put("suggestedAdjustmentDirection", p.suggestedAdjustmentDirection?.name)
                .put("suggestedAdjustmentAmountMinor", p.suggestedAdjustmentAmountMinor)
                .put("pendingAmountMinor", p.pendingAmountMinor)
                .put("openPendingEventsCount", p.openPendingEventsCount)
                .put("possibleDuplicateCount", p.possibleDuplicateCount)
                .put("explanation", p.explanation)
        }
    }

    @PluginMethod
    fun confirmReconciliation(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val r = automation.confirmReconciliation(
                accountId = call.requireString("accountId"),
                realBalanceMinor = call.requireLong("realBalanceMinor"),
                applyAdjustment = call.getBoolean("applyAdjustment", false) ?: false,
                notes = call.getString("notes"),
            )
            JSObject()
                .put("id", r.id)
                .put("accountId", r.accountId)
                .put("accountName", r.accountName)
                .put("reconciledAt", r.reconciledAt)
                .put("realBalanceMinor", r.realBalanceMinor)
                .put("calculatedBalanceMinor", r.calculatedBalanceMinor)
                .put("differenceMinor", r.differenceMinor)
                .put("adjustmentTransactionId", r.adjustmentTransactionId)
                .put("notes", r.notes)
                .put("createdAt", r.createdAt)
        }
    }

    @PluginMethod
    fun getReconciliations(call: PluginCall) {
        runDb(call) {
            val arr = JSArray()
            automation.getReconciliations(call.getString("accountId")).forEach {
                arr.put(
                    JSObject()
                        .put("id", it.id)
                        .put("accountId", it.accountId)
                        .put("accountName", it.accountName)
                        .put("reconciledAt", it.reconciledAt)
                        .put("realBalanceMinor", it.realBalanceMinor)
                        .put("calculatedBalanceMinor", it.calculatedBalanceMinor)
                        .put("differenceMinor", it.differenceMinor)
                        .put("adjustmentTransactionId", it.adjustmentTransactionId)
                        .put("notes", it.notes)
                        .put("createdAt", it.createdAt),
                )
            }
            JSObject().put("reconciliations", arr)
        }
    }

    @PluginMethod
    fun getDashboard(call: PluginCall) {
        runDb(call) {
            val query = DashboardQuery(
                fromUtcMillis = call.optionalLong("fromUtcMillis"),
                toUtcMillis = call.optionalLong("toUtcMillis"),
            )
            val data = repository.getDashboard(query)
            val accountsArr = JSArray()
            data.accounts.forEach { accountsArr.put(it.toJsObject()) }

            val monthlyArr = JSArray()
            data.monthlyComparison.forEach {
                monthlyArr.put(
                    JSObject()
                        .put("monthKey", it.monthKey)
                        .put("label", it.label)
                        .put("incomeMinor", it.incomeMinor)
                        .put("expenseMinor", it.expenseMinor),
                )
            }

            val catArr = JSArray()
            data.expensesByCategory.forEach {
                catArr.put(
                    JSObject()
                        .put("categoryId", it.categoryId)
                        .put("categoryName", it.categoryName)
                        .put("color", it.color)
                        .put("amountMinor", it.amountMinor),
                )
            }

            JSObject()
                .put("availableCashMinor", data.availableCashMinor)
                .put("totalDebtMinor", data.totalDebtMinor)
                .put("incomeMinor", data.incomeMinor)
                .put("expenseMinor", data.expenseMinor)
                .put("netFlowMinor", data.netFlowMinor)
                .put("savingsRatePercent", data.savingsRatePercent)
                .put("assetsMinor", data.assetsMinor)
                .put("liabilitiesMinor", data.liabilitiesMinor)
                .put("netWorthMinor", data.netWorthMinor)
                .put("balanceLabel", data.balanceLabel)
                .put("accounts", accountsArr)
                .put("monthlyComparison", monthlyArr)
                .put("expensesByCategory", catArr)
        }
    }

    @PluginMethod
    fun getAnnualIncomeTaxSummary(call: PluginCall) {
        runDb(call) {
            val taxYear = call.getInt("taxYear", 2026) ?: 2026
            require(taxYear in 2020..2100) { "Año gravable fuera de rango: $taxYear" }
            val summary = repository.getAnnualIncomeTaxSummary(taxYear)
            val bankArr = JSArray()
            summary.byBankBreakdown.forEach {
                bankArr.put(
                    JSObject()
                        .put("bankCode", it.bankCode)
                        .put("bankName", it.bankName)
                        .put("amountMinor", it.amountMinor)
                        .put("transactionCount", it.transactionCount),
                )
            }
            JSObject()
                .put("taxYear", summary.taxYear)
                .put("declarationYear", summary.declarationYear)
                .put("uvtVerified", summary.uvtVerified)
                .put("uvtValueMinor", summary.uvtValueMinor)
                .put("thresholdUvt", summary.thresholdUvt)
                .put("thresholdMinor", summary.thresholdMinor)
                .put("totalIncomeMinor", summary.totalIncomeMinor)
                .put("remainingMinor", summary.remainingMinor)
                .put("progressPercent", summary.progressPercent)
                .put("exceededReference", summary.exceededReference)
                .put("confirmedIncomeCount", summary.confirmedIncomeCount)
                .put("pendingIncomeCount", summary.pendingIncomeCount)
                .put("excludedTransfersMinor", summary.excludedTransfersMinor)
                .put("excludedRefundsAndAdjustmentsMinor", summary.excludedRefundsAndAdjustmentsMinor)
                .put("bankSelfTransfersCreditMinor", summary.bankSelfTransfersCreditMinor)
                .put("estimatedBankConsignmentsMinor", summary.estimatedBankConsignmentsMinor)
                .put("bankConsignmentsRemainingMinor", summary.bankConsignmentsRemainingMinor)
                .put("bankConsignmentsProgressPercent", summary.bankConsignmentsProgressPercent)
                .put("bankConsignmentsExceeded", summary.bankConsignmentsExceeded)
                .put("creditCardConsumptionMinor", summary.creditCardConsumptionMinor)
                .put("creditCardRefundsMinor", summary.creditCardRefundsMinor)
                .put("creditCardTransactionCount", summary.creditCardTransactionCount)
                .put("creditCardRemainingMinor", summary.creditCardRemainingMinor)
                .put("creditCardProgressPercent", summary.creditCardProgressPercent)
                .put("creditCardExceeded", summary.creditCardExceeded)
                .put("normativeSource", summary.normativeSource)
                .put("byBankBreakdown", bankArr)
        }
    }

    @PluginMethod
    fun moveAppToBackground(call: PluginCall) {
        val act = activity
        if (act != null) {
            act.runOnUiThread { act.moveTaskToBack(true) }
            call.resolve(JSObject().put("ok", true))
        } else {
            call.resolve(JSObject().put("ok", false))
        }
    }

    @PluginMethod
    fun getAppSecuritySettings(call: PluginCall) {
        runDb(call) {
            val prefs = context.getSharedPreferences(SECURITY_PREFS_NAME, android.content.Context.MODE_PRIVATE)
            val lockEnabled = prefs.getBoolean(PREF_APP_LOCK_ENABLED, false)
            val graceSeconds = prefs.getInt(PREF_APP_LOCK_GRACE_SECONDS, 60)
            val db = FinanceDatabase.getInstance(context)
            val lastBackupAt = db.settingDao().getByKey(SETTING_LAST_BACKUP_AT)?.value?.toLongOrNull()
            val lastBackupSchema = db.settingDao().getByKey(SETTING_LAST_BACKUP_SCHEMA_VERSION)?.value?.toIntOrNull()
            val currentSchema = FinanceDatabase.SCHEMA_VERSION
            val canAuthenticate = androidx.biometric.BiometricManager.from(context).canAuthenticate(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            ) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
            val now = System.currentTimeMillis()
            val daysSinceBackup = lastBackupAt?.let { ((now - it).coerceAtLeast(0L) / 86_400_000L).toInt() }
            val schemaUpgradedSinceBackup = lastBackupSchema != null && lastBackupSchema < currentSchema
            val backupReminderDue = lastBackupAt == null || (daysSinceBackup != null && daysSinceBackup >= 30) || schemaUpgradedSinceBackup
            JSObject()
                .put("appLockEnabled", lockEnabled)
                .put("graceSeconds", graceSeconds)
                .put("biometricAvailable", canAuthenticate)
                .put("lastBackupAtUtcMillis", lastBackupAt ?: org.json.JSONObject.NULL)
                .put("lastBackupSchemaVersion", lastBackupSchema ?: org.json.JSONObject.NULL)
                .put("currentSchemaVersion", currentSchema)
                .put("daysSinceBackup", daysSinceBackup ?: org.json.JSONObject.NULL)
                .put("schemaUpgradedSinceBackup", schemaUpgradedSinceBackup)
                .put("backupReminderDue", backupReminderDue)
        }
    }

    @PluginMethod
    fun setAppLockSettings(call: PluginCall) {
        val enabled = call.getBoolean("enabled", false) ?: false
        val graceSeconds = (call.getInt("graceSeconds", 60) ?: 60).coerceIn(0, 600)
        val prefs = context.getSharedPreferences(SECURITY_PREFS_NAME, android.content.Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(PREF_APP_LOCK_ENABLED, enabled)
            .putInt(PREF_APP_LOCK_GRACE_SECONDS, graceSeconds)
            .apply()
        getAppSecuritySettings(call)
    }

    @PluginMethod
    fun recordCreditCardPayment(call: PluginCall) {
        runDb(call, notifyChanged = true) {
            val fromAccountId = call.requireString("fromAccountId")
            val toCardAccountId = call.requireString("toCardAccountId")
            val amountMinor = call.requireLong("amountMinor")
            val transactionAt = call.optionalLong("transactionAt") ?: System.currentTimeMillis()
            val description = call.getString("description")?.takeIf { it.isNotBlank() } ?: "Pago de tarjeta de crédito"
            require(fromAccountId != toCardAccountId) { "La cuenta origen y la tarjeta deben ser distintas." }
            require(amountMinor > 0L) { "El monto debe ser mayor a cero." }

            val debitTx = repository.createTransaction(
                CreateTransactionInput(
                    accountId = fromAccountId,
                    direction = TransactionDirection.DEBIT,
                    type = TransactionType.TRANSFER,
                    amountMinor = amountMinor,
                    description = description,
                    transactionAt = transactionAt,
                    status = TransactionStatus.CONFIRMED,
                    sourceType = "MANUAL_TRANSFER",
                ),
            )
            val creditTx = repository.createTransaction(
                CreateTransactionInput(
                    accountId = toCardAccountId,
                    direction = TransactionDirection.CREDIT,
                    type = TransactionType.TRANSFER,
                    amountMinor = amountMinor,
                    description = description,
                    transactionAt = transactionAt,
                    status = TransactionStatus.CONFIRMED,
                    sourceType = "MANUAL_TRANSFER",
                ),
            )
            JSObject()
                .put("ok", true)
                .put("debitTransactionId", debitTx.id)
                .put("creditTransactionId", creditTx.id)
        }
    }

    internal fun emitTransactionsChanged() {
        notifyListeners(EVENT_TRANSACTIONS_CHANGED, JSObject())
    }

    internal fun emitOpenPendingEvent(eventId: String): Boolean {
        if (!hasListeners(EVENT_OPEN_PENDING_EVENT)) return false
        notifyListeners(EVENT_OPEN_PENDING_EVENT, JSObject().put("eventId", eventId))
        return true
    }

    internal fun emitBackPressed(): Boolean {
        if (!hasListeners(EVENT_BACK_PRESSED)) return false
        notifyListeners(EVENT_BACK_PRESSED, JSObject())
        return true
    }

    private fun runDb(
        call: PluginCall,
        notifyChanged: Boolean = false,
        block: () -> JSObject,
    ) {
        dbExecutor.execute {
            runCatching(block)
                .onSuccess { result ->
                    if (notifyChanged) emitTransactionsChanged()
                    call.resolve(result)
                }
                .onFailure { err ->
                    call.reject(err.message ?: "Database operation failed")
                }
        }
    }

    private fun buildIntegrationStatus(): JSObject {
        val enabled = AuthorizedBankRegistry.loadEnabledBanks(context)
        val banks = JSArray()
        BankCode.entries.forEach { bank ->
            val packageVerified = registry.isBankVerified(bank)
            val packageInstalled = registry.isBankAppInstalled(bank)
            val rulesValidated = parserRegistry.hasValidatedRules(bank)
            val fullyVerified = packageVerified && rulesValidated
            val diag = diagnostics.readForBank(bank)
            banks.put(
                JSObject()
                    .put("code", bank.name)
                    .put("name", bank.displayName)
                    .put("enabled", enabled.contains(bank))
                    .put("packageVerified", packageVerified)
                    .put("packageInstalled", packageInstalled)
                    .put("rulesValidated", rulesValidated)
                    .put("validationStatus", if (fullyVerified) "VERIFIED" else "PENDING_SAMPLES")
                    .put("processedCount", diag.processedCount)
                    .put("pendingCount", diag.pendingCount)
                    .put("lastOutcome", diag.lastOutcome)
                    .put("lastReason", diag.lastReason)
                    .put("lastEventAtUtcMillis", diag.lastEventAtUtcMillis),
            )
        }
        return JSObject()
            .put("banks", banks)
            .put("isSimulated", false)
    }

    private fun PluginCall.requireString(key: String): String =
        getString(key)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("$key is required")

    private fun PluginCall.optionalLong(key: String): Long? {
        val raw = data.opt(key) ?: return null
        if (raw === org.json.JSONObject.NULL) return null
        return when (raw) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull()
            else -> null
        }
    }

    private fun PluginCall.requireLong(key: String): Long =
        optionalLong(key) ?: throw IllegalArgumentException("$key is required")

    private fun PendingNotificationEventView.toJsObject(): JSObject {
        val missingArr = JSArray()
        missingFields.forEach { missingArr.put(it) }
        return JSObject()
            .put("id", id)
            .put("bankCode", bankCode)
            .put("bankName", bankName)
            .put("packageName", packageName)
            .put("sourceIdentifier", sourceIdentifier)
            .put("detectedDirection", detectedDirection)
            .put("detectedType", detectedType)
            .put("detectedAmountMinor", detectedAmountMinor)
            .put("suggestedAccountId", suggestedAccountId)
            .put("suggestedCategoryId", suggestedCategoryId)
            .put("productHint", productHint)
            .put("redactedSummary", redactedSummary)
            .put("reference", reference)
            .put("reason", reason)
            .put("status", status)
            .put("resolvedTransactionId", resolvedTransactionId)
            .put("notificationId", notificationId)
            .put("postedAtUtcMillis", postedAtUtcMillis)
            .put("missingFields", missingArr)
            .put("senderName", senderName)
            .put("isPossibleSelfTransfer", isPossibleSelfTransfer)
    }

    private fun AccountRecord.toJsObject(): JSObject =
        JSObject()
            .put("id", id)
            .put("bankCode", bankCode)
            .put("name", name)
            .put("type", type.name)
            .put("initialBalanceMinor", initialBalanceMinor)
            .put("cutoffDate", cutoffDate)
            .put("currentBalanceMinor", currentBalanceMinor)
            .put("currency", currency)
            .put("archived", archived)
            .put("billingClosingDay", billingClosingDay ?: org.json.JSONObject.NULL)
            .put("paymentDueDay", paymentDueDay ?: org.json.JSONObject.NULL)
            .put("gmfEnabled", gmfEnabled)
            .put("statementBalanceMinor", statementBalanceMinor ?: org.json.JSONObject.NULL)
            .put("statementCycleStartUtcMillis", statementCycleStartUtcMillis ?: org.json.JSONObject.NULL)
            .put("statementCycleEndUtcMillis", statementCycleEndUtcMillis ?: org.json.JSONObject.NULL)

    private fun CategoryRecord.toJsObject(): JSObject =
        JSObject()
            .put("id", id)
            .put("name", name)
            .put("type", type.name)
            .put("icon", icon)
            .put("color", color)
            .put("isSystem", isSystem)

    private fun TransactionRecord.toJsObject(): JSObject {
        val sourcesArr = JSArray()
        sources.forEach {
            sourcesArr.put(
                JSObject()
                    .put("id", it.id)
                    .put("sourceType", it.sourceType)
                    .put("sourceIdentifier", it.sourceIdentifier)
                    .put("createdAt", it.createdAt),
            )
        }
        return JSObject()
            .put("id", id)
            .put("accountId", accountId)
            .put("categoryId", categoryId)
            .put("direction", direction.name)
            .put("type", type.name)
            .put("amountMinor", amountMinor)
            .put("currency", currency)
            .put("description", description)
            .put("reference", reference)
            .put("transactionAt", transactionAt)
            .put("status", status.name)
            .put("createdAt", createdAt)
            .put("updatedAt", updatedAt)
            .put("bankCode", bankCode)
            .put("accountName", accountName)
            .put("categoryName", categoryName)
            .put("sources", sourcesArr)
    }

    companion object {
        const val EVENT_TRANSACTIONS_CHANGED = "transactionsChanged"
        const val EVENT_OPEN_PENDING_EVENT = "openPendingEvent"
        const val EVENT_BACK_PRESSED = "backPressed"
        const val SECURITY_PREFS_NAME = "personal_finance_ui_security"
        const val PREF_APP_LOCK_ENABLED = "app_lock_enabled"
        const val PREF_APP_LOCK_GRACE_SECONDS = "app_lock_grace_seconds"
        const val SETTING_LAST_BACKUP_AT = "last_backup_at"
        const val SETTING_LAST_BACKUP_SCHEMA_VERSION = "last_backup_schema_version"
        private val activeInstances = CopyOnWriteArrayList<WeakReference<FinanceBridgePlugin>>()

        @Volatile
        private var queuedPendingEventId: String? = null

        fun notifyTransactionsChanged() {
            activeInstances.forEach { ref -> ref.get()?.emitTransactionsChanged() }
        }

        fun dispatchOpenPendingEvent(eventId: String) {
            var delivered = false
            activeInstances.forEach { ref ->
                val instance = ref.get() ?: return@forEach
                if (instance.emitOpenPendingEvent(eventId)) {
                    delivered = true
                }
            }
            if (delivered) {
                queuedPendingEventId = null
            } else {
                queuedPendingEventId = eventId
            }
        }

        fun dispatchBackPressed(): Boolean {
            var delivered = false
            activeInstances.forEach { ref ->
                val instance = ref.get() ?: return@forEach
                if (instance.emitBackPressed()) {
                    delivered = true
                }
            }
            return delivered
        }

        fun consumeQueuedPendingEventId(): String? {
            val id = queuedPendingEventId
            queuedPendingEventId = null
            return id
        }
    }
}
