package com.personalfinance.ai

import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType

/**
 * Structured output returned by Qwen3-1.7B for a single bank/SMS/wallet notification.
 * All fields are validated deterministically by [AiExtractionGuardrails] before any write.
 */
data class AiExtractionOutput(
    val isFinancialMovement: Boolean,
    val direction: String, // INCOME | EXPENSE | TRANSFER | UNKNOWN
    val movementType: String, // INCOME | EXPENSE | TRANSFER | REFUND | UNKNOWN
    val amountCop: Long?,
    val merchant: String?,
    val categoryHint: String?,
    val reference: String?,
    val confidence: Double,
    val ambiguityReason: String? = null,
)

/**
 * Final deterministic verdict after applying safety guardrails to an AI extraction.
 */
sealed class AiGuardrailDecision {
    /**
     * All safety checks passed and auto-confirm is enabled.
     * Safe to save directly as CONFIRMED with an "Undo" informative notification.
     */
    data class AutoConfirm(
        val direction: TransactionDirection,
        val type: TransactionType,
        val amountMinor: Long,
        val accountId: String,
        val description: String,
        val merchant: String?,
        val categoryHint: String?,
        val reference: String?,
        val confidence: Double,
    ) : AiGuardrailDecision()

    /**
     * Insufficient certainty, missing/ambiguous account, or auto-confirm disabled.
     * Must be routed to /pending asking the user before affecting account balances.
     */
    data class RequireReview(
        val reason: String,
        val direction: TransactionDirection?,
        val type: TransactionType?,
        val amountMinor: Long?,
        val description: String,
        val merchant: String?,
        val categoryHint: String?,
        val reference: String?,
        val confidence: Double,
    ) : AiGuardrailDecision()

    /**
     * Confirmed non-financial alert (OTP, promo, balance query, rejection notice).
     */
    data class Ignore(val reason: String) : AiGuardrailDecision()
}
