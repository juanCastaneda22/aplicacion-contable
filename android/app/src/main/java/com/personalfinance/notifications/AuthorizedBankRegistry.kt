package com.personalfinance.notifications

import android.content.Context
import android.content.pm.PackageManager
import java.util.concurrent.ConcurrentHashMap

/**
 * Single source of truth for verified Android package -> [BankCode] mappings
 * and user-selected banks, shared between [NotificationFilter] and bank parsers.
 *
 * The no-arg constructor starts empty for isolated unit tests.
 * [createDefault] loads the official Google Play package IDs documented in
 * AUDITORIA_FLUJO_DISENO_Y_NOTIFICACIONES.md (section 3.1).
 */
class AuthorizedBankRegistry(
    initialVerifiedPackages: Map<String, BankCode> = emptyMap(),
    private val enabledBanksProvider: () -> Set<BankCode> = { BankCode.entries.toSet() },
    private val installedPackageChecker: (String) -> Boolean = { false },
) {
    private val verifiedPackages = ConcurrentHashMap<String, BankCode>(initialVerifiedPackages)

    fun resolveBank(packageName: String): BankCode? = verifiedPackages[packageName]

    fun isPackageVerified(packageName: String): Boolean = verifiedPackages.containsKey(packageName)

    fun isBankEnabled(bankCode: BankCode): Boolean = enabledBanksProvider().contains(bankCode)

    fun isBankVerified(bankCode: BankCode): Boolean = verifiedPackages.values.contains(bankCode)

    fun packagesForBank(bankCode: BankCode): Set<String> =
        verifiedPackages.entries.filter { it.value == bankCode }.map { it.key }.toSet()

    fun isBankAppInstalled(bankCode: BankCode): Boolean =
        packagesForBank(bankCode).any { installedPackageChecker(it) }

    fun registerVerifiedPackage(packageName: String, bankCode: BankCode) {
        require(packageName.isNotBlank()) { "packageName must not be blank" }
        verifiedPackages[packageName] = bankCode
    }

    fun getVerifiedPackagesSnapshot(): Map<String, BankCode> = verifiedPackages.toMap()

    companion object {
        private const val PREFS_NAME = "personal_finance_prefs"
        private const val KEY_ENABLED_BANKS = "enabled_banks"

        /**
         * Official Google Play package IDs verified against public Play Store listings:
         * - Nequi: com.nequi.MobileApp
         * - Nu Colombia: com.nu.production
         * - Banco Caja Social: com.bcs.retail
         *
         * Note: Having an official package registered does NOT validate notification formats.
         */
        val DEFAULT_OFFICIAL_PACKAGES: Map<String, BankCode> = mapOf(
            "com.nequi.MobileApp" to BankCode.NEQUI,
            "com.nu.production" to BankCode.NU,
            "com.bcs.retail" to BankCode.CAJA_SOCIAL,
        )

        fun defaultPackagesForBank(bankCode: BankCode): Set<String> =
            DEFAULT_OFFICIAL_PACKAGES.entries
                .filter { it.value == bankCode }
                .map { it.key }
                .toSet()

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

        fun isPackageInstalled(context: Context, packageName: String): Boolean =
            runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
                true
            }.getOrElse {
                it !is PackageManager.NameNotFoundException
            }

        fun createDefault(context: Context): AuthorizedBankRegistry {
            val appContext = context.applicationContext
            return AuthorizedBankRegistry(
                initialVerifiedPackages = DEFAULT_OFFICIAL_PACKAGES,
                enabledBanksProvider = { loadEnabledBanks(appContext) },
                installedPackageChecker = { pkg -> isPackageInstalled(appContext, pkg) },
            )
        }
    }
}
