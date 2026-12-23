package com.personalfinance.domain.deduplication

import com.personalfinance.repositories.TransactionDirection
import java.text.Normalizer
import kotlin.math.abs

data class ExistingSourceRef(
    val transactionId: String,
    val sourceType: String,
    val sourceIdentifier: String,
    val payloadHash: String?,
)

data class ExistingTxSnapshot(
    val id: String,
    val accountId: String,
    val amountMinor: Long,
    val direction: TransactionDirection,
    val description: String,
    val reference: String?,
    val transactionAt: Long,
)

data class DeduplicationCandidate(
    val accountId: String,
    val amountMinor: Long,
    val direction: TransactionDirection,
    val description: String,
    val reference: String?,
    val transactionAt: Long,
    val sourceType: String,
    val sourceIdentifier: String,
    val payloadHash: String?,
)

sealed class DeduplicationDecision {
    /** Level 1: exact origin event already recorded — ignore silently. */
    data class IgnoreRepeat(val existingTransactionId: String) : DeduplicationDecision()

    /** Level 2: reliable bank reference matches same account — link source to existing tx. */
    data class LinkSource(val existingTransactionId: String) : DeduplicationDecision()

    /** Level 3: ambiguous match (amount + date + account + description) — flag, never delete. */
    data class PossibleDuplicate(val candidateTransactionId: String) : DeduplicationDecision()

    data object Unique : DeduplicationDecision()
}

/**
 * Three-level deduplication engine ensuring idempotency without deleting legitimate equal purchases.
 */
class DeduplicationEngine(
    private val proximityWindowMillis: Long = 24L * 60L * 60L * 1000L,
) {
    fun evaluate(
        candidate: DeduplicationCandidate,
        existingSources: List<ExistingSourceRef>,
        existingTransactions: List<ExistingTxSnapshot>,
    ): DeduplicationDecision {
        // Level 1: Reliable event identity (sourceType + sourceIdentifier) or exact payload hash.
        val exactSource = existingSources.firstOrNull {
            it.sourceType.equals(candidate.sourceType, ignoreCase = true) &&
                it.sourceIdentifier == candidate.sourceIdentifier
        }
        if (exactSource != null) {
            return DeduplicationDecision.IgnoreRepeat(exactSource.transactionId)
        }
        if (!candidate.payloadHash.isNullOrBlank()) {
            val hashMatch = existingSources.firstOrNull { it.payloadHash == candidate.payloadHash }
            if (hashMatch != null) {
                return DeduplicationDecision.IgnoreRepeat(hashMatch.transactionId)
            }
        }

        // Level 2: Reliable bank reference + same account -> link source to existing transaction.
        val normalizedRef = candidate.reference?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedRef != null) {
            val refMatch = existingTransactions.firstOrNull {
                it.accountId == candidate.accountId &&
                    it.reference?.trim()?.equals(normalizedRef, ignoreCase = true) == true
            }
            if (refMatch != null) {
                return DeduplicationDecision.LinkSource(refMatch.id)
            }
        }

        // Level 3: Ambiguous match requires account, amount, direction, date proximity AND description.
        // Never deduplicate two legitimate purchases solely by amount + date.
        val normalizedDesc = normalizeText(candidate.description)
        val fuzzyMatch = existingTransactions.firstOrNull { existing ->
            existing.accountId == candidate.accountId &&
                existing.amountMinor == candidate.amountMinor &&
                existing.direction == candidate.direction &&
                abs(existing.transactionAt - candidate.transactionAt) <= proximityWindowMillis &&
                normalizedDesc.isNotEmpty() &&
                normalizeText(existing.description) == normalizedDesc
        }
        if (fuzzyMatch != null) {
            return DeduplicationDecision.PossibleDuplicate(fuzzyMatch.id)
        }

        return DeduplicationDecision.Unique
    }

    private fun normalizeText(value: String): String {
        val decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        return DIACRITICS.replace(decomposed, "")
            .lowercase()
            .replace(MULTI_SPACE, " ")
    }

    companion object {
        private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val MULTI_SPACE = Regex("\\s+")
    }
}
