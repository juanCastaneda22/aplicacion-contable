package com.personalfinance.notifications

import java.text.Normalizer

sealed class FilterDecision {
    data class Accepted(val bankCode: BankCode) : FilterDecision()
    data object IgnoredUnauthorizedPackage : FilterDecision()
    data object IgnoredDisabledBank : FilterDecision()
    data object IgnoredGroupSummary : FilterDecision()
    data object IgnoredEmptyContent : FilterDecision()
    data object IgnoredSensitiveOtp : FilterDecision()
    data object IgnoredNonFinancial : FilterDecision()
}

/**
 * Pure Kotlin filter applied strictly BEFORE any persistence or parser invocation.
 * Discards non-bank apps, disabled banks, group summaries, OTP/verification codes,
 * security alerts, and promotional/marketing messages.
 */
class NotificationFilter(
    private val registry: AuthorizedBankRegistry,
) {
    fun evaluate(notification: RawBankNotification): FilterDecision {
        val bankCode = registry.resolveBank(notification.packageName)
            ?: return FilterDecision.IgnoredUnauthorizedPackage

        if (!registry.isBankEnabled(bankCode)) {
            return FilterDecision.IgnoredDisabledBank
        }

        if (notification.isGroupSummary) {
            return FilterDecision.IgnoredGroupSummary
        }

        val bodyText = notification.text.takeIf { it.isNotBlank() }
            ?: notification.textLines.firstOrNull { it.isNotBlank() }

        val combined = listOfNotNull(notification.title, bodyText, notification.subText)
            .joinToString(" ")
            .trim()

        if (combined.isBlank()) {
            return FilterDecision.IgnoredEmptyContent
        }

        val normalized = normalize(combined)

        if (isSensitiveOtp(normalized)) {
            return FilterDecision.IgnoredSensitiveOtp
        }

        if (isNonFinancial(normalized)) {
            return FilterDecision.IgnoredNonFinancial
        }

        return FilterDecision.Accepted(bankCode)
    }

    private fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return DIACRITICS_PATTERN.replace(decomposed, "").lowercase()
    }

    companion object {
        private val DIACRITICS_PATTERN = Regex("\\p{InCombiningDiacriticalMarks}+")

        fun normalizeForFilter(input: String): String {
            val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
            return DIACRITICS_PATTERN.replace(decomposed, "").lowercase()
        }

        fun isSensitiveOtp(normalizedText: String): Boolean =
            OTP_PATTERN.containsMatchIn(normalizedText)

        fun isNonFinancial(normalizedText: String): Boolean =
            NON_FINANCIAL_PATTERN.containsMatchIn(normalizedText)

        private val OTP_PATTERN = Regex(
            pattern = """\b(otp|token|pin|clave\s+dinamica|codigo\s+de\s+verificacion|codigo\s+de\s+seguridad|codigo\s+temporal|codigo\s+unico|verification\s+code|security\s+code|clave\s+temporal|no\s+compartas\s+este\s+codigo|usa\s+el\s+codigo)\b""",
            option = RegexOption.IGNORE_CASE,
        )

        private val NON_FINANCIAL_PATTERN = Regex(
            pattern = """\b(promocion|promo|descuento|oferta\s+especial|cashback\s+exclusivo|invita\s+a\s+tus\s+amigos|inicio\s+de\s+sesion|nuevo\s+dispositivo|cambio\s+de\s+contrasena|cambio\s+de\s+clave|actualiza\s+tu\s+app|encuesta|calificanos|alerta\s+de\s+seguridad|bloqueo\s+preventivo|solicitud\s+de\s+cambio\s+de\s+pin|publicidad|beneficio\s+exclusivo|creditos?\s+preaprobados?)\b""",
            option = RegexOption.IGNORE_CASE,
        )
    }
}
