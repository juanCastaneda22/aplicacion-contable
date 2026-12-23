package com.personalfinance.domain.reconciliation

import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReconciliationServiceTest {

    private val service = ReconciliationService()

    @Test
    fun `detects positive difference for money account and suggests CREDIT adjustment`() {
        val account = AccountRecord("acc-1", "NEQUI", "Nequi", AccountType.DEPOSIT, 80_000_000L, 0L, 0L)
        val txs = listOf(
            TransactionRecord("t1", "acc-1", null, TransactionDirection.CREDIT, TransactionType.INCOME, 4_500_000L, "COP", "Ingreso", null, 1000L, TransactionStatus.CONFIRMED, 1L, 1L),
            TransactionRecord("t2", "acc-1", null, TransactionDirection.DEBIT, TransactionType.EXPENSE, 1_000_000L, "COP", "Pendiente", null, 2000L, TransactionStatus.PENDING, 1L, 1L),
        )
        val preview = service.preview(account, txs, realBalanceMinor = 85_000_000L)
        assertEquals(84_500_000L, preview.calculatedBalanceMinor)
        assertEquals(500_000L, preview.differenceMinor)
        assertEquals(1, preview.pendingTransactionsCount)
        assertEquals(TransactionDirection.CREDIT, preview.suggestedAdjustmentDirection)
        assertEquals(500_000L, preview.suggestedAdjustmentAmountMinor)
    }

    @Test
    fun `returns null adjustment direction when balances match`() {
        val account = AccountRecord("acc-1", "NU", "Nu", AccountType.SAVINGS, 100_000_000L, 0L, 0L)
        val preview = service.preview(account, emptyList(), realBalanceMinor = 100_000_000L)
        assertEquals(0L, preview.differenceMinor)
        assertNull(preview.suggestedAdjustmentDirection)
    }

    @Test
    fun `maps positive debt difference on credit card to DEBIT adjustment`() {
        val cc = AccountRecord("cc-1", "NU", "Tarjeta Nu", AccountType.CREDIT_CARD, 20_000_000L, 0L, 0L)
        val preview = service.preview(cc, emptyList(), realBalanceMinor = 25_000_000L)
        assertEquals(5_000_000L, preview.differenceMinor)
        assertEquals(TransactionDirection.DEBIT, preview.suggestedAdjustmentDirection)
    }
}
