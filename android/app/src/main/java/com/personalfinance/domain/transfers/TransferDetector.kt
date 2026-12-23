package com.personalfinance.domain.transfers

import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import kotlin.math.abs

enum class TransferConfidence {
    HIGH,
    SUGGESTED,
}

data class TransferMatch(
    val debitTransactionId: String,
    val creditTransactionId: String,
    val debitAccountId: String,
    val creditAccountId: String,
    val amountMinor: Long,
    val isCreditCardPayment: Boolean,
    val confidence: TransferConfidence,
)

/**
 * Detects own-account transfers and credit card payments paid from own accounts.
 * Requires different accounts, opposite directions, equal amount and currency,
 * and date proximity. Ambiguous matches are marked SUGGESTED for manual confirmation.
 */
class TransferDetector(
    private val proximityWindowMillis: Long = 48L * 60L * 60L * 1000L,
) {
    fun detectMatches(
        accounts: List<AccountRecord>,
        transactions: List<TransactionRecord>,
        alreadyLinkedTxIds: Set<String> = emptySet(),
    ): List<TransferMatch> {
        val accountMap = accounts.associateBy { it.id }
        val eligible = transactions.filter {
            it.status != TransactionStatus.REVERSED &&
                it.status != TransactionStatus.REJECTED &&
                !alreadyLinkedTxIds.contains(it.id) &&
                accountMap.containsKey(it.accountId)
        }

        val debits = eligible.filter { it.direction == TransactionDirection.DEBIT }
        val credits = eligible.filter { it.direction == TransactionDirection.CREDIT }

        val usedCredits = mutableSetOf<String>()
        val matches = mutableListOf<TransferMatch>()

        for (debit in debits) {
            val match = credits.firstOrNull { credit ->
                !usedCredits.contains(credit.id) &&
                    credit.accountId != debit.accountId &&
                    credit.amountMinor == debit.amountMinor &&
                    credit.currency.equals(debit.currency, ignoreCase = true) &&
                    abs(credit.transactionAt - debit.transactionAt) <= proximityWindowMillis
            } ?: continue

            usedCredits.add(match.id)
            val creditAccount = accountMap[match.accountId]
            val isCcPayment = creditAccount?.type == AccountType.CREDIT_CARD
            val sameReference = !debit.reference.isNullOrBlank() &&
                debit.reference.equals(match.reference, ignoreCase = true)
            val veryCloseTime = abs(match.transactionAt - debit.transactionAt) <= 10L * 60L * 1000L
            val transferKeywords = hasTransferHint(debit.description) || hasTransferHint(match.description)

            val confidence = if (sameReference || isCcPayment || (veryCloseTime && transferKeywords)) {
                TransferConfidence.HIGH
            } else {
                TransferConfidence.SUGGESTED
            }

            matches.add(
                TransferMatch(
                    debitTransactionId = debit.id,
                    creditTransactionId = match.id,
                    debitAccountId = debit.accountId,
                    creditAccountId = match.accountId,
                    amountMinor = debit.amountMinor,
                    isCreditCardPayment = isCcPayment,
                    confidence = confidence,
                ),
            )
        }

        return matches
    }

    private fun hasTransferHint(description: String): Boolean {
        val lower = description.lowercase()
        return TRANSFER_HINTS.any { lower.contains(it) }
    }

    companion object {
        private val TRANSFER_HINTS = listOf(
            "transferencia",
            "traspaso",
            "pago tarjeta",
            "abono tarjeta",
            "nequi",
            "nu ",
            "caja social",
            "bcs",
            "pse",
        )
    }
}
