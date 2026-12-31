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
    val pendingAmountMinor: Long = 0L,
    val openPendingEventsCount: Int = 0,
    val possibleDuplicateCount: Int = 0,
    val explanation: String = "",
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
        openPendingEventsCount: Int = 0,
    ): ReconciliationPreview {
        val calculated = FinancialCalculator.computeAccountBalanceMinor(account, transactions)
        val difference = realBalanceMinor - calculated
        val pendingTxs = transactions.filter {
            it.accountId == account.id &&
                it.status == TransactionStatus.PENDING &&
                it.transactionAt >= account.cutoffDate
        }
        val pendingCount = transactions.count {
            it.accountId == account.id && it.status == TransactionStatus.PENDING
        }

        val pendingNetImpact = pendingTxs.sumOf { tx ->
            if (account.type == AccountType.CREDIT_CARD) {
                if (tx.direction == TransactionDirection.DEBIT) tx.amountMinor else -tx.amountMinor
            } else {
                if (tx.direction == TransactionDirection.CREDIT) tx.amountMinor else -tx.amountMinor
            }
        }

        val confirmedAfterCutoff = transactions
            .filter {
                it.accountId == account.id &&
                    it.status == TransactionStatus.CONFIRMED &&
                    it.transactionAt >= account.cutoffDate
            }
            .sortedBy { it.transactionAt }

        var duplicatePairs = 0
        val dayWindowMs = 24L * 60L * 60L * 1000L
        for (i in confirmedAfterCutoff.indices) {
            val a = confirmedAfterCutoff[i]
            val hasNearMatch = ((i + 1) until confirmedAfterCutoff.size).any { j ->
                val b = confirmedAfterCutoff[j]
                (b.transactionAt - a.transactionAt) <= dayWindowMs &&
                    b.amountMinor == a.amountMinor &&
                    b.direction == a.direction
            }
            if (hasNearMatch) duplicatePairs++
        }

        val direction = when {
            difference == 0L -> null
            account.type == AccountType.CREDIT_CARD ->
                if (difference > 0L) TransactionDirection.DEBIT else TransactionDirection.CREDIT
            else ->
                if (difference > 0L) TransactionDirection.CREDIT else TransactionDirection.DEBIT
        }

        val explanation = buildExplanation(
            account = account,
            differenceMinor = difference,
            pendingCount = pendingCount,
            pendingNetImpact = pendingNetImpact,
            openPendingEventsCount = openPendingEventsCount,
            possibleDuplicateCount = duplicatePairs,
        )

        return ReconciliationPreview(
            accountId = account.id,
            accountName = account.name,
            realBalanceMinor = realBalanceMinor,
            calculatedBalanceMinor = calculated,
            differenceMinor = difference,
            pendingTransactionsCount = pendingCount,
            suggestedAdjustmentDirection = direction,
            suggestedAdjustmentAmountMinor = abs(difference),
            pendingAmountMinor = pendingNetImpact,
            openPendingEventsCount = openPendingEventsCount,
            possibleDuplicateCount = duplicatePairs,
            explanation = explanation,
        )
    }

    private fun buildExplanation(
        account: AccountRecord,
        differenceMinor: Long,
        pendingCount: Int,
        pendingNetImpact: Long,
        openPendingEventsCount: Int,
        possibleDuplicateCount: Int,
    ): String {
        if (differenceMinor == 0L) {
            return "El saldo registrado coincide exactamente con el saldo real consultado."
        }
        val notes = mutableListOf<String>()
        if (account.type == AccountType.CREDIT_CARD) {
            if (differenceMinor > 0L) {
                notes.add("La deuda real es mayor que la registrada: pueden faltar compras, cuotas, intereses o comisiones.")
            } else {
                notes.add("La deuda real es menor que la registrada: revisa pagos, abonos o devoluciones sin registrar, o posibles compras duplicadas.")
            }
        } else {
            if (differenceMinor > 0L) {
                notes.add("El saldo real es mayor que el registrado: pueden faltar ingresos/rendimientos o existir gastos duplicados.")
            } else {
                notes.add("El saldo real es menor que el registrado: pueden faltar gastos, retiros, comisiones o el 4x1000.")
            }
        }
        if (pendingCount > 0 && pendingNetImpact == differenceMinor) {
            notes.add("Los movimientos pendientes de esta cuenta explican exactamente la diferencia.")
        } else if (pendingCount > 0) {
            notes.add("Revisa primero los $pendingCount movimiento(s) en estado Pendiente antes de crear un ajuste.")
        }
        if (openPendingEventsCount > 0) {
            notes.add("Tienes $openPendingEventsCount aviso(s) por confirmar en la bandeja de Pendientes.")
        }
        if (possibleDuplicateCount > 0) {
            notes.add("Se detectaron $possibleDuplicateCount movimiento(s) con mismo monto y sentido en menos de 24 horas (posible duplicado).")
        }
        return notes.joinToString(" ")
    }
}
