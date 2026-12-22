package com.personalfinance.notifications

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * Holds ONLY verified Android package -> [BankCode] mappings and user-selected banks.
 *
 * By design, [verifiedPackages] starts EMPTY until real anonymized device samples
 * confirm each bank's official packageName (Fase 1.2). No package names are guessed.
 */
class AuthorizedBankRegistry(
    initialVerifiedPackages: Map<String, BankCode> = emptyMap(),
    private val enabledBanksProvider: () -> Set<BankCode> = { BankCode.entries.toSet() },
) {
    private val verifiedPackages = ConcurrentHashMap<String, BankCode>(initialVerifiedPackages)

    fun resolveBank(packageName: String): BankCode? = verifiedPackages[packageName]

    fun isPackageVerified(packageName: String): Boolean = verifiedPackages.containsKey(packageName)

    fun isBankEnabled(bankCode: BankCode): Boolean = enabledBanksProvider().contains(bankCode)

    fun isBankVerified(bankCode: BankCode): Boolean = verifiedPackages.values.contains(bankCode)

    fun registerVerifiedPackage(packageName: String, bankCode: BankCode) {
        require(packageName.isNotBlank()) { "packageName must not be blank" }
        verifiedPackages[packageName] = bankCode
    }

    fun getVerifiedPackagesSnapshot(): Map<String, BankCode> = verifiedPackages.toMap()

    companion object {
        private const val PREFS_NAME = "personal_finance_prefs"
        private const val KEY_ENABLED_BANKS = "enabled_banks"

        fun loadEnabledBanks(context: Context): Set<BankCode> {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_ENABLED_BANKS)) {
                return BankCode.entries.toSet()
            }
            val stored = prefs.getStringSet(KEY_ENABLED_BANKS, emptySet()) ?: emptySet()
            return stored.mapNotNull { BankCode.fromCode(it) }.toSet()
        }

        fun saveEnabledBanks(context: Context, banks: Set<BankCode>) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putStringSet(KEY_ENABLED_BANKS, banks.map { it.name }.toSet())
                .apply()
        }

        fun createDefault(context: Context): AuthorizedBankRegistry =
            AuthorizedBankRegistry(
                initialVerifiedPackages = emptyMap(),
                enabledBanksProvider = { loadEnabledBanks(context.applicationContext) },
            )
    }
}
