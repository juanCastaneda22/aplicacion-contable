package com.personalfinance.ai

import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiExtractionGuardrailsTest {

    @Test
    fun autoConfirmsClearExpenseWhenAllGuardrailsPass() {
        val raw = "Compra aprobada por \$45.000 en Exito. Saldo disponible \$1.200.000"
        val extraction = AiExtractionOutput(
            isFinancialMovement = true,
            direction = "EXPENSE",
            movementType = "EXPENSE",
            amountCop = 45_000L,
            merchant = "Exito",
            categoryHint = "Alimentación",
            reference = "A123",
            confidence = 0.94,
        )

        val decision = AiExtractionGuardrails.evaluate(
            rawText = raw,
            extraction = extraction,
            targetAccountId = "acc-nu-1",
            autoConfirmEnabled = true,
        )

        assertTrue(decision is AiGuardrailDecision.AutoConfirm)
        val ok = decision as AiGuardrailDecision.AutoConfirm
        assertEquals(TransactionDirection.DEBIT, ok.direction)
        assertEquals(TransactionType.EXPENSE, ok.type)
        assertEquals(4_500_000L, ok.amountMinor)
        assertEquals("acc-nu-1", ok.accountId)
        assertEquals("Exito", ok.description)
    }

    @Test
    fun autoConfirmsClearIncomeWhenEnabledAndNotSelfTransfer() {
        val raw = "Recibiste \$120.000 de Carlos Perez en tu Nequi"
        val extraction = AiExtractionOutput(
            isFinancialMovement = true,
            direction = "INCOME",
            movementType = "INCOME",
            amountCop = 120_000L,
            merchant = "Carlos Perez",
            categoryHint = "Ingresos adicionales",
            reference = null,
            confidence = 0.92,
        )

        val decision = AiExtractionGuardrails.evaluate(
            rawText = raw,
            extraction = extraction,
            targetAccountId = "acc-nequi-1",
            autoConfirmEnabled = true,
        )

        assertTrue(decision is AiGuardrailDecision.AutoConfirm)
        val ok = decision as AiGuardrailDecision.AutoConfirm
        assertEquals(TransactionDirection.CREDIT, ok.direction)
        assertEquals(12_000_000L, ok.amountMinor)
    }

    @Test
    fun blocksAutoConfirmWhenAiHallucinatesAmountOrPicksBalance() {
        val raw = "Compra aprobada por \$45.000 en Exito. Saldo disponible \$1.200.000"
        val hallucinated = AiExtractionOutput(
            isFinancialMovement = true,
            direction = "EXPENSE",
            movementType = "EXPENSE",
            amountCop = 99_000L,
            merchant = "Exito",
            categoryHint = "Alimentación",
            reference = null,
            confidence = 0.95,
        )
        val d1 = AiExtractionGuardrails.evaluate(raw, hallucinated, "acc-1", autoConfirmEnabled = true)
        assertTrue(d1 is AiGuardrailDecision.RequireReview)
        assertEquals("AMOUNT_NOT_VERIFIED_IN_TEXT", (d1 as AiGuardrailDecision.RequireReview).reason)
        assertNull(d1.amountMinor)

        val pickedBalance = hallucinated.copy(amountCop = 1_200_000L)
        val d2 = AiExtractionGuardrails.evaluate(raw, pickedBalance, "acc-1", autoConfirmEnabled = true)
        assertTrue(d2 is AiGuardrailDecision.RequireReview)
        assertEquals("AMOUNT_NOT_VERIFIED_IN_TEXT", (d2 as AiGuardrailDecision.RequireReview).reason)
    }

    @Test
    fun requiresReviewWhenAmbiguousOrLowConfidenceOrSelfTransferOrDuplicate() {
        val raw = "Movimiento procesado en tu cuenta por \$30.000"
        val ambiguous = AiExtractionOutput(
            isFinancialMovement = true,
            direction = "UNKNOWN",
            movementType = "UNKNOWN",
            amountCop = 30_000L,
            merchant = null,
            categoryHint = null,
            reference = null,
            confidence = 0.90,
        )
        assertEquals(
            "UNKNOWN_DIRECTION",
            (AiExtractionGuardrails.evaluate(raw, ambiguous, "acc-1", true) as AiGuardrailDecision.RequireReview).reason,
        )

        val lowConf = ambiguous.copy(direction = "EXPENSE", movementType = "EXPENSE", confidence = 0.72)
        assertEquals(
            "LOW_CONFIDENCE",
            (AiExtractionGuardrails.evaluate(raw, lowConf, "acc-1", true) as AiGuardrailDecision.RequireReview).reason,
        )

        val clear = lowConf.copy(confidence = 0.93)
        assertEquals(
            "POSSIBLE_SELF_TRANSFER",
            (AiExtractionGuardrails.evaluate(raw, clear, "acc-1", true, isPossibleSelfTransfer = true) as AiGuardrailDecision.RequireReview).reason,
        )
        assertEquals(
            "POSSIBLE_DUPLICATE",
            (AiExtractionGuardrails.evaluate(raw, clear, "acc-1", true, isPossibleDuplicate = true) as AiGuardrailDecision.RequireReview).reason,
        )
        assertEquals(
            "AUTO_CONFIRM_DISABLED",
            (AiExtractionGuardrails.evaluate(raw, clear, "acc-1", false) as AiGuardrailDecision.RequireReview).reason,
        )
    }

    @Test
    fun ignoresOtpAndRejectedAlerts() {
        val raw = "Tu codigo OTP de verificacion es 482910. No compartas este codigo."
        val extraction = AiExtractionOutput(
            isFinancialMovement = true,
            direction = "EXPENSE",
            movementType = "EXPENSE",
            amountCop = 482_910L,
            merchant = null,
            categoryHint = null,
            reference = null,
            confidence = 0.99,
        )
        val decision = AiExtractionGuardrails.evaluate(raw, extraction, "acc-1", autoConfirmEnabled = true)
        assertTrue(decision is AiGuardrailDecision.Ignore)
    }

    @Test
    fun parsesJsonResponseStrippingThinkBlocksAndMarkdownFences() {
        val raw = """
            <think>El texto dice compra aprobada, entonces es gasto.</think>
            ```json
            {"isFinancialMovement":true,"direction":"EXPENSE","movementType":"EXPENSE","amountCop":25000,"merchant":"D1","categoryHint":"Alimentación","reference":null,"confidence":0.96,"ambiguityReason":null}
            ```
        """.trimIndent()
        val parsed = AiNotificationExtractor.parseJsonOutput(raw)
        assertNotNull(parsed)
        assertEquals(true, parsed!!.isFinancialMovement)
        assertEquals("EXPENSE", parsed.direction)
        assertEquals(25_000L, parsed.amountCop)
        assertEquals("D1", parsed.merchant)
        assertEquals(0.96, parsed.confidence, 0.0001)
    }
}
