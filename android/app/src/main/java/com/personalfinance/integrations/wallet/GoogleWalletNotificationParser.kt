package com.personalfinance.integrations.wallet

import com.personalfinance.domain.deduplication.Sha256Hasher
import com.personalfinance.integrations.CopAmountParser
import com.personalfinance.notifications.AuthorizedBankRegistry
import com.personalfinance.notifications.NotificationFilter
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType

/**
 * Result of evaluating an Android notification posted by Google Wallet.
 *
 * Notice there is intentionally NO auto-confirmed (`Parsed`) branch: because real device
 * notification fixtures from [AuthorizedBankRegistry.GOOGLE_WALLET_PACKAGE] have not yet been
 * verified on hardware ([GoogleWalletNotificationParser.FORMAT_VALIDATED] == `false`), all
 * valid payment detections MUST route to [PendingReview] for explicit user confirmation.
 */
sealed class GoogleWalletParseResult {
    data class PendingReview(
        val reason: String,
        val transactionAtUtcMillis: Long,
        val sourceIdentifier: String,
        val detectedDirection: TransactionDirection = TransactionDirection.DEBIT,
        val detectedType: TransactionType = TransactionType.EXPENSE,
        val detectedAmountMinor: Long,
        val productHint: String = DEFAULT_PRODUCT_HINT,
        val redactedSummary: String,
        val reference: String? = null,
    ) : GoogleWalletParseResult()

    data class Ignored(val reason: String) : GoogleWalletParseResult()

    companion object {
        const val DEFAULT_PRODUCT_HINT = "CREDIT_CARD"
    }
}

/**
 * Strict, privacy-preserving parser for Google Wallet (`com.google.android.apps.walletnfcrel`)
 * contactless/card payment notifications.
 *
 * Validation & safety invariants:
 * - [FORMAT_VALIDATED] is `false` because real device notification fixtures have not been
 *   verified yet. Every valid payment detection emits [GoogleWalletParseResult.PendingReview]
 *   and NEVER auto-confirms into `transactions` or alters account balances automatically.
 * - Rejects non-Wallet packages, group summaries, empty/hidden content, OTP/security codes,
 *   boarding/transit passes, card setup prompts, and marketing promotions before persistence.
 * - Parses COP payment amounts strictly into minor units (centavos) via [CopAmountParser].
 * - Scrubs full card numbers (PANs) and long digit sequences from [GoogleWalletParseResult.PendingReview.redactedSummary].
 */
class GoogleWalletNotificationParser(
    private val walletPackage: String = AuthorizedBankRegistry.GOOGLE_WALLET_PACKAGE,
) {

    fun supports(notification: RawBankNotification): Boolean =
        notification.packageName == walletPackage

    fun parse(raw: RawBankNotification): GoogleWalletParseResult {
        if (!supports(raw)) {
            return GoogleWalletParseResult.Ignored("UNSUPPORTED_PACKAGE")
        }
        if (raw.isGroupSummary) {
            return GoogleWalletParseResult.Ignored("GROUP_SUMMARY")
        }

        val titleText = raw.title.replace(WHITESPACE_PATTERN, " ").trim()
        val bodySegments = buildList {
            if (raw.text.isNotBlank()) add(raw.text)
            raw.textLines.forEach { line ->
                if (line.isNotBlank()) add(line)
            }
            if (!raw.subText.isNullOrBlank()) add(raw.subText)
        }
            .map { it.replace(WHITESPACE_PATTERN, " ").trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        if (titleText.isBlank() && bodySegments.isEmpty()) {
            return GoogleWalletParseResult.Ignored("EMPTY_CONTENT")
        }

        val combinedText = buildList {
            if (titleText.isNotEmpty()) add(titleText)
            addAll(bodySegments)
        }.joinToString("\n")

        val normalized = NotificationFilter.normalizeForFilter(combinedText)

        if (HIDDEN_PREVIEW_PATTERN.containsMatchIn(normalized)) {
            return GoogleWalletParseResult.Ignored("HIDDEN_CONTENT")
        }

        if (NotificationFilter.isSensitiveOtp(normalized) || WALLET_OTP_PATTERN.containsMatchIn(normalized)) {
            return GoogleWalletParseResult.Ignored("SENSITIVE_OTP")
        }

        if (NotificationFilter.isNonFinancial(normalized) || NON_PAYMENT_WALLET_PATTERN.containsMatchIn(normalized)) {
            return GoogleWalletParseResult.Ignored("NON_PAYMENT_PASS_OR_PROMO")
        }

        if (REJECTED_PAYMENT_PATTERN.containsMatchIn(normalized)) {
            return GoogleWalletParseResult.Ignored("REJECTED_OR_FAILED")
        }

        val amountMinor = extractPaymentAmountMinor(combinedText)
            ?: return GoogleWalletParseResult.Ignored("NO_PAYMENT_AMOUNT")

        val last4 = extractCardLast4(combinedText)
        val productHint = if (last4 != null) {
            "CREDIT_CARD •••• $last4"
        } else {
            GoogleWalletParseResult.DEFAULT_PRODUCT_HINT
        }

        val summary = buildRedactedSummary(
            titleText = titleText,
            bodySegments = bodySegments,
            last4 = last4,
        )

        val keyPart = raw.notificationKey?.trim().orEmpty()
        val hashPayload = "${raw.packageName}|$keyPart|${raw.postedAtUtcMillis}|$titleText|" +
            "${bodySegments.joinToString("\n")}|$amountMinor"
        val sourceIdentifier = "gwallet:${Sha256Hasher.sha256Hex(hashPayload)}"

        return GoogleWalletParseResult.PendingReview(
            reason = REASON_GOOGLE_WALLET_REVIEW,
            transactionAtUtcMillis = raw.postedAtUtcMillis,
            sourceIdentifier = sourceIdentifier,
            detectedDirection = TransactionDirection.DEBIT,
            detectedType = TransactionType.EXPENSE,
            detectedAmountMinor = amountMinor,
            productHint = productHint,
            redactedSummary = summary,
            reference = null,
        )
    }

    private fun extractPaymentAmountMinor(content: String): Long? {
        val candidates = mutableListOf<Long>()
        val priorityCandidates = mutableListOf<Long>()

        for (line in content.lines()) {
            val trimmedLine = line.trim()
            if (trimmedLine.isEmpty()) continue
            val normLine = NotificationFilter.normalizeForFilter(trimmedLine)

            val allMatches = sequence {
                PREFIX_AMOUNT_PATTERN.findAll(trimmedLine).forEach { match ->
                    yield(match.range.first to extractNumericToken(match))
                }
                TRAILING_COP_AMOUNT_PATTERN.findAll(trimmedLine).forEach { match ->
                    yield(match.range.first to extractNumericToken(match))
                }
            }.toList()

            for ((startIdx, numericToken) in allMatches) {
                val rawPrefix = trimmedLine.substring((startIdx - 8).coerceAtLeast(0), startIdx)
                if (FOREIGN_CURRENCY_PREFIX.containsMatchIn(rawPrefix)) continue

                val contextPrefix = NotificationFilter.normalizeForFilter(
                    trimmedLine.substring((startIdx - 28).coerceAtLeast(0), startIdx),
                )
                if (BALANCE_CONTEXT_BEFORE.containsMatchIn(contextPrefix)) continue

                val minor = CopAmountParser.parseToMinor("$ $numericToken") ?: continue
                if (minor <= 0L) continue

                candidates.add(minor)
                if (PAYMENT_PRIORITY_CUE.containsMatchIn(normLine)) {
                    priorityCandidates.add(minor)
                }
            }
        }

        val distinctAll = candidates.distinct()
        if (distinctAll.size == 1) return distinctAll.first()
        val distinctPriority = priorityCandidates.distinct()
        if (distinctPriority.size == 1) return distinctPriority.first()
        return null
    }

    private fun extractNumericToken(match: MatchResult): String {
        val intPart = match.groupValues[1]
        val sep = match.groupValues[2]
        val fracPart = match.groupValues[3]
        return if (sep.isNotEmpty() && fracPart.isNotEmpty()) {
            "$intPart$sep$fracPart"
        } else {
            intPart
        }
    }

    private fun extractCardLast4(content: String): String? {
        for (pattern in CARD_LAST4_PATTERNS) {
            val match = pattern.find(content) ?: continue
            val digits = match.groupValues.getOrNull(1)?.trim()
            if (digits != null && digits.length == 4 && digits.all { it.isDigit() }) {
                return digits
            }
        }
        return null
    }

    private fun buildRedactedSummary(
        titleText: String,
        bodySegments: List<String>,
        last4: String?,
    ): String {
        val cleanTitle = scrubSensitiveDigits(titleText)
        val normTitle = NotificationFilter.normalizeForFilter(cleanTitle)
        val isGenericTitle = cleanTitle.isBlank() ||
            GENERIC_WALLET_TITLES.contains(normTitle) ||
            ONLY_AMOUNT_PATTERN.matches(cleanTitle)

        val rawSummary = if (!isGenericTitle) {
            if (last4 != null && !cleanTitle.contains(last4)) {
                "$cleanTitle · •••• $last4"
            } else {
                cleanTitle
            }
        } else {
            val primaryBody = bodySegments
                .map { scrubSensitiveDigits(it) }
                .firstOrNull { it.isNotBlank() && !ONLY_AMOUNT_PATTERN.matches(it) }
            when {
                !primaryBody.isNullOrBlank() -> primaryBody
                last4 != null -> "Pago Google Wallet · •••• $last4"
                else -> "Pago Google Wallet"
            }
        }

        return rawSummary
            .replace(WHITESPACE_PATTERN, " ")
            .trim()
            .ifBlank { "Pago Google Wallet" }
            .take(MAX_SUMMARY_LENGTH)
    }

    private fun scrubSensitiveDigits(input: String): String {
        if (input.isBlank()) return ""
        val withoutGroupedPan = GROUPED_PAN_PATTERN.replace(input, "****")
        return LONG_DIGITS_PATTERN.replace(withoutGroupedPan, "****")
            .replace(WHITESPACE_PATTERN, " ")
            .trim()
    }

    companion object {
        /**
         * Explicitly `false` until real anonymized Google Wallet notification fixtures
         * are captured and verified on a physical Colombian Android device.
         */
        const val FORMAT_VALIDATED: Boolean = false
        const val REASON_GOOGLE_WALLET_REVIEW: String = "GOOGLE_WALLET_REVIEW"
        private const val MAX_SUMMARY_LENGTH = 120

        private val WHITESPACE_PATTERN = Regex("""\s+""")
        private val GROUPED_PAN_PATTERN = Regex("""\b(?:\d{4}[ -]){2,3}\d{3,4}\b""")
        private val LONG_DIGITS_PATTERN = Regex("""\b\d{5,}\b""")

        private val HIDDEN_PREVIEW_PATTERN = Regex(
            """^\s*(contenido\s+oculto|sensitive\s+notification\s+content\s+hidden|notificacion\s+nueva)\s*$""",
            RegexOption.IGNORE_CASE,
        )

        private val WALLET_OTP_PATTERN = Regex(
            """\b(codigo|clave|verificacion|otp|pin|token|autenticacion)\b""",
            RegexOption.IGNORE_CASE,
        )

        private val NON_PAYMENT_WALLET_PATTERN = Regex(
            """\b(pases?|abordaje|vuelos?|transporte|promocion(?:es)?|promo|descuento|agregaste|anadiste|configura(?:r|cion)?|vinculaste|boleto|embarque|lista\s+para\s+usar)\b""",
            RegexOption.IGNORE_CASE,
        )

        private val REJECTED_PAYMENT_PATTERN = Regex(
            """\b(rechazad[oa]|declinad[oa]|fallid[oa]|no\s+se\s+pudo|cancelad[oa])\b""",
            RegexOption.IGNORE_CASE,
        )

        private val PREFIX_AMOUNT_PATTERN = Regex(
            """(?:(?:COP|COL)\s*\$\s*|(?:COP|COL)\s+|\$\s*)(\d{1,3}(?:[.,]\d{3})+|\d+)(?:([.,])(\d{1,2}))?(?!\d)""",
            RegexOption.IGNORE_CASE,
        )

        private val TRAILING_COP_AMOUNT_PATTERN = Regex(
            """(?<![0-9.,$])(\d{1,3}(?:[.,]\d{3})+|\d+)(?:([.,])(\d{1,2}))?\s*COP\b""",
            RegexOption.IGNORE_CASE,
        )

        private val ONLY_AMOUNT_PATTERN = Regex(
            """^\s*(?:(?:COP|COL)\s*\$?\s*|\$\s*)?(?:\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,]\d{1,2})?(?:\s*COP)?\s*$""",
            RegexOption.IGNORE_CASE,
        )

        private val FOREIGN_CURRENCY_PREFIX = Regex(
            """(?:\b(?:USD|EUR|GBP|CAD|AUD|MXN|BRL|US|CA|AU|MX)\s*|\bR)$""",
            RegexOption.IGNORE_CASE,
        )

        private val BALANCE_CONTEXT_BEFORE = Regex(
            """\b(saldo|disponible|nuevo\s+saldo|tu\s+saldo|balance|cupo|deuda|limite)\s*(?:es|actual|total|disponible|:)?\s*$""",
            RegexOption.IGNORE_CASE,
        )

        private val PAYMENT_PRIORITY_CUE = Regex(
            """\b(pagaste|pago|compra|compraste|total|aprobado|transaccion)\b""",
            RegexOption.IGNORE_CASE,
        )

        private val CARD_LAST4_PATTERNS = listOf(
            Regex("""(?:[•*·xX]{2,4})\s*(\d{4})\b"""),
            Regex("""\b(?:terminada\s+en|finalizada\s+en|ending\s+in)\s*[•*·xX]*\s*(\d{4})\b""", RegexOption.IGNORE_CASE),
            Regex("""(?<![0-9.,$])\*(\d{4})\b"""),
        )

        private val GENERIC_WALLET_TITLES = setOf(
            "google wallet",
            "billetera de google",
            "billetera",
            "google pay",
            "g pay",
            "gpay",
            "pago sin contacto",
            "compra realizada",
            "pago realizado",
        )
    }
}
