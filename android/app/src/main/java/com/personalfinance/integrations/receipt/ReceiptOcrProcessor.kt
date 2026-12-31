package com.personalfinance.integrations.receipt

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.personalfinance.bridge.FinanceBridgePlugin
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.database.entities.PendingNotificationEventEntity
import com.personalfinance.domain.classification.ClassificationEngine
import com.personalfinance.domain.classification.ClassificationRuleRecord
import com.personalfinance.domain.classification.RuleMatchType
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Runs 100% offline on-device OCR (Google ML Kit bundled Latin model) on an image URI
 * shared to the app via ACTION_SEND, parses the text deterministically, saves a pending
 * review item into encrypted Room storage, and navigates the user to /pending.
 *
 * The image is never copied to permanent storage and never sent over the network.
 */
object ReceiptOcrProcessor {
    private const val SOURCE_IDENTIFIER = "receipt:share-image"
    private const val PACKAGE_NAME = "com.personalfinance.receipt"
    private val executor = Executors.newSingleThreadExecutor()

    fun processSharedImage(context: Context, imageUri: Uri) {
        val appContext = context.applicationContext
        val inputImage = try {
            InputImage.fromFilePath(appContext, imageUri)
        } catch (_: Exception) {
            executor.execute {
                val eventId = storePendingReceipt(appContext, "")
                if (eventId != null) {
                    FinanceBridgePlugin.dispatchOpenPendingEvent(eventId)
                }
            }
            return
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val rawText = visionText.text.orEmpty()
                executor.execute {
                    val eventId = storePendingReceipt(appContext, rawText)
                    if (eventId != null) {
                        FinanceBridgePlugin.dispatchOpenPendingEvent(eventId)
                    }
                }
            }
            .addOnFailureListener {
                executor.execute {
                    val eventId = storePendingReceipt(appContext, "")
                    if (eventId != null) {
                        FinanceBridgePlugin.dispatchOpenPendingEvent(eventId)
                    }
                }
            }
            .addOnCompleteListener {
                recognizer.close()
            }
    }

    private fun storePendingReceipt(context: Context, ocrText: String): String? {
        return try {
            val now = System.currentTimeMillis()
            val parsed = ReceiptTextParser.parse(ocrText, now)
            val sourceIdentifier = "$SOURCE_IDENTIFIER:${parsed.contentHash.take(16)}"
            val db = FinanceDatabase.getInstance(context)
            val dao = db.pendingNotificationEventDao()

            val existing = dao.getBySourceAndHash(sourceIdentifier, parsed.contentHash)
            if (existing != null) {
                return existing.id
            }

            // Suggest the only active account of the detected bank if unambiguous.
            val matchingAccounts = db.accountDao()
                .getActive()
                .filter { it.bankCode.equals(parsed.bankCode, ignoreCase = true) }
            val suggestedAccountId = if (matchingAccounts.size == 1) matchingAccounts.first().id else null

            val enabledRules = db.classificationRuleDao().getEnabledByPriority().map {
                ClassificationRuleRecord(
                    id = it.id,
                    pattern = it.pattern,
                    matchType = RuleMatchType.valueOf(it.matchType),
                    categoryId = it.categoryId,
                    priority = it.priority,
                    enabled = it.enabled,
                )
            }
            val suggestedCategoryId = ClassificationEngine().classify(parsed.redactedSummary, enabledRules)
            val postedAtMillis = parsed.detectedDateUtcMillis.takeIf { it > 0L } ?: now

            val eventId = UUID.randomUUID().toString()
            val entity = PendingNotificationEventEntity(
                id = eventId,
                bankCode = parsed.bankCode,
                packageName = PACKAGE_NAME,
                sourceIdentifier = sourceIdentifier,
                contentHash = parsed.contentHash,
                detectedDirection = parsed.detectedDirection?.name,
                detectedType = parsed.detectedType?.name,
                detectedAmountMinor = parsed.detectedAmountMinor,
                suggestedAccountId = suggestedAccountId,
                suggestedCategoryId = suggestedCategoryId,
                productHint = null,
                redactedSummary = parsed.redactedSummary,
                reference = parsed.reference,
                reason = parsed.reason,
                status = "PENDING",
                resolvedTransactionId = null,
                notificationId = (now and 0x7fffffffL).toInt(),
                postedAtUtcMillis = postedAtMillis,
                createdAt = now,
                updatedAt = now,
            )

            val rowId = dao.insert(entity)
            if (rowId == -1L) {
                dao.getBySourceAndHash(sourceIdentifier, parsed.contentHash)?.id
            } else {
                FinanceBridgePlugin.notifyTransactionsChanged()
                eventId
            }
        } catch (_: Exception) {
            null
        }
    }
}
