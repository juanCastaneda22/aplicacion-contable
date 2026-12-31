package com.personalfinance.integrations.receipt

import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptTextParserTest {

    @Test
    fun parsesNequiSentReceiptAndIgnoresZeroCost() {
        val text = """
            ¡Listo! Enviaste plata
            Nequi
            ¿Cuánto?
            $ 45.000,00
            Costo $ 0
            Número de teléfono 3001234567
            Referencia M12345678
            Fecha 23 de diciembre de 2026
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_700_000_000_000L)

        assertEquals("NEQUI", result.bankCode)
        assertEquals("Nequi", result.bankLabel)
        assertEquals(TransactionDirection.DEBIT, result.detectedDirection)
        assertEquals(TransactionType.EXPENSE, result.detectedType)
        assertEquals(4_500_000L, result.detectedAmountMinor)
        assertEquals("M12345678", result.reference)
        assertEquals("RECEIPT_IMAGE_REVIEW", result.reason)
        assertFalse(result.redactedSummary.contains("3001234567"))
    }

    @Test
    fun parsesBancolombiaTransferReceiptAsOtherSupportedBank() {
        val text = """
            Bancolombia
            Comprobante de transferencia exitosa
            Valor: $120.500
            Costo de la transacción: $ 0
            Comprobante No. ABC987654
            Saldo disponible: $ 2.500.000
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_700_000_000_000L)

        assertEquals("BANCOLOMBIA", result.bankCode)
        assertEquals(TransactionDirection.DEBIT, result.detectedDirection)
        assertEquals(12_050_000L, result.detectedAmountMinor)
        assertEquals("ABC987654", result.reference)
        assertEquals("RECEIPT_IMAGE_REVIEW", result.reason)
    }

    @Test
    fun parsesNuIncomingReceipt() {
        val text = """
            Nu Colombia
            Recibiste una transferencia
            Total $ 250.000
            Aprobación: NU445566
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_700_000_000_000L)

        assertEquals("NU", result.bankCode)
        assertEquals(TransactionDirection.CREDIT, result.detectedDirection)
        assertEquals(TransactionType.INCOME, result.detectedType)
        assertEquals(25_000_000L, result.detectedAmountMinor)
        assertEquals("NU445566", result.reference)
    }

    @Test
    fun parsesUnknownBankWithoutInventingFields() {
        val text = """
            Comprobante de pago
            Referencia 99887766
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_700_000_000_000L)

        assertEquals("OTHER", result.bankCode)
        assertEquals("MISSING_AMOUNT", result.reason)
        assertNull(result.detectedAmountMinor)
        assertEquals("99887766", result.reference)
        assertNotNull(result.contentHash)
    }

    @Test
    fun producesDeterministicContentHashForDeduplication() {
        val text = """
            Nequi
            Enviaste $ 10.000
            Referencia M998877
        """.trimIndent()

        val first = ReceiptTextParser.parse(text, 1_700_000_000_000L)
        val second = ReceiptTextParser.parse(text, 1_700_000_500_000L)

        assertEquals(first.contentHash, second.contentHash)
        assertTrue(first.contentHash.length == 64)
    }

    @Test
    fun handlesEmptyOcrTextGracefully() {
        val result = ReceiptTextParser.parse("", 1_700_000_000_000L)

        assertEquals("OTHER", result.bankCode)
        assertNull(result.detectedAmountMinor)
        assertNull(result.detectedDirection)
        assertEquals("RECEIPT_IMAGE_REVIEW", result.reason)
        assertTrue(result.redactedSummary.contains("sin texto legible"))
    }

    @Test
    fun doesNotMistakeDestinationNequiForOriginBank() {
        val text = """
            Banco Caja Social
            Comprobante de transferencia exitosa
            Valor: $ 80.000
            Banco destino: Nequi
            Para: Juan Perez
            Referencia 11223344
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_700_000_000_000L)

        assertEquals("CAJA_SOCIAL", result.bankCode)
        assertEquals("Banco Caja Social", result.bankLabel)
        assertEquals(8_000_000L, result.detectedAmountMinor)
        assertTrue(result.redactedSummary.contains("Juan Perez"))
    }

    @Test
    fun doesNotAssumeNequiWhenBankLogoMissingAndNequiIsOnNextLineAfterDestination() {
        val text = """
            Transferencia exitosa
            Valor: $ 30.000
            Entidad destino
            Nequi
            Número de destino 3009998877
            Comprobante 55443322
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_700_000_000_000L)

        assertEquals("OTHER", result.bankCode)
        assertEquals(3_000_000L, result.detectedAmountMinor)
        assertEquals("55443322", result.reference)
    }

    @Test
    fun detectsOriginBankExplicitlyOverDestinationNequi() {
        val text = """
            Comprobante de envío
            Banco origen: Davivienda
            Banco destino: Nequi
            Total pagado: $ 55.000
            Comprobante No. DAV9988
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_700_000_000_000L)

        assertEquals("DAVIVIENDA", result.bankCode)
        assertEquals(5_500_000L, result.detectedAmountMinor)
        assertEquals("DAV9988", result.reference)
    }

    @Test
    fun extractsReceiptDateInBogotaTimezoneAndIgnoresGmfLine() {
        val text = """
            Banco Caja Social
            Comprobante de transferencia exitosa
            Valor
            $ 95.000
            Impuesto 4x1000: $ 380
            Fecha: 15/11/2026 14:30
            Referencia BCS778899
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_800_000_000_000L)

        assertEquals(9_500_000L, result.detectedAmountMinor)
        // 2026-11-15 14:30 -05:00 == 2026-11-15T19:30:00Z == 1794771000000L
        val expectedMillis = java.time.LocalDateTime.of(2026, 11, 15, 14, 30)
            .atZone(java.time.ZoneId.of("America/Bogota"))
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMillis, result.detectedDateUtcMillis)
    }

    @Test
    fun leavesAmountNullWhenMultipleUnlabelledAmountsAreAmbiguous() {
        val text = """
            Comprobante de operación
            $ 40.000
            $ 75.000
            Referencia AMB12345
        """.trimIndent()

        val result = ReceiptTextParser.parse(text, 1_700_000_000_000L)

        assertNull(result.detectedAmountMinor)
        assertEquals("MISSING_AMOUNT", result.reason)
    }

    @Test
    fun unreadableBlankImagesAtDifferentTimesDoNotCollideOnContentHash() {
        val first = ReceiptTextParser.parse("", 1_700_000_000_000L)
        val second = ReceiptTextParser.parse("", 1_700_000_060_000L)

        assertFalse(first.contentHash == second.contentHash)
    }
}
