package com.personalfinance.notifications

import kotlin.math.floor

data class CaptureHealthReport(
    val status: String, // OK | NO_EVENTS_YET | STALE | WARNING | DISCONNECTED
    val daysSinceLastNotification: Int?,
    val batteryGuideTitle: String,
    val batteryGuideSteps: String,
)

/**
 * Pure Kotlin evaluator for capture health and OEM-specific battery optimization guidance.
 */
object CaptureHealthEvaluator {
    const val STALE_THRESHOLD_DAYS = 7

    fun evaluate(
        granted: Boolean,
        connected: Boolean,
        postNotificationsGranted: Boolean,
        ignoringBatteryOptimizations: Boolean,
        hasEnabledBanks: Boolean,
        lastNotificationAtUtcMillis: Long?,
        nowUtcMillis: Long,
        manufacturer: String,
    ): CaptureHealthReport {
        val daysSince = lastNotificationAtUtcMillis?.let { ts ->
            val diff = (nowUtcMillis - ts).coerceAtLeast(0L)
            floor(diff.toDouble() / 86_400_000.0).toInt()
        }

        val status = when {
            !granted -> "DISCONNECTED"
            !connected -> "WARNING"
            !ignoringBatteryOptimizations || !postNotificationsGranted -> "WARNING"
            !hasEnabledBanks -> "OK"
            lastNotificationAtUtcMillis == null -> "NO_EVENTS_YET"
            (daysSince ?: 0) >= STALE_THRESHOLD_DAYS -> "STALE"
            else -> "OK"
        }

        val (title, steps) = batteryGuideFor(manufacturer)
        return CaptureHealthReport(
            status = status,
            daysSinceLastNotification = daysSince,
            batteryGuideTitle = title,
            batteryGuideSteps = steps,
        )
    }

    fun batteryGuideFor(manufacturer: String): Pair<String, String> {
        val m = manufacturer.trim().lowercase()
        return when {
            m.contains("samsung") -> "Samsung (One UI)" to
                "Ajustes → Aplicaciones → Personal Finance → Batería → Sin restricciones. Evita ponerla en suspensión profunda."
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> "Xiaomi / Redmi / POCO" to
                "Ajustes → Aplicaciones → Personal Finance → Ahorro de batería → Sin restricciones y activa Inicio automático."
            m.contains("huawei") || m.contains("honor") -> "Huawei / Honor" to
                "Ajustes → Batería → Inicio de aplicaciones → Personal Finance → Admin. manual (mantener activo en segundo plano)."
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> "OPPO / realme / OnePlus" to
                "Ajustes → Aplicaciones → Personal Finance → Uso de batería → Permitir actividad en segundo plano."
            else -> "Android general" to
                "Ajustes → Aplicaciones → Personal Finance → Batería → Sin restricciones para evitar que Android detenga la captura."
        }
    }
}
