package com.personalfinance.integrations.nequi

import com.personalfinance.integrations.RuleBasedBankNotificationParser
import com.personalfinance.integrations.ValidatedParserRule
import com.personalfinance.notifications.AuthorizedBankRegistry
import com.personalfinance.notifications.BankCode

/**
 * Independent adapter for Nequi notifications.
 * Shares official package IDs with [AuthorizedBankRegistry].
 * Rule list stays EMPTY until real anonymized device samples are verified.
 */
class NequiParser(
    verifiedPackages: Set<String> = AuthorizedBankRegistry.defaultPackagesForBank(BankCode.NEQUI),
    validatedRules: List<ValidatedParserRule> = emptyList(),
) : RuleBasedBankNotificationParser(
    bankCode = BankCode.NEQUI,
    verifiedPackages = verifiedPackages,
    validatedRules = validatedRules,
)
