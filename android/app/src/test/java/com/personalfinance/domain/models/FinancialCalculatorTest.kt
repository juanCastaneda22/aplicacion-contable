package com.personalfinance.domain.models

import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.CategoryRecord
import com.personalfinance.repositories.CategoryType
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class FinancialCalculatorTest {

    private val savings = AccountRecord(
        id = "acc-savings",
        bankCode = "NU",
        name = "Cuenta Nu",
        type = AccountType.SAVINGS,
        initialBalanceMinor = 100_000_000L, // $1.000.000
        cutoffDate = 1_000L,
        currentBalanceMinor = 0L,
    )

    private val creditCard = AccountRecord(
        id = "acc-cc",
        bankCode = "NU",
        name = "Tarjeta Nu",
        type = AccountType.CREDIT_CARD,
        initialBalanceMinor = 20_000_000L, // $200.000 debt
        cutoffDate = 1_000L,
        currentBalanceMinor = 0L,
    )

    private val foodCat = CategoryRecord(
        id = "exp-food",
        name = "Alimentación",
        type = CategoryType.EXPENSE,
        icon = "restaurant-outline",
        color = "#ea580c",
    )

    private fun tx(
        id: String,
        accountId: String,
        direction: TransactionDirection,
        type: TransactionType,
        amountMinor: Long,
        status: TransactionStatus = TransactionStatus.CONFIRMED,
        transactionAt: Long = 2_000L,
        categoryId: String? = null,
    ) = TransactionRecord(
        id = id,
        accountId = accountId,
        categoryId = categoryId,
        direction = direction,
        type = type,
        amountMinor = amountMinor,
        description = id,
        transactionAt = transactionAt,
        status = status,
        createdAt = transactionAt,
        updatedAt = transactionAt,
    )

    @Test
    fun `calculates money account balance ignoring transactions before cutoff and non-confirmed`() {
        val txs = listOf(
            tx("old", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 50_000_000L, transactionAt = 500L),
            tx("inc", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 25_000_000L),
            tx("exp", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 10_000_000L),
            tx("pending", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 5_000_000L, status = TransactionStatus.PENDING),
            tx("reversed", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 9_000_000L, status = TransactionStatus.REVERSED),
            tx("rejected", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 9_000_000L, status = TransactionStatus.REJECTED),
        )
        assertEquals(115_000_000L, FinancialCalculator.computeAccountBalanceMinor(savings, txs))
    }

    @Test
    fun `credit card purchases increase debt and payments decrease debt without double counting`() {
        val txs = listOf(
            tx("purchase", "acc-cc", TransactionDirection.DEBIT, TransactionType.EXPENSE, 30_000_000L, categoryId = "exp-food"),
            tx("payment-out", "acc-savings", TransactionDirection.DEBIT, TransactionType.TRANSFER, 15_000_000L),
            tx("payment-in", "acc-cc", TransactionDirection.CREDIT, TransactionType.TRANSFER, 15_000_000L),
        )
        assertEquals(85_000_000L, FinancialCalculator.computeAccountBalanceMinor(savings, txs))
        assertEquals(35_000_000L, FinancialCalculator.computeAccountBalanceMinor(creditCard, txs))

        val dash = FinancialCalculator.computeDashboard(
            accounts = listOf(savings, creditCard),
            transactions = txs,
            categories = listOf(foodCat),
            fromUtcMillis = null,
            toUtcMillis = null,
        )
        assertEquals(85_000_000L, dash.availableCashMinor)
        assertEquals(35_000_000L, dash.totalDebtMinor)
        assertEquals(50_000_000L, dash.netWorthMinor)
        assertEquals(0L, dash.incomeMinor)
        assertEquals(30_000_000L, dash.expenseMinor)
    }

    @Test
    fun `computes net expenses with refunds, excludes adjustments, and calculates savings rate`() {
        val txs = listOf(
            tx("salary", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 400_000_000L),
            tx("food", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 120_000_000L, categoryId = "exp-food"),
            tx("refund", "acc-savings", TransactionDirection.CREDIT, TransactionType.REFUND, 20_000_000L, categoryId = "exp-food"),
            tx("adj", "acc-savings", TransactionDirection.CREDIT, TransactionType.ADJUSTMENT, 5_000_000L),
        )
        val dash = FinancialCalculator.computeDashboard(
            accounts = listOf(savings),
            transactions = txs,
            categories = listOf(foodCat),
            fromUtcMillis = null,
            toUtcMillis = null,
        )
        assertEquals(400_000_000L, dash.incomeMinor)
        assertEquals(100_000_000L, dash.expenseMinor)
        assertEquals(300_000_000L, dash.netFlowMinor)
        assertEquals(75.0, dash.savingsRatePercent, 0.001)
        assertEquals(1, dash.expensesByCategory.size)
        assertEquals(100_000_000L, dash.expensesByCategory.first().amountMinor)
    }

    @Test
    fun `builds 6-month comparison series anchored in America Bogota`() {
        val dec2026 = 1_797_955_200_000L // 2026-12-22 UTC
        val txs = listOf(
            tx("inc-dec", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 50_000_000L, transactionAt = dec2026),
        )
        val series = FinancialCalculator.computeMonthlyComparison(txs, dec2026, monthsCount = 6)
        assertEquals(6, series.size)
        assertEquals("2026-12", series.last().monthKey)
        assertEquals(50_000_000L, series.last().incomeMinor)
    }
}
