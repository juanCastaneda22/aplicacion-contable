package com.personalfinance.integrations

import com.personalfinance.integrations.nequi.NequiParser
import com.personalfinance.integrations.nu.NuParser
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistedInflowExtractionTest {

    @Test
    fun `extracts Nequi inflow amount, sender, reference and ignores available balance`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Dinero recibido",
            text = "Recibiste \$150.000 de Juan Pérez. Ref: ABC123. Tu saldo disponible es \$950.000",
            postedAtUtcMillis = 1_766_431_800_000L,
            notificationKey = "nequi-in-full-1",
        )

        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals(BankCode.NEQUI, result.bank)
        assertEquals("CONFIRMATION_REQUIRED", result.reason)
        assertEquals(TransactionDirection.CREDIT, result.detectedDirection)
        assertEquals(TransactionType.INCOME, result.detectedType)
        assertEquals(15_000_000L, result.detectedAmountMinor)
        assertEquals("Juan Pérez", result.senderName)
        assertEquals("ABC123", result.reference)
        assertEquals("Ingreso de Juan Pérez", result.redactedSummary)
    }

    @Test
    fun `extracts Nu inflow with productHint and ignores bare phone numbers and references`() {
        val parser = NuParser()
        val raw = RawBankNotification(
            packageName = "com.nu.production",
            title = "Nu",
            text = "Te transfirió María Gómez COP 200.000 a tu cuenta de ahorros. Tel 3001234567 Comprobante: NU987654",
            postedAtUtcMillis = 1_766_431_900_000L,
            notificationKey = "nu-in-full-1",
        )

        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals(BankCode.NU, result.bank)
        assertEquals("CONFIRMATION_REQUIRED", result.reason)
        assertEquals(TransactionDirection.CREDIT, result.detectedDirection)
        assertEquals(TransactionType.INCOME, result.detectedType)
        assertEquals(20_000_000L, result.detectedAmountMinor)
        assertEquals("María Gómez", result.senderName)
        assertEquals("SAVINGS", result.productHint)
        assertEquals("NU987654", result.reference)
    }

    @Test
    fun `allows inflow without sender name without inventing one`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Nequi",
            text = "Recibiste \$80.000 en tu cuenta",
            postedAtUtcMillis = 1_766_432_000_000L,
            notificationKey = "nequi-in-no-sender",
        )

        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals("CONFIRMATION_REQUIRED", result.reason)
        assertEquals(8_000_000L, result.detectedAmountMinor)
        assertNull(result.senderName)
        assertEquals("Ingreso en Nequi", result.redactedSummary)
    }

    @Test
    fun `never confuses phone number or ID with money when currency symbol is missing`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Nequi",
            text = "Recibiste dinero del número 3105551234 comprobante 87654321",
            postedAtUtcMillis = 1_766_432_100_000L,
            notificationKey = "nequi-no-currency",
        )

        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals("MISSING_AMOUNT", result.reason)
        assertNull(result.detectedAmountMinor)
        assertEquals(TransactionDirection.CREDIT, result.detectedDirection)
    }

    @Test
    fun `returns null amount when multiple non-balance monetary values make it ambiguous`() {
        val parser = NuParser()
        val raw = RawBankNotification(
            packageName = "com.nu.production",
            title = "Nu",
            text = "Recibiste \$50.000 y \$100.000 en tu cuenta",
            postedAtUtcMillis = 1_766_432_200_000L,
            notificationKey = "nu-ambiguous-amounts",
        )

        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals("MISSING_AMOUNT", result.reason)
        assertNull(result.detectedAmountMinor)
    }

    @Test
    fun `does not confuse available balance with operation amount when only balance is present`() {
        val parser = NuParser()
        val raw = RawBankNotification(
            packageName = "com.nu.production",
            title = "Nu",
            text = "Recibiste un abono. Saldo disponible \$1.200.000",
            postedAtUtcMillis = 1_766_432_300_000L,
            notificationKey = "nu-only-balance",
        )

        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals("MISSING_AMOUNT", result.reason)
        assertNull(result.detectedAmountMinor)
    }

    @Test
    fun `preserves ambiguous direction as null when inflow and outflow cues coexist`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Nequi",
            text = "Recibiste confirmación del pago realizado por \$45.000",
            postedAtUtcMillis = 1_766_432_400_000L,
            notificationKey = "nequi-ambiguous-dir",
        )

        val result = parser.parse(raw) as ParserResult.PendingReview
        assertNull(result.detectedDirection)
        assertNull(result.detectedType)
        assertTrue(result.detectedAmountMinor == 4_500_000L)
    }

    @Test
    fun `parses anonymized Nequi 1 COP inflow example with leading separator`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Envío",
            text = "PERSONA te envió 1, ¡lo mejor!",
            postedAtUtcMillis = 1_766_432_500_000L,
            notificationKey = "nequi-0008",
        )
        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals(BankCode.NEQUI, result.bank)
        assertEquals("CONFIRMATION_REQUIRED", result.reason)
        assertEquals(TransactionDirection.CREDIT, result.detectedDirection)
        assertEquals(TransactionType.INCOME, result.detectedType)
        assertEquals(100L, result.detectedAmountMinor)
        assertEquals("PERSONA", result.senderName)
        assertEquals("Ingreso de PERSONA", result.redactedSummary)
    }

    @Test
    fun `parses anonymized Nu 2,00 COP inflow example with leading separator`() {
        val parser = NuParser()
        val raw = RawBankNotification(
            packageName = "com.nu.production",
            title = "Nu",
            text = "PERSONA te envió 2,00!",
            postedAtUtcMillis = 1_766_432_600_000L,
            notificationKey = "nu-0048",
        )
        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals(BankCode.NU, result.bank)
        assertEquals("CONFIRMATION_REQUIRED", result.reason)
        assertEquals(TransactionDirection.CREDIT, result.detectedDirection)
        assertEquals(TransactionType.INCOME, result.detectedType)
        assertEquals(200L, result.detectedAmountMinor)
        assertEquals("PERSONA", result.senderName)
        assertEquals("Ingreso de PERSONA", result.redactedSummary)
    }

    @Test
    fun `suggests Nequi outflow without amount even when title says Tu plata llego con exito`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Tu plata llegó con éxito",
            text = "Envío exitoso, la plata ya está en el Nequi destino",
            postedAtUtcMillis = 1_766_432_700_000L,
            notificationKey = "nequi-0050",
        )
        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals(BankCode.NEQUI, result.bank)
        assertEquals("MISSING_AMOUNT", result.reason)
        assertEquals(TransactionDirection.DEBIT, result.detectedDirection)
        assertEquals(TransactionType.EXPENSE, result.detectedType)
        assertNull(result.detectedAmountMinor)
        assertEquals("Envío por Nequi", result.redactedSummary)
    }

    @Test
    fun `ignores rejected and failed transaction attempts`() {
        val parser = NequiParser()
        val rejected = parser.parse(
            RawBankNotification(
                packageName = "com.nequi.MobileApp",
                title = "Compra rechazada",
                text = "Transacción rechazada por fondos insuficientes",
                postedAtUtcMillis = 1_766_432_800_000L,
                notificationKey = "nequi-rej-1",
            ),
        )
        assertTrue(rejected is ParserResult.Ignored)
    }
}
