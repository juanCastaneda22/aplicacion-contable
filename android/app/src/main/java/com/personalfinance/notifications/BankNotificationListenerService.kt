package com.personalfinance.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.personalfinance.ai.LocalAiConfig
import com.personalfinance.ai.LocalAiNotificationWorker
import com.personalfinance.bridge.FinanceBridgePlugin
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.domain.deduplication.Sha256Hasher
import com.personalfinance.integrations.BankParserRegistry
import com.personalfinance.integrations.ParserResult
import com.personalfinance.integrations.cajasocial.CajaSocialParser
import com.personalfinance.integrations.cajasocial.CajaSocialSmsParser
import com.personalfinance.integrations.nequi.NequiParser
import com.personalfinance.integrations.nu.NuParser
import com.personalfinance.integrations.wallet.GoogleWalletNotificationParser
import com.personalfinance.integrations.wallet.GoogleWalletParseResult
import com.personalfinance.repositories.AutomationRepository
import com.personalfinance.repositories.PendingEventRecordResult
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Captures candidate financial notifications from authorized banks in the background,
 * independently of the Angular/Ionic UI lifecycle.
 *
 * Security invariants:
 * - Filters strictly by verified packageName and content rules BEFORE any persistence.
 * - Never writes notification titles, bodies, amounts, or references to logs or diagnostics.
 */
class BankNotificationListenerService : NotificationListenerService() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var processor: NotificationProcessor
    private lateinit var cajaSocialSmsParser: CajaSocialSmsParser
    private lateinit var googleWalletParser: GoogleWalletNotificationParser
    private lateinit var automationRepo: AutomationRepository
    private lateinit var diagnostics: NotificationDiagnosticsStore
    private lateinit var registry: AuthorizedBankRegistry

    // Bounded in-memory cache of recently seen (notificationKey -> contentHash) to ignore repeated updates.
    private val recentFingerprints = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 200
        },
    )

    override fun onCreate() {
        super.onCreate()
        registry = AuthorizedBankRegistry.createDefault(applicationContext)
        diagnostics = NotificationDiagnosticsStore(applicationContext)
        val filter = NotificationFilter(registry)
        val parserRegistry = BankParserRegistry(
            listOf(NequiParser(), NuParser(), CajaSocialParser()),
        )
        cajaSocialSmsParser = CajaSocialSmsParser()
        googleWalletParser = GoogleWalletNotificationParser()
        automationRepo = AutomationRepository(FinanceDatabase.getInstance(applicationContext))

        processor = NotificationProcessor(
            filter = filter,
            intakeHandler = NotificationIntakeHandler { bankCode, raw ->
                when (val parsed = parserRegistry.parseForBank(bankCode, raw)) {
                    is ParserResult.Parsed -> {
                        val outcome = automationRepo.ingestNotificationMovement(
                            movement = parsed.movement,
                            onPendingEventInserted = { pendingEvent ->
                                handleInsertedPendingEvent(pendingEvent, "${raw.title} ${raw.text}".trim())
                            },
                        )
                        val reason = when (outcome) {
                            ProcessingOutcome.PENDING_REVIEW -> "PENDING_REVIEW"
                            ProcessingOutcome.IGNORED -> "DUPLICATE"
                            ProcessingOutcome.PROCESSED -> null
                        }
                        diagnostics.recordEvent(bankCode, outcome, reason, raw.postedAtUtcMillis)
                        NotificationIntakeResult(
                            outcome = outcome,
                            bankCode = bankCode,
                            altersBalance = outcome == ProcessingOutcome.PROCESSED,
                            reason = reason,
                        )
                    }
                    is ParserResult.PendingReview -> {
                        val recorded = automationRepo.recordPendingNotificationEvent(
                            bankCode = bankCode,
                            packageName = raw.packageName,
                            sourceIdentifier = parsed.sourceIdentifier,
                            postedAtUtcMillis = parsed.transactionAtUtcMillis,
                            pending = parsed,
                        )
                        if (recorded is PendingEventRecordResult.Inserted) {
                            handleInsertedPendingEvent(recorded.event, "${raw.title} ${raw.text}".trim())
                        }
                        diagnostics.recordEvent(
                            bankCode = bankCode,
                            outcome = ProcessingOutcome.PENDING_REVIEW,
                            reason = parsed.reason,
                            timestampUtcMillis = raw.postedAtUtcMillis,
                        )
                        NotificationIntakeResult(
                            outcome = ProcessingOutcome.PENDING_REVIEW,
                            bankCode = bankCode,
                            altersBalance = false,
                            reason = parsed.reason,
                        )
                    }
                    is ParserResult.Ignored -> {
                        diagnostics.recordEvent(
                            bankCode = bankCode,
                            outcome = ProcessingOutcome.IGNORED,
                            reason = parsed.reason,
                            timestampUtcMillis = raw.postedAtUtcMillis,
                        )
                        NotificationIntakeResult(
                            outcome = ProcessingOutcome.IGNORED,
                            bankCode = bankCode,
                            altersBalance = false,
                            reason = parsed.reason,
                        )
                    }
                }
            },
            logger = SafeEventLogger { decision, outcome ->
                // Sanitized metadata only: no financial payload logged.
                when (decision) {
                    is FilterDecision.Accepted -> {
                        Log.d(TAG, "bank=${decision.bankCode.name} outcome=${outcome.name}")
                        if (outcome == ProcessingOutcome.PROCESSED || outcome == ProcessingOutcome.PENDING_REVIEW) {
                            FinanceBridgePlugin.notifyTransactionsChanged()
                        }
                    }
                    FilterDecision.IgnoredSensitiveOtp,
                    FilterDecision.IgnoredNonFinancial,
                    FilterDecision.IgnoredGroupSummary,
                    FilterDecision.IgnoredEmptyContent -> {
                        Log.d(TAG, "filtered=${decision.javaClass.simpleName}")
                    }
                    else -> Unit
                }
            },
        )
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected.set(true)
        Log.i(TAG, "listener connected")
        // Evaluate still-active bank notifications after connect/reconnect without duplicating.
        executor.execute {
            runCatching { activeNotifications?.forEach { enqueueStatusBarNotification(it) } }
                .onFailure { Log.w(TAG, "activeNotifications scan skipped type=${it.javaClass.simpleName}") }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected.set(false)
        Log.i(TAG, "listener disconnected")
        requestRebindIfNeeded(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!connected.get()) return
        val statusBarNotification = sbn ?: return
        enqueueStatusBarNotification(statusBarNotification)
    }

    private fun enqueueStatusBarNotification(statusBarNotification: StatusBarNotification) {
        val pkg = statusBarNotification.packageName ?: return
        if (pkg == packageName) return
        val isVerifiedBankPkg = registry.isPackageVerified(pkg)
        val smsEnabled = AuthorizedBankRegistry.isCajaSocialSmsEnabled(applicationContext)
        val configuredSmsApp = AuthorizedBankRegistry.loadCajaSocialSmsApp(applicationContext)
        val isSmsPkg = smsEnabled &&
            registry.isBankEnabled(BankCode.CAJA_SOCIAL) &&
            configuredSmsApp.isNotEmpty() &&
            pkg == configuredSmsApp
        val isGoogleWalletPkg = AuthorizedBankRegistry.isGoogleWalletEnabled(applicationContext) &&
            pkg == AuthorizedBankRegistry.GOOGLE_WALLET_PACKAGE
        // Fast-path reject unauthorized packages before reading notification extras.
        if (!isVerifiedBankPkg && !isSmsPkg && !isGoogleWalletPkg) return

        val notification = statusBarNotification.notification ?: return
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val extras = notification.extras ?: return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val baseText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { line -> line.isNotEmpty() } }
            ?: emptyList()
        val messageLines = extractExtraMessageTexts(extras)
        val allLines = if (messageLines.isNotEmpty()) messageLines else textLines
        val text = when {
            !bigText.isNullOrBlank() -> bigText
            baseText.isNotBlank() -> baseText
            messageLines.isNotEmpty() -> messageLines.last()
            else -> ""
        }
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()

        val key = statusBarNotification.key ?: "$pkg:${statusBarNotification.postTime}"
        val contentHash = Sha256Hasher.sha256Hex("$pkg|$title|$text|${allLines.joinToString("\n")}|$isGroupSummary")
        synchronized(recentFingerprints) {
            if (recentFingerprints[key] == contentHash) {
                return
            }
            recentFingerprints[key] = contentHash
        }

        val raw = RawBankNotification(
            packageName = pkg,
            title = title,
            text = text,
            subText = subText,
            postedAtUtcMillis = statusBarNotification.postTime,
            notificationKey = key,
            textLines = allLines,
            isGroupSummary = isGroupSummary,
        )

        if (SampleCaptureSession.isEnabled()) {
            val sourceType = when {
                isGoogleWalletPkg -> "WALLET"
                isSmsPkg && !isVerifiedBankPkg -> "SMS"
                else -> "BANK_APP"
            }
            val bankHint = when {
                isGoogleWalletPkg -> AutomationRepository.GOOGLE_WALLET_BANK_CODE
                isSmsPkg && !isVerifiedBankPkg -> BankCode.CAJA_SOCIAL.name
                else -> registry.resolveBank(pkg)?.name
            }
            SampleCaptureSession.recordIfEnabled(raw, sourceType, bankHint)
        }

        executor.execute {
            runCatching {
                when {
                    isGoogleWalletPkg -> processGoogleWallet(raw)
                    isSmsPkg && !isVerifiedBankPkg -> processCajaSocialSms(raw)
                    else -> processor.process(raw)
                }
            }.onFailure { Log.w(TAG, "processing error type=${it.javaClass.simpleName}") }
        }
    }

    private fun extractExtraMessageTexts(extras: Bundle): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return emptyList()
        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return emptyList()
        return messages.mapNotNull { parcel ->
            (parcel as? Bundle)?.getCharSequence("text")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun processGoogleWallet(raw: RawBankNotification) {
        when (val result = googleWalletParser.parse(raw)) {
            is GoogleWalletParseResult.PendingReview -> {
                val recorded = automationRepo.recordGoogleWalletPendingEvent(
                    packageName = raw.packageName,
                    postedAtUtcMillis = result.transactionAtUtcMillis,
                    pending = result,
                )
                if (recorded is PendingEventRecordResult.Inserted) {
                    handleInsertedPendingEvent(recorded.event, "${raw.title} ${raw.text}".trim())
                    FinanceBridgePlugin.notifyTransactionsChanged()
                }
            }
            is GoogleWalletParseResult.Ignored -> {
                // Sanitized reason code only — never log titles, merchants, or amounts.
                Log.d(TAG, "wallet ignored reason=${result.reason}")
            }
        }
    }

    private fun processCajaSocialSms(raw: RawBankNotification) {
        val senders = AuthorizedBankRegistry.loadCajaSocialSmsSenders(applicationContext)
        val smsParser = CajaSocialSmsParser(validatedSenders = senders)
        when (val result = smsParser.parse(raw)) {
            is ParserResult.PendingReview -> {
                val recorded = automationRepo.recordPendingNotificationEvent(
                    bankCode = BankCode.CAJA_SOCIAL,
                    packageName = "SMS",
                    sourceIdentifier = result.sourceIdentifier,
                    postedAtUtcMillis = result.transactionAtUtcMillis,
                    pending = result,
                )
                if (recorded is PendingEventRecordResult.Inserted) {
                    handleInsertedPendingEvent(recorded.event, "${raw.title} ${raw.text}".trim())
                    FinanceBridgePlugin.notifyTransactionsChanged()
                }
                diagnostics.recordEvent(
                    bankCode = BankCode.CAJA_SOCIAL,
                    outcome = ProcessingOutcome.PENDING_REVIEW,
                    reason = result.reason,
                    timestampUtcMillis = raw.postedAtUtcMillis,
                )
            }
            is ParserResult.Ignored -> {
                // Never persist personal messages, promos, OTPs, or unauthorized senders.
                Log.d(TAG, "sms ignored reason=${result.reason}")
            }
            is ParserResult.Parsed -> {
                // Safety fallback: SMS always goes through confirmation pending inbox.
                val pending = ParserResult.PendingReview(
                    bank = BankCode.CAJA_SOCIAL,
                    reason = "SMS_CONFIRMATION_REQUIRED",
                    transactionAtUtcMillis = result.movement.transactionAtUtcMillis,
                    sourceIdentifier = result.movement.sourceIdentifier,
                    detectedDirection = result.movement.direction,
                    detectedType = result.movement.type,
                    detectedAmountMinor = result.movement.amountMinor,
                    productHint = result.movement.productHint,
                    redactedSummary = result.movement.description,
                    reference = result.movement.reference,
                )
                val recorded = automationRepo.recordPendingNotificationEvent(
                    bankCode = BankCode.CAJA_SOCIAL,
                    packageName = "SMS",
                    sourceIdentifier = pending.sourceIdentifier,
                    postedAtUtcMillis = pending.transactionAtUtcMillis,
                    pending = pending,
                )
                if (recorded is PendingEventRecordResult.Inserted) {
                    handleInsertedPendingEvent(recorded.event, "${raw.title} ${raw.text}".trim())
                    FinanceBridgePlugin.notifyTransactionsChanged()
                }
            }
        }
    }

    /**
     * Routes a newly captured pending notification event through the smart auto-register policy:
     * 1) If auto-confirm is ON and deterministic fields are completely clear (no missing fields,
     *    not possible self-transfer, not duplicate), register immediately as CONFIRMED with an
     *    informative "Deshacer" notification (0 LLM overhead).
     * 2) Otherwise, if local Qwen3-1.7B AI is READY and enabled, enqueue [LocalAiNotificationWorker]
     *    so it analyzes the notification BEFORE showing any prompt to the user.
     * 3) Otherwise, show the standard assisted pending notification.
     */
    private fun handleInsertedPendingEvent(
        event: com.personalfinance.repositories.PendingNotificationEventView,
        rawText: String,
    ) {
        val autoConfirmEnabled = LocalAiConfig.isAutoConfirmEnabled(applicationContext)
        val isDeterministicallyClear = event.missingFields.isEmpty() &&
            event.detectedAmountMinor != null &&
            event.detectedAmountMinor > 0L &&
            !event.suggestedAccountId.isNullOrBlank() &&
            (event.detectedDirection == "CREDIT" || event.detectedDirection == "DEBIT") &&
            event.detectedType != "TRANSFER" &&
            !event.isPossibleSelfTransfer &&
            event.reason != "POSSIBLE_DUPLICATE" &&
            event.reason != "POSSIBLE_TRANSFER"

        if (autoConfirmEnabled && isDeterministicallyClear) {
            val dir = com.personalfinance.repositories.TransactionDirection.valueOf(event.detectedDirection!!)
            val type = event.detectedType?.let {
                runCatching { com.personalfinance.repositories.TransactionType.valueOf(it) }.getOrNull()
            } ?: if (dir == com.personalfinance.repositories.TransactionDirection.CREDIT) {
                com.personalfinance.repositories.TransactionType.INCOME
            } else {
                com.personalfinance.repositories.TransactionType.EXPENSE
            }
            val possibleDuplicate = automationRepo.isPossibleDuplicateForAi(
                accountId = event.suggestedAccountId!!,
                amountMinor = event.detectedAmountMinor!!,
                direction = dir,
                postedAtUtcMillis = event.postedAtUtcMillis,
            )
            if (!possibleDuplicate) {
                val resolved = automationRepo.autoConfirmPendingEvent(
                    eventId = event.id,
                    accountId = event.suggestedAccountId,
                    direction = dir,
                    type = type,
                    amountMinor = event.detectedAmountMinor,
                    description = event.redactedSummary,
                    categoryId = event.suggestedCategoryId,
                    reference = event.reference,
                    sourceType = "AUTO_NOTIFICATION",
                )
                if (resolved is com.personalfinance.repositories.PendingResolutionResult.Resolved) {
                    AssistedNotificationManager.showAutoConfirmedNotification(
                        context = applicationContext,
                        event = resolved.event,
                        transactionId = resolved.transactionId,
                    )
                    FinanceBridgePlugin.notifyTransactionsChanged()
                    return
                }
            }
        }

        if (LocalAiConfig.isAiAnalysisReady(applicationContext)) {
            LocalAiNotificationWorker.enqueue(applicationContext, event.id, rawText)
            return
        }

        AssistedNotificationManager.showPendingEventNotification(applicationContext, event)
    }

    override fun onDestroy() {
        connected.set(false)
        executor.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BankNotifListener"
        private const val ENABLED_LISTENERS_SETTING = "enabled_notification_listeners"
        private const val REBIND_COOLDOWN_MS = 10_000L

        private val connected = AtomicBoolean(false)
        private val lastRebindAttemptMs = AtomicLong(0L)

        fun isConnected(): Boolean = connected.get()

        fun isNotificationAccessGranted(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                ENABLED_LISTENERS_SETTING,
            ) ?: return false

            val target = ComponentName(context, BankNotificationListenerService::class.java)
                .flattenToString()
            return enabledListeners.split(':').any { it.equals(target, ignoreCase = true) }
        }

        /**
         * Requests Android to rebind the listener when permission is granted but the service
         * is disconnected. Throttled by [REBIND_COOLDOWN_MS] to prevent rebind loops.
         */
        fun requestRebindIfNeeded(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
            if (connected.get() || !isNotificationAccessGranted(context)) return

            val now = System.currentTimeMillis()
            val prev = lastRebindAttemptMs.get()
            if (now - prev < REBIND_COOLDOWN_MS) return
            if (!lastRebindAttemptMs.compareAndSet(prev, now)) return

            runCatching {
                requestRebind(ComponentName(context.applicationContext, BankNotificationListenerService::class.java))
                Log.i(TAG, "rebind requested")
            }.onFailure {
                Log.w(TAG, "rebind request failed type=${it.javaClass.simpleName}")
            }
        }
    }
}
