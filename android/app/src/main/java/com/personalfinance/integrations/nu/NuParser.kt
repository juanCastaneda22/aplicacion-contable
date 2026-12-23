package com.personalfinance.integrations.nu

import com.personalfinance.integrations.RuleBasedBankNotificationParser
import com.personalfinance.integrations.ValidatedParserRule
import com.personalfinance.notifications.AuthorizedBankRegistry
import com.personalfinance.notifications.BankCode

/**
 * Independent adapter for Nu Colombia notifications.
 * Shares official package IDs with [AuthorizedBankRegistry].
 * Rule list stays EMPTY until real anonymized device samples are verified.
 */
class NuParser(
    verifiedPackages: Set<String> = AuthorizedBankRegistry.defaultPackagesForBank(BankCode.NU),
    validatedRules: List<ValidatedParserRule> = emptyList(),
) : RuleBasedBankNotificationParser(
    bankCode = BankCode.NU,
    verifiedPackages = verifiedPackages,
    validatedRules = validatedRules,
)
