package com.personalfinance.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import com.personalfinance.bridge.FinanceBridgePlugin
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.integrations.CopAmountParser
import com.personalfinance.repositories.AutomationRepository
import com.personalfinance.repositories.PendingResolutionResult
import java.util.concurrent.Executors

/**
 * Handles inline [RemoteInput] replies from Personal Finance assisted notifications.
 * Runs database work off the main thread using [goAsync] and resolves pending events atomically.
 */
class AssistedMovementReplyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != AssistedNotificationManager.ACTION_REGISTER_AMOUNT) return

        val eventId = intent.getStringExtra(AssistedNotificationManager.EXTRA_PENDING_EVENT_ID)
            ?.takeIf { it.isNotBlank() } ?: return
        val notificationId = intent.getIntExtra(AssistedNotificationManager.EXTRA_NOTIFICATION_ID, -1)
        val rawReply = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(AssistedNotificationManager.KEY_AMOUNT_INPUT)
            ?.toString()
            ?.trim()

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        executor.execute {
            try {
                val repo = AutomationRepository(FinanceDatabase.getInstance(appContext))
                val amountMinor = rawReply?.let { CopAmountParser.parseToMinor(it) }

                if (amountMinor == null || amountMinor <= 0L) {
                    val existing = repo.getPendingNotificationEvents().firstOrNull { it.id == eventId }
                    if (existing != null) {
                        AssistedNotificationManager.showPendingEventNotification(
                            context = appContext,
                            event = existing,
                            errorHint = "Ingresa un monto válido en COP (ej. 50000).",
                        )
                    }
                    return@execute
                }

                when (val resolution = repo.resolvePendingNotificationEvent(eventId = eventId, amountMinor = amountMinor)) {
                    is PendingResolutionResult.Resolved -> {
                        val notifToCancel = if (notificationId > 0) notificationId else resolution.event.notificationId
                        AssistedNotificationManager.cancelNotification(appContext, notifToCancel)
                        FinanceBridgePlugin.notifyTransactionsChanged()
                        Log.i(TAG, "pending event resolved atomically")
                    }
                    is PendingResolutionResult.StillMissingFields -> {
                        AssistedNotificationManager.showPendingEventNotification(
                            context = appContext,
                            event = resolution.event,
                        )
                        FinanceBridgePlugin.notifyTransactionsChanged()
                        Log.i(TAG, "amount captured; remaining fields=${resolution.missingFields.joinToString(",")}")
                    }
                    is PendingResolutionResult.InvalidInput -> {
                        val existing = repo.getPendingNotificationEvents().firstOrNull { it.id == eventId }
                        if (existing != null) {
                            AssistedNotificationManager.showPendingEventNotification(
                                context = appContext,
                                event = existing,
                                errorHint = resolution.message,
                            )
                        }
                    }
                    is PendingResolutionResult.NotFoundOrClosed -> {
                        if (notificationId > 0) {
                            AssistedNotificationManager.cancelNotification(appContext, notificationId)
                        }
                    }
                }
            } catch (err: Exception) {
                Log.w(TAG, "reply processing error type=${err.javaClass.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "AssistedReplyReceiver"
        private val executor = Executors.newSingleThreadExecutor()
    }
}
