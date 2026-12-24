package com.personalfinance.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureHealthEvaluatorTest {

    @Test
    fun `reports DISCONNECTED when notification access is not granted`() {
        val report = CaptureHealthEvaluator.evaluate(
            granted = false,
            connected = false,
            postNotificationsGranted = true,
            ignoringBatteryOptimizations = true,
            hasEnabledBanks = true,
            lastNotificationAtUtcMillis = null,
            nowUtcMillis = 100_000_000L,
            manufacturer = "samsung",
        )
        assertEquals("DISCONNECTED", report.status)
        assertTrue(report.batteryGuideTitle.contains("Samsung"))
        assertNull(report.daysSinceLastNotification)
    }

    @Test
    fun `reports WARNING when battery optimization restricts app`() {
        val report = CaptureHealthEvaluator.evaluate(
            granted = true,
            connected = true,
            postNotificationsGranted = true,
            ignoringBatteryOptimizations = false,
            hasEnabledBanks = true,
            lastNotificationAtUtcMillis = 90_000_000L,
            nowUtcMillis = 100_000_000L,
            manufacturer = "Xiaomi",
        )
        assertEquals("WARNING", report.status)
        assertTrue(report.batteryGuideSteps.contains("Inicio automático"))
    }

    @Test
    fun `reports STALE when enabled banks have no notification for 7 or more days`() {
        val now = 20L * 86_400_000L
        val eightDaysAgo = now - 8L * 86_400_000L
        val report = CaptureHealthEvaluator.evaluate(
            granted = true,
            connected = true,
            postNotificationsGranted = true,
            ignoringBatteryOptimizations = true,
            hasEnabledBanks = true,
            lastNotificationAtUtcMillis = eightDaysAgo,
            nowUtcMillis = now,
            manufacturer = "Google",
        )
        assertEquals("STALE", report.status)
        assertEquals(8, report.daysSinceLastNotification)
    }

    @Test
    fun `reports NO_EVENTS_YET and OK accurately`() {
        val now = 20L * 86_400_000L
        val none = CaptureHealthEvaluator.evaluate(
            granted = true,
            connected = true,
            postNotificationsGranted = true,
            ignoringBatteryOptimizations = true,
            hasEnabledBanks = true,
            lastNotificationAtUtcMillis = null,
            nowUtcMillis = now,
            manufacturer = "Motorola",
        )
        assertEquals("NO_EVENTS_YET", none.status)

        val ok = CaptureHealthEvaluator.evaluate(
            granted = true,
            connected = true,
            postNotificationsGranted = true,
            ignoringBatteryOptimizations = true,
            hasEnabledBanks = true,
            lastNotificationAtUtcMillis = now - 3_600_000L,
            nowUtcMillis = now,
            manufacturer = "Motorola",
        )
        assertEquals("OK", ok.status)
        assertEquals(0, ok.daysSinceLastNotification)
    }
}
