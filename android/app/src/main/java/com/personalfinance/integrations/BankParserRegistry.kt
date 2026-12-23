package com.personalfinance.integrations

import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.RawBankNotification

class BankParserRegistry(
    private val parsers: List<BankNotificationParser>,
) {
    fun findParser(notification: RawBankNotification): BankNotificationParser? =
        parsers.firstOrNull { it.supports(notification) }

    fun findParserByBank(bankCode: BankCode): BankNotificationParser? =
        parsers.firstOrNull { it.bankCode == bankCode }

    fun hasValidatedRules(bankCode: BankCode): Boolean =
        findParserByBank(bankCode)?.hasValidatedRules == true

    fun parse(notification: RawBankNotification): ParserResult {
        val parser = findParser(notification)
            ?: return ParserResult.Ignored("UNSUPPORTED_BANK")
        return parser.parse(notification)
    }

    fun parseForBank(bankCode: BankCode, notification: RawBankNotification): ParserResult {
        val parser = findParserByBank(bankCode)
            ?: return ParserResult.PendingReview(
                bank = bankCode,
                reason = "MISSING_PARSER",
                transactionAtUtcMillis = notification.postedAtUtcMillis,
                sourceIdentifier = notification.notificationKey
                    ?: "${notification.packageName}:${notification.postedAtUtcMillis}",
            )
        return parser.parse(notification)
    }
}
