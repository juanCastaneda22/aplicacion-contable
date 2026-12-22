package com.personalfinance.integrations

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Parses Colombian Peso (COP) textual amounts into positive integer centavos (Long).
 * Uses BigDecimal solely as an intermediate decimal parser (never Float/Double).
 * Returns null if the text cannot be safely interpreted as a positive amount.
 */
object CopAmountParser {
    private val AMOUNT_TOKEN = Regex("""(?:COP\s*|\$\s*)?(\d{1,3}(?:[.,]\d{3})+|\d+)(?:([.,])(\d{1,2}))?""")

    fun parseToMinor(raw: String): Long? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null

        val match = AMOUNT_TOKEN.find(cleaned) ?: return null
        val integerPart = match.groupValues[1]
        val sep = match.groupValues[2]
        val fracPart = match.groupValues[3]

        // Distinguish decimal vs thousands when only one group of 3 digits follows a separator.
        val normalizedNumber = when {
            sep.isNotEmpty() && fracPart.isNotEmpty() -> {
                val strippedInt = integerPart.replace(".", "").replace(",", "")
                "$strippedInt.$fracPart"
            }
            integerPart.contains('.') && integerPart.contains(',') -> {
                val lastComma = integerPart.lastIndexOf(',')
                val lastDot = integerPart.lastIndexOf('.')
                if (lastComma > lastDot) {
                    integerPart.replace(".", "").replace(",", ".")
                } else {
                    integerPart.replace(",", "")
                }
            }
            Regex("""^\d{1,3}(\.\d{3})+$""").matches(integerPart) -> integerPart.replace(".", "")
            Regex("""^\d{1,3}(,\d{3})+$""").matches(integerPart) -> integerPart.replace(",", "")
            else -> integerPart.replace(",", ".")
        }

        return runCatching {
            val decimal = BigDecimal(normalizedNumber)
            val minor = decimal.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).longValueExact()
            if (minor > 0L) minor else null
        }.getOrNull()
    }
}
