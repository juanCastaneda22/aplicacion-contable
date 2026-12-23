package com.personalfinance.notifications

import java.text.Normalizer

/**
 * Pure Kotlin sanitizer that turns a raw bank/SMS notification into an anonymized
 * structural template for format validation.
 *
 * Strictly removes personal names, phone numbers, account numbers, monetary amounts,
 * emails, dates, times, and reference codes. Never logs or persists input.
 */
object NotificationSampleObfuscator {

    private val EMAIL_REGEX = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val DATE_REGEX = Regex("""\b\d{1,4}[/-]\d{1,2}[/-]\d{1,4}\b""")
    private val TIME_REGEX = Regex("""\b\d{1,2}:\d{2}(?::\d{2})?\s*(?:[aApP]\.?[mM]\.?)?\b""")
    private val CURRENCY_AMOUNT_REGEX = Regex(
        """(?:\$|COP\s*)\s*\d[\d.,]*|\b\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?\b|\b\d+(?:,\d{2})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val REF_VALUE_REGEX = Regex(
        """\b(ref(?:erencia)?|comprobante|cus|aprobacion|autorizacion|id|folio|operacion|movimiento)\s*[:#]?\s*([A-Za-z0-9-]{4,})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val PHONE_OR_LONG_NUM_REGEX = Regex("""(?:\+?\d[\d\s-]{5,}\d|\b\d{4,}\b)""")
    private val SENDER_NAME_BEFORE_VERB_REGEX = Regex(
        """(^|[|:\-]\s*)([A-ZÁÉÍÓÚÑ][a-záéíóúñü]+(?:\s+[A-ZÁÉÍÓÚÑ][a-záéíóúñü]+){0,3})(\s+te\s+(?:envi[oó]|transfiri[oó]|consign[oó]|abon[oó]|pag[oó]))""",
    )
    private val SENDER_NAME_AFTER_PREP_REGEX = Regex(
        """(\b(?:de|desde|para|a|por|en|comercio|establecimiento|remitente)\s+)([A-ZÁÉÍÓÚÑ][A-Za-záéíóúñü]+(?:\s+[A-ZÁÉÍÓÚÑ][A-Za-záéíóúñü]+){0,3})""",
    )
    private val BARE_AMOUNT_AFTER_VERB_REGEX = Regex(
        """(\b(?:te\s+envi[oó]|te\s+transfiri[oó]|recibiste|enviaste|pagaste|compraste|retiraste|por\s+valor\s+de|por)\s+)(?:<MONTO>|\d[\d.,]*)""",
        RegexOption.IGNORE_CASE,
    )
    private val PROTECTED_WORDS = setOf(
        "nequi", "nu", "banco", "caja", "social", "bcs", "colombia", "cuenta", "ahorros",
        "tarjeta", "credito", "debito", "envio", "pago", "compra", "transferencia", "retiro",
        "deposito", "exitoso", "exitosa", "tu", "plata", "llego", "exito", "destino", "cop",
    )

    fun obfuscate(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text = raw.trim()

        text = EMAIL_REGEX.replace(text, "<EMAIL>")
        text = DATE_REGEX.replace(text, "<FECHA>")
        text = TIME_REGEX.replace(text, "<HORA>")
        text = REF_VALUE_REGEX.replace(text) { m -> "${m.groupValues[1]} <REF>" }
        text = CURRENCY_AMOUNT_REGEX.replace(text) { m ->
            val match = m.value
            val prefix = when {
                match.startsWith("$") -> "$"
                match.startsWith("COP", ignoreCase = true) -> "COP "
                else -> ""
            }
            "${prefix}<MONTO>"
        }
        text = BARE_AMOUNT_AFTER_VERB_REGEX.replace(text) { m -> "${m.groupValues[1]}<MONTO>" }
        text = SENDER_NAME_BEFORE_VERB_REGEX.replace(text) { m ->
            val name = m.groupValues[2]
            if (isProtectedPhrase(name)) m.value else "${m.groupValues[1]}<PERSONA>${m.groupValues[3]}"
        }
        text = SENDER_NAME_AFTER_PREP_REGEX.replace(text) { m ->
            val name = m.groupValues[2]
            if (isProtectedPhrase(name)) m.value else "${m.groupValues[1]}<PERSONA>"
        }
        text = PHONE_OR_LONG_NUM_REGEX.replace(text, "<NUM>")

        return text.replace(Regex("""\s{2,}"""), " ").trim()
    }

    fun isOtpOrSensitive(raw: RawBankNotification): Boolean {
        val combined = listOfNotNull(
            raw.title,
            raw.text,
            raw.subText,
            raw.textLines.joinToString(" "),
        ).joinToString(" ")
        val normalized = Normalizer.normalize(combined, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase()
        return NotificationFilter.isSensitiveOtp(normalized)
    }

    private fun isProtectedPhrase(phrase: String): Boolean {
        val words = phrase.lowercase()
            .let { Normalizer.normalize(it, Normalizer.Form.NFD) }
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
        return words.isEmpty() || words.all { it in PROTECTED_WORDS }
    }
}
