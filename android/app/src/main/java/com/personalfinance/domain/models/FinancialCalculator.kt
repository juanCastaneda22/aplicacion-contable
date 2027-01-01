package com.personalfinance.domain.models

import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.AnnualIncomeTaxSummary
import com.personalfinance.repositories.BankAnnualIncomeBreakdown
import com.personalfinance.repositories.CategoryExpenseBreakdown
import com.personalfinance.repositories.CategoryRecord
import com.personalfinance.repositories.DashboardData
import com.personalfinance.repositories.MonthlyComparisonPoint
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Pure Kotlin financial calculation engine.
 * All monetary amounts use integer minor units (Long centavos). Never uses Float/Double for money.
 */
object FinancialCalculator {

    val BOGOTA_ZONE: ZoneId = ZoneId.of("America/Bogota")
    private val SPANISH_CO: Locale = Locale("es", "CO")

    fun computeAccountBalanceMinor(
        account: AccountRecord,
        transactions: List<TransactionRecord>,
    ): Long {
        val eligible = transactions.asSequence()
            .filter { it.accountId == account.id }
            .filter { it.status == TransactionStatus.CONFIRMED }
            .filter { it.transactionAt >= account.cutoffDate }
            .toList()

        return if (account.type == AccountType.CREDIT_CARD) {
            // Purchases/charges (DEBIT) increase debt; payments/refunds (CREDIT) decrease debt.
            val charges = eligible
                .filter { it.direction == TransactionDirection.DEBIT }
                .sumOf { it.amountMinor }
            val payments = eligible
                .filter { it.direction == TransactionDirection.CREDIT }
                .sumOf { it.amountMinor }
            account.initialBalanceMinor + charges - payments
        } else {
            val credits = eligible
                .filter { it.direction == TransactionDirection.CREDIT }
                .sumOf { it.amountMinor }
            val debits = eligible
                .filter { it.direction == TransactionDirection.DEBIT }
                .sumOf { it.amountMinor }
            account.initialBalanceMinor + credits - debits
        }
    }

    /**
     * Computes the current billing cycle window (startUtcMillis, endUtcMillis) in America/Bogota
     * for a credit card given its closing day (1..31). Months shorter than closingDay clamp to month end.
     */
    fun creditCardCycleBoundsUtc(closingDay: Int, nowUtcMillis: Long): Pair<Long, Long> {
        val clampedDay = closingDay.coerceIn(1, 31)
        val today = Instant.ofEpochMilli(nowUtcMillis).atZone(BOGOTA_ZONE).toLocalDate()
        val thisMonth = YearMonth.from(today)
        val thisMonthClosing = thisMonth.atDay(clampedDay.coerceAtMost(thisMonth.lengthOfMonth()))

        val cycleEndDate: LocalDate
        val prevClosingDate: LocalDate
        if (today.isAfter(thisMonthClosing)) {
            val nextMonth = thisMonth.plusMonths(1)
            cycleEndDate = nextMonth.atDay(clampedDay.coerceAtMost(nextMonth.lengthOfMonth()))
            prevClosingDate = thisMonthClosing
        } else {
            val prevMonth = thisMonth.minusMonths(1)
            cycleEndDate = thisMonthClosing
            prevClosingDate = prevMonth.atDay(clampedDay.coerceAtMost(prevMonth.lengthOfMonth()))
        }

        val cycleStartDate = prevClosingDate.plusDays(1)
        val startUtc = cycleStartDate.atStartOfDay(BOGOTA_ZONE).toInstant().toEpochMilli()
        val endUtc = cycleEndDate.plusDays(1).atStartOfDay(BOGOTA_ZONE).toInstant().toEpochMilli() - 1L
        return startUtc to endUtc
    }

    /**
     * Returns Triple(cycleStartUtcMillis, cycleEndUtcMillis, statementConsumptionMinor) for a credit card.
     * Statement consumption = CONFIRMED EXPENSE/DEBIT minus CONFIRMED REFUND/CREDIT within the cycle.
     */
    fun computeCreditCardStatementCycle(
        account: AccountRecord,
        transactions: List<TransactionRecord>,
        nowUtcMillis: Long,
    ): Triple<Long, Long, Long> {
        val closingDay = account.billingClosingDay ?: return Triple(0L, 0L, 0L)
        val (cycleStart, cycleEnd) = creditCardCycleBoundsUtc(closingDay, nowUtcMillis)
        val inCycle = transactions.asSequence()
            .filter { it.accountId == account.id }
            .filter { it.status == TransactionStatus.CONFIRMED }
            .filter { it.transactionAt in cycleStart..cycleEnd }
            .toList()

        val charges = inCycle
            .filter { it.direction == TransactionDirection.DEBIT && it.type != TransactionType.TRANSFER }
            .sumOf { it.amountMinor }
        val refunds = inCycle
            .filter { it.direction == TransactionDirection.CREDIT && it.type == TransactionType.REFUND }
            .sumOf { it.amountMinor }
        return Triple(cycleStart, cycleEnd, (charges - refunds).coerceAtLeast(0L))
    }

    fun computeDashboard(
        accounts: List<AccountRecord>,
        transactions: List<TransactionRecord>,
        categories: List<CategoryRecord>,
        fromUtcMillis: Long?,
        toUtcMillis: Long?,
        referenceUtcMillis: Long = System.currentTimeMillis(),
    ): DashboardData {
        val activeAccounts = accounts
            .filterNot { it.archived }
            .map { it.copy(currentBalanceMinor = computeAccountBalanceMinor(it, transactions)) }

        val availableCashMinor = activeAccounts
            .filter { it.type != AccountType.CREDIT_CARD }
            .sumOf { it.currentBalanceMinor }

        val totalDebtMinor = activeAccounts
            .filter { it.type == AccountType.CREDIT_CARD }
            .sumOf { it.currentBalanceMinor.coerceAtLeast(0L) }

        val confirmedInPeriod = transactions.asSequence()
            .filter { it.status == TransactionStatus.CONFIRMED }
            .filter { fromUtcMillis == null || it.transactionAt >= fromUtcMillis }
            .filter { toUtcMillis == null || it.transactionAt <= toUtcMillis }
            .toList()

        val incomeMinor = confirmedInPeriod
            .filter { it.type == TransactionType.INCOME }
            .sumOf { it.amountMinor }

        val grossExpenseMinor = confirmedInPeriod
            .filter { it.type == TransactionType.EXPENSE }
            .sumOf { it.amountMinor }

        val refundsMinor = confirmedInPeriod
            .filter { it.type == TransactionType.REFUND }
            .sumOf { it.amountMinor }

        // TRANSFER and ADJUSTMENT never inflate real income or expenses.
        val netExpenseMinor = (grossExpenseMinor - refundsMinor).coerceAtLeast(0L)
        val netFlowMinor = incomeMinor - netExpenseMinor
        val savingsRatePercent = if (incomeMinor > 0L) {
            (netFlowMinor * 100.0) / incomeMinor.toDouble()
        } else {
            0.0
        }

        val monthlyComparison = computeMonthlyComparison(
            transactions = transactions,
            anchorUtcMillis = toUtcMillis ?: referenceUtcMillis,
            monthsCount = 6,
        )

        val categoryMap = categories.associateBy { it.id }
        val expensesByCategory = computeExpensesByCategory(confirmedInPeriod, categoryMap)

        return DashboardData(
            availableCashMinor = availableCashMinor,
            totalDebtMinor = totalDebtMinor,
            incomeMinor = incomeMinor,
            expenseMinor = netExpenseMinor,
            netFlowMinor = netFlowMinor,
            savingsRatePercent = savingsRatePercent,
            assetsMinor = availableCashMinor,
            liabilitiesMinor = totalDebtMinor,
            netWorthMinor = availableCashMinor - totalDebtMinor,
            balanceLabel = "Saldo registrado",
            accounts = activeAccounts,
            monthlyComparison = monthlyComparison,
            expensesByCategory = expensesByCategory,
        )
    }

    fun computeMonthlyComparison(
        transactions: List<TransactionRecord>,
        anchorUtcMillis: Long,
        monthsCount: Int = 6,
    ): List<MonthlyComparisonPoint> {
        val anchorMonth = YearMonth.from(Instant.ofEpochMilli(anchorUtcMillis).atZone(BOGOTA_ZONE))
        val confirmed = transactions.filter { it.status == TransactionStatus.CONFIRMED }

        val grouped = confirmed.groupBy {
            YearMonth.from(Instant.ofEpochMilli(it.transactionAt).atZone(BOGOTA_ZONE))
        }

        return (monthsCount - 1 downTo 0).map { offset ->
            val ym = anchorMonth.minusMonths(offset.toLong())
            val txs = grouped[ym].orEmpty()
            val income = txs.filter { it.type == TransactionType.INCOME }.sumOf { it.amountMinor }
            val grossExpense = txs.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountMinor }
            val refunds = txs.filter { it.type == TransactionType.REFUND }.sumOf { it.amountMinor }
            val netExpense = (grossExpense - refunds).coerceAtLeast(0L)
            val shortLabel = ym.month.getDisplayName(TextStyle.SHORT, SPANISH_CO)
                .replace(".", "")
                .replaceFirstChar { it.uppercaseChar() }

            MonthlyComparisonPoint(
                monthKey = ym.toString(),
                label = shortLabel,
                incomeMinor = income,
                expenseMinor = netExpense,
            )
        }
    }

    fun computeExpensesByCategory(
        confirmedInPeriod: List<TransactionRecord>,
        categoryMap: Map<String, CategoryRecord>,
    ): List<CategoryExpenseBreakdown> {
        val deltas = mutableMapOf<String, Long>()
        confirmedInPeriod.forEach { tx ->
            val key = tx.categoryId ?: UNCATEGORIZED_ID
            when (tx.type) {
                TransactionType.EXPENSE -> deltas[key] = (deltas[key] ?: 0L) + tx.amountMinor
                TransactionType.REFUND -> deltas[key] = (deltas[key] ?: 0L) - tx.amountMinor
                else -> Unit
            }
        }

        return deltas.entries
            .mapNotNull { (catId, netAmount) ->
                if (netAmount <= 0L) return@mapNotNull null
                val category = categoryMap[catId]
                CategoryExpenseBreakdown(
                    categoryId = catId,
                    categoryName = category?.name ?: "Sin categoría",
                    color = category?.color ?: "#64748b",
                    amountMinor = netAmount,
                )
            }
            .sortedByDescending { it.amountMinor }
    }

    /**
     * Exact UTC epoch bounds for a Colombian tax year in America/Bogota (UTC-5 year-round).
     * Start: Y-01-01 00:00:00.000 -05:00 | End: Y-12-31 23:59:59.999 -05:00.
     */
    fun taxYearBoundsUtc(taxYear: Int): Pair<Long, Long> {
        val startMillis = LocalDate.of(taxYear, 1, 1)
            .atStartOfDay(BOGOTA_ZONE)
            .toInstant()
            .toEpochMilli()
        val endMillis = LocalDate.of(taxYear + 1, 1, 1)
            .atStartOfDay(BOGOTA_ZONE)
            .toInstant()
            .toEpochMilli() - 1L
        return startMillis to endMillis
    }

    /**
     * Computes informative annual registered gross income across ALL accounts (including archived),
     * ignoring account balance cutoff dates, strictly counting CONFIRMED + INCOME + CREDIT + COP
     * movements, and excluding TRANSFER, REFUND, ADJUSTMENT, and non-confirmed transactions.
     *
     * Only uses officially enacted DIAN UVT values (never draft/projected figures as official).
     */
    fun computeAnnualIncomeTaxSummary(
        accounts: List<AccountRecord>,
        transactions: List<TransactionRecord>,
        taxYear: Int,
    ): AnnualIncomeTaxSummary {
        val (fromUtc, toUtc) = taxYearBoundsUtc(taxYear)
        val accountsById = accounts.associateBy { it.id }

        val inYear = transactions.filter { tx ->
            tx.transactionAt in fromUtc..toUtc &&
                tx.currency.equals("COP", ignoreCase = true) &&
                accountsById.containsKey(tx.accountId)
        }

        val isBankAccount: (String) -> Boolean = { accountId ->
            val acc = accountsById[accountId]
            acc != null && acc.type != AccountType.CASH && !acc.bankCode.equals("CASH", ignoreCase = true)
        }

        val isCreditCardAccount: (String) -> Boolean = { accountId ->
            accountsById[accountId]?.type == AccountType.CREDIT_CARD
        }

        val eligibleIncome = inYear.filter { tx ->
            tx.status == TransactionStatus.CONFIRMED &&
                tx.type == TransactionType.INCOME &&
                tx.direction == TransactionDirection.CREDIT &&
                isBankAccount(tx.accountId)
        }

        val excludedTransfersMinor = inYear
            .filter {
                it.status == TransactionStatus.CONFIRMED &&
                    it.type == TransactionType.TRANSFER &&
                    it.direction == TransactionDirection.CREDIT &&
                    isBankAccount(it.accountId)
            }
            .sumOf { it.amountMinor }

        val excludedRefundsAndAdjustmentsMinor = inYear
            .filter {
                it.status == TransactionStatus.CONFIRMED &&
                    (it.type == TransactionType.REFUND || it.type == TransactionType.ADJUSTMENT) &&
                    it.direction == TransactionDirection.CREDIT &&
                    isBankAccount(it.accountId)
            }
            .sumOf { it.amountMinor }

        // Per DIAN doctrine on Art. 594-3 lit. c E.T., ALL inflows into bank accounts/wallets
        // (including transfers between the same holder's own accounts) accumulate toward the
        // 1.400 UVT bank consignments threshold. Physical cash (Efectivo) is strictly excluded.
        val bankCredits = inYear.filter { tx ->
            tx.status == TransactionStatus.CONFIRMED &&
                tx.direction == TransactionDirection.CREDIT &&
                isBankAccount(tx.accountId)
        }
        val bankSelfTransfersCreditMinor = excludedTransfersMinor
        val estimatedBankConsignmentsMinor = bankCredits.sumOf { it.amountMinor }

        val pendingIncomeCount = inYear.count {
            it.status == TransactionStatus.PENDING &&
                it.type == TransactionType.INCOME &&
                it.direction == TransactionDirection.CREDIT &&
                isBankAccount(it.accountId)
        }

        val totalIncomeMinor = eligibleIncome.sumOf { it.amountMinor }

        val byBank = bankCredits
            .groupBy { accountsById[it.accountId]?.bankCode?.uppercase() ?: "OTHER" }
            .map { (code, txs) ->
                BankAnnualIncomeBreakdown(
                    bankCode = code,
                    bankName = bankDisplayName(code),
                    amountMinor = txs.sumOf { it.amountMinor },
                    transactionCount = txs.size,
                )
            }
            .sortedByDescending { it.amountMinor }

        val officialUvt = OFFICIAL_UVT_BY_TAX_YEAR[taxYear]
        val thresholdUvt = GROSS_INCOME_THRESHOLD_UVT
        val thresholdMinor = officialUvt?.times(thresholdUvt.toLong())
        val remainingMinor = thresholdMinor?.let { (it - totalIncomeMinor).coerceAtLeast(0L) }
        val progressPercent = if (thresholdMinor != null && thresholdMinor > 0L) {
            (totalIncomeMinor * 100.0) / thresholdMinor.toDouble()
        } else {
            null
        }
        val exceeded = thresholdMinor != null && totalIncomeMinor >= thresholdMinor

        val bankConsignmentsRemainingMinor = thresholdMinor?.let {
            (it - estimatedBankConsignmentsMinor).coerceAtLeast(0L)
        }
        val bankConsignmentsProgressPercent = if (thresholdMinor != null && thresholdMinor > 0L) {
            (estimatedBankConsignmentsMinor * 100.0) / thresholdMinor.toDouble()
        } else {
            null
        }
        val bankConsignmentsExceeded = thresholdMinor != null && estimatedBankConsignmentsMinor >= thresholdMinor

        // Art. 594-3 lit. a E.T.: annual credit card consumption threshold (1.400 UVT) across
        // active and archived CREDIT_CARD accounts, net of confirmed refunds, excluding card payments (TRANSFER).
        val ccPurchases = inYear.filter { tx ->
            tx.status == TransactionStatus.CONFIRMED &&
                tx.type == TransactionType.EXPENSE &&
                tx.direction == TransactionDirection.DEBIT &&
                isCreditCardAccount(tx.accountId)
        }
        val grossCcPurchasesMinor = ccPurchases.sumOf { it.amountMinor }
        val creditCardTransactionCount = ccPurchases.size

        val creditCardRefundsMinor = inYear
            .filter { tx ->
                tx.status == TransactionStatus.CONFIRMED &&
                    tx.type == TransactionType.REFUND &&
                    tx.direction == TransactionDirection.CREDIT &&
                    isCreditCardAccount(tx.accountId)
            }
            .sumOf { it.amountMinor }

        val creditCardConsumptionMinor = (grossCcPurchasesMinor - creditCardRefundsMinor).coerceAtLeast(0L)
        val creditCardRemainingMinor = thresholdMinor?.let {
            (it - creditCardConsumptionMinor).coerceAtLeast(0L)
        }
        val creditCardProgressPercent = if (thresholdMinor != null && thresholdMinor > 0L) {
            (creditCardConsumptionMinor * 100.0) / thresholdMinor.toDouble()
        } else {
            null
        }
        val creditCardExceeded = thresholdMinor != null && creditCardConsumptionMinor >= thresholdMinor

        return AnnualIncomeTaxSummary(
            taxYear = taxYear,
            declarationYear = taxYear + 1,
            uvtVerified = officialUvt != null,
            uvtValueMinor = officialUvt,
            thresholdUvt = thresholdUvt,
            thresholdMinor = thresholdMinor,
            totalIncomeMinor = totalIncomeMinor,
            remainingMinor = remainingMinor,
            progressPercent = progressPercent,
            exceededReference = exceeded,
            confirmedIncomeCount = eligibleIncome.size,
            pendingIncomeCount = pendingIncomeCount,
            excludedTransfersMinor = excludedTransfersMinor,
            excludedRefundsAndAdjustmentsMinor = excludedRefundsAndAdjustmentsMinor,
            bankSelfTransfersCreditMinor = bankSelfTransfersCreditMinor,
            estimatedBankConsignmentsMinor = estimatedBankConsignmentsMinor,
            bankConsignmentsRemainingMinor = bankConsignmentsRemainingMinor,
            bankConsignmentsProgressPercent = bankConsignmentsProgressPercent,
            bankConsignmentsExceeded = bankConsignmentsExceeded,
            creditCardConsumptionMinor = creditCardConsumptionMinor,
            creditCardRefundsMinor = creditCardRefundsMinor,
            creditCardTransactionCount = creditCardTransactionCount,
            creditCardRemainingMinor = creditCardRemainingMinor,
            creditCardProgressPercent = creditCardProgressPercent,
            creditCardExceeded = creditCardExceeded,
            normativeSource = OFFICIAL_UVT_SOURCE_BY_TAX_YEAR[taxYear]
                ?: "Arts. 592, 593 y 594-3 E.T. (UVT oficial pendiente de resolución definitiva DIAN)",
            byBankBreakdown = byBank,
        )
    }

    private fun bankDisplayName(code: String): String = when (code.uppercase()) {
        "NEQUI" -> "Nequi"
        "NU" -> "Nu"
        "CAJA_SOCIAL" -> "Banco Caja Social"
        "CASH" -> "Efectivo"
        else -> code
    }

    /**
     * Exact integer half-up calculation for Colombia's 4x1000 (GMF, 0.4%) tax in minor units (centavos COP).
     */
    fun computeGmfMinor(amountMinor: Long): Long {
        if (amountMinor <= 0L) return 0L
        return (amountMinor * 4L + 500L) / 1000L
    }

    const val GROSS_INCOME_THRESHOLD_UVT: Int = 1_400

    /**
     * Verified official DIAN UVT values in minor units (centavos COP).
     * Draft / unfinalized UVT resolutions are intentionally excluded.
     */
    val OFFICIAL_UVT_BY_TAX_YEAR: Map<Int, Long> = mapOf(
        2025 to 4_979_900L, // $49.799 COP — Resolución DIAN 000193 del 04-12-2024
        2026 to 5_237_400L, // $52.374 COP — Resolución DIAN 000238 del 15-12-2025
        2027 to 5_567_300L, // $55.673 COP — Resolución DIAN 000045 del 23-12-2026
    )

    private val OFFICIAL_UVT_SOURCE_BY_TAX_YEAR: Map<Int, String> = mapOf(
        2025 to "Arts. 592, 593 y 594-3 E.T. · Resolución DIAN 000193 de 2024 (UVT 2025: $49.799)",
        2026 to "Arts. 592, 593 y 594-3 E.T. · Resolución DIAN 000238 del 15-12-2025 (UVT 2026: $52.374)",
        2027 to "Art. 594-3 E.T. · Resolución DIAN 000045 del 23-12-2026 (UVT 2027: $55.673)",
    )

    private const val UNCATEGORIZED_ID = "uncategorized"
}
