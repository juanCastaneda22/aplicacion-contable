package com.personalfinance.repositories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceRepositoryTest {

    @Test
    fun `creates account, archives it and preserves history`() {
        val repo = InMemoryFinanceRepository(clockUtcMillis = { 1_766_431_800_000L })
        val acc = repo.createAccount(
            CreateAccountInput(
                bankCode = "NEQUI",
                name = "Depósito Nequi",
                type = AccountType.DEPOSIT,
                initialBalanceMinor = 50_000_000L,
                cutoffDate = 1_000L,
            ),
        )
        repo.createTransaction(
            CreateTransactionInput(
                accountId = acc.id,
                direction = TransactionDirection.DEBIT,
                type = TransactionType.EXPENSE,
                amountMinor = 8_500_000L,
                description = "Supermercado",
                transactionAt = 2_000L,
            ),
        )

        assertEquals(41_500_000L, repo.getAccounts().first().currentBalanceMinor)
        repo.archiveAccount(acc.id, true)
        assertEquals(0, repo.getAccounts(includeArchived = false).size)
        assertEquals(1, repo.getAccounts(includeArchived = true).size)
        assertEquals(0, repo.getTransactions(TransactionQuery(includeArchivedAccounts = false)).size)
        assertEquals(1, repo.getTransactions(TransactionQuery(includeArchivedAccounts = true)).size)
    }

    @Test
    fun `creates and updates custom category`() {
        val repo = InMemoryFinanceRepository()
        val cat = repo.createCategory(
            CreateCategoryInput(
                name = "Mascotas",
                type = CategoryType.EXPENSE,
                icon = "paw-outline",
                color = "#10b981",
            ),
        )
        val updated = repo.updateCategory(UpdateCategoryInput(id = cat.id, name = "Veterinaria"))
        assertEquals("Veterinaria", updated.name)
        assertEquals(1, repo.getCategories(CategoryType.EXPENSE).size)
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

    @Test
    fun `voids transaction logically and excludes from dashboard`() {
        val repo = InMemoryFinanceRepository(clockUtcMillis = { 1_766_431_800_000L })
        val acc = repo.createAccount(
            CreateAccountInput(
                bankCode = "CAJA_SOCIAL",
                name = "Ahorros BCS",
                type = AccountType.SAVINGS,
                initialBalanceMinor = 0L,
                cutoffDate = 1_000L,
            ),
        )
        val tx = repo.createTransaction(
            CreateTransactionInput(
                accountId = acc.id,
                direction = TransactionDirection.CREDIT,
                type = TransactionType.INCOME,
                amountMinor = 250_000_000L,
                description = "Nómina",
                transactionAt = 2_000L,
            ),
        )

        assertEquals(250_000_000L, repo.getDashboard(DashboardQuery()).incomeMinor)
        val voided = repo.voidTransaction(tx.id)
        assertEquals(TransactionStatus.REVERSED, voided.status)
        assertEquals(0L, repo.getDashboard(DashboardQuery()).incomeMinor)
        assertTrue(repo.getTransactions(TransactionQuery(status = TransactionStatus.REVERSED)).isNotEmpty())
    }
}
