package com.personalfinance.repositories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceRepositoryTest {

    @Test
    fun `creates and retrieves transaction with minor integer units`() {
        val repo = InMemoryFinanceRepository(clockUtcMillis = { 1_766_431_800_000L })

        val created = repo.createTransaction(
            CreateTransactionInput(
                accountId = "acc-1",
                categoryId = "alimentacion",
                direction = TransactionDirection.DEBIT,
                type = TransactionType.EXPENSE,
                amountMinor = 8_500_000L, // 85.000 COP
                description = "Compra supermercado",
                transactionAt = 1_766_431_800_000L,
            ),
        )

        assertEquals(8_500_000L, created.amountMinor)
        assertEquals("COP", created.currency)
        assertEquals(1, repo.getTransactions(TransactionQuery(accountId = "acc-1")).size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects zero or negative amountMinor`() {
        val repo = InMemoryFinanceRepository()
        repo.createTransaction(
            CreateTransactionInput(
                accountId = "acc-1",
                direction = TransactionDirection.DEBIT,
                type = TransactionType.EXPENSE,
                amountMinor = 0L,
                description = "Invalido",
                transactionAt = 1_766_431_800_000L,
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects blank description`() {
        val repo = InMemoryFinanceRepository()
        repo.createTransaction(
            CreateTransactionInput(
                accountId = "acc-1",
                direction = TransactionDirection.CREDIT,
                type = TransactionType.INCOME,
                amountMinor = 100_000L,
                description = "   ",
                transactionAt = 1_766_431_800_000L,
            ),
        )
    }

    @Test
    fun `updates transaction status and excludes non-confirmed from dashboard`() {
        val repo = InMemoryFinanceRepository(clockUtcMillis = { 1_766_431_800_000L })
        val tx = repo.createTransaction(
            CreateTransactionInput(
                accountId = "acc-1",
                direction = TransactionDirection.CREDIT,
                type = TransactionType.INCOME,
                amountMinor = 250_000_000L,
                description = "Nómina",
                transactionAt = 1_766_431_800_000L,
                status = TransactionStatus.CONFIRMED,
            ),
        )

        assertEquals(250_000_000L, repo.getDashboard(DashboardQuery()).incomeMinor)

        val reversed = repo.updateTransaction(
            UpdateTransactionInput(id = tx.id, status = TransactionStatus.REVERSED),
        )
        assertEquals(TransactionStatus.REVERSED, reversed.status)
        assertEquals(0L, repo.getDashboard(DashboardQuery()).incomeMinor)
        assertTrue(repo.getTransactions(TransactionQuery(status = TransactionStatus.REVERSED)).isNotEmpty())
    }

    @Test
    fun `calculates net expense subtracting refunds and excludes transfers from income and expense`() {
        val repo = InMemoryFinanceRepository()
        repo.createTransaction(
            CreateTransactionInput(
                accountId = "acc-1",
                direction = TransactionDirection.CREDIT,
                type = TransactionType.INCOME,
                amountMinor = 10_000_000L,
                description = "Ingreso",
                transactionAt = 1_000L,
            ),
        )
        repo.createTransaction(
            CreateTransactionInput(
                accountId = "acc-1",
                direction = TransactionDirection.DEBIT,
                type = TransactionType.EXPENSE,
                amountMinor = 4_000_000L,
                description = "Compra",
                transactionAt = 2_000L,
            ),
        )
        repo.createTransaction(
            CreateTransactionInput(
                accountId = "acc-1",
                direction = TransactionDirection.CREDIT,
                type = TransactionType.REFUND,
                amountMinor = 1_000_000L,
                description = "Devolución",
                transactionAt = 3_000L,
            ),
        )
        repo.createTransaction(
            CreateTransactionInput(
                accountId = "acc-1",
                direction = TransactionDirection.DEBIT,
                type = TransactionType.TRANSFER,
                amountMinor = 2_000_000L,
                description = "Transferencia propia",
                transactionAt = 4_000L,
            ),
        )

        val dashboard = repo.getDashboard(DashboardQuery())
        assertEquals(10_000_000L, dashboard.incomeMinor)
        assertEquals(3_000_000L, dashboard.expenseMinor)
        assertEquals(7_000_000L, dashboard.netFlowMinor)
        assertEquals(70.0, dashboard.savingsRatePercent, 0.001)
    }
}
