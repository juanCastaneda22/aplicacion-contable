package com.personalfinance.integrations.receipt

import com.personalfinance.integrations.CopAmountParser
import com.personalfinance.notifications.NotificationFilter
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Deterministic, offline-only parser that converts OCR text extracted from a
 * payment receipt image into structured fields for manual confirmation.
 *
 * Security invariants:
 * - Never invents amounts, references, or directions.
 * - Never stores raw phone numbers or long account digits in [redactedSummary].
 * - Always produces a candidate that requires explicit user confirmation before
 *   affecting account balances.
 */
object ReceiptTextParser {

    data class ParsedReceipt(
        val bankCode: String,
        val bankLabel: String,
        val detectedDirection: TransactionDirection?,
        val detectedType: TransactionType?,
        val detectedAmountMinor: Long?,
        val reference: String?,
        val redactedSummary: String,
        val contentHash: String,
        val reason: String,
        val detectedDateUtcMillis: Long = 0L,
    )

    fun parse(ocrText: String, receivedAtUtcMillis: Long): ParsedReceipt {
        val cleaned = ocrText
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{2,}"""), "\n")
            .trim()
        val normalized = NotificationFilter.normalizeForFilter(cleaned)

        val (bankCode, bankLabel) = detectOriginBank(cleaned, normalized)
        val directionAndType = detectDirectionAndType(normalized)
        val amountMinor = extractPrimaryAmountMinor(cleaned)
        val reference = extractReference(cleaned)
        val detectedDateMillis = extractReceiptDateUtcMillis(cleaned, receivedAtUtcMillis)
        val counterparty = extractCounterparty(cleaned)
        val summary = buildRedactedSummary(
            bankLabel = bankLabel,
            direction = directionAndType.first,
            normalized = normalized,
            rawText = cleaned,
            counterparty = counterparty,
        )
        val hashSource = if (cleaned.isBlank()) {
            // Blank/unreadable images include receipt timestamp so separate unreadable shares
            // are not permanently suppressed after dismissing an earlier unreadable image.
            "UNREADABLE|$receivedAtUtcMillis"
        } else {
            listOf(
                bankCode,
                directionAndType.first?.name.orEmpty(),
                amountMinor?.toString().orEmpty(),
                reference.orEmpty(),
                normalized.take(240),
            ).joinToString("|")
        }

        val reason = when {
            cleaned.isBlank() -> "RECEIPT_IMAGE_REVIEW"
            amountMinor == null -> "MISSING_AMOUNT"
            else -> "RECEIPT_IMAGE_REVIEW"
        }

        return ParsedReceipt(
            bankCode = bankCode,
            bankLabel = bankLabel,
            detectedDirection = directionAndType.first,
            detectedType = directionAndType.second,
            detectedAmountMinor = amountMinor,
            reference = reference,
            redactedSummary = summary,
            contentHash = sha256(hashSource),
            reason = reason,
            detectedDateUtcMillis = detectedDateMillis,
        )
    }

    private fun detectOriginBank(rawText: String, fullNormalized: String): Pair<String, String> {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // Mark lines that belong to destination context (including the line right after a
        // standalone destination label like "Banco destino\nNequi").
        val isDestinationLine = BooleanArray(lines.size)
        for (i in lines.indices) {
            val norm = NotificationFilter.normalizeForFilter(lines[i])
            if (DESTINATION_LINE_CUE.containsMatchIn(norm)) {
                isDestinationLine[i] = true
                if (i + 1 < lines.size) {
                    val nextNorm = NotificationFilter.normalizeForFilter(lines[i + 1])
                    if (!ORIGIN_LINE_CUE.containsMatchIn(nextNorm)) {
                        isDestinationLine[i + 1] = true
                    }
                }
            }
        }

        // 1. Explicit origin/source lines take highest priority (same line or immediately following).
        for (i in lines.indices) {
            val norm = NotificationFilter.normalizeForFilter(lines[i])
            if (ORIGIN_LINE_CUE.containsMatchIn(norm)) {
                matchBank(norm, allowBareNequi = true)?.let { return it }
                if (i + 1 < lines.size) {
                    val nextNorm = NotificationFilter.normalizeForFilter(lines[i + 1])
                    matchBank(nextNorm, allowBareNequi = true)?.let { return it }
                }
            }
        }

        // 2. Check header lines (first 4 lines) skipping destination lines.
        for (i in 0 until minOf(4, lines.size)) {
            if (isDestinationLine[i]) continue
            val norm = NotificationFilter.normalizeForFilter(lines[i])
            matchBank(norm, allowBareNequi = false)?.let { return it }
        }

        // 3. Scan remaining lines, ignoring destination context and bare "nequi".
        for (i in 4 until lines.size) {
            if (isDestinationLine[i]) continue
            val norm = NotificationFilter.normalizeForFilter(lines[i])
            matchBank(norm, allowBareNequi = false)?.let { return it }
        }

        // 4. Strong Nequi receipt signatures only (avoid false positives when "Nequi" is the recipient bank).
        if (NEQUI_SIGNATURE.containsMatchIn(fullNormalized)) {
            return "NEQUI" to "Nequi"
        }

        return "OTHER" to "Banco no identificado"
    }

    private fun matchBank(norm: String, allowBareNequi: Boolean): Pair<String, String>? = when {
        norm.contains("bancolombia") -> "BANCOLOMBIA" to "Bancolombia"
        norm.contains("daviplata") -> "DAVIPLATA" to "Daviplata"
        norm.contains("davivienda") -> "DAVIVIENDA" to "Davivienda"
        norm.contains("caja social") || Regex("""\bbcs\b""").containsMatchIn(norm) ->
            "CAJA_SOCIAL" to "Banco Caja Social"
        Regex("""\bnu\b|nu\s+colombia|cuenta\s+nu|tarjeta\s+nu|nu\.com\.co""").containsMatchIn(norm) ->
            "NU" to "Nu"
        norm.contains("bbva") -> "BBVA" to "BBVA"
        norm.contains("banco de bogota") -> "BANCO_DE_BOGOTA" to "Banco de Bogotá"
        norm.contains("banco de occidente") -> "BANCO_OCCIDENTE" to "Banco de Occidente"
        norm.contains("banco popular") -> "BANCO_POPULAR" to "Banco Popular"
        norm.contains("av villas") -> "AV_VILLAS" to "Banco AV Villas"
        norm.contains("scotiabank") || norm.contains("colpatria") ->
            "SCOTIABANK" to "Scotiabank Colpatria"
        norm.contains("lulo") -> "LULO" to "Lulo Bank"
        norm.contains("falabella") -> "FALABELLA" to "Banco Falabella"
        norm.contains("itau") -> "ITAU" to "Itaú"
        norm.contains("agrario") -> "BANCO_AGRARIO" to "Banco Agrario"
        norm.contains("rappipay") -> "RAPPIPAY" to "RappiPay"
        norm.contains("movii") -> "MOVII" to "Movii"
        norm.contains("dale") -> "DALE" to "dale!"
        norm.contains("uala") -> "UALA" to "Ualá"
        allowBareNequi && norm.contains("nequi") -> "NEQUI" to "Nequi"
        norm.contains("bre-b") || norm.contains("breb") -> "BRE_B" to "Bre-B"
        else -> null
    }

    private fun extractCounterparty(text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (i in lines.indices) {
            val line = lines[i]
            val inline = COUNTERPARTY_INLINE_PATTERN.find(line)?.groupValues?.getOrNull(1)?.trim()
            if (!inline.isNullOrBlank() && !isNoiseCounterparty(inline)) {
                return cleanCounterparty(inline)
            }
            if (COUNTERPARTY_LABEL_ONLY.matches(line) && i + 1 < lines.size) {
                val next = lines[i + 1].trim()
                if (next.isNotBlank() && !isNoiseCounterparty(next)) {
                    return cleanCounterparty(next)
                }
            }
        }
        return null
    }

    private fun isNoiseCounterparty(value: String): Boolean {
        val norm = NotificationFilter.normalizeForFilter(value)
        return norm.length < 3 ||
            norm.startsWith("$") ||
            norm.startsWith("cop") ||
            norm.all { it.isDigit() || it == ' ' || it == '-' || it == '.' } ||
            COUNTERPARTY_NOISE.containsMatchIn(norm)
    }

    private fun cleanCounterparty(value: String): String =
        maskLongDigits(value).take(40)

    private fun detectDirectionAndType(
        normalized: String,
    ): Pair<TransactionDirection?, TransactionType?> {
        val hasRefund = REFUND_CUES.containsMatchIn(normalized)
        val hasInflow = INFLOW_CUES.containsMatchIn(normalized)
        val hasOutflow = OUTFLOW_CUES.containsMatchIn(normalized)

        return when {
            hasRefund -> TransactionDirection.CREDIT to TransactionType.REFUND
            hasInflow && !hasOutflow -> TransactionDirection.CREDIT to TransactionType.INCOME
            hasOutflow && !hasInflow -> TransactionDirection.DEBIT to TransactionType.EXPENSE
            // Common receipt titles ("Comprobante de pago/envío") usually mean outflow.
            RECEIPT_OUTFLOW_HEADER.containsMatchIn(normalized) ->
                TransactionDirection.DEBIT to TransactionType.EXPENSE
            else -> null to null
        }
    }

    private fun extractPrimaryAmountMinor(text: String): Long? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val prioritizedCandidates = mutableListOf<Long>()
        val fallbackCandidates = mutableListOf<Long>()

        for (i in lines.indices) {
            val line = lines[i]
            val normalizedLine = NotificationFilter.normalizeForFilter(line)
            if (IGNORED_AMOUNT_LINE.containsMatchIn(normalizedLine)) continue

            val prevNormalized = if (i > 0) NotificationFilter.normalizeForFilter(lines[i - 1]) else ""
            val prevIsStandalonePriorityLabel =
                prevNormalized.isNotEmpty() &&
                    !AMOUNT_PATTERN.containsMatchIn(lines[i - 1]) &&
                    STANDALONE_PRIORITY_AMOUNT_LABEL.matches(prevNormalized)

            val matches = AMOUNT_PATTERN.findAll(line).toList()
            for (match in matches) {
                val parsed = CopAmountParser.parseToMinor(match.value) ?: continue
                if (parsed <= 0L) continue
                val prefixStart = (match.range.first - 24).coerceAtLeast(0)
                val prefix = NotificationFilter.normalizeForFilter(line.substring(prefixStart, match.range.first))
                if (IGNORED_AMOUNT_CONTEXT_BEFORE.containsMatchIn(prefix)) continue

                if (PRIORITY_AMOUNT_LINE.containsMatchIn(normalizedLine) || prevIsStandalonePriorityLabel) {
                    prioritizedCandidates.add(parsed)
                } else {
                    fallbackCandidates.add(parsed)
                }
            }
        }

        val distinctPriority = prioritizedCandidates.distinct()
        if (distinctPriority.size == 1) {
            return distinctPriority.first()
        }
        if (distinctPriority.size > 1) {
            // Multiple different priority-labelled amounts -> leave null for manual entry.
            return null
        }
        val distinctFallback = fallbackCandidates.distinct()
        return if (distinctFallback.size == 1) distinctFallback.first() else null
    }

    private fun extractReceiptDateUtcMillis(text: String, fallbackUtcMillis: Long): Long {
        if (text.isBlank()) return fallbackUtcMillis
        val normalized = NotificationFilter.normalizeForFilter(text)
        val parsedDate: LocalDate? = parseSpanishTextDate(normalized)
            ?: parseIsoDate(normalized)
            ?: parseSlashDate(normalized)
        if (parsedDate == null) return fallbackUtcMillis

        val parsedTime = parseReceiptTime(normalized)
        val zone = ZoneId.of("America/Bogota")
        val candidateMillis = if (parsedTime != null) {
            parsedDate.atTime(parsedTime).atZone(zone).toInstant().toEpochMilli()
        } else {
            val fallbackLocal = java.time.Instant.ofEpochMilli(fallbackUtcMillis).atZone(zone)
            if (fallbackLocal.toLocalDate() == parsedDate) {
                fallbackUtcMillis
            } else {
                parsedDate.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            }
        }
        val maxAllowedFutureMs = fallbackUtcMillis + 24L * 60L * 60L * 1000L
        return if (candidateMillis in MIN_VALID_RECEIPT_EPOCH_MS..maxAllowedFutureMs) {
            candidateMillis
        } else {
            fallbackUtcMillis
        }
    }

    private fun parseSpanishTextDate(normalized: String): LocalDate? {
        val m = SPANISH_TEXT_DATE_PATTERN.find(normalized) ?: return null
        val day = m.groupValues[1].toIntOrNull() ?: return null
        val monthToken = m.groupValues[2].trim()
        val year = m.groupValues[3].toIntOrNull() ?: return null
        val month = SPANISH_MONTHS[monthToken] ?: SPANISH_MONTHS[monthToken.take(3)] ?: return null
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    private fun parseIsoDate(normalized: String): LocalDate? {
        val m = ISO_DATE_PATTERN.find(normalized) ?: return null
        val year = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        val day = m.groupValues[3].toIntOrNull() ?: return null
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    private fun parseSlashDate(normalized: String): LocalDate? {
        val m = SLASH_DATE_PATTERN.find(normalized) ?: return null
        val day = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        val rawYear = m.groupValues[3].toIntOrNull() ?: return null
        val year = if (rawYear < 100) 2000 + rawYear else rawYear
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    private fun parseReceiptTime(normalized: String): LocalTime? {
        val m = TIME_PATTERN.find(normalized) ?: return null
        var hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: return null
        val meridiem = m.groupValues[3].replace(".", "").replace(" ", "").lowercase()
        if (meridiem == "pm" && hour in 1..11) hour += 12
        if (meridiem == "am" && hour == 12) hour = 0
        return runCatching { LocalTime.of(hour, minute) }.getOrNull()
    }

    private fun extractReference(text: String): String? {
        val match = REFERENCE_PATTERN.find(text) ?: return null
        val value = match.groupValues.getOrNull(1)?.trim()?.trimEnd('.', ',', ';') ?: return null
        return value.takeIf { it.length in 4..32 && it.any { ch -> ch.isLetterOrDigit() } }
    }

    private fun buildRedactedSummary(
        bankLabel: String,
        direction: TransactionDirection?,
        normalized: String,
        rawText: String,
        counterparty: String?,
    ): String {
        val actionLabel = when {
            REFUND_CUES.containsMatchIn(normalized) -> "Devolución"
            direction == TransactionDirection.CREDIT -> "Ingreso recibido"
            normalized.contains("compra") -> "Compra"
            normalized.contains("transferencia") -> "Transferencia"
            normalized.contains("pago") -> "Pago"
            direction == TransactionDirection.DEBIT -> "Envío / Pago"
            else -> "Comprobante"
        }

        val base = when {
            rawText.isBlank() -> "Comprobante en imagen sin texto legible"
            counterparty != null && direction == TransactionDirection.CREDIT ->
                "$actionLabel de $counterparty · $bankLabel"
            counterparty != null && direction == TransactionDirection.DEBIT ->
                "$actionLabel a $counterparty · $bankLabel"
            else -> "$actionLabel · $bankLabel (imagen)"
        }
        return maskLongDigits(base).take(120)
    }

    private fun maskLongDigits(input: String): String =
        LONG_DIGITS.replace(input, "****").replace(Regex("""\s+"""), " ").trim()

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private val LONG_DIGITS = Regex("""\b\d{5,}\b""")
    private val ORIGIN_LINE_CUE = Regex(
        """\b(banco\s+origen|entidad\s+origen|cuenta\s+origen|desde|origen|producto\s+origen)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val DESTINATION_LINE_CUE = Regex(
        """\b(banco\s+destino|entidad\s+destino|cuenta\s+destino|destino|beneficiario|hacia|recibe|destinatario|llave)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val NEQUI_SIGNATURE = Regex(
        """(enviaste\s+plata|¿?cu[aá]nto\??|meta\s+de\s+ahorro|colch[oó]n\s+nequi|bolsillo\s+nequi|nequi\.com\.co|n[uú]mero\s+de\s+tel[eé]fono\s+\d{10}|referencia\s+m\d{6,})""",
        RegexOption.IGNORE_CASE,
    )
    private val COUNTERPARTY_INLINE_PATTERN = Regex(
        """^(?:para|de|enviaste\s+a|recibiste\s+de|pagaste\s+a|destinatario|beneficiario|comercio|establecimiento|nombre)\s*[:\-]?\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val COUNTERPARTY_LABEL_ONLY = Regex(
        """^(?:para|de|enviaste\s+a|recibiste\s+de|pagaste\s+a|destinatario|beneficiario|comercio|establecimiento|¿?a\s+qui[eé]n\??|quien\s+env[ií]a)\s*:?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val COUNTERPARTY_NOISE = Regex(
        """^(fecha|hora|referencia|valor|costo|total|cuanto|numero|cuenta|banco|entidad|ahorros|corriente)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT_PATTERN = Regex(
        """(?:COP\s*|\$\s*)(?:\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,]\d{1,2})?""",
        RegexOption.IGNORE_CASE,
    )
    private val PRIORITY_AMOUNT_LINE = Regex(
        """\b(valor|cuanto|monto|total\s+pagado|total|enviaste|pagaste|recibiste|importe)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val STANDALONE_PRIORITY_AMOUNT_LABEL = Regex(
        """^[¿?]?\s*(?:valor(?:\s+enviado|\s+pagado|\s+de\s+la\s+transaccion)?|cuanto|monto|total(?:\s+pagado)?|importe)\s*[?:]?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val IGNORED_AMOUNT_LINE = Regex(
        """\b(costo|comision|tarifa|iva|gmf|4\s*x\s*1\.?000|impuesto|saldo\s+disponible|nuevo\s+saldo|tu\s+saldo|cupo\s+disponible)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val IGNORED_AMOUNT_CONTEXT_BEFORE = Regex(
        """\b(saldo|disponible|costo|comision|tarifa|iva|gmf|impuesto|cupo|limite)\s*(?:es|actual|total|disponible|:)?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private const val MIN_VALID_RECEIPT_EPOCH_MS = 1_577_836_800_000L // 2020-01-01T00:00:00Z
    private val SPANISH_MONTHS = mapOf(
        "ene" to 1, "enero" to 1,
        "feb" to 2, "febrero" to 2,
        "mar" to 3, "marzo" to 3,
        "abr" to 4, "abril" to 4,
        "may" to 5, "mayo" to 5,
        "jun" to 6, "junio" to 6,
        "jul" to 7, "julio" to 7,
        "ago" to 8, "agosto" to 8,
        "sep" to 9, "sept" to 9, "septiembre" to 9,
        "oct" to 10, "octubre" to 10,
        "nov" to 11, "noviembre" to 11,
        "dic" to 12, "diciembre" to 12,
    )
    private val SPANISH_TEXT_DATE_PATTERN = Regex(
        """\b(\d{1,2})\s+(?:de\s+)?(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|sept|octubre|noviembre|diciembre|ene|feb|mar|abr|may|jun|jul|ago|sep|oct|nov|dic)\.?(?:\s+de|\s+del|,)?\s+(20\d{2})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val ISO_DATE_PATTERN = Regex("""\b(20\d{2})[-/.](0[1-9]|1[0-2])[-/.](0[1-9]|[12]\d|3[01])\b""")
    private val SLASH_DATE_PATTERN = Regex("""\b(0?[1-9]|[12]\d|3[01])[/-](0?[1-9]|1[0-2])[/-](20\d{2}|\d{2})\b""")
    private val TIME_PATTERN = Regex(
        """\b([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?(?:\s*([ap]\.?\s*m\.?))?(?!\d)""",
        RegexOption.IGNORE_CASE,
    )
    private val REFERENCE_PATTERN = Regex(
        """\b(?:ref(?:erencia)?|comprobante(?:\s+no\.?|\s+nro\.?)?|aprobaci[oó]n|transacci[oó]n|c[oó]digo(?:\s+de\s+transacci[oó]n)?|autorizaci[oó]n)\s*(?:#|nro\.?|n[uú]m\.?|:)?\s*([A-Z0-9-]{4,32})""",
        RegexOption.IGNORE_CASE,
    )
    private val OUTFLOW_CUES = Regex(
        """\b(enviaste|pagaste|compra|compraste|pago\s+exitoso|envio\s+exitoso|transferencia\s+exitosa|retiro|debito|debitado|valor\s+enviado)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val RECEIPT_OUTFLOW_HEADER = Regex(
        """\b(comprobante\s+de\s+pago|comprobante\s+de\s+envio|comprobante\s+de\s+transferencia|enviaste)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val INFLOW_CUES = Regex(
        """\b(recibiste|te\s+envio|te\s+enviaron|te\s+pasaron|te\s+transfirio|consignacion|deposito|abono|dinero\s+recibido|pago\s+recibido|rendimientos)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val REFUND_CUES = Regex(
        """\b(devolucion|reembolso|reverso)\b""",
        RegexOption.IGNORE_CASE,
    )
}
