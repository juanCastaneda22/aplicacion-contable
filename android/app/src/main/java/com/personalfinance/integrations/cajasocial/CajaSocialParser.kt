package com.personalfinance.integrations.cajasocial

import com.personalfinance.integrations.RuleBasedBankNotificationParser
import com.personalfinance.integrations.ValidatedParserRule
import com.personalfinance.notifications.BankCode

/**
 * Independent adapter for Banco Caja Social notifications.
 * Default package set and rule list stay EMPTY until real anonymized samples are verified.
 */
class CajaSocialParser(
    verifiedPackages: Set<String> = emptySet(),
    validatedRules: List<ValidatedParserRule> = emptyList(),
) : RuleBasedBankNotificationParser(
    bankCode = BankCode.CAJA_SOCIAL,
    verifiedPackages = verifiedPackages,
    validatedRules = validatedRules,
)
