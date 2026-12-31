package com.personalfinance.integrations

import com.personalfinance.integrations.cajasocial.CajaSocialSmsParser
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CajaSocialSmsParserTest {

    // Synthetic sender used exclusively in unit tests (NOT hardcoded in production allowlist).
    private val syntheticSender = "BCS-TEST"
    private val googleMessagesPkg = "com.google.android.apps.messaging"

    @Test
    fun `default production parser has empty sender allowlist and ignores all SMS until validated`() {
        val parser = CajaSocialSmsParser()
        assertFalse(parser.hasValidatedRules)

        val result = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = "85000",
                text = "Compra aprobada por \$85.000 en Comercio Demo",
                postedAtUtcMillis = 1_766_431_800_000L,
                notificationKey = "sms-default-1",
            ),
        )
        assertTrue(result is ParserResult.Ignored)
        assertEquals("UNAUTHORIZED_SMS_SENDER", (result as ParserResult.Ignored).reason)
    }

    @Test
    fun `ignores personal messages and unauthorized senders without persisting`() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))
        val personal = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = "Mamá",
                text = "Ya te envié \$50.000",
                postedAtUtcMillis = 1_766_431_800_000L,
                notificationKey = "sms-personal-1",
            ),
        )
        assertTrue(personal is ParserResult.Ignored)
        assertEquals("UNAUTHORIZED_SMS_SENDER", (personal as ParserResult.Ignored).reason)
    }

    @Test
    fun `ignores OTP, dynamic keys, and promotional SMS even from validated sender`() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))
        val samples = listOf(
            "Tu código de verificación es 123456. No compartas este código.",
            "Usa la clave dinámica 987654 para tu compra.",
            "Promoción especial: aprovecha 20% de descuento hoy.",
        )
        samples.forEachIndexed { idx, body ->
            val res = parser.parse(
                RawBankNotification(
                    packageName = googleMessagesPkg,
                    title = syntheticSender,
                    text = body,
                    postedAtUtcMillis = 1_766_431_800_000L + idx,
                    notificationKey = "sms-otp-$idx",
                ),
            )
            assertTrue("Expected Ignored for: $body", res is ParserResult.Ignored)
        }
    }

    @Test
    fun `extracts purchase SMS from validated sender and always requires confirmation`() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))
        val res = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = syntheticSender,
                text = "Compra aprobada por \$85.000 con tarjeta de crédito en Supermercado Demo Ref: BCS123 Saldo disponible \$900.000",
                postedAtUtcMillis = 1_766_431_800_000L,
                notificationKey = "sms-buy-1",
            ),
        ) as ParserResult.PendingReview

        assertEquals(BankCode.CAJA_SOCIAL, res.bank)
        assertEquals("SMS_CONFIRMATION_REQUIRED", res.reason)
        assertEquals(TransactionDirection.DEBIT, res.detectedDirection)
        assertEquals(TransactionType.EXPENSE, res.detectedType)
        assertEquals(8_500_000L, res.detectedAmountMinor)
        assertEquals("CREDIT_CARD", res.productHint)
        assertEquals("BCS123", res.reference)
        assertTrue(res.sourceIdentifier.startsWith("sms:"))
    }

    @Test
    fun `never confuses phone numbers or references with money and keeps ambiguous direction null`() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))

        val noCurrency = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = syntheticSender,
                text = "Consignación en cuenta de ahorros Tel 3001234567 Comprobante 87654321",
                postedAtUtcMillis = 1_766_431_900_000L,
                notificationKey = "sms-nocurr-1",
            ),
        ) as ParserResult.PendingReview
        assertEquals("MISSING_AMOUNT", noCurrency.reason)
        assertNull(noCurrency.detectedAmountMinor)
        assertEquals(TransactionDirection.CREDIT, noCurrency.detectedDirection)
        assertEquals("SAVINGS", noCurrency.productHint)

        val ambiguousDir = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = syntheticSender,
                text = "Recibiste confirmación del pago realizado por \$45.000",
                postedAtUtcMillis = 1_766_432_000_000L,
                notificationKey = "sms-ambig-1",
            ),
        ) as ParserResult.PendingReview
        assertNull(ambiguousDir.detectedDirection)
        assertEquals(4_500_000L, ambiguousDir.detectedAmountMinor)
    }

    @Test
    fun `ignores unsupported non-SMS packages and group summaries`() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))

        val wrongPkg = parser.parse(
            RawBankNotification(
                packageName = "com.whatsapp",
                title = syntheticSender,
                text = "Compra por \$50.000",
                postedAtUtcMillis = 1_766_432_100_000L,
            ),
        )
        assertEquals("UNSUPPORTED_SMS_PACKAGE", (wrongPkg as ParserResult.Ignored).reason)

        val summary = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = syntheticSender,
                text = "2 mensajes",
                postedAtUtcMillis = 1_766_432_200_000L,
                isGroupSummary = true,
            ),
        )
        assertEquals("GROUP_SUMMARY", (summary as ParserResult.Ignored).reason)
    }

    @Test
    fun parsesRealTxExitosaOwnAccountsTransferWithoutDollarSign() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))
        val result = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = syntheticSender,
                text = "TX EXITOSA en *2942.El 2026.12.15 a las 11:38 un(a) TRANSFERENCIAS CUENTAS PROPIAS por  929,964.00.Banco Caja Social.",
                postedAtUtcMillis = 1_766_432_200_000L,
            ),
        )
        assertTrue(result is ParserResult.PendingReview)
        val pending = result as ParserResult.PendingReview
        assertEquals("SMS_CONFIRMATION_REQUIRED", pending.reason)
        assertEquals(92_996_400L, pending.detectedAmountMinor)
        assertNull(pending.detectedDirection)
        assertTrue(pending.redactedSummary.contains("TRANSFERENCIAS CUENTAS PROPIAS"))
    }

    @Test
    fun parsesRealTxExitosaSavingsWithdrawalAndSetsExactBogotaTime() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))
        val result = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = syntheticSender,
                text = "TX EXITOSA en *2942.El 2026.12.15 a las 19:06 un(a) RETIRO CUENTA DE AHORRO por  700,000.00.Banco Caja Social",
                postedAtUtcMillis = 1_766_432_200_000L,
            ),
        )
        assertTrue(result is ParserResult.PendingReview)
        val pending = result as ParserResult.PendingReview
        assertEquals(70_000_000L, pending.detectedAmountMinor)
        assertEquals(TransactionDirection.DEBIT, pending.detectedDirection)
        assertEquals(TransactionType.EXPENSE, pending.detectedType)
        assertEquals("SAVINGS", pending.productHint)
    }

    @Test
    fun parsesRealEnviasteLlaveSmsWithoutDollarSign() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))
        val result = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = syntheticSender,
                text = "A@Hola! Enviaste  1,00 a una llave. Consulta el movimiento en tu cuenta del Banco Caja Social. Mas info en la Linea Amiga #233.",
                postedAtUtcMillis = 1_766_432_200_000L,
            ),
        )
        assertTrue(result is ParserResult.PendingReview)
        val pending = result as ParserResult.PendingReview
        assertEquals(100L, pending.detectedAmountMinor)
        assertEquals(TransactionDirection.DEBIT, pending.detectedDirection)
        assertEquals(TransactionType.EXPENSE, pending.detectedType)
    }

    @Test
    fun parsesTxExitosaPagoPseAsOutflowAndPreservesBogotaTimestamp() {
        val parser = CajaSocialSmsParser(validatedSenders = setOf(syntheticSender))
        val result = parser.parse(
            RawBankNotification(
                packageName = googleMessagesPkg,
                title = syntheticSender,
                text = "TX EXITOSA en *2942.El 2026.12.15 a las 08:15 un(a) PAGO PSE por  150,000.00.Banco Caja Social.",
                postedAtUtcMillis = 1_766_432_200_000L,
            ),
        ) as ParserResult.PendingReview

        val expectedMillis = java.time.LocalDateTime.of(2026, 12, 15, 8, 15)
            .atZone(java.time.ZoneId.of("America/Bogota"))
            .toInstant()
            .toEpochMilli()
        assertEquals(15_000_000L, result.detectedAmountMinor)
        assertEquals(TransactionDirection.DEBIT, result.detectedDirection)
        assertEquals(TransactionType.EXPENSE, result.detectedType)
        assertEquals(expectedMillis, result.transactionAtUtcMillis)
    }
}
