package com.personalfinance.domain.models

import com.personalfinance.domain.classification.ClassificationEngine
import com.personalfinance.domain.deduplication.ExistingSourceRef
import com.personalfinance.integrations.NormalizedMovement
import com.personalfinance.notifications.BankCode
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementPipelineTest {

    private val pipeline = MovementPipeline()

    @Test
    fun `classifies and saves unique movement idempotently`() {
        val movement = NormalizedMovement(
            bank = BankCode.NEQUI,
            direction = TransactionDirection.DEBIT,
            type = TransactionType.EXPENSE,
            amountMinor = 4_500_000L,
            description = "Compra en D1",
            transactionAtUtcMillis = 1_766_431_800_000L,
            status = TransactionStatus.CONFIRMED,
            sourceIdentifier = "evt-100",
        )

        val first = pipeline.evaluate(movement, "acc-nequi", emptyList(), emptyList(), ClassificationEngine.DEFAULT_RULES)
        assertTrue(first is PipelineDecision.SaveMovement)
        val save = first as PipelineDecision.SaveMovement
        assertEquals("exp-alimentacion", save.categoryId)

        val repeat = pipeline.evaluate(
            movement,
            "acc-nequi",
            listOf(ExistingSourceRef("tx-1", "NOTIFICATION", "evt-100", save.payloadHash)),
            emptyList(),
            ClassificationEngine.DEFAULT_RULES,
        )
        assertEquals(PipelineDecision.IgnoreDuplicate("tx-1"), repeat)
    }

    @Test
    fun `routes movement without mapped account to pending review`() {
        val movement = NormalizedMovement(
            bank = BankCode.NU,
            direction = TransactionDirection.DEBIT,
            type = TransactionType.EXPENSE,
            amountMinor = 2_000_000L,
            description = "Uber",
            transactionAtUtcMillis = 1_766_431_800_000L,
            status = TransactionStatus.CONFIRMED,
            sourceIdentifier = "evt-200",
        )
        val result = pipeline.evaluate(movement, null, emptyList(), emptyList(), ClassificationEngine.DEFAULT_RULES)
        assertTrue(result is PipelineDecision.SavePendingReview)
        assertEquals("ACCOUNT_NOT_MAPPED", (result as PipelineDecision.SavePendingReview).reason)
    }
}
