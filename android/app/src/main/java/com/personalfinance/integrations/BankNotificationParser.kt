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

        val titleText = notification.title.trim()
        val cleanBody = bodyText.replace(Regex("""\s+"""), " ").trim()
        val content = listOf(titleText, cleanBody)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (content.isBlank()) {
            return ParserResult.Ignored("EMPTY_CONTENT")
        }

        if (validatedRules.isEmpty()) {
            if (REJECTED_OR_FAILED_PATTERN.containsMatchIn(normalizeText(content))) {
                return ParserResult.Ignored("REJECTED_OR_FAILED")
            }
            return buildPendingCandidate(
                titleText = titleText,
                bodyText = cleanBody,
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
                    titleText = titleText,
                    bodyText = cleanBody,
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
            titleText = titleText,
            bodyText = cleanBody,
            content = content,
            defaultReason = "UNMATCHED_FORMAT",
            transactionAtUtcMillis = notification.postedAtUtcMillis,
            sourceIdentifier = sourceId,
        )
    }

    /**
     * Builds a safe pending candidate without inventing formats, amounts, senders, or defaulting to DEBIT.
     * - Prioritizes explicit body cues (e.g. Nequi "Envío exitoso, la plata ya está en el Nequi destino"
     *   means DEBIT even if the title says "Tu plata llegó con éxito").
     * - Supports bank-specific transfer-phrase extraction (e.g. "PERSONA te envió 1", "PERSONA te envió 2,00!")
     *   WITHOUT removing the global currency-prefix safety for general text.
     * - Distinguishes transaction amount from available balance ("saldo disponible").
     * - Never treats phone numbers, references, dates, or IDs as monetary values.
     */
    private fun buildPendingCandidate(
        titleText: String,
        bodyText: String,
        content: String,
        defaultReason: String,
        transactionAtUtcMillis: Long,
        sourceIdentifier: String,
    ): ParserResult.PendingReview {
        val bodyNorm = normalizeText(bodyText)
        val fullNorm = normalizeText(content)

        // 1) Explicit body-level transfer phrase matching (handles title/body conflicts safely).
        val nequiOutflowBody = NEQUI_OUTFLOW_BODY.containsMatchIn(bodyNorm)
        val transferInflowMatch = findTransferInflowPhrase(bodyText)
            ?: findTransferInflowPhrase(content)

        val hasOutflow: Boolean
        val hasInflow: Boolean
        if (bankCode == BankCode.NEQUI && nequiOutflowBody) {
            hasOutflow = true
            hasInflow = false
        } else if (transferInflowMatch != null) {
            hasOutflow = false
            hasInflow = true
        } else {
            hasOutflow = OUTFLOW_CUES.containsMatchIn(fullNorm)
            hasInflow = INFLOW_CUES.containsMatchIn(fullNorm)
        }
        val hasRefund = REFUND_CUES.containsMatchIn(fullNorm)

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

        // 2) Extract amount: prefer currency-prefixed unambiguous value; fall back ONLY to
        //    an explicit "<PERSONA> te envió <VALOR>" phrase where the amount is tied to the transfer.
        val phraseAmountMinor = transferInflowMatch?.let { CopAmountParser.parseToMinor(it.second) }
        val amountMinor = extractOperationAmountMinor(content) ?: phraseAmountMinor

        val reference = extractReference(content)
        val senderName = if (direction == TransactionDirection.CREDIT) {
            transferInflowMatch?.first?.let { cleanSenderCandidate(it) }
                ?: extractSenderName(bodyText)
                ?: extractSenderName(content)
        } else {
            null
        }

        val productHint = when {
            CREDIT_CARD_CUES.containsMatchIn(fullNorm) -> "CREDIT_CARD"
            SAVINGS_CUES.containsMatchIn(fullNorm) -> "SAVINGS"
            else -> null
        }

        val reason = when {
            defaultReason == "INVALID_AMOUNT" -> "INVALID_AMOUNT"
            direction != null && amountMinor == null -> "MISSING_AMOUNT"
            direction == TransactionDirection.CREDIT && amountMinor != null &&
                (bankCode == BankCode.NEQUI || bankCode == BankCode.NU) -> "CONFIRMATION_REQUIRED"
            else -> defaultReason
        }

        val summary = when {
            !senderName.isNullOrBlank() && direction == TransactionDirection.CREDIT ->
                "Ingreso de $senderName"
            direction == TransactionDirection.CREDIT && type == TransactionType.INCOME ->
                "Ingreso en ${bankCode.displayName}"
            direction == TransactionDirection.DEBIT && nequiOutflowBody ->
                "Envío por Nequi"
            direction == TransactionDirection.DEBIT ->
                "Salida en ${bankCode.displayName}"
            else ->
                redactSummary(bodyText.ifBlank { titleText })
        }

        return ParserResult.PendingReview(
            bank = bankCode,
            reason = reason,
            transactionAtUtcMillis = transactionAtUtcMillis,
            sourceIdentifier = sourceIdentifier,
            detectedDirection = direction,
            detectedType = type,
            detectedAmountMinor = amountMinor,
            senderName = senderName,
            productHint = productHint,
            redactedSummary = summary,
            reference = reference,
        )
    }

    /**
     * Matches bank transfer-inflow phrases such as:
     * - "PERSONA te envió 1, ¡lo mejor!"
     * - "PERSONA te envió 2,00!"
     * - "Envío | PERSONA te envió 1, ¡lo mejor!" (ignoring any leading separator from app/OS)
     * Returns Pair(senderCandidate, rawAmountToken) only when unambiguous.
     */
    private fun findTransferInflowPhrase(text: String): Pair<String, String>? {
        val cleaned = text.replace(Regex("""^\s*(?:env[ií]o|nu|nequi)\s*\|\s*""", RegexOption.IGNORE_CASE), "")
        val match = TRANSFER_INFLOW_PHRASE.find(cleaned) ?: return null
        val senderRaw = match.groupValues[1].trim()
        val amountRaw = match.groupValues[2].trim().trimEnd('.', ',', ';', '!', '?')
        if (amountRaw.isBlank()) return null
        return senderRaw to amountRaw
    }

    /**
     * Extracts the operation amount ONLY when clearly formatted as currency ($ / COP),
     * excluding amounts that describe available balance, debt, or credit limits.
     * Never interprets bare phone numbers, IDs, or reference codes as money.
     */
    private fun extractOperationAmountMinor(content: String): Long? {
        val candidates = AMOUNT_CANDIDATE_PATTERN.findAll(content)
            .filter { match ->
                val prefixStart = (match.range.first - 28).coerceAtLeast(0)
                val preceding = normalizeText(content.substring(prefixStart, match.range.first))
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

    private fun extractSenderName(content: String): String? {
        for (pattern in SENDER_PATTERNS) {
            val match = pattern.find(content) ?: continue
            val raw = match.groupValues.getOrNull(1)?.trim().orEmpty()
            val cleaned = cleanSenderCandidate(raw)
            if (cleaned != null) return cleaned
        }
        return null
    }

    private fun cleanSenderCandidate(raw: String): String? {
        if (raw.isBlank()) return null
        val trimmed = raw
            .replace(Regex("""^\s*(?:env[ií]o|nu|nequi)\s*\|\s*""", RegexOption.IGNORE_CASE), "")
            .replace(SENDER_TRAILING_NOISE, "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '.', ',', ';', ':', '-', '|')
        if (trimmed.length < 3 || trimmed.length > 60) return null
        if (trimmed.any { it.isDigit() }) return null
        val normalized = normalizeText(trimmed)
        if (GENERIC_SENDER_WORDS.contains(normalized)) return null
        return trimmed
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
        private val REJECTED_OR_FAILED_PATTERN = Regex(
            """\b(rechazad[oa]|declinad[oa]|fallid[oa]|no\s+se\s+pudo|intento\s+fallido|fondos\s+insuficientes|cancelad[oa]|reversad[oa]|otp|clave\s+dinamica|codigo\s+de\s+verificacion|promocion|descuento|alerta\s+de\s+seguridad)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val NEQUI_OUTFLOW_BODY = Regex(
            """envio\s+exitoso.*nequi\s+destino|la\s+plata\s+ya\s+esta\s+en\s+el\s+nequi\s+destino""",
            RegexOption.IGNORE_CASE,
        )
        private val TRANSFER_INFLOW_PHRASE = Regex(
            """([A-Za-zÁÉÍÓÚáéíóúÑñÜü]{2,}(?:\s+[A-Za-zÁÉÍÓÚáéíóúÑñÜü]{2,}){0,3})\s+te\s+envi[oó]\s+(?:COP\s*|\$\s*)?(\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)(?=\s*(?:[,!.;\n]|$|\b))""",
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
        private val SENDER_PATTERNS = listOf(
            Regex("""\bremitente\s*:\s*([A-Za-zÁÉÍÓÚáéíóúÑñÜü\s]{3,60})""", RegexOption.IGNORE_CASE),
            Regex("""\bpor\s+parte\s+de\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü\s]{3,60})""", RegexOption.IGNORE_CASE),
            Regex("""\brecibiste\s+(?:un[ao]?\s+\w+\s+)?de\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü\s]{3,60})""", RegexOption.IGNORE_CASE),
            Regex("""\bte\s+envi[oó]\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü\s]{3,60})""", RegexOption.IGNORE_CASE),
            Regex("""\bte\s+transfiri[oó]\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü\s]{3,60})""", RegexOption.IGNORE_CASE),
            Regex("""\btransferencia\s+de\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü\s]{3,60})""", RegexOption.IGNORE_CASE),
            Regex("""\babono\s+de\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü\s]{3,60})""", RegexOption.IGNORE_CASE),
            Regex("""\bde\s+([A-Za-zÁÉÍÓÚáéíóúÑñÜü]{2,}(?:\s+[A-Za-zÁÉÍÓÚáéíóúÑñÜü]{2,}){0,3})(?=\s*(?:\||\.|,|\bpor\b|\bref\b|\bcomprobante\b|\ben\b|\btu\b|\bsaldo\b|\$|COP|$))""", RegexOption.IGNORE_CASE),
        )
        private val SENDER_TRAILING_NOISE = Regex(
            """\s+\b(?:cop|usd|pesos|valor|monto|por|en|tu|el|la|al|a|con|ref|referencia|comprobante|saldo|disponible|hoy|nequi|nu|banco|cuenta|caja\s+social)\b.*$""",
            RegexOption.IGNORE_CASE,
        )
        private val GENERIC_SENDER_WORDS = setOf(
            "dinero", "plata", "nequi", "nu", "banco", "cuenta", "tu cuenta", "tu nequi",
            "deposito", "transferencia", "ingreso", "abono", "pago", "compra", "tarjeta",
            "cajita", "caja social", "un contacto", "una cuenta", "otro banco", "alguien",
            "envio",
        )

        private val OUTFLOW_CUES = Regex(
            """\b(enviaste|pagaste|compra|compraste|retiro|retiraste|debito|debitado|transferiste|salida\s+de\s+dinero|envio\s+exitoso|pago\s+realizado|pago\s+exitoso|pago\s+aprobado)\b""",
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
            """\b(tarjeta\s+de\s+credito|tc\b|tarjeta\s+nu|tarjeta\s+credito)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val SAVINGS_CUES = Regex(
            """\b(cuenta\s+de\s+ahorros?|cajita|deposito)\b""",
            RegexOption.IGNORE_CASE,
        )
    }
}
