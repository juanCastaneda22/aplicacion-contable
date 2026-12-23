package com.personalfinance.integrations

import com.personalfinance.notifications.BankCode
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType

data class NormalizedMovement(
    val bank: BankCode,
    val direction: TransactionDirection,
    val type: TransactionType,
    val amountMinor: Long,
    val currency: String = "COP",
    val description: String,
    val senderName: String? = null,
    val productHint: String? = null,
    val reference: String? = null,
    val transactionAtUtcMillis: Long,
    val status: TransactionStatus,
    val sourceType: String = "NOTIFICATION",
    val sourceIdentifier: String,
)

sealed class ParserResult {
    data class Parsed(val movement: NormalizedMovement) : ParserResult()

    data class PendingReview(
        val bank: BankCode,
        val reason: String,
        val transactionAtUtcMillis: Long,
        val sourceIdentifier: String,
        val detectedDirection: TransactionDirection? = null,
        val detectedType: TransactionType? = null,
        val detectedAmountMinor: Long? = null,
        val senderName: String? = null,
        val productHint: String? = null,
        val redactedSummary: String = "",
        val reference: String? = null,
    ) : ParserResult()

    data class Ignored(val reason: String) : ParserResult()
}
