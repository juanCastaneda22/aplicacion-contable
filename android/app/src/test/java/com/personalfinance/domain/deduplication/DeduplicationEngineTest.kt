package com.personalfinance.domain.deduplication

import com.personalfinance.repositories.TransactionDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeduplicationEngineTest {

    private val engine = DeduplicationEngine()

    @Test
    fun `level 1 ignores repeated event identity or SHA-256 hash`() {
        val hash = Sha256Hasher.sha256Hex("notif-nequi-85000-2026-12-22")
        val existing = listOf(ExistingSourceRef("tx-1", "NOTIFICATION", "evt-1", hash))

        val repeatById = engine.evaluate(
            DeduplicationCandidate("acc-1", 8_500_000L, TransactionDirection.DEBIT, "Compra", null, 1000L, "NOTIFICATION", "evt-1", null),
            existing,
            emptyList(),
        )
        assertEquals(DeduplicationDecision.IgnoreRepeat("tx-1"), repeatById)

        val repeatByHash = engine.evaluate(
            DeduplicationCandidate("acc-1", 8_500_000L, TransactionDirection.DEBIT, "Compra", null, 1000L, "NOTIFICATION", "evt-2", hash),
            existing,
            emptyList(),
        )
        assertEquals(DeduplicationDecision.IgnoreRepeat("tx-1"), repeatByHash)
    }

    @Test
    fun `level 2 links new source when reliable bank reference and account match`() {
        val existingTxs = listOf(
            ExistingTxSnapshot("tx-1", "acc-1", 8_500_000L, TransactionDirection.DEBIT, "Supermercado", "REF-999", 1000L),
        )
        val decision = engine.evaluate(
            DeduplicationCandidate("acc-1", 8_500_000L, TransactionDirection.DEBIT, "Supermercado SA", "REF-999", 2000L, "IMPORT_CSV", "row-5", null),
            emptyList(),
            existingTxs,
        )
        assertEquals(DeduplicationDecision.LinkSource("tx-1"), decision)
    }

    @Test
    fun `level 3 suggests possible duplicate when amount, date, account and description match`() {
        val existingTxs = listOf(
            ExistingTxSnapshot("tx-1", "acc-1", 8_500_000L, TransactionDirection.DEBIT, "Compra D1", null, 1_000_000L),
        )
        val decision = engine.evaluate(
            DeduplicationCandidate("acc-1", 8_500_000L, TransactionDirection.DEBIT, "compra d1", null, 1_500_000L, "IMPORT_CSV", "row-1", null),
            emptyList(),
            existingTxs,
        )
        assertEquals(DeduplicationDecision.PossibleDuplicate("tx-1"), decision)
    }

    @Test
    fun `never deletes two legitimate equal purchases with different descriptions`() {
        val existingTxs = listOf(
            ExistingTxSnapshot("tx-1", "acc-1", 1_500_000L, TransactionDirection.DEBIT, "Café mañana", null, 1_000_000L),
        )
        val decision = engine.evaluate(
            DeduplicationCandidate("acc-1", 1_500_000L, TransactionDirection.DEBIT, "Café tarde", null, 1_200_000L, "MANUAL", "m-2", null),
            emptyList(),
            existingTxs,
        )
        assertTrue(decision is DeduplicationDecision.Unique)
    }
}
