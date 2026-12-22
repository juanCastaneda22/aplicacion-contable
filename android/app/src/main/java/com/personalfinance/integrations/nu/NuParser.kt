package com.personalfinance.integrations.nu

import com.personalfinance.integrations.RuleBasedBankNotificationParser
import com.personalfinance.integrations.ValidatedParserRule
import com.personalfinance.notifications.BankCode

/**
 * Independent adapter for Nu notifications.
 * Default package set and rule list stay EMPTY until real anonymized samples are verified.
 */
class NuParser(
    verifiedPackages: Set<String> = emptySet(),
    validatedRules: List<ValidatedParserRule> = emptyList(),
) : RuleBasedBankNotificationParser(
    bankCode = BankCode.NU,
    verifiedPackages = verifiedPackages,
    validatedRules = validatedRules,
)
