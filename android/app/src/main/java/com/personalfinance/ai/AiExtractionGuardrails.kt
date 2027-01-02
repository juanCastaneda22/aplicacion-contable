package com.personalfinance.ai

import com.personalfinance.integrations.CopAmountParser
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType
import java.text.Normalizer

/**
 * Deterministic safety layer between Qwen3-1.7B output and Room/SQLCipher.
 *
 * Prevents LLM hallucinations from ever corrupting account balances or DIAN totals:
 * 1) Rejects non-financial alerts (OTP, promo, rejection, balance inquiry).
 * 2) Requires direction in {INCOME, EXPENSE} and type in {INCOME, EXPENSE, REFUND}.
 * 3) Requires confidence >= configured threshold (default 0.85).
 * 4) Requires amountMinor to literally exist in the raw notification text (anti-hallucination).
 * 5) Blocks auto-confirm when the matched amount only appears after a balance label ("saldo disponible").
 * 6) Requires a single unambiguous active target account.
 * 7) Blocks auto-confirm when autoConfirmClearMovements is disabled.
 */
object AiExtractionGuardrails {
    private val AMOUNT_FINDER = Regex(
        """(?:COP\s*|\$\s*)?(\d{1,3}(?:[.,]\d{3})+|\d+)(?:([.,])(\d{1,2}))?""",
        RegexOption.IGNORE_CASE,
    )
    private val BALANCE_LABEL_BEFORE = Regex(
        """(?:saldo(?:\s+disponible|\s+actual|\s+total)?|disponible|cupo\s+disponible)\s*[:\-]?\s*(?:cop\s*|\$\s*)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val NON_FINANCIAL_CUES = listOf(
        "codigo de verificacion",
        "codigo otp",
        "clave dinamica",
        "token de seguridad",
        "no compartas este codigo",
        "transaccion rechazada",
        "compra rechazada",
        "pago rechazado",
        "fondos insuficientes",
        "cupo insuficiente",
        "tu extracto ya esta listo",
        "promocion",
        "descuento",
        "aprobamos tu credito",
        "oferta especial",
    )

    fun evaluate(
        rawText: String,
        extraction: AiExtractionOutput,
        targetAccountId: String?,
        autoConfirmEnabled: Boolean,
        confidenceThreshold: Double = LocalAiSettings.DEFAULT_CONFIDENCE_THRESHOLD,
        isPossibleSelfTransfer: Boolean = false,
        isPossibleDuplicate: Boolean = false,
    ): AiGuardrailDecision {
        val normalizedRaw = normalizeForMatch(rawText)
        val cleanDescription = buildDescription(extraction, rawText)
        val parsedDirection = parseDirection(extraction.direction)
        val parsedType = parseType(extraction.movementType, parsedDirection)
        val aiAmountMinor = extraction.amountCop?.takeIf { it > 0L }?.let { it * 100L }

        if (!extraction.isFinancialMovement) {
            return AiGuardrailDecision.Ignore(extraction.ambiguityReason ?: "AI_NON_FINANCIAL")
        }
        if (NON_FINANCIAL_CUES.any { normalizedRaw.contains(it) }) {
            return AiGuardrailDecision.Ignore("DETERMINISTIC_NON_FINANCIAL_CUE")
        }

        val amountMatchesLiteral = aiAmountMinor != null && matchesNonBalanceAmount(rawText, aiAmountMinor)
        val verifiedAmountMinor = if (amountMatchesLiteral) aiAmountMinor else null

        // Check every guardrail condition required for silent auto-confirmation.
        val blockReason = when {
            extraction.confidence < confidenceThreshold -> "LOW_CONFIDENCE"
            parsedDirection == null -> "UNKNOWN_DIRECTION"
            parsedType == null -> "UNKNOWN_TYPE"
            parsedType == TransactionType.TRANSFER -> "TRANSFER_REQUIRES_CONFIRMATION"
            aiAmountMinor == null -> "MISSING_AMOUNT"
            !amountMatchesLiteral -> "AMOUNT_NOT_VERIFIED_IN_TEXT"
            targetAccountId.isNullOrBlank() -> "ACCOUNT_AMBIGUOUS"
            isPossibleSelfTransfer -> "POSSIBLE_SELF_TRANSFER"
            isPossibleDuplicate -> "POSSIBLE_DUPLICATE"
            !autoConfirmEnabled -> "AUTO_CONFIRM_DISABLED"
            else -> null
        }

        if (blockReason != null) {
            return AiGuardrailDecision.RequireReview(
                reason = blockReason,
                direction = parsedDirection,
                type = parsedType,
                amountMinor = verifiedAmountMinor,
                description = cleanDescription,
                merchant = extraction.merchant?.trim()?.takeIf { it.isNotEmpty() },
                categoryHint = extraction.categoryHint?.trim()?.takeIf { it.isNotEmpty() },
                reference = extraction.reference?.trim()?.takeIf { it.isNotEmpty() },
                confidence = extraction.confidence,
            )
        }

        return AiGuardrailDecision.AutoConfirm(
            direction = parsedDirection!!,
            type = parsedType!!,
            amountMinor = verifiedAmountMinor!!,
            accountId = targetAccountId!!,
            description = cleanDescription,
            merchant = extraction.merchant?.trim()?.takeIf { it.isNotEmpty() },
            categoryHint = extraction.categoryHint?.trim()?.takeIf { it.isNotEmpty() },
            reference = extraction.reference?.trim()?.takeIf { it.isNotEmpty() },
            confidence = extraction.confidence,
        )
    }

    /**
     * Verifies that [expectedMinor] literally appears in [rawText] AND at least one occurrence
     * is NOT immediately preceded by a balance label ("saldo disponible", "cupo disponible").
     */
    internal fun matchesNonBalanceAmount(rawText: String, expectedMinor: Long): Boolean {
        val matches = AMOUNT_FINDER.findAll(rawText).toList()
        if (matches.isEmpty()) return false
        var matchedAny = false
        for (match in matches) {
            val parsed = CopAmountParser.parseToMinor(match.value) ?: continue
            // Match either exact centavos or integer COP peso value (ignoring sub-peso rounding).
            val sameValue = parsed == expectedMinor || (expectedMinor % 100L == 0L && parsed / 100L == expectedMinor / 100L)
            if (!sameValue) continue
            val prefixStart = (match.range.first - 48).coerceAtLeast(0)
            val prefix = normalizeForMatch(rawText.substring(prefixStart, match.range.first))
            if (!BALANCE_LABEL_BEFORE.containsMatchIn(prefix)) {
                matchedAny = true
                break
            }
        }
        return matchedAny
    }

    private fun parseDirection(raw: String): TransactionDirection? = when (raw.trim().uppercase()) {
        "INCOME", "CREDIT" -> TransactionDirection.CREDIT
        "EXPENSE", "DEBIT" -> TransactionDirection.DEBIT
        else -> null
    }

    private fun parseType(raw: String, direction: TransactionDirection?): TransactionType? =
        when (raw.trim().uppercase()) {
            "INCOME" -> if (direction == TransactionDirection.CREDIT) TransactionType.INCOME else null
            "EXPENSE" -> if (direction == TransactionDirection.DEBIT) TransactionType.EXPENSE else null
            "REFUND" -> if (direction == TransactionDirection.CREDIT) TransactionType.REFUND else null
            "TRANSFER" -> TransactionType.TRANSFER
            else -> when (direction) {
                TransactionDirection.CREDIT -> TransactionType.INCOME
                TransactionDirection.DEBIT -> TransactionType.EXPENSE
                null -> null
            }
        }

    private fun buildDescription(extraction: AiExtractionOutput, rawText: String): String {
        val merchant = extraction.merchant?.trim()?.takeIf { it.isNotEmpty() }
        if (merchant != null) return merchant.take(80)
        return rawText.trim().replace(Regex("\\s+"), " ").take(80)
    }

    private fun normalizeForMatch(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return Regex("\\p{InCombiningDiacriticalMarks}+").replace(decomposed, "").lowercase()
    }
}
