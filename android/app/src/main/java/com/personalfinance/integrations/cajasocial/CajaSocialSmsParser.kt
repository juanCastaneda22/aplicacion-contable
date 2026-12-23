package com.personalfinance.integrations.cajasocial

import com.personalfinance.integrations.BankNotificationParser
import com.personalfinance.integrations.CopAmountParser
import com.personalfinance.integrations.ParserResult
import com.personalfinance.integrations.ValidatedParserRule
import com.personalfinance.notifications.AuthorizedBankRegistry
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.NotificationFilter
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType

/**
 * Strict SMS notification parser for Banco Caja Social.
 *
 * Security invariants:
 * - Only evaluates notifications coming from verified messaging app packages.
 * - Requires exact match against [validatedSenders] (starts EMPTY until real anonymized
 *   samples validate official short codes/sender IDs).
 * - Immediately discards personal messages, OTP/verification codes, promotions, and
 *   non-financial SMS BEFORE any persistence.
 * - Never invents amounts, senders, references, or defaults ambiguous direction to DEBIT.
 * - Always requires user confirmation (sourceType = "SMS") before affecting balances.
 */
class CajaSocialSmsParser(
    private val smsPackages: Set<String> = AuthorizedBankRegistry.DEFAULT_SMS_PACKAGES,
    private val validatedSenders: Set<String> = emptySet(),
    private val validatedRules: List<ValidatedParserRule> = emptyList(),
) : BankNotificationParser {

    override val bankCode: BankCode = BankCode.CAJA_SOCIAL

    override val hasValidatedRules: Boolean
        get() = validatedSenders.isNotEmpty() && validatedRules.isNotEmpty()

    private val normalizedSenders: Set<String> by lazy {
        validatedSenders.map { normalizeSender(it) }.filter { it.isNotEmpty() }.toSet()
    }

    override fun supports(notification: RawBankNotification): Boolean =
        smsPackages.contains(notification.packageName)

    fun isAuthorizedSender(senderTitle: String): Boolean {
        if (normalizedSenders.isEmpty()) return false
        return normalizedSenders.contains(normalizeSender(senderTitle))
    }

    override fun parse(notification: RawBankNotification): ParserResult {
        if (!supports(notification)) {
            return ParserResult.Ignored("UNSUPPORTED_SMS_PACKAGE")
        }
        if (notification.isGroupSummary) {
            return ParserResult.Ignored("GROUP_SUMMARY")
        }

        val sender = notification.title.trim()
        if (!isAuthorizedSender(sender)) {
            return ParserResult.Ignored("UNAUTHORIZED_SMS_SENDER")
        }

        val bodyText = notification.text.takeIf { it.isNotBlank() }
            ?: notification.textLines.firstOrNull { it.isNotBlank() }.orEmpty()
        val combined = listOf(sender, bodyText, notification.subText.orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

        if (bodyText.isBlank()) {
            return ParserResult.Ignored("EMPTY_CONTENT")
        }

        // Ignore hidden notification previews (e.g. "1 mensaje nuevo", "Contenido oculto").
        if (HIDDEN_PREVIEW_PATTERN.containsMatchIn(NotificationFilter.normalizeForFilter(bodyText))) {
            return ParserResult.Ignored("HIDDEN_CONTENT")
        }

        val normalized = NotificationFilter.normalizeForFilter(combined)
        if (NotificationFilter.isSensitiveOtp(normalized)) {
            return ParserResult.Ignored("SENSITIVE_OTP")
        }
        if (NotificationFilter.isNonFinancial(normalized)) {
            return ParserResult.Ignored("NON_FINANCIAL")
        }

        val cleanBody = bodyText.replace(Regex("""\s+"""), " ").trim()
        val normalizedBody = NotificationFilter.normalizeForFilter(cleanBody)
        val sourceId = "sms:${normalizeSender(sender)}:${notification.notificationKey ?: "${notification.packageName}:${notification.postedAtUtcMillis}"}"

        // Check validated rules first if provided from real anonymized samples.
        for (rule in validatedRules) {
            val match = rule.regex.find(cleanBody) ?: continue
            val rawAmount = match.groups[rule.amountGroup]?.value ?: continue
            val amountMinor = CopAmountParser.parseToMinor(rawAmount) ?: continue
            val description = rule.descriptionGroup
                ?.let { match.groups[it]?.value?.trim() }
                ?.takeIf { it.isNotEmpty() }
                ?: rule.defaultDescription
            val reference = rule.referenceGroup
                ?.let { match.groups[it]?.value?.trim() }
                ?.takeIf { it.isNotEmpty() }

            // Always require confirmation for SMS-sourced movements.
            return ParserResult.PendingReview(
                bank = bankCode,
                reason = "SMS_CONFIRMATION_REQUIRED",
                transactionAtUtcMillis = notification.postedAtUtcMillis,
                sourceIdentifier = sourceId,
                detectedDirection = rule.direction,
                detectedType = rule.type,
                detectedAmountMinor = amountMinor,
                productHint = rule.productHint,
                redactedSummary = redactSummary(description),
                reference = reference,
            )
        }

        // Safe general extraction ONLY for validated senders (never persists unvalidated senders).
        val hasOutflow = OUTFLOW_CUES.containsMatchIn(normalizedBody)
        val hasInflow = INFLOW_CUES.containsMatchIn(normalizedBody)
        val hasRefund = REFUND_CUES.containsMatchIn(normalizedBody)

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

        val amountMinor = extractOperationAmountMinor(cleanBody)
        val reference = extractReference(cleanBody)
        val productHint = when {
            CREDIT_CARD_CUES.containsMatchIn(normalizedBody) -> "CREDIT_CARD"
            SAVINGS_CUES.containsMatchIn(normalizedBody) -> "SAVINGS"
            else -> null
        }

        // If the SMS from the validated sender shows no financial cues and no currency amount, ignore it.
        if (direction == null && amountMinor == null) {
            return ParserResult.Ignored("NON_FINANCIAL_SMS")
        }

        val reason = when {
            direction != null && amountMinor == null -> "MISSING_AMOUNT"
            direction != null && amountMinor != null -> "SMS_CONFIRMATION_REQUIRED"
            else -> "UNVALIDATED_FORMAT"
        }

        return ParserResult.PendingReview(
            bank = bankCode,
            reason = reason,
            transactionAtUtcMillis = notification.postedAtUtcMillis,
            sourceIdentifier = sourceId,
            detectedDirection = direction,
            detectedType = type,
            detectedAmountMinor = amountMinor,
            productHint = productHint,
            redactedSummary = redactSummary(cleanBody),
            reference = reference,
        )
    }

    private fun extractOperationAmountMinor(content: String): Long? {
        val candidates = AMOUNT_CANDIDATE_PATTERN.findAll(content)
            .filter { match ->
                val prefixStart = (match.range.first - 28).coerceAtLeast(0)
                val preceding = NotificationFilter.normalizeForFilter(content.substring(prefixStart, match.range.first))
                !BALANCE_CONTEXT_BEFORE.containsMatchIn(preceding)
            }
            .mapNotNull { CopAmountParser.parseToMinor(it.value) }
            .toList()
        return if (candidates.size == 1) candidates.first() else null
    }

    private fun extractReference(content: String): String? {
        val match = REFERENCE_PATTERN.find(content) ?: return null
        return match.groupValues.getOrNull(1)
            ?.trim()
            ?.takeIf { it.length in 3..32 && it.any { ch -> ch.isLetterOrDigit() } }
    }

    private fun normalizeSender(sender: String): String =
        NotificationFilter.normalizeForFilter(sender).replace(Regex("""\s+"""), " ").trim()

    private fun redactSummary(input: String): String {
        val maskedNumbers = LONG_DIGITS.replace(input, "****")
        return maskedNumbers.replace(Regex("""\s+"""), " ").trim().take(120)
    }

    companion object {
        private val LONG_DIGITS = Regex("""\b\d{5,}\b""")
        private val HIDDEN_PREVIEW_PATTERN = Regex(
            """^\s*(\d+\s+mensajes?\s+nuevos?|nuevo\s+mensaje|contenido\s+oculto|sensitive\s+notification\s+content\s+hidden)\s*$""",
            RegexOption.IGNORE_CASE,
        )
        private val AMOUNT_CANDIDATE_PATTERN = Regex(
            """(?:COP\s*|\$\s*)(?:\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,]\d{1,2})?""",
            RegexOption.IGNORE_CASE,
        )
        private val BALANCE_CONTEXT_BEFORE = Regex(
            """\b(saldo|disponible|nuevo\s+saldo|tu\s+saldo|balance|cupo|deuda|limite|total\s+en)\s*(?:es|actual|total|disponible|:)?\s*$""",
            RegexOption.IGNORE_CASE,
        )
        private val REFERENCE_PATTERN = Regex(
            """\b(?:ref(?:erencia)?|comprobante|aprobaci[oó]n|operaci[oó]n|transacci[oó]n)\s*(?:#|nro\.?|n[uú]m\.?|:)?\s*([A-Z0-9-]{3,32})""",
            RegexOption.IGNORE_CASE,
        )
        private val OUTFLOW_CUES = Regex(
            """\b(enviaste|pagaste|compra|compraste|retiro|retiraste|debito|debitado|transferiste|salida\s+de\s+dinero|pago\s+realizado|pago\s+exitoso|pago\s+aprobado)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val INFLOW_CUES = Regex(
            """\b(recibiste|te\s+envio|te\s+enviaron|te\s+pasaron|te\s+transfirio|te\s+transfirieron|te\s+consigno|te\s+abono|abono|abonado|consignacion|deposito|ingreso|rendimientos|devolucion|reembolso|entrada\s+de\s+dinero|dinero\s+recibido)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val REFUND_CUES = Regex(
            """\b(devolucion|reembolso|reverso)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val CREDIT_CARD_CUES = Regex(
            """\b(tarjeta\s+de\s+credito|tc\b|tarjeta\s+credito)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val SAVINGS_CUES = Regex(
            """\b(cuenta\s+de\s+ahorros?|ahorros?|deposito)\b""",
            RegexOption.IGNORE_CASE,
        )
    }
}
