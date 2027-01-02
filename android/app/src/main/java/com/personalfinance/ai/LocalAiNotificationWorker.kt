package com.personalfinance.ai

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.personalfinance.bridge.FinanceBridgePlugin
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.notifications.AssistedNotificationManager
import com.personalfinance.repositories.AutomationRepository
import com.personalfinance.repositories.PendingResolutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Serialized WorkManager worker that runs Qwen3-1.7B Q4_K_M on-device for a single
 * ambiguous/new notification, enforces [AiExtractionGuardrails], and either:
 * - auto-confirms the transaction with a discrete "Deshacer" notification, or
 * - updates /pending and asks the user before recording.
 *
 * Raw notification payloads stay in an in-memory map (never persisted into WorkManager Data)
 * and are wiped immediately after processing; the native model is unloaded afterward to free RAM.
 */
class LocalAiNotificationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val eventId = inputData.getString(KEY_EVENT_ID)?.takeIf { it.isNotBlank() }
            ?: return@withContext Result.success()
        val rawText = transientPayloads.remove(eventId)
        val db = FinanceDatabase.getInstance(applicationContext)
        val repo = AutomationRepository(db)
        val entity = repo.getPendingEventRawEntity(eventId)
            ?: return@withContext Result.success()
        if (entity.status != "PENDING") {
            return@withContext Result.success()
        }

        val textToAnalyze = rawText?.takeIf { it.isNotBlank() } ?: entity.redactedSummary
        val settings = LocalAiConfig.load(applicationContext)
        val modelPath = settings.modelFilePath

        if (!settings.aiEnabled || settings.modelState != LocalAiModelState.READY || modelPath.isNullOrBlank()) {
            showFallbackReview(repo, eventId)
            return@withContext Result.success()
        }

        try {
            LlamaCppLlmEngine.attachContext(applicationContext)
            val loaded = LlamaCppLlmEngine.load(modelPath)
            if (!loaded) {
                Log.w(TAG, "failed to load local model; falling back to /pending")
                showFallbackReview(repo, eventId)
                return@withContext Result.success()
            }

            val extractor = AiNotificationExtractor(LlamaCppLlmEngine)
            val extraction = extractor.extract(
                bankName = AutomationRepository.displayBankName(entity.bankCode),
                sourceType = entity.packageName,
                rawText = textToAnalyze,
                categoryNames = repo.getCategoryNames(),
            )

            if (extraction == null) {
                showFallbackReview(repo, eventId)
                return@withContext Result.success()
            }

            val targetAccountId = entity.suggestedAccountId
                ?: repo.resolveUniqueAccountIdForAi(entity.bankCode, entity.productHint)
            val tempAmountMinor = extraction.amountCop?.takeIf { it > 0L }?.let { it * 100L }
            val tempDirection = when (extraction.direction.uppercase()) {
                "INCOME", "CREDIT" -> com.personalfinance.repositories.TransactionDirection.CREDIT
                "EXPENSE", "DEBIT" -> com.personalfinance.repositories.TransactionDirection.DEBIT
                else -> null
            }
            val possibleSelfTransfer = repo.isPossibleSelfTransferForAi(
                bankCode = entity.bankCode,
                direction = tempDirection,
                amountMinor = tempAmountMinor,
                reference = extraction.reference ?: entity.reference,
                targetAccountId = targetAccountId,
                postedAtUtcMillis = entity.postedAtUtcMillis,
            )
            val possibleDuplicate = if (targetAccountId != null && tempAmountMinor != null && tempDirection != null) {
                repo.isPossibleDuplicateForAi(
                    accountId = targetAccountId,
                    amountMinor = tempAmountMinor,
                    direction = tempDirection,
                    postedAtUtcMillis = entity.postedAtUtcMillis,
                )
            } else {
                false
            }

            val decision = AiExtractionGuardrails.evaluate(
                rawText = textToAnalyze,
                extraction = extraction,
                targetAccountId = targetAccountId,
                autoConfirmEnabled = settings.autoConfirmClearMovements,
                confidenceThreshold = settings.confidenceThreshold,
                isPossibleSelfTransfer = possibleSelfTransfer,
                isPossibleDuplicate = possibleDuplicate,
            )

            when (decision) {
                is AiGuardrailDecision.Ignore -> {
                    repo.dismissPendingNotificationEvent(eventId)
                    AssistedNotificationManager.cancelNotification(applicationContext, entity.notificationId)
                    FinanceBridgePlugin.notifyTransactionsChanged()
                }
                is AiGuardrailDecision.AutoConfirm -> {
                    val categoryId = repo.findCategoryIdByHint(decision.categoryHint, decision.direction)
                    val resolution = repo.autoConfirmPendingEvent(
                        eventId = eventId,
                        accountId = decision.accountId,
                        direction = decision.direction,
                        type = decision.type,
                        amountMinor = decision.amountMinor,
                        description = decision.description,
                        categoryId = categoryId,
                        reference = decision.reference,
                        sourceType = "AI_NOTIFICATION",
                    )
                    if (resolution is PendingResolutionResult.Resolved) {
                        AssistedNotificationManager.showAutoConfirmedNotification(
                            context = applicationContext,
                            event = resolution.event,
                            transactionId = resolution.transactionId,
                        )
                        FinanceBridgePlugin.notifyTransactionsChanged()
                    } else {
                        showFallbackReview(repo, eventId)
                    }
                }
                is AiGuardrailDecision.RequireReview -> {
                    val categoryId = repo.findCategoryIdByHint(decision.categoryHint, decision.direction)
                    val updated = repo.applyAiSuggestionsToPendingEvent(
                        eventId = eventId,
                        direction = decision.direction,
                        type = decision.type,
                        amountMinor = decision.amountMinor,
                        description = decision.description,
                        categoryId = categoryId,
                        reference = decision.reference,
                        reason = decision.reason,
                    )
                    if (updated != null) {
                        AssistedNotificationManager.showPendingEventNotification(applicationContext, updated)
                        FinanceBridgePlugin.notifyTransactionsChanged()
                    }
                }
            }
            Result.success()
        } catch (err: Exception) {
            Log.w(TAG, "local AI worker error type=${err.javaClass.simpleName}")
            showFallbackReview(repo, eventId)
            Result.success()
        } finally {
            LlamaCppLlmEngine.unload()
        }
    }

    private fun showFallbackReview(repo: AutomationRepository, eventId: String) {
        val pending = repo.getPendingNotificationEvents().firstOrNull { it.id == eventId } ?: return
        AssistedNotificationManager.showPendingEventNotification(applicationContext, pending)
        FinanceBridgePlugin.notifyTransactionsChanged()
    }

    companion object {
        private const val TAG = "LocalAiNotifWorker"
        private const val UNIQUE_WORK_NAME = "local_ai_notif_queue"
        const val KEY_EVENT_ID = "event_id"

        // In-memory transient cache: avoids persisting raw bank text in WorkManager SQLite.
        private val transientPayloads = ConcurrentHashMap<String, String>()

        fun enqueue(context: Context, eventId: String, rawText: String) {
            if (rawText.isNotBlank()) {
                transientPayloads[eventId] = rawText.take(600)
            }
            val request = OneTimeWorkRequestBuilder<LocalAiNotificationWorker>()
                .setInputData(Data.Builder().putString(KEY_EVENT_ID, eventId).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
