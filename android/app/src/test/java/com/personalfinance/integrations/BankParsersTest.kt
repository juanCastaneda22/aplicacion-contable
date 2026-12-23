package com.personalfinance.integrations

import com.personalfinance.integrations.cajasocial.CajaSocialParser
import com.personalfinance.integrations.nequi.NequiParser
import com.personalfinance.integrations.nu.NuParser
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.AutomationRepository
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BankParsersTest {

    @Test
    fun `CopAmountParser converts COP formats to integer centavos`() {
        assertEquals(8_500_000L, CopAmountParser.parseToMinor("$85.000"))
        assertEquals(125_000_050L, CopAmountParser.parseToMinor("COP 1.250.000,50"))
        assertEquals(45_000_00L, CopAmountParser.parseToMinor("45000"))
        assertNull(CopAmountParser.parseToMinor("0"))
        assertNull(CopAmountParser.parseToMinor("sin valor"))
    }

    @Test
    fun `unvalidated production parsers safely return PendingReview without inventing formats`() {
        val registry = BankParserRegistry(
            listOf(NequiParser(), NuParser(), CajaSocialParser()),
        )
        val raw = RawBankNotification(
            packageName = "synthetic.pkg",
            title = "Aviso",
            text = "Movimiento sintético por $50.000",
            postedAtUtcMillis = 1_766_431_800_000L,
            notificationKey = "k-1",
        )
        val nequiResult = registry.parseForBank(BankCode.NEQUI, raw)
        assertTrue(nequiResult is ParserResult.PendingReview)
        assertEquals("UNVALIDATED_FORMAT", (nequiResult as ParserResult.PendingReview).reason)
    }

    @Test
    fun `synthetic validated rule parses movement, reference, and status via registry`() {
        val nequiRule = ValidatedParserRule(
            ruleId = "synthetic-purchase",
            regex = Regex("""Pagaste\s+(\$[\d.,]+)\s+en\s+([^|]+?)(?:\s+Ref:\s*(\w+))?$"""),
            direction = TransactionDirection.DEBIT,
            type = TransactionType.EXPENSE,
            status = TransactionStatus.CONFIRMED,
            amountGroup = 1,
            descriptionGroup = 2,
            referenceGroup = 3,
            defaultDescription = "Compra Nequi",
        )
        val nuRule = ValidatedParserRule(
            ruleId = "synthetic-yield",
            regex = Regex("""Rendimientos\s+por\s+(\$[\d.,]+)"""),
            direction = TransactionDirection.CREDIT,
            type = TransactionType.INCOME,
            defaultDescription = "Rendimientos Nu",
        )
        val bcsRule = ValidatedParserRule(
            ruleId = "synthetic-rejected",
            regex = Regex("""Compra\s+rechazada\s+por\s+(\$[\d.,]+)\s+en\s+(.+)"""),
            direction = TransactionDirection.DEBIT,
            type = TransactionType.EXPENSE,
            status = TransactionStatus.REJECTED,
            amountGroup = 1,
            descriptionGroup = 2,
            defaultDescription = "Compra rechazada",
        )

        val registry = BankParserRegistry(
            listOf(
                NequiParser(verifiedPackages = setOf("test.nequi"), validatedRules = listOf(nequiRule)),
                NuParser(verifiedPackages = setOf("test.nu"), validatedRules = listOf(nuRule)),
                CajaSocialParser(verifiedPackages = setOf("test.bcs"), validatedRules = listOf(bcsRule)),
            ),
        )

        val parsed = registry.parse(
            RawBankNotification(
                packageName = "test.nequi",
                title = "Compra",
                text = "Pagaste $85.000 en Supermercado Demo Ref: ABC123",
                postedAtUtcMillis = 1_766_431_800_000L,
                notificationKey = "n-1",
            ),
        ) as ParserResult.Parsed

        assertEquals(BankCode.NEQUI, parsed.movement.bank)
        assertEquals(8_500_000L, parsed.movement.amountMinor)
        assertEquals("Supermercado Demo", parsed.movement.description)
        assertEquals("ABC123", parsed.movement.reference)

        val nuParsed = registry.parse(
            RawBankNotification("test.nu", "", "Rendimientos por $12.500", null, 2_000L, "n-2"),
        ) as ParserResult.Parsed
        assertEquals(1_250_000L, nuParsed.movement.amountMinor)
        assertEquals(TransactionType.INCOME, nuParsed.movement.type)

        val bcsParsed = registry.parse(
            RawBankNotification("test.bcs", "", "Compra rechazada por $40.000 en Tienda", null, 3_000L, "n-3"),
        ) as ParserResult.Parsed
        assertEquals(TransactionStatus.REJECTED, bcsParsed.movement.status)
    }

    @Test
    fun `default production parsers share official packages and report hasValidatedRules as false`() {
        val registry = BankParserRegistry(
            listOf(NequiParser(), NuParser(), CajaSocialParser()),
        )
        assertFalse(registry.hasValidatedRules(BankCode.NEQUI))
        assertFalse(registry.hasValidatedRules(BankCode.NU))
        assertFalse(registry.hasValidatedRules(BankCode.CAJA_SOCIAL))
        assertEquals(
            BankCode.CAJA_SOCIAL,
            registry.findParser(
                RawBankNotification("com.bcs.retail", "Aviso", "Mensaje", null, 1_000L),
            )?.bankCode,
        )
    }

    @Test
    fun `AutomationRepository resolves account by productHint without guessing when ambiguous`() {
        val nuSavings = AccountRecord("acc-sav", "NU", "Cuenta Nu", AccountType.SAVINGS, 0L, 0L, 0L)
        val nuCard = AccountRecord("acc-cc", "NU", "Tarjeta Nu", AccountType.CREDIT_CARD, 0L, 0L, 0L)
        val nuSavings2 = AccountRecord("acc-sav-2", "NU", "Ahorros 2", AccountType.SAVINGS, 0L, 0L, 0L)

        // Multiple accounts disambiguated by productHint
        assertEquals("acc-cc", AutomationRepository.resolveTargetAccountId(listOf(nuSavings, nuCard), "CREDIT_CARD"))
        assertEquals("acc-sav", AutomationRepository.resolveTargetAccountId(listOf(nuSavings, nuCard), "SAVINGS"))

        // Multiple accounts with no hint -> null (never pick first arbitrarily)
        assertNull(AutomationRepository.resolveTargetAccountId(listOf(nuSavings, nuCard), null))

        // Multiple accounts of same type -> null
        assertNull(AutomationRepository.resolveTargetAccountId(listOf(nuSavings, nuSavings2), "SAVINGS"))

        // Single account contradicted by productHint -> null
        assertNull(AutomationRepository.resolveTargetAccountId(listOf(nuSavings), "CREDIT_CARD"))

        // Single account compatible or no hint -> matched
        assertEquals("acc-sav", AutomationRepository.resolveTargetAccountId(listOf(nuSavings), null))
        assertEquals("acc-sav", AutomationRepository.resolveTargetAccountId(listOf(nuSavings), "SAVINGS"))
    }
}
