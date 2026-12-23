package com.personalfinance.notifications

enum class BankCode(val displayName: String) {
    NEQUI("Nequi"),
    NU("Nu"),
    CAJA_SOCIAL("Banco Caja Social");

    companion object {
        fun fromCode(raw: String): BankCode? =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
    }
}
