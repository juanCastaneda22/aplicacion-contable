package com.personalfinance.integrations.nequi

import com.personalfinance.integrations.RuleBasedBankNotificationParser
import com.personalfinance.integrations.ValidatedParserRule
import com.personalfinance.notifications.BankCode

/**
 * Independent adapter for Nequi notifications.
 * Default package set and rule list stay EMPTY until real anonymized samples are verified.
 */
class NequiParser(
    verifiedPackages: Set<String> = emptySet(),
    validatedRules: List<ValidatedParserRule> = emptyList(),
) : RuleBasedBankNotificationParser(
    bankCode = BankCode.NEQUI,
    verifiedPackages = verifiedPackages,
    validatedRules = validatedRules,
)
