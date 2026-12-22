package com.personalfinance.domain.models

import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.CategoryExpenseBreakdown
import com.personalfinance.repositories.CategoryRecord
import com.personalfinance.repositories.DashboardData
import com.personalfinance.repositories.MonthlyComparisonPoint
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Pure Kotlin financial calculation engine.
 * All monetary amounts use integer minor units (Long centavos). Never uses Float/Double for money.
 */
object FinancialCalculator {

    val BOGOTA_ZONE: ZoneId = ZoneId.of("America/Bogota")
    private val SPANISH_CO: Locale = Locale("es", "CO")

    fun computeAccountBalanceMinor(
        account: AccountRecord,
        transactions: List<TransactionRecord>,
    ): Long {
        val eligible = transactions.asSequence()
            .filter { it.accountId == account.id }
            .filter { it.status == TransactionStatus.CONFIRMED }
            .filter { it.transactionAt >= account.cutoffDate }
            .toList()

        return if (account.type == AccountType.CREDIT_CARD) {
            // Purchases/charges (DEBIT) increase debt; payments/refunds (CREDIT) decrease debt.
            val charges = eligible
                .filter { it.direction == TransactionDirection.DEBIT }
                .sumOf { it.amountMinor }
            val payments = eligible
                .filter { it.direction == TransactionDirection.CREDIT }
                .sumOf { it.amountMinor }
            account.initialBalanceMinor + charges - payments
        } else {
            val credits = eligible
                .filter { it.direction == TransactionDirection.CREDIT }
                .sumOf { it.amountMinor }
            val debits = eligible
                .filter { it.direction == TransactionDirection.DEBIT }
                .sumOf { it.amountMinor }
            account.initialBalanceMinor + credits - debits
        }
    }

    fun computeDashboard(
        accounts: List<AccountRecord>,
        transactions: List<TransactionRecord>,
        categories: List<CategoryRecord>,
        fromUtcMillis: Long?,
        toUtcMillis: Long?,
        referenceUtcMillis: Long = System.currentTimeMillis(),
    ): DashboardData {
        val activeAccounts = accounts
            .filterNot { it.archived }
            .map { it.copy(currentBalanceMinor = computeAccountBalanceMinor(it, transactions)) }

        val availableCashMinor = activeAccounts
            .filter { it.type != AccountType.CREDIT_CARD }
            .sumOf { it.currentBalanceMinor }

        val totalDebtMinor = activeAccounts
            .filter { it.type == AccountType.CREDIT_CARD }
            .sumOf { it.currentBalanceMinor.coerceAtLeast(0L) }

        val confirmedInPeriod = transactions.asSequence()
            .filter { it.status == TransactionStatus.CONFIRMED }
            .filter { fromUtcMillis == null || it.transactionAt >= fromUtcMillis }
            .filter { toUtcMillis == null || it.transactionAt <= toUtcMillis }
            .toList()

        val incomeMinor = confirmedInPeriod
            .filter { it.type == TransactionType.INCOME }
            .sumOf { it.amountMinor }

        val grossExpenseMinor = confirmedInPeriod
            .filter { it.type == TransactionType.EXPENSE }
            .sumOf { it.amountMinor }

        val refundsMinor = confirmedInPeriod
            .filter { it.type == TransactionType.REFUND }
            .sumOf { it.amountMinor }

        // TRANSFER and ADJUSTMENT never inflate real income or expenses.
        val netExpenseMinor = (grossExpenseMinor - refundsMinor).coerceAtLeast(0L)
        val netFlowMinor = incomeMinor - netExpenseMinor
        val savingsRatePercent = if (incomeMinor > 0L) {
            (netFlowMinor * 100.0) / incomeMinor.toDouble()
        } else {
            0.0
        }

        val monthlyComparison = computeMonthlyComparison(
            transactions = transactions,
            anchorUtcMillis = toUtcMillis ?: referenceUtcMillis,
            monthsCount = 6,
        )

        val categoryMap = categories.associateBy { it.id }
        val expensesByCategory = computeExpensesByCategory(confirmedInPeriod, categoryMap)

        return DashboardData(
            availableCashMinor = availableCashMinor,
            totalDebtMinor = totalDebtMinor,
            incomeMinor = incomeMinor,
            expenseMinor = netExpenseMinor,
            netFlowMinor = netFlowMinor,
            savingsRatePercent = savingsRatePercent,
            assetsMinor = availableCashMinor,
            liabilitiesMinor = totalDebtMinor,
            netWorthMinor = availableCashMinor - totalDebtMinor,
            balanceLabel = "Saldo registrado",
            accounts = activeAccounts,
            monthlyComparison = monthlyComparison,
            expensesByCategory = expensesByCategory,
        )
    }

    fun computeMonthlyComparison(
        transactions: List<TransactionRecord>,
        anchorUtcMillis: Long,
        monthsCount: Int = 6,
    ): List<MonthlyComparisonPoint> {
        val anchorMonth = YearMonth.from(Instant.ofEpochMilli(anchorUtcMillis).atZone(BOGOTA_ZONE))
        val confirmed = transactions.filter { it.status == TransactionStatus.CONFIRMED }

        val grouped = confirmed.groupBy {
            YearMonth.from(Instant.ofEpochMilli(it.transactionAt).atZone(BOGOTA_ZONE))
        }

        return (monthsCount - 1 downTo 0).map { offset ->
            val ym = anchorMonth.minusMonths(offset.toLong())
            val txs = grouped[ym].orEmpty()
            val income = txs.filter { it.type == TransactionType.INCOME }.sumOf { it.amountMinor }
            val grossExpense = txs.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountMinor }
            val refunds = txs.filter { it.type == TransactionType.REFUND }.sumOf { it.amountMinor }
            val netExpense = (grossExpense - refunds).coerceAtLeast(0L)
            val shortLabel = ym.month.getDisplayName(TextStyle.SHORT, SPANISH_CO)
                .replace(".", "")
                .replaceFirstChar { it.uppercaseChar() }

            MonthlyComparisonPoint(
                monthKey = ym.toString(),
                label = shortLabel,
                incomeMinor = income,
                expenseMinor = netExpense,
            )
        }
    }

    fun computeExpensesByCategory(
        confirmedInPeriod: List<TransactionRecord>,
        categoryMap: Map<String, CategoryRecord>,
    ): List<CategoryExpenseBreakdown> {
        val deltas = mutableMapOf<String, Long>()
        confirmedInPeriod.forEach { tx ->
            val key = tx.categoryId ?: UNCATEGORIZED_ID
            when (tx.type) {
                TransactionType.EXPENSE -> deltas[key] = (deltas[key] ?: 0L) + tx.amountMinor
                TransactionType.REFUND -> deltas[key] = (deltas[key] ?: 0L) - tx.amountMinor
                else -> Unit
            }
        }

        return deltas.entries
            .mapNotNull { (catId, netAmount) ->
                if (netAmount <= 0L) return@mapNotNull null
                val category = categoryMap[catId]
                CategoryExpenseBreakdown(
                    categoryId = catId,
                    categoryName = category?.name ?: "Sin categoría",
                    color = category?.color ?: "#64748b",
                    amountMinor = netAmount,
                )
            }
            .sortedByDescending { it.amountMinor }
    }

    private const val UNCATEGORIZED_ID = "uncategorized"
}
