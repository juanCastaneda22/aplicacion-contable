package com.personalfinance.notifications

import android.content.Context

data class BankNotificationDiagnostics(
    val bankCode: BankCode,
    val receivedCount: Int = 0,
    val processedCount: Int = 0,
    val pendingCount: Int = 0,
    val ignoredCount: Int = 0,
    val lastOutcome: String? = null,
    val lastReason: String? = null,
    val lastEventAtUtcMillis: Long? = null,
)

/**
 * Stores strictly sanitized notification processing metadata per bank in SharedPreferences.
 * Never persists notification titles, bodies, amounts, accounts, or references.
 */
class NotificationDiagnosticsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun recordEvent(
        bankCode: BankCode,
        outcome: ProcessingOutcome,
        reason: String?,
        timestampUtcMillis: Long,
    ) {
        val prefix = bankCode.name
        val received = prefs.getInt("${prefix}_received", 0) + 1
        val editor = prefs.edit()
            .putInt("${prefix}_received", received)
            .putString("${prefix}_last_outcome", outcome.name)
            .putLong("${prefix}_last_event_at", timestampUtcMillis)

        val prevAny = prefs.getLong(KEY_LAST_ANY_EVENT_AT, -1L)
        if (timestampUtcMillis > prevAny) {
            editor.putLong(KEY_LAST_ANY_EVENT_AT, timestampUtcMillis)
        }

        if (reason != null) {
            editor.putString("${prefix}_last_reason", reason)
        } else {
            editor.remove("${prefix}_last_reason")
        }

        when (outcome) {
            ProcessingOutcome.PROCESSED ->
                editor.putInt("${prefix}_processed", prefs.getInt("${prefix}_processed", 0) + 1)
            ProcessingOutcome.PENDING_REVIEW ->
                editor.putInt("${prefix}_pending", prefs.getInt("${prefix}_pending", 0) + 1)
            ProcessingOutcome.IGNORED ->
                editor.putInt("${prefix}_ignored", prefs.getInt("${prefix}_ignored", 0) + 1)
        }
        editor.apply()
    }

    @Synchronized
    fun readForBank(bankCode: BankCode): BankNotificationDiagnostics {
        val prefix = bankCode.name
        val lastAt = prefs.getLong("${prefix}_last_event_at", -1L)
        return BankNotificationDiagnostics(
            bankCode = bankCode,
            receivedCount = prefs.getInt("${prefix}_received", 0),
            processedCount = prefs.getInt("${prefix}_processed", 0),
            pendingCount = prefs.getInt("${prefix}_pending", 0),
            ignoredCount = prefs.getInt("${prefix}_ignored", 0),
            lastOutcome = prefs.getString("${prefix}_last_outcome", null),
            lastReason = prefs.getString("${prefix}_last_reason", null),
            lastEventAtUtcMillis = if (lastAt > 0L) lastAt else null,
        )
    }

    @Synchronized
    fun readLastAnyEventAtUtcMillis(): Long? {
        val lastAt = prefs.getLong(KEY_LAST_ANY_EVENT_AT, -1L)
        return if (lastAt > 0L) lastAt else null
    }

    companion object {
        private const val PREFS_NAME = "personal_finance_notif_diagnostics"
        private const val KEY_LAST_ANY_EVENT_AT = "global_last_event_at"
    }
}
