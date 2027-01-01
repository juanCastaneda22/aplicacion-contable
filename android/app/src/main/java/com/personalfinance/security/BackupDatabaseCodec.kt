package com.personalfinance.security

import com.personalfinance.database.FinanceDatabase
import com.personalfinance.database.entities.AccountEntity
import com.personalfinance.database.entities.BankEntity
import com.personalfinance.database.entities.CategoryEntity
import com.personalfinance.database.entities.ClassificationRuleEntity
import com.personalfinance.database.entities.ImportEntity
import com.personalfinance.database.entities.PendingNotificationEventEntity
import com.personalfinance.database.entities.ReconciliationEntity
import com.personalfinance.database.entities.SettingEntity
import com.personalfinance.database.entities.TransactionEntity
import com.personalfinance.database.entities.TransactionSourceEntity
import com.personalfinance.database.entities.TransferEntity
import org.json.JSONArray
import org.json.JSONObject

data class BackupRestoreSummary(
    val exportedAtUtcMillis: Long,
    val accountsRestored: Int,
    val transactionsRestored: Int,
    val categoriesRestored: Int,
    val pendingEventsRestored: Int,
)

/**
 * Serializes and atomically restores all Room tables into a versioned JSON snapshot,
 * encrypted via [EncryptedBackupCrypto]. Never writes plaintext backups to disk.
 */
object BackupDatabaseCodec {
    const val SNAPSHOT_VERSION = 2
    private const val MIN_SUPPORTED_SNAPSHOT_VERSION = 1

    fun exportEncrypted(
        database: FinanceDatabase,
        passphrase: CharArray,
        nowUtcMillis: Long = System.currentTimeMillis(),
    ): ByteArray {
        val snapshot = JSONObject()
            .put("snapshotVersion", SNAPSHOT_VERSION)
            .put("dbVersion", FinanceDatabase.SCHEMA_VERSION)
            .put("exportedAtUtcMillis", nowUtcMillis)
            .put("banks", encodeBanks(database.bankDao().getAll()))
            .put("accounts", encodeAccounts(database.accountDao().getAll()))
            .put("categories", encodeCategories(database.categoryDao().getAll()))
            .put("transactions", encodeTransactions(database.transactionDao().getAll()))
            .put("transactionSources", encodeSources(database.transactionSourceDao().getAll()))
            .put("classificationRules", encodeRules(database.classificationRuleDao().getAll()))
            .put("transfers", encodeTransfers(database.transferDao().getAll()))
            .put("imports", encodeImports(database.importDao().getAll()))
            .put("reconciliations", encodeReconciliations(database.reconciliationDao().getAll()))
            .put("settings", encodeSettings(database.settingDao().getAll()))
            .put("pendingNotificationEvents", encodePendingEvents(database.pendingNotificationEventDao().getAll()))

        val plaintext = snapshot.toString().toByteArray(Charsets.UTF_8)
        try {
            return EncryptedBackupCrypto.encrypt(plaintext, passphrase)
        } finally {
            plaintext.fill(0)
        }
    }

    fun restoreEncrypted(
        database: FinanceDatabase,
        envelope: ByteArray,
        passphrase: CharArray,
    ): BackupRestoreSummary {
        val plaintext = EncryptedBackupCrypto.decrypt(envelope, passphrase)
        val rawJson = try {
            JSONObject(String(plaintext, Charsets.UTF_8))
        } catch (ex: Exception) {
            throw BackupCryptoException("El contenido descifrado no tiene un formato válido.", ex)
        } finally {
            plaintext.fill(0)
        }

        val json = normalizeSnapshotJson(rawJson)
        val exportedAt = json.optLong("exportedAtUtcMillis", 0L)

        // Parse & validate every entity BEFORE touching the live database.
        val banks = decodeBanks(json.requireArray("banks"))
        val accounts = decodeAccounts(json.requireArray("accounts"))
        val categories = decodeCategories(json.requireArray("categories"))
        val transactions = decodeTransactions(json.requireArray("transactions"))
        val sources = decodeSources(json.requireArray("transactionSources"))
        val rules = decodeRules(json.requireArray("classificationRules"))
        val transfers = decodeTransfers(json.requireArray("transfers"))
        val imports = decodeImports(json.requireArray("imports"))
        val reconciliations = decodeReconciliations(json.requireArray("reconciliations"))
        val settings = decodeSettings(json.requireArray("settings"))
        val pendingEvents = decodePendingEvents(json.requireArray("pendingNotificationEvents"))

        if (banks.isEmpty()) {
            throw BackupCryptoException("El respaldo no contiene bancos válidos.")
        }
        val banksToRestore = ensureRequiredBanks(banks)

        database.runInTransaction {
            val sql = database.openHelper.writableDatabase
            // Delete children before parents to satisfy foreign key constraints.
            sql.execSQL("DELETE FROM pending_notification_events")
            sql.execSQL("DELETE FROM reconciliations")
            sql.execSQL("DELETE FROM transfers")
            sql.execSQL("DELETE FROM transaction_sources")
            sql.execSQL("DELETE FROM imports")
            sql.execSQL("DELETE FROM classification_rules")
            sql.execSQL("DELETE FROM transactions")
            sql.execSQL("DELETE FROM accounts")
            sql.execSQL("DELETE FROM categories")
            sql.execSQL("DELETE FROM settings")
            sql.execSQL("DELETE FROM banks")

            // Insert parents before children.
            database.bankDao().insertAll(banksToRestore)
            database.categoryDao().insertAll(categories)
            accounts.forEach { database.accountDao().insert(it) }
            transactions.forEach { database.transactionDao().insert(it) }
            sources.forEach { database.transactionSourceDao().insert(it) }
            rules.forEach { database.classificationRuleDao().insert(it) }
            transfers.forEach { database.transferDao().insert(it) }
            imports.forEach { database.importDao().insert(it) }
            reconciliations.forEach { database.reconciliationDao().insert(it) }
            settings.forEach { database.settingDao().upsert(it) }
            pendingEvents.forEach { database.pendingNotificationEventDao().insert(it) }
        }

        return BackupRestoreSummary(
            exportedAtUtcMillis = exportedAt,
            accountsRestored = accounts.size,
            transactionsRestored = transactions.size,
            categoriesRestored = categories.size,
            pendingEventsRestored = pendingEvents.size,
        )
    }

    private fun JSONObject.requireArray(key: String): JSONArray =
        optJSONArray(key) ?: throw BackupCryptoException("Falta la sección '$key' en el respaldo.")

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key)

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else getLong(key)

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else getInt(key)

    internal fun validateBillingDay(day: Int?): Int? =
        day?.takeIf { it in 1..31 }

    internal fun isSnapshotVersionSupported(version: Int): Boolean =
        version in MIN_SUPPORTED_SNAPSHOT_VERSION..SNAPSHOT_VERSION

    internal fun upgradeSnapshotVersion(version: Int): Int {
        if (!isSnapshotVersionSupported(version)) {
            throw BackupCryptoException("Versión de datos no compatible ($version).")
        }
        return SNAPSHOT_VERSION
    }

    /**
     * Idempotently upgrades older backup snapshot versions up to [SNAPSHOT_VERSION].
     * Ensures backward compatibility with snapshotVersion = 1 (pre-billing-cycle & pre-CASH).
     */
    internal fun normalizeSnapshotJson(raw: JSONObject): JSONObject {
        val version = raw.optInt("snapshotVersion", -1)
        if (!isSnapshotVersionSupported(version)) {
            throw BackupCryptoException("Versión de datos no compatible ($version).")
        }
        val normalized = JSONObject(raw.toString())
        var currentVersion = version
        if (currentVersion == 1) {
            // Upgrade v1 -> v2: ensure optional billing cycle fields exist on every account.
            val accounts = normalized.optJSONArray("accounts")
            if (accounts != null) {
                for (i in 0 until accounts.length()) {
                    val acc = accounts.getJSONObject(i)
                    if (!acc.has("billingClosingDay")) {
                        acc.put("billingClosingDay", JSONObject.NULL)
                    }
                    if (!acc.has("paymentDueDay")) {
                        acc.put("paymentDueDay", JSONObject.NULL)
                    }
                    if (!acc.has("gmfEnabled")) {
                        acc.put("gmfEnabled", false)
                    }
                }
            }
            if (!normalized.has("pendingNotificationEvents")) {
                normalized.put("pendingNotificationEvents", JSONArray())
            }
            if (!normalized.has("settings")) {
                normalized.put("settings", JSONArray())
            }
            normalized.put("snapshotVersion", 2)
            currentVersion = 2
        }
        if (currentVersion == SNAPSHOT_VERSION) {
            // Defensive normalization for CASH bank in any snapshot version.
            val banks = normalized.optJSONArray("banks")
            if (banks != null) {
                var hasCash = false
                for (i in 0 until banks.length()) {
                    if (banks.getJSONObject(i).optString("code").equals("CASH", ignoreCase = true)) {
                        hasCash = true
                        break
                    }
                }
                if (!hasCash) {
                    banks.put(JSONObject().put("code", "CASH").put("name", "Efectivo").put("active", true))
                }
            }
        }
        return normalized
    }

    internal fun ensureRequiredBanks(banks: List<BankEntity>): List<BankEntity> =
        if (banks.none { it.code.equals("CASH", ignoreCase = true) }) {
            banks + BankEntity(code = "CASH", name = "Efectivo", active = true)
        } else {
            banks
        }

    private fun encodeBanks(items: List<BankEntity>) = JSONArray().apply {
        items.forEach { b ->
            put(JSONObject().put("code", b.code).put("name", b.name).put("active", b.active))
        }
    }

    private fun decodeBanks(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        BankEntity(code = o.getString("code"), name = o.getString("name"), active = o.optBoolean("active", true))
    }

    private fun encodeAccounts(items: List<AccountEntity>) = JSONArray().apply {
        items.forEach { a ->
            put(
                JSONObject()
                    .put("id", a.id)
                    .put("bankCode", a.bankCode)
                    .put("name", a.name)
                    .put("productType", a.productType)
                    .put("initialBalanceMinor", a.initialBalanceMinor)
                    .put("cutoffDate", a.cutoffDate)
                    .put("currency", a.currency)
                    .put("status", a.status)
                    .put("createdAt", a.createdAt)
                    .put("updatedAt", a.updatedAt)
                    .put("billingClosingDay", a.billingClosingDay ?: JSONObject.NULL)
                    .put("paymentDueDay", a.paymentDueDay ?: JSONObject.NULL)
                    .put("gmfEnabled", a.gmfEnabled),
            )
        }
    }

    private fun decodeAccounts(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        AccountEntity(
            id = o.getString("id"),
            bankCode = o.getString("bankCode"),
            name = o.getString("name"),
            productType = o.getString("productType"),
            initialBalanceMinor = o.getLong("initialBalanceMinor"),
            cutoffDate = o.getLong("cutoffDate"),
            currency = o.optString("currency", "COP"),
            status = o.optString("status", "ACTIVE"),
            createdAt = o.getLong("createdAt"),
            updatedAt = o.getLong("updatedAt"),
            billingClosingDay = o.optNullableInt("billingClosingDay")?.takeIf { it in 1..31 },
            paymentDueDay = o.optNullableInt("paymentDueDay")?.takeIf { it in 1..31 },
            gmfEnabled = o.optBoolean("gmfEnabled", false),
        )
    }

    private fun encodeCategories(items: List<CategoryEntity>) = JSONArray().apply {
        items.forEach { c ->
            put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("type", c.type)
                    .put("icon", c.icon)
                    .put("color", c.color)
                    .put("isSystem", c.isSystem)
                    .put("createdAt", c.createdAt)
                    .put("updatedAt", c.updatedAt),
            )
        }
    }

    private fun decodeCategories(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        CategoryEntity(
            id = o.getString("id"),
            name = o.getString("name"),
            type = o.getString("type"),
            icon = o.getString("icon"),
            color = o.getString("color"),
            isSystem = o.optBoolean("isSystem", false),
            createdAt = o.getLong("createdAt"),
            updatedAt = o.getLong("updatedAt"),
        )
    }

    private fun encodeTransactions(items: List<TransactionEntity>) = JSONArray().apply {
        items.forEach { t ->
            put(
                JSONObject()
                    .put("id", t.id)
                    .put("accountId", t.accountId)
                    .put("categoryId", t.categoryId ?: JSONObject.NULL)
                    .put("direction", t.direction)
                    .put("type", t.type)
                    .put("amountMinor", t.amountMinor)
                    .put("currency", t.currency)
                    .put("description", t.description)
                    .put("reference", t.reference ?: JSONObject.NULL)
                    .put("transactionAt", t.transactionAt)
                    .put("status", t.status)
                    .put("createdAt", t.createdAt)
                    .put("updatedAt", t.updatedAt),
            )
        }
    }

    private fun decodeTransactions(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        TransactionEntity(
            id = o.getString("id"),
            accountId = o.getString("accountId"),
            categoryId = o.optNullableString("categoryId"),
            direction = o.getString("direction"),
            type = o.getString("type"),
            amountMinor = o.getLong("amountMinor"),
            currency = o.optString("currency", "COP"),
            description = o.getString("description"),
            reference = o.optNullableString("reference"),
            transactionAt = o.getLong("transactionAt"),
            status = o.getString("status"),
            createdAt = o.getLong("createdAt"),
            updatedAt = o.getLong("updatedAt"),
        )
    }

    private fun encodeSources(items: List<TransactionSourceEntity>) = JSONArray().apply {
        items.forEach { s ->
            put(
                JSONObject()
                    .put("id", s.id)
                    .put("transactionId", s.transactionId)
                    .put("sourceType", s.sourceType)
                    .put("sourceIdentifier", s.sourceIdentifier)
                    .put("payloadHash", s.payloadHash ?: JSONObject.NULL)
                    .put("createdAt", s.createdAt),
            )
        }
    }

    private fun decodeSources(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        TransactionSourceEntity(
            id = o.getString("id"),
            transactionId = o.getString("transactionId"),
            sourceType = o.getString("sourceType"),
            sourceIdentifier = o.getString("sourceIdentifier"),
            payloadHash = o.optNullableString("payloadHash"),
            createdAt = o.getLong("createdAt"),
        )
    }

    private fun encodeRules(items: List<ClassificationRuleEntity>) = JSONArray().apply {
        items.forEach { r ->
            put(
                JSONObject()
                    .put("id", r.id)
                    .put("pattern", r.pattern)
                    .put("matchType", r.matchType)
                    .put("categoryId", r.categoryId)
                    .put("priority", r.priority)
                    .put("enabled", r.enabled)
                    .put("createdAt", r.createdAt)
                    .put("updatedAt", r.updatedAt),
            )
        }
    }

    private fun decodeRules(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        ClassificationRuleEntity(
            id = o.getString("id"),
            pattern = o.getString("pattern"),
            matchType = o.getString("matchType"),
            categoryId = o.getString("categoryId"),
            priority = o.getInt("priority"),
            enabled = o.optBoolean("enabled", true),
            createdAt = o.getLong("createdAt"),
            updatedAt = o.getLong("updatedAt"),
        )
    }

    private fun encodeTransfers(items: List<TransferEntity>) = JSONArray().apply {
        items.forEach { t ->
            put(
                JSONObject()
                    .put("id", t.id)
                    .put("debitTransactionId", t.debitTransactionId)
                    .put("creditTransactionId", t.creditTransactionId)
                    .put("status", t.status)
                    .put("createdAt", t.createdAt)
                    .put("updatedAt", t.updatedAt),
            )
        }
    }

    private fun decodeTransfers(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        TransferEntity(
            id = o.getString("id"),
            debitTransactionId = o.getString("debitTransactionId"),
            creditTransactionId = o.getString("creditTransactionId"),
            status = o.getString("status"),
            createdAt = o.getLong("createdAt"),
            updatedAt = o.getLong("updatedAt"),
        )
    }

    private fun encodeImports(items: List<ImportEntity>) = JSONArray().apply {
        items.forEach { im ->
            put(
                JSONObject()
                    .put("id", im.id)
                    .put("accountId", im.accountId)
                    .put("fileName", im.fileName)
                    .put("fileFormat", im.fileFormat)
                    .put("fileHashSha256", im.fileHashSha256)
                    .put("status", im.status)
                    .put("importedCount", im.importedCount)
                    .put("createdAt", im.createdAt),
            )
        }
    }

    private fun decodeImports(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        ImportEntity(
            id = o.getString("id"),
            accountId = o.getString("accountId"),
            fileName = o.getString("fileName"),
            fileFormat = o.getString("fileFormat"),
            fileHashSha256 = o.getString("fileHashSha256"),
            status = o.getString("status"),
            importedCount = o.optInt("importedCount", 0),
            createdAt = o.getLong("createdAt"),
        )
    }

    private fun encodeReconciliations(items: List<ReconciliationEntity>) = JSONArray().apply {
        items.forEach { r ->
            put(
                JSONObject()
                    .put("id", r.id)
                    .put("accountId", r.accountId)
                    .put("reconciledAt", r.reconciledAt)
                    .put("realBalanceMinor", r.realBalanceMinor)
                    .put("calculatedBalanceMinor", r.calculatedBalanceMinor)
                    .put("differenceMinor", r.differenceMinor)
                    .put("adjustmentTransactionId", r.adjustmentTransactionId ?: JSONObject.NULL)
                    .put("notes", r.notes ?: JSONObject.NULL)
                    .put("createdAt", r.createdAt),
            )
        }
    }

    private fun decodeReconciliations(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        ReconciliationEntity(
            id = o.getString("id"),
            accountId = o.getString("accountId"),
            reconciledAt = o.getLong("reconciledAt"),
            realBalanceMinor = o.getLong("realBalanceMinor"),
            calculatedBalanceMinor = o.getLong("calculatedBalanceMinor"),
            differenceMinor = o.getLong("differenceMinor"),
            adjustmentTransactionId = o.optNullableString("adjustmentTransactionId"),
            notes = o.optNullableString("notes"),
            createdAt = o.getLong("createdAt"),
        )
    }

    private fun encodeSettings(items: List<SettingEntity>) = JSONArray().apply {
        items.forEach { s ->
            put(
                JSONObject()
                    .put("key", s.key)
                    .put("value", s.value)
                    .put("updatedAt", s.updatedAt),
            )
        }
    }

    private fun decodeSettings(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        SettingEntity(
            key = o.getString("key"),
            value = o.getString("value"),
            updatedAt = o.getLong("updatedAt"),
        )
    }

    private fun encodePendingEvents(items: List<PendingNotificationEventEntity>) = JSONArray().apply {
        items.forEach { e ->
            put(
                JSONObject()
                    .put("id", e.id)
                    .put("bankCode", e.bankCode)
                    .put("packageName", e.packageName)
                    .put("sourceIdentifier", e.sourceIdentifier)
                    .put("contentHash", e.contentHash)
                    .put("detectedDirection", e.detectedDirection ?: JSONObject.NULL)
                    .put("detectedType", e.detectedType ?: JSONObject.NULL)
                    .put("detectedAmountMinor", e.detectedAmountMinor ?: JSONObject.NULL)
                    .put("suggestedAccountId", e.suggestedAccountId ?: JSONObject.NULL)
                    .put("suggestedCategoryId", e.suggestedCategoryId ?: JSONObject.NULL)
                    .put("productHint", e.productHint ?: JSONObject.NULL)
                    .put("redactedSummary", e.redactedSummary)
                    .put("reference", e.reference ?: JSONObject.NULL)
                    .put("reason", e.reason)
                    .put("status", e.status)
                    .put("resolvedTransactionId", e.resolvedTransactionId ?: JSONObject.NULL)
                    .put("notificationId", e.notificationId)
                    .put("postedAtUtcMillis", e.postedAtUtcMillis)
                    .put("createdAt", e.createdAt)
                    .put("updatedAt", e.updatedAt),
            )
        }
    }

    private fun decodePendingEvents(arr: JSONArray) = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        PendingNotificationEventEntity(
            id = o.getString("id"),
            bankCode = o.getString("bankCode"),
            packageName = o.getString("packageName"),
            sourceIdentifier = o.getString("sourceIdentifier"),
            contentHash = o.getString("contentHash"),
            detectedDirection = o.optNullableString("detectedDirection"),
            detectedType = o.optNullableString("detectedType"),
            detectedAmountMinor = o.optNullableLong("detectedAmountMinor"),
            suggestedAccountId = o.optNullableString("suggestedAccountId"),
            suggestedCategoryId = o.optNullableString("suggestedCategoryId"),
            productHint = o.optNullableString("productHint"),
            redactedSummary = o.getString("redactedSummary"),
            reference = o.optNullableString("reference"),
            reason = o.getString("reason"),
            status = o.getString("status"),
            resolvedTransactionId = o.optNullableString("resolvedTransactionId"),
            notificationId = o.getInt("notificationId"),
            postedAtUtcMillis = o.getLong("postedAtUtcMillis"),
            createdAt = o.getLong("createdAt"),
            updatedAt = o.getLong("updatedAt"),
        )
    }
}
