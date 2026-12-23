package com.personalfinance.notifications

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSampleObfuscatorTest {

    @After
    fun tearDown() {
        SampleCaptureSession.setEnabled(false)
    }

    @Test
    fun `obfuscates names amounts phones references emails and dates while keeping structure`() {
        val raw = "Envío | Juan Pérez te envió $150.000,50 desde 3001234567 ref AB123456 el 23/12/2026 14:35 correo juan@ejemplo.com"
        val clean = NotificationSampleObfuscator.obfuscate(raw)

        assertFalse(clean.contains("Juan Pérez"))
        assertFalse(clean.contains("150.000"))
        assertFalse(clean.contains("3001234567"))
        assertFalse(clean.contains("AB123456"))
        assertFalse(clean.contains("23/12/2026"))
        assertFalse(clean.contains("14:35"))
        assertFalse(clean.contains("juan@ejemplo.com"))

        assertTrue(clean.contains("<PERSONA>"))
        assertTrue(clean.contains("<MONTO>"))
        assertTrue(clean.contains("<NUM>"))
        assertTrue(clean.contains("<REF>"))
        assertTrue(clean.contains("<FECHA>"))
        assertTrue(clean.contains("<HORA>"))
        assertTrue(clean.contains("<EMAIL>"))
    }

    @Test
    fun `preserves bank brand labels in structure`() {
        val clean = NotificationSampleObfuscator.obfuscate("Envío exitoso, la plata ya está en el Nequi destino")
        assertTrue(clean.contains("Nequi"))
    }

    @Test
    fun `session is off by default ignores OTP and clears when disabled`() {
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Envío",
            text = "María Gómez te envió 25000",
            postedAtUtcMillis = 1_000L,
            notificationKey = "k1",
        )
        assertNull(SampleCaptureSession.recordIfEnabled(raw, "BANK_APP", "NEQUI"))
        assertTrue(SampleCaptureSession.snapshot().isEmpty())

        SampleCaptureSession.setEnabled(true)
        val otp = raw.copy(text = "Tu clave dinámica es 123456. No compartas este código.")
        assertNull(SampleCaptureSession.recordIfEnabled(otp, "BANK_APP", "NEQUI"))

        val recorded = SampleCaptureSession.recordIfEnabled(raw, "BANK_APP", "NEQUI")
        assertNotNull(recorded)
        assertFalse(recorded!!.textTemplate.contains("María"))
        assertFalse(recorded.textTemplate.contains("25000"))
        assertEquals(1, SampleCaptureSession.snapshot().size)

        SampleCaptureSession.setEnabled(false)
        assertTrue(SampleCaptureSession.snapshot().isEmpty())
    }
}
