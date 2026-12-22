package com.personalfinance.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.personalfinance.bridge.FinanceBridgePlugin
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.integrations.BankParserRegistry
import com.personalfinance.integrations.ParserResult
import com.personalfinance.integrations.cajasocial.CajaSocialParser
import com.personalfinance.integrations.nequi.NequiParser
import com.personalfinance.integrations.nu.NuParser
import com.personalfinance.repositories.AutomationRepository
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captures candidate financial notifications from authorized banks in the background,
 * independently of the Angular/Ionic UI lifecycle.
 *
 * Security invariants:
 * - Filters strictly by verified packageName and content rules BEFORE any persistence.
 * - Never writes notification titles, bodies, amounts, or references to logs.
 */
class BankNotificationListenerService : NotificationListenerService() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var processor: NotificationProcessor

    override fun onCreate() {
        super.onCreate()
        val registry = AuthorizedBankRegistry.createDefault(applicationContext)
        val filter = NotificationFilter(registry)
        val parserRegistry = BankParserRegistry(
            listOf(NequiParser(), NuParser(), CajaSocialParser()),
        )
        val automationRepo = AutomationRepository(FinanceDatabase.getInstance(applicationContext))

        processor = NotificationProcessor(
            filter = filter,
            intakeHandler = NotificationIntakeHandler { bankCode, raw ->
                when (val parsed = parserRegistry.parseForBank(bankCode, raw)) {
                    is ParserResult.Parsed -> {
                        val outcome = automationRepo.ingestNotificationMovement(parsed.movement)
                        NotificationIntakeResult(
                            outcome = outcome,
                            bankCode = bankCode,
                            altersBalance = outcome == ProcessingOutcome.PROCESSED,
                        )
                    }
                    is ParserResult.PendingReview -> NotificationIntakeResult(
                        outcome = ProcessingOutcome.PENDING_REVIEW,
                        bankCode = bankCode,
                        altersBalance = false,
                    )
                    is ParserResult.Ignored -> NotificationIntakeResult(
                        outcome = ProcessingOutcome.IGNORED,
                        bankCode = bankCode,
                        altersBalance = false,
                    )
                }
            },
            logger = SafeEventLogger { decision, outcome ->
                // Sanitized metadata only: no financial payload logged.
                if (decision is FilterDecision.Accepted) {
                    Log.d(TAG, "bank=${decision.bankCode.name} outcome=${outcome.name}")
                    if (outcome == ProcessingOutcome.PROCESSED) {
                        FinanceBridgePlugin.notifyTransactionsChanged()
                    }
                }
            },
        )
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected.set(true)
        Log.i(TAG, "listener connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected.set(false)
        Log.i(TAG, "listener disconnected")
        // Request rebind when Android disconnects the service (e.g. after transient kill).
        if (isNotificationAccessGranted(applicationContext)) {
            requestRebind(ComponentName(applicationContext, BankNotificationListenerService::class.java))
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBarNotification = sbn ?: return
        val pkg = statusBarNotification.packageName ?: return
        if (pkg == packageName) return

        val extras = statusBarNotification.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val baseText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val text = if (!bigText.isNullOrBlank()) bigText else baseText
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()

        val raw = RawBankNotification(
            packageName = pkg,
            title = title,
            text = text,
            subText = subText,
            postedAtUtcMillis = statusBarNotification.postTime,
            notificationKey = statusBarNotification.key,
        )

        executor.execute {
            runCatching { processor.process(raw) }
                .onFailure { Log.w(TAG, "processing error type=${it.javaClass.simpleName}") }
        }
    }

    override fun onDestroy() {
        connected.set(false)
        executor.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BankNotifListener"
        private const val ENABLED_LISTENERS_SETTING = "enabled_notification_listeners"

        private val connected = AtomicBoolean(false)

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
    }
}
