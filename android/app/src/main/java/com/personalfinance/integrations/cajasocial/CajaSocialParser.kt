package com.personalfinance.integrations.cajasocial

import com.personalfinance.integrations.RuleBasedBankNotificationParser
import com.personalfinance.integrations.ValidatedParserRule
import com.personalfinance.notifications.AuthorizedBankRegistry
import com.personalfinance.notifications.BankCode

/**
 * Independent adapter for Banco Caja Social notifications.
 * Shares official package IDs with [AuthorizedBankRegistry].
 * Rule list stays EMPTY until real anonymized device samples are verified.
 */
class CajaSocialParser(
    verifiedPackages: Set<String> = AuthorizedBankRegistry.defaultPackagesForBank(BankCode.CAJA_SOCIAL),
    validatedRules: List<ValidatedParserRule> = emptyList(),
) : RuleBasedBankNotificationParser(
    bankCode = BankCode.CAJA_SOCIAL,
    verifiedPackages = verifiedPackages,
    validatedRules = validatedRules,
)
