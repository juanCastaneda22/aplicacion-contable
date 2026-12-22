package com.personalfinance.integrations

import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType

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

    fun supports(notification: RawBankNotification): Boolean

    fun parse(notification: RawBankNotification): ParserResult
}

abstract class RuleBasedBankNotificationParser(
    override val bankCode: BankCode,
    private val verifiedPackages: Set<String>,
    private val validatedRules: List<ValidatedParserRule>,
) : BankNotificationParser {

    override fun supports(notification: RawBankNotification): Boolean =
        verifiedPackages.contains(notification.packageName)

    override fun parse(notification: RawBankNotification): ParserResult {
        val sourceId = notification.notificationKey
            ?: "${notification.packageName}:${notification.postedAtUtcMillis}"
        val content = listOf(notification.title, notification.text)
            .filter { it.isNotBlank() }
            .joinToString(" | ")
            .trim()

        if (content.isBlank()) {
            return ParserResult.Ignored("EMPTY_CONTENT")
        }

        if (validatedRules.isEmpty()) {
            return ParserResult.PendingReview(
                bank = bankCode,
                reason = "UNVALIDATED_FORMAT",
                transactionAtUtcMillis = notification.postedAtUtcMillis,
                sourceIdentifier = sourceId,
            )
        }

        for (rule in validatedRules) {
            val match = rule.regex.find(content) ?: continue
            val rawAmount = match.groups[rule.amountGroup]?.value ?: continue
            val amountMinor = CopAmountParser.parseToMinor(rawAmount)
                ?: return ParserResult.PendingReview(
                    bank = bankCode,
                    reason = "INVALID_AMOUNT",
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

        return ParserResult.PendingReview(
            bank = bankCode,
            reason = "UNMATCHED_FORMAT",
            transactionAtUtcMillis = notification.postedAtUtcMillis,
            sourceIdentifier = sourceId,
        )
    }
}
