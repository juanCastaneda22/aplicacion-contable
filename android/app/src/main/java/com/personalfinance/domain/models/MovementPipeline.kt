package com.personalfinance.domain.models

import com.personalfinance.domain.classification.ClassificationEngine
import com.personalfinance.domain.classification.ClassificationRuleRecord
import com.personalfinance.domain.deduplication.DeduplicationCandidate
import com.personalfinance.domain.deduplication.DeduplicationDecision
import com.personalfinance.domain.deduplication.DeduplicationEngine
import com.personalfinance.domain.deduplication.ExistingSourceRef
import com.personalfinance.domain.deduplication.ExistingTxSnapshot
import com.personalfinance.domain.deduplication.Sha256Hasher
import com.personalfinance.integrations.NormalizedMovement
import com.personalfinance.repositories.TransactionStatus

sealed class PipelineDecision {
    data class IgnoreDuplicate(val existingTransactionId: String) : PipelineDecision()
    data class LinkExistingSource(val existingTransactionId: String, val payloadHash: String) : PipelineDecision()
    data class SavePendingReview(
        val movement: NormalizedMovement,
        val suggestedCategoryId: String?,
        val payloadHash: String,
        val reason: String,
        val possibleDuplicateOfId: String? = null,
    ) : PipelineDecision()

    data class SaveMovement(
        val movement: NormalizedMovement,
        val categoryId: String?,
        val status: TransactionStatus,
        val payloadHash: String,
    ) : PipelineDecision()
}

/**
 * Pure, idempotent decision pipeline:
 * normalized movement -> validate -> deduplicate -> classify -> save decision.
 * Actual atomic DB persistence is executed by RoomFinanceRepository.
 */
class MovementPipeline(
    private val deduplicationEngine: DeduplicationEngine = DeduplicationEngine(),
    private val classificationEngine: ClassificationEngine = ClassificationEngine(),
) {
    fun computePayloadHash(movement: NormalizedMovement): String =
        Sha256Hasher.sha256Hex(
            "${movement.bank.name}|${movement.direction.name}|${movement.type.name}|" +
                "${movement.amountMinor}|${movement.currency}|${movement.description}|" +
                "${movement.reference.orEmpty()}|${movement.transactionAtUtcMillis}|${movement.sourceIdentifier}",
        )

    fun evaluate(
        movement: NormalizedMovement,
        targetAccountId: String?,
        existingSources: List<ExistingSourceRef>,
        existingTransactions: List<ExistingTxSnapshot>,
        rules: List<ClassificationRuleRecord>,
    ): PipelineDecision {
        val payloadHash = computePayloadHash(movement)

        // Insufficient information (no mapped account or invalid amount) -> PENDING without altering balances.
        if (targetAccountId.isNullOrBlank() || movement.amountMinor <= 0L) {
            return PipelineDecision.SavePendingReview(
                movement = movement,
                suggestedCategoryId = classificationEngine.classify(movement.description, rules),
                payloadHash = payloadHash,
                reason = if (targetAccountId.isNullOrBlank()) "ACCOUNT_NOT_MAPPED" else "INVALID_AMOUNT",
            )
        }

        val dedup = deduplicationEngine.evaluate(
            candidate = DeduplicationCandidate(
                accountId = targetAccountId,
                amountMinor = movement.amountMinor,
                direction = movement.direction,
                description = movement.description,
                reference = movement.reference,
                transactionAt = movement.transactionAtUtcMillis,
                sourceType = movement.sourceType,
                sourceIdentifier = movement.sourceIdentifier,
                payloadHash = payloadHash,
            ),
            existingSources = existingSources,
            existingTransactions = existingTransactions,
        )

        val categoryId = classificationEngine.classify(movement.description, rules)

        return when (dedup) {
            is DeduplicationDecision.IgnoreRepeat ->
                PipelineDecision.IgnoreDuplicate(dedup.existingTransactionId)
            is DeduplicationDecision.LinkSource ->
                PipelineDecision.LinkExistingSource(dedup.existingTransactionId, payloadHash)
            is DeduplicationDecision.PossibleDuplicate ->
                PipelineDecision.SavePendingReview(
                    movement = movement,
                    suggestedCategoryId = categoryId,
                    payloadHash = payloadHash,
                    reason = "POSSIBLE_DUPLICATE",
                    possibleDuplicateOfId = dedup.candidateTransactionId,
                )
            DeduplicationDecision.Unique ->
                PipelineDecision.SaveMovement(
                    movement = movement,
                    categoryId = categoryId,
                    status = movement.status,
                    payloadHash = payloadHash,
                )
        }
    }
}
