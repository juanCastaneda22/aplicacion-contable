package com.personalfinance.domain.models

import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.CategoryRecord
import com.personalfinance.repositories.CategoryType
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinancialCalculatorTest {

    private val savings = AccountRecord(
        id = "acc-savings",
        bankCode = "NU",
        name = "Cuenta Nu",
        type = AccountType.SAVINGS,
        initialBalanceMinor = 100_000_000L, // $1.000.000
        cutoffDate = 1_000L,
        currentBalanceMinor = 0L,
    )

    private val creditCard = AccountRecord(
        id = "acc-cc",
        bankCode = "NU",
        name = "Tarjeta Nu",
        type = AccountType.CREDIT_CARD,
        initialBalanceMinor = 20_000_000L, // $200.000 debt
        cutoffDate = 1_000L,
        currentBalanceMinor = 0L,
    )

    private val foodCat = CategoryRecord(
        id = "exp-food",
        name = "Alimentación",
        type = CategoryType.EXPENSE,
        icon = "restaurant-outline",
        color = "#ea580c",
    )

    private fun tx(
        id: String,
        accountId: String,
        direction: TransactionDirection,
        type: TransactionType,
        amountMinor: Long,
        status: TransactionStatus = TransactionStatus.CONFIRMED,
        transactionAt: Long = 2_000L,
        categoryId: String? = null,
    ) = TransactionRecord(
        id = id,
        accountId = accountId,
        categoryId = categoryId,
        direction = direction,
        type = type,
        amountMinor = amountMinor,
        description = id,
        transactionAt = transactionAt,
        status = status,
        createdAt = transactionAt,
        updatedAt = transactionAt,
    )

    @Test
    fun `calculates money account balance ignoring transactions before cutoff and non-confirmed`() {
        val txs = listOf(
            tx("old", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 50_000_000L, transactionAt = 500L),
            tx("inc", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 25_000_000L),
            tx("exp", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 10_000_000L),
            tx("pending", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 5_000_000L, status = TransactionStatus.PENDING),
            tx("reversed", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 9_000_000L, status = TransactionStatus.REVERSED),
            tx("rejected", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 9_000_000L, status = TransactionStatus.REJECTED),
        )
        assertEquals(115_000_000L, FinancialCalculator.computeAccountBalanceMinor(savings, txs))
    }

    @Test
    fun `credit card purchases increase debt and payments decrease debt without double counting`() {
        val txs = listOf(
            tx("purchase", "acc-cc", TransactionDirection.DEBIT, TransactionType.EXPENSE, 30_000_000L, categoryId = "exp-food"),
            tx("payment-out", "acc-savings", TransactionDirection.DEBIT, TransactionType.TRANSFER, 15_000_000L),
            tx("payment-in", "acc-cc", TransactionDirection.CREDIT, TransactionType.TRANSFER, 15_000_000L),
        )
        assertEquals(85_000_000L, FinancialCalculator.computeAccountBalanceMinor(savings, txs))
        assertEquals(35_000_000L, FinancialCalculator.computeAccountBalanceMinor(creditCard, txs))

        val dash = FinancialCalculator.computeDashboard(
            accounts = listOf(savings, creditCard),
            transactions = txs,
            categories = listOf(foodCat),
            fromUtcMillis = null,
            toUtcMillis = null,
        )
        assertEquals(85_000_000L, dash.availableCashMinor)
        assertEquals(35_000_000L, dash.totalDebtMinor)
        assertEquals(50_000_000L, dash.netWorthMinor)
        assertEquals(0L, dash.incomeMinor)
        assertEquals(30_000_000L, dash.expenseMinor)
    }

    @Test
    fun `computes net expenses with refunds, excludes adjustments, and calculates savings rate`() {
        val txs = listOf(
            tx("salary", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 400_000_000L),
            tx("food", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 120_000_000L, categoryId = "exp-food"),
            tx("refund", "acc-savings", TransactionDirection.CREDIT, TransactionType.REFUND, 20_000_000L, categoryId = "exp-food"),
            tx("adj", "acc-savings", TransactionDirection.CREDIT, TransactionType.ADJUSTMENT, 5_000_000L),
        )
        val dash = FinancialCalculator.computeDashboard(
            accounts = listOf(savings),
            transactions = txs,
            categories = listOf(foodCat),
            fromUtcMillis = null,
            toUtcMillis = null,
        )
        assertEquals(400_000_000L, dash.incomeMinor)
        assertEquals(100_000_000L, dash.expenseMinor)
        assertEquals(300_000_000L, dash.netFlowMinor)
        assertEquals(75.0, dash.savingsRatePercent, 0.001)
        assertEquals(1, dash.expensesByCategory.size)
        assertEquals(100_000_000L, dash.expensesByCategory.first().amountMinor)
    }

    @Test
    fun `builds 6-month comparison series anchored in America Bogota`() {
        val dec2026 = 1_797_955_200_000L // 2026-12-22 UTC
        val txs = listOf(
            tx("inc-dec", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 50_000_000L, transactionAt = dec2026),
        )
        val series = FinancialCalculator.computeMonthlyComparison(txs, dec2026, monthsCount = 6)
        assertEquals(6, series.size)
        assertEquals("2026-12", series.last().monthKey)
        assertEquals(50_000_000L, series.last().incomeMinor)
    }

    @Test
    fun `computes annual income tax summary for 2026 with official UVT including archived accounts and strict exclusions`() {
        val archivedNequi = AccountRecord(
            id = "acc-archived-nequi",
            bankCode = "NEQUI",
            name = "Nequi Cerrado",
            type = AccountType.DEPOSIT,
            initialBalanceMinor = 0L,
            cutoffDate = 1_790_000_000_000L, // Late cutoff must NOT exclude earlier 2026 income
            currentBalanceMinor = 0L,
            archived = true,
        )
        val cashWallet = AccountRecord(
            id = "acc-cash",
            bankCode = "CASH",
            name = "Efectivo",
            type = AccountType.CASH,
            initialBalanceMinor = 0L,
            cutoffDate = 0L,
            currentBalanceMinor = 0L,
        )
        // Bogota 2026 boundaries:
        // 2025-12-31 23:59:59.999 -05:00 = 2026-01-01T04:59:59.999Z (1767243599999)
        // 2026-01-01 00:00:00.000 -05:00 = 2026-01-01T05:00:00.000Z (1767243600000)
        // 2026-12-31 23:59:59.999 -05:00 = 2027-01-01T04:59:59.999Z (1798779599999)
        // 2027-01-01 00:00:00.000 -05:00 = 2027-01-01T05:00:00.000Z (1798779600000)
        val txs = listOf(
            // Included: active account salary at exact start of 2026 Bogota
            tx("inc-nu", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 4_000_000_000L, transactionAt = 1_767_243_600_000L),
            // Included: archived account income before cutoff date, at exact end of 2026 Bogota
            tx("inc-arch", "acc-archived-nequi", TransactionDirection.CREDIT, TransactionType.INCOME, 2_000_000_000L, transactionAt = 1_798_779_599_999L),
            // Included in totalIncomeMinor, EXCLUDED from estimatedBankConsignmentsMinor (physical cash)
            tx("inc-cash", "acc-cash", TransactionDirection.CREDIT, TransactionType.INCOME, 300_000_000L, transactionAt = 1_780_000_000_000L),
            // Excluded: 1 ms before 2026 in Bogota (2025-12-31 23:59:59.999 -05:00)
            tx("prev-year", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 900_000_000L, transactionAt = 1_767_243_599_999L),
            // Excluded: 1 ms after 2026 in Bogota (2027-01-01 00:00:00.000 -05:00)
            tx("next-year", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 900_000_000L, transactionAt = 1_798_779_600_000L),
            // Excluded from INCOME, INCLUDED in bank consignments (self-transfer into bank account)
            tx("self-transfer", "acc-savings", TransactionDirection.CREDIT, TransactionType.TRANSFER, 1_500_000_000L, transactionAt = 1_780_000_000_000L),
            tx("refund", "acc-savings", TransactionDirection.CREDIT, TransactionType.REFUND, 200_000_000L, transactionAt = 1_780_000_000_000L),
            tx("adjustment", "acc-savings", TransactionDirection.CREDIT, TransactionType.ADJUSTMENT, 100_000_000L, transactionAt = 1_780_000_000_000L),
            tx("pending-inc", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 500_000_000L, status = TransactionStatus.PENDING, transactionAt = 1_780_000_000_000L),
            tx("void-inc", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 500_000_000L, status = TransactionStatus.REVERSED, transactionAt = 1_780_000_000_000L),
            tx("rej-inc", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 500_000_000L, status = TransactionStatus.REJECTED, transactionAt = 1_780_000_000_000L),
            tx("bad-dir", "acc-savings", TransactionDirection.DEBIT, TransactionType.INCOME, 500_000_000L, transactionAt = 1_780_000_000_000L),
        )

        val summary = FinancialCalculator.computeAnnualIncomeTaxSummary(
            accounts = listOf(savings, creditCard, archivedNequi, cashWallet),
            transactions = txs,
            taxYear = 2026,
        )

        assertEquals(2026, summary.taxYear)
        assertEquals(2027, summary.declarationYear)
        assertTrue(summary.uvtVerified)
        assertEquals(5_237_400L, summary.uvtValueMinor) // $52.374 COP
        assertEquals(1_400, summary.thresholdUvt)
        assertEquals(7_332_360_000L, summary.thresholdMinor) // $73.323.600 COP
        assertEquals(6_000_000_000L, summary.totalIncomeMinor) // $60.000.000 COP (excludes physical CASH)
        assertEquals(1_332_360_000L, summary.remainingMinor)
        assertFalse(summary.exceededReference)
        // Bank consignments (non-cash CONFIRMED CREDIT): 40M + 20M + 15M (self-transfer) + 2M (refund) + 1M (adj) = 78M > 73.3236M
        assertEquals(1_500_000_000L, summary.bankSelfTransfersCreditMinor)
        assertEquals(7_800_000_000L, summary.estimatedBankConsignmentsMinor)
        assertTrue(summary.bankConsignmentsExceeded)
        assertEquals(2, summary.confirmedIncomeCount)
        assertEquals(1, summary.pendingIncomeCount)
        assertEquals(1_500_000_000L, summary.excludedTransfersMinor)
        assertEquals(300_000_000L, summary.excludedRefundsAndAdjustmentsMinor)
        assertEquals(2, summary.byBankBreakdown.size)
        assertEquals("NU", summary.byBankBreakdown[0].bankCode)
        assertEquals("NEQUI", summary.byBankBreakdown[1].bankCode)
    }

    @Test
    fun `computes 2027 annual income tax summary with official DIAN UVT 55673 COP and exact Bogota boundaries`() {
        val (from2027Utc, to2027Utc) = FinancialCalculator.taxYearBoundsUtc(2027)
        // 2027-01-01 00:00:00.000 -05:00 = 2027-01-01T05:00:00.000Z (1798779600000)
        // 2027-12-31 23:59:59.999 -05:00 = 2028-01-01T04:59:59.999Z (1830315599999)
        assertEquals(1_798_779_600_000L, from2027Utc)
        assertEquals(1_830_315_599_999L, to2027Utc)

        // Verify 2025 and 2026 official UVT values remain intact
        assertEquals(4_979_900L, FinancialCalculator.OFFICIAL_UVT_BY_TAX_YEAR[2025])
        assertEquals(5_237_400L, FinancialCalculator.OFFICIAL_UVT_BY_TAX_YEAR[2026])
        assertEquals(5_567_300L, FinancialCalculator.OFFICIAL_UVT_BY_TAX_YEAR[2027])

        val txs = listOf(
            // Last millisecond of 2026 in Bogota -> excluded from 2027
            tx("last-ms-2026", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 900_000_000L, transactionAt = from2027Utc - 1L),
            // First millisecond of 2027 in Bogota -> included in 2027
            tx("first-ms-2027", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 3_000_000_000L, transactionAt = from2027Utc),
            // Last millisecond of 2027 in Bogota -> included in 2027
            tx("last-ms-2027", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 2_000_000_000L, transactionAt = to2027Utc),
            // First millisecond of 2028 in Bogota -> excluded from 2027
            tx("first-ms-2028", "acc-savings", TransactionDirection.CREDIT, TransactionType.INCOME, 900_000_000L, transactionAt = to2027Utc + 1L),
        )

        val summary = FinancialCalculator.computeAnnualIncomeTaxSummary(
            accounts = listOf(savings),
            transactions = txs,
            taxYear = 2027,
        )

        assertEquals(2027, summary.taxYear)
        assertEquals(2028, summary.declarationYear)
        assertTrue(summary.uvtVerified)
        assertEquals(5_567_300L, summary.uvtValueMinor) // $55.673 COP
        assertEquals(1_400, summary.thresholdUvt)
        assertEquals(7_794_220_000L, summary.thresholdMinor) // $77.942.200 COP
        assertEquals(
            "Art. 594-3 E.T. · Resolución DIAN 000045 del 23-12-2026 (UVT 2027: $55.673)",
            summary.normativeSource,
        )
        assertEquals(5_000_000_000L, summary.totalIncomeMinor)
        assertEquals(2_794_220_000L, summary.remainingMinor)
        assertFalse(summary.exceededReference)
    }

    @Test
    fun `computes credit card 1400 UVT consumption net of refunds across active and archived cards excluding payments`() {
        val (from2027Utc, _) = FinancialCalculator.taxYearBoundsUtc(2027)
        val mid2027 = from2027Utc + 10_000_000_000L
        val archivedCreditCard = AccountRecord(
            id = "acc-cc-archived",
            bankCode = "CAJA_SOCIAL",
            name = "Tarjeta BCS Cerrada",
            type = AccountType.CREDIT_CARD,
            initialBalanceMinor = 0L,
            cutoffDate = mid2027 + 5_000_000_000L, // Late cutoff must NOT exclude earlier 2027 CC purchases
            currentBalanceMinor = 0L,
            archived = true,
        )

        val baseTxs = listOf(
            // Included: confirmed purchase on active credit card ($50.000.000)
            tx("cc-buy-1", "acc-cc", TransactionDirection.DEBIT, TransactionType.EXPENSE, 5_000_000_000L, transactionAt = mid2027),
            // Included: confirmed purchase on archived credit card before cutoffDate ($35.000.000)
            tx("cc-buy-arch", "acc-cc-archived", TransactionDirection.DEBIT, TransactionType.EXPENSE, 3_500_000_000L, transactionAt = mid2027),
            // Subtracted: confirmed refund on credit card ($10.000.000) -> net consumption $75.000.000
            tx("cc-refund", "acc-cc", TransactionDirection.CREDIT, TransactionType.REFUND, 1_000_000_000L, transactionAt = mid2027),
            // Excluded: credit card bill payments (TRANSFER CREDIT and DEBIT)
            tx("cc-payment-in", "acc-cc", TransactionDirection.CREDIT, TransactionType.TRANSFER, 4_000_000_000L, transactionAt = mid2027),
            tx("cc-transfer-out", "acc-cc", TransactionDirection.DEBIT, TransactionType.TRANSFER, 500_000_000L, transactionAt = mid2027),
            // Excluded: adjustments and non-confirmed statuses
            tx("cc-adj-debit", "acc-cc", TransactionDirection.DEBIT, TransactionType.ADJUSTMENT, 800_000_000L, transactionAt = mid2027),
            tx("cc-adj-credit", "acc-cc", TransactionDirection.CREDIT, TransactionType.ADJUSTMENT, 800_000_000L, transactionAt = mid2027),
            tx("cc-pending", "acc-cc", TransactionDirection.DEBIT, TransactionType.EXPENSE, 900_000_000L, status = TransactionStatus.PENDING, transactionAt = mid2027),
            tx("cc-reversed", "acc-cc", TransactionDirection.DEBIT, TransactionType.EXPENSE, 900_000_000L, status = TransactionStatus.REVERSED, transactionAt = mid2027),
            tx("cc-rejected", "acc-cc", TransactionDirection.DEBIT, TransactionType.EXPENSE, 900_000_000L, status = TransactionStatus.REJECTED, transactionAt = mid2027),
            tx("cc-pending-ref", "acc-cc", TransactionDirection.CREDIT, TransactionType.REFUND, 400_000_000L, status = TransactionStatus.PENDING, transactionAt = mid2027),
            // Excluded: regular savings/debit expense must NOT count as credit card consumption
            tx("savings-exp", "acc-savings", TransactionDirection.DEBIT, TransactionType.EXPENSE, 2_500_000_000L, transactionAt = mid2027),
        )

        val underSummary = FinancialCalculator.computeAnnualIncomeTaxSummary(
            accounts = listOf(savings, creditCard, archivedCreditCard),
            transactions = baseTxs,
            taxYear = 2027,
        )

        assertEquals(7_500_000_000L, underSummary.creditCardConsumptionMinor) // $85M - $10M = $75M
        assertEquals(1_000_000_000L, underSummary.creditCardRefundsMinor)
        assertEquals(2, underSummary.creditCardTransactionCount)
        assertEquals(294_220_000L, underSummary.creditCardRemainingMinor) // $77.942.200 - $75.000.000 = $2.942.200
        assertEquals((7_500_000_000L * 100.0) / 7_794_220_000.0, underSummary.creditCardProgressPercent!!, 0.0001)
        assertFalse(underSummary.creditCardExceeded)

        // Crossing 1.400 UVT ($77.942.200 COP) in 2027 with an extra $5.000.000 purchase -> $80.000.000
        val exceededSummary = FinancialCalculator.computeAnnualIncomeTaxSummary(
            accounts = listOf(savings, creditCard, archivedCreditCard),
            transactions = baseTxs + tx(
                "cc-buy-over",
                "acc-cc",
                TransactionDirection.DEBIT,
                TransactionType.EXPENSE,
                500_000_000L,
                transactionAt = mid2027,
            ),
            taxYear = 2027,
        )

        assertEquals(8_000_000_000L, exceededSummary.creditCardConsumptionMinor)
        assertEquals(3, exceededSummary.creditCardTransactionCount)
        assertEquals(0L, exceededSummary.creditCardRemainingMinor)
        assertTrue(exceededSummary.creditCardExceeded)

        // Refunds larger than purchases in the year must clamp consumption to 0L
        val refundOnlySummary = FinancialCalculator.computeAnnualIncomeTaxSummary(
            accounts = listOf(creditCard),
            transactions = listOf(
                tx("cc-refund-only", "acc-cc", TransactionDirection.CREDIT, TransactionType.REFUND, 500_000_000L, transactionAt = mid2027),
            ),
            taxYear = 2027,
        )
        assertEquals(0L, refundOnlySummary.creditCardConsumptionMinor)
        assertEquals(500_000_000L, refundOnlySummary.creditCardRefundsMinor)
        assertEquals(0, refundOnlySummary.creditCardTransactionCount)
    }

    @Test
    fun `does not expose unverified future UVT for 2028 as official fixed threshold`() {
        val (from2028Utc, _) = FinancialCalculator.taxYearBoundsUtc(2028)
        val summary = FinancialCalculator.computeAnnualIncomeTaxSummary(
            accounts = listOf(savings, creditCard),
            transactions = listOf(
                tx("cc-2028", "acc-cc", TransactionDirection.DEBIT, TransactionType.EXPENSE, 1_000_000_000L, transactionAt = from2028Utc + 1_000L),
            ),
            taxYear = 2028,
        )
        assertFalse(summary.uvtVerified)
        assertNull(summary.uvtValueMinor)
        assertNull(summary.thresholdMinor)
        assertNull(summary.progressPercent)
        assertEquals(1_000_000_000L, summary.creditCardConsumptionMinor)
        assertNull(summary.creditCardRemainingMinor)
        assertNull(summary.creditCardProgressPercent)
        assertFalse(summary.creditCardExceeded)
    }

    @Test
    fun `computes 4x1000 GMF tax in integer centavos with half-up rounding`() {
        assertEquals(0L, FinancialCalculator.computeGmfMinor(0L))
        assertEquals(0L, FinancialCalculator.computeGmfMinor(-100_000L))
        assertEquals(40_000L, FinancialCalculator.computeGmfMinor(10_000_000L)) // $100.000 -> $400
        assertEquals(100_000L, FinancialCalculator.computeGmfMinor(25_000_000L)) // $250.000 -> $1.000
        assertEquals(1L, FinancialCalculator.computeGmfMinor(125L)) // 1.25 * 0.4% = 0.50 -> 1
    }
}
