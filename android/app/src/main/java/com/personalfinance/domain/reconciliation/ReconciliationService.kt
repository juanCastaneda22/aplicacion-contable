package com.personalfinance.domain.reconciliation

import com.personalfinance.domain.models.FinancialCalculator
import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import kotlin.math.abs

data class ReconciliationPreview(
    val accountId: String,
    val accountName: String,
    val realBalanceMinor: Long,
    val calculatedBalanceMinor: Long,
    val differenceMinor: Long,
    val pendingTransactionsCount: Int,
    val suggestedAdjustmentDirection: TransactionDirection?,
    val suggestedAdjustmentAmountMinor: Long,
)

data class ReconciliationRecord(
    val id: String,
    val accountId: String,
    val accountName: String?,
    val reconciledAt: Long,
    val realBalanceMinor: Long,
    val calculatedBalanceMinor: Long,
    val differenceMinor: Long,
    val adjustmentTransactionId: String?,
    val notes: String?,
    val createdAt: Long,
)

/**
 * Computes reconciliation differences between registered and real bank balance.
 * Any justified adjustment uses type ADJUSTMENT (never counted as real INCOME/EXPENSE).
 */
class ReconciliationService {

    fun preview(
        account: AccountRecord,
        transactions: List<TransactionRecord>,
        realBalanceMinor: Long,
    ): ReconciliationPreview {
        val calculated = FinancialCalculator.computeAccountBalanceMinor(account, transactions)
        val difference = realBalanceMinor - calculated
        val pendingCount = transactions.count {
            it.accountId == account.id && it.status == TransactionStatus.PENDING
        }

        val direction = when {
            difference == 0L -> null
            account.type == AccountType.CREDIT_CARD ->
                if (difference > 0L) TransactionDirection.DEBIT else TransactionDirection.CREDIT
            else ->
                if (difference > 0L) TransactionDirection.CREDIT else TransactionDirection.DEBIT
        }

        return ReconciliationPreview(
            accountId = account.id,
            accountName = account.name,
            realBalanceMinor = realBalanceMinor,
            calculatedBalanceMinor = calculated,
            differenceMinor = difference,
            pendingTransactionsCount = pendingCount,
            suggestedAdjustmentDirection = direction,
            suggestedAdjustmentAmountMinor = abs(difference),
        )
    }
}
