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
 * Handles assisted notification actions off the main thread using [goAsync]:
 * - [AssistedNotificationManager.ACTION_ACCEPT_EVENT]: one-tap atomic confirmation.
 * - [AssistedNotificationManager.ACTION_DISMISS_EVENT]: dismiss pending event safely.
 * - [AssistedNotificationManager.ACTION_REGISTER_AMOUNT]: inline [RemoteInput] amount reply.
 */
class AssistedMovementReplyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action != AssistedNotificationManager.ACTION_REGISTER_AMOUNT &&
            action != AssistedNotificationManager.ACTION_ACCEPT_EVENT &&
            action != AssistedNotificationManager.ACTION_DISMISS_EVENT &&
            action != AssistedNotificationManager.ACTION_UNDO_AUTO_TRANSACTION
        ) {
            return
        }

        val notificationId = intent.getIntExtra(AssistedNotificationManager.EXTRA_NOTIFICATION_ID, -1)
        if (action == AssistedNotificationManager.ACTION_UNDO_AUTO_TRANSACTION) {
            val transactionId = intent.getStringExtra(AssistedNotificationManager.EXTRA_TRANSACTION_ID)
                ?.takeIf { it.isNotBlank() } ?: return
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            executor.execute {
                try {
                    val repo = AutomationRepository(FinanceDatabase.getInstance(appContext))
                    val undone = repo.undoAutoConfirmedTransaction(transactionId)
                    if (notificationId > 0) {
                        AssistedNotificationManager.cancelNotification(appContext, notificationId)
                    }
                    if (undone) {
                        FinanceBridgePlugin.notifyTransactionsChanged()
                        Log.i(TAG, "auto-confirmed transaction undone")
                    }
                } catch (err: Exception) {
                    Log.w(TAG, "undo error type=${err.javaClass.simpleName}")
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val eventId = intent.getStringExtra(AssistedNotificationManager.EXTRA_PENDING_EVENT_ID)
            ?.takeIf { it.isNotBlank() } ?: return
        val rawReply = if (action == AssistedNotificationManager.ACTION_REGISTER_AMOUNT) {
            RemoteInput.getResultsFromIntent(intent)
                ?.getCharSequence(AssistedNotificationManager.KEY_AMOUNT_INPUT)
                ?.toString()
                ?.trim()
        } else {
            null
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        executor.execute {
            try {
                val repo = AutomationRepository(FinanceDatabase.getInstance(appContext))
                when (action) {
                    AssistedNotificationManager.ACTION_ACCEPT_EVENT -> {
                        handleResolution(
                            appContext = appContext,
                            notificationId = notificationId,
                            resolution = repo.resolvePendingNotificationEvent(eventId = eventId),
                        )
                    }
                    AssistedNotificationManager.ACTION_DISMISS_EVENT -> {
                        val dismissed = repo.dismissPendingNotificationEvent(eventId)
                        val notifToCancel = if (notificationId > 0) notificationId else dismissed?.notificationId ?: -1
                        if (notifToCancel > 0) {
                            AssistedNotificationManager.cancelNotification(appContext, notifToCancel)
                        }
                        if (dismissed != null) {
                            FinanceBridgePlugin.notifyTransactionsChanged()
                            Log.i(TAG, "pending event dismissed")
                        }
                    }
                    AssistedNotificationManager.ACTION_REGISTER_AMOUNT -> {
                        val amountMinor = rawReply?.let { CopAmountParser.parseToMinor(it) }
                        if (amountMinor == null || amountMinor <= 0L) {
                            val existing = repo.getPendingNotificationEvents().firstOrNull { it.id == eventId }
                            if (existing != null) {
                                AssistedNotificationManager.showPendingEventNotification(
                                    context = appContext,
                                    event = existing,
                                    errorHint = "Ingresa un monto válido en COP (ej. 5000).",
                                )
                            }
                            return@execute
                        }
                        // CRITICAL: RemoteInput ONLY updates the draft amount; it NEVER auto-confirms
                        // into transactions or alters account balances.
                        val draft = repo.updatePendingEventDraftAmount(
                            eventId = eventId,
                            amountMinor = amountMinor,
                        )
                        if (draft != null) {
                            AssistedNotificationManager.showPendingEventNotification(
                                context = appContext,
                                event = draft,
                            )
                            FinanceBridgePlugin.notifyTransactionsChanged()
                            Log.i(TAG, "draft amount captured; awaiting explicit review/confirmation")
                        } else if (notificationId > 0) {
                            AssistedNotificationManager.cancelNotification(appContext, notificationId)
                        }
                    }
                }
            } catch (err: Exception) {
                Log.w(TAG, "action processing error type=${err.javaClass.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleResolution(
        appContext: Context,
        notificationId: Int,
        resolution: PendingResolutionResult,
    ) {
        when (resolution) {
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
                Log.i(TAG, "remaining fields=${resolution.missingFields.joinToString(",")}")
            }
            is PendingResolutionResult.InvalidInput -> {
                val repo = AutomationRepository(FinanceDatabase.getInstance(appContext))
                val existing = repo.getPendingNotificationEvents()
                    .firstOrNull { it.notificationId == notificationId }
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
    }

    companion object {
        private const val TAG = "AssistedReplyReceiver"
        private val executor = Executors.newSingleThreadExecutor()
    }
}
