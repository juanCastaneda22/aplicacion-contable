package com.personalfinance.integrations

import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import java.text.Normalizer

/**
 * Declarative rule applied by a bank adapter once a real anonymized notification
 * format has been verified on device. Production adapters start with empty rules
 * until samples are validated (docs/bank-integrations.md).
 */
data class ValidatedParserRule(
    val ruleId: String,
    val regex: Regex,
    val direction: TransactionDirection,
    val type: TransactionType,
    val status: TransactionStatus = TransactionStatus.CONFIRMED,
    val amountGroup: Int = 1,
    val descriptionGroup: Int? = null,
    val referenceGroup: Int? = null,
    val productHint: String? = null,
    val defaultDescription: String,
)

interface BankNotificationParser {
    val bankCode: BankCode
    val hasValidatedRules: Boolean

    fun supports(notification: RawBankNotification): Boolean

    fun parse(notification: RawBankNotification): ParserResult
}

abstract class RuleBasedBankNotificationParser(
    override val bankCode: BankCode,
    private val verifiedPackages: Set<String>,
    private val validatedRules: List<ValidatedParserRule>,
) : BankNotificationParser {

    override val hasValidatedRules: Boolean
        get() = validatedRules.isNotEmpty()

    override fun supports(notification: RawBankNotification): Boolean =
        verifiedPackages.contains(notification.packageName)

    override fun parse(notification: RawBankNotification): ParserResult {
        val sourceId = notification.notificationKey
            ?: "${notification.packageName}:${notification.postedAtUtcMillis}"
        if (notification.isGroupSummary) {
            return ParserResult.Ignored("GROUP_SUMMARY")
        }

        val bodyText = notification.text.takeIf { it.isNotBlank() }
            ?: notification.textLines.firstOrNull { it.isNotBlank() }.orEmpty()

        val content = listOf(notification.title, bodyText)
            .filter { it.isNotBlank() }
            .joinToString(" | ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (content.isBlank()) {
            return ParserResult.Ignored("EMPTY_CONTENT")
        }

        if (validatedRules.isEmpty()) {
            return buildPendingCandidate(
                content = content,
                defaultReason = "UNVALIDATED_FORMAT",
                transactionAtUtcMillis = notification.postedAtUtcMillis,
                sourceIdentifier = sourceId,
            )
        }

        for (rule in validatedRules) {
            val match = rule.regex.find(content) ?: continue
            val rawAmount = match.groups[rule.amountGroup]?.value ?: continue
            val amountMinor = CopAmountParser.parseToMinor(rawAmount)
                ?: return buildPendingCandidate(
                    content = content,
                    defaultReason = "INVALID_AMOUNT",
                    transactionAtUtcMillis = notification.postedAtUtcMillis,
                    sourceIdentifier = sourceId,
                )

            val description = rule.descriptionGroup
                ?.let { match.groups[it]?.value?.trim() }
                ?.takeIf { it.isNotEmpty() }
                ?: rule.defaultDescription

            val reference = rule.referenceGroup
                ?.let { match.groups[it]?.value?.trim() }
                ?.takeIf { it.isNotEmpty() }

            return ParserResult.Parsed(
                NormalizedMovement(
                    bank = bankCode,
                    direction = rule.direction,
                    type = rule.type,
                    amountMinor = amountMinor,
                    currency = "COP",
                    description = description,
                    productHint = rule.productHint,
                    reference = reference,
                    transactionAtUtcMillis = notification.postedAtUtcMillis,
                    status = rule.status,
                    sourceType = "NOTIFICATION",
                    sourceIdentifier = sourceId,
                ),
            )
        }

        return buildPendingCandidate(
            content = content,
            defaultReason = "UNMATCHED_FORMAT",
            transactionAtUtcMillis = notification.postedAtUtcMillis,
            sourceIdentifier = sourceId,
        )
    }

    /**
     * Builds a safe pending candidate without inventing formats, amounts, or defaulting to DEBIT.
     * Infers direction ONLY when unambiguous outflow or inflow cues exist; preserves null otherwise.
     */
    private fun buildPendingCandidate(
        content: String,
        defaultReason: String,
        transactionAtUtcMillis: Long,
        sourceIdentifier: String,
    ): ParserResult.PendingReview {
        val normalized = normalizeText(content)
        val hasOutflow = OUTFLOW_CUES.containsMatchIn(normalized)
        val hasInflow = INFLOW_CUES.containsMatchIn(normalized)
        val hasRefund = REFUND_CUES.containsMatchIn(normalized)

        val direction: TransactionDirection? = when {
            hasInflow && !hasOutflow -> TransactionDirection.CREDIT
            hasOutflow && !hasInflow -> TransactionDirection.DEBIT
            else -> null
        }
        val type: TransactionType? = when {
            hasRefund && direction == TransactionDirection.CREDIT -> TransactionType.REFUND
            direction == TransactionDirection.CREDIT -> TransactionType.INCOME
            direction == TransactionDirection.DEBIT -> TransactionType.EXPENSE
            else -> null
        }

        val amountMatches = AMOUNT_CANDIDATE_PATTERN.findAll(content).toList()
        val singleAmountMinor = if (amountMatches.size == 1) {
            CopAmountParser.parseToMinor(amountMatches.first().value)
        } else {
            null
        }

        val productHint = when {
            CREDIT_CARD_CUES.containsMatchIn(normalized) -> "CREDIT_CARD"
            SAVINGS_CUES.containsMatchIn(normalized) -> "SAVINGS"
            else -> null
        }

        val reason = when {
            defaultReason == "INVALID_AMOUNT" -> "INVALID_AMOUNT"
            direction != null && singleAmountMinor == null -> "MISSING_AMOUNT"
            else -> defaultReason
        }

        return ParserResult.PendingReview(
            bank = bankCode,
            reason = reason,
            transactionAtUtcMillis = transactionAtUtcMillis,
            sourceIdentifier = sourceIdentifier,
            detectedDirection = direction,
            detectedType = type,
            detectedAmountMinor = singleAmountMinor,
            productHint = productHint,
            redactedSummary = redactSummary(content),
        )
    }

    private fun normalizeText(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return DIACRITICS.replace(decomposed, "").lowercase()
    }

    private fun redactSummary(input: String): String {
        val maskedNumbers = LONG_DIGITS.replace(input, "****")
        return maskedNumbers.replace(Regex("""\s+"""), " ").trim().take(120)
    }

    companion object {
        private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val LONG_DIGITS = Regex("""\b\d{5,}\b""")
        private val AMOUNT_CANDIDATE_PATTERN = Regex("""(?:COP\s*|\$\s*)(?:\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,]\d{1,2})?""", RegexOption.IGNORE_CASE)

        private val OUTFLOW_CUES = Regex(
            """\b(enviaste|pagaste|compra|compraste|retiro|retiraste|debito|debitado|transferiste|salida\s+de\s+dinero|pago\s+realizado|pago\s+exitoso|pago\s+aprobado)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val INFLOW_CUES = Regex(
            """\b(recibiste|te\s+envio|te\s+enviaron|te\s+pasaron|abono|abonado|consignacion|deposito|ingreso|rendimientos|devolucion|reembolso|entrada\s+de\s+dinero|te\s+transfirieron)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val REFUND_CUES = Regex(
            """\b(devolucion|reembolso|reverso)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val CREDIT_CARD_CUES = Regex(
            """\b(tarjeta\s+de\s+credito|tc\b|tarjeta\s+nu|tarjeta\s+credito)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val SAVINGS_CUES = Regex(
            """\b(cuenta\s+de\s+ahorros?|cajita|deposito)\b""",
            RegexOption.IGNORE_CASE,
        )
    }
}
