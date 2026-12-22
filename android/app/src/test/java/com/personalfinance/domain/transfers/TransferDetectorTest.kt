package com.personalfinance.domain.transfers

import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferDetectorTest {

    private val detector = TransferDetector()
    private val bcs = AccountRecord("bcs", "CAJA_SOCIAL", "BCS Ahorros", AccountType.SAVINGS, 0L, 0L, 0L)
    private val nu = AccountRecord("nu", "NU", "Cuenta Nu", AccountType.SAVINGS, 0L, 0L, 0L)
    private val nuCard = AccountRecord("nu-cc", "NU", "Tarjeta Nu", AccountType.CREDIT_CARD, 0L, 0L, 0L)

    @Test
    fun `detects own-account transfer with opposite direction, equal amount and proximity`() {
        val txs = listOf(
            TransactionRecord("t1", "bcs", null, TransactionDirection.DEBIT, TransactionType.EXPENSE, 50_000_000L, "COP", "Transferencia a Nu", "REF1", 1_000_000L, TransactionStatus.CONFIRMED, 1L, 1L),
            TransactionRecord("t2", "nu", null, TransactionDirection.CREDIT, TransactionType.INCOME, 50_000_000L, "COP", "Recibido de BCS", "REF1", 1_060_000L, TransactionStatus.CONFIRMED, 1L, 1L),
        )
        val matches = detector.detectMatches(listOf(bcs, nu), txs)
        assertEquals(1, matches.size)
        assertEquals(TransferConfidence.HIGH, matches[0].confidence)
        assertFalse(matches[0].isCreditCardPayment)
    }

    @Test
    fun `identifies credit card payment from own account`() {
        val txs = listOf(
            TransactionRecord("t1", "bcs", null, TransactionDirection.DEBIT, TransactionType.EXPENSE, 30_000_000L, "COP", "Pago tarjeta Nu", null, 1_000_000L, TransactionStatus.CONFIRMED, 1L, 1L),
            TransactionRecord("t2", "nu-cc", null, TransactionDirection.CREDIT, TransactionType.INCOME, 30_000_000L, "COP", "Abono recibido", null, 1_120_000L, TransactionStatus.CONFIRMED, 1L, 1L),
        )
        val matches = detector.detectMatches(listOf(bcs, nuCard), txs)
        assertEquals(1, matches.size)
        assertTrue(matches[0].isCreditCardPayment)
        assertEquals(TransferConfidence.HIGH, matches[0].confidence)
    }
}
