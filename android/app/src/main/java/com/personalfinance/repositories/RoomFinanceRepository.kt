package com.personalfinance.repositories

import com.personalfinance.database.FinanceDatabase
import com.personalfinance.database.dao.AccountDirectionTotal
import com.personalfinance.database.entities.AccountEntity
import com.personalfinance.database.entities.BankEntity
import com.personalfinance.database.entities.CategoryEntity
import com.personalfinance.database.entities.TransactionEntity
import com.personalfinance.database.entities.TransactionSourceEntity
import com.personalfinance.domain.models.FinancialCalculator
import java.time.Instant
import java.time.YearMonth
import java.util.UUID

/**
 * Production repository backed by encrypted Room/SQLite (SQLCipher + Android Keystore).
 * All multi-table mutations execute atomically inside [FinanceDatabase.runInTransaction].
 */
class RoomFinanceRepository(
    private val database: FinanceDatabase,
    private val clockUtcMillis: () -> Long = { System.currentTimeMillis() },
) : FinanceRepository {

    override fun getAccounts(includeArchived: Boolean): List<AccountRecord> {
        val entities = if (includeArchived) {
            database.accountDao().getAll()
        } else {
            database.accountDao().getActive()
        }
        val totalsByAccount = database.transactionDao()
            .sumConfirmedByAccountAfterCutoff(includeArchived)
            .groupBy { it.accountId }

        val now = clockUtcMillis()
        return entities.map { entity ->
            val balance = computeBalanceFromTotals(entity, totalsByAccount[entity.id].orEmpty())
            attachCreditCardCycleIfNeeded(entity.toRecord(balance), now)
        }
    }

    override fun createAccount(input: CreateAccountInput): AccountRecord {
        FinanceValidators.validateCreateAccount(input)
        val bankCode = input.bankCode.trim().uppercase()
        if (bankCode == "CASH" && database.bankDao().getByCode("CASH") == null) {
            database.bankDao().insertAll(
                listOf(BankEntity(code = "CASH", name = "Efectivo", active = true)),
            )
        }
        require(database.bankDao().getByCode(bankCode) != null) {
            "Bank not found: $bankCode"
        }

        val now = clockUtcMillis()
        val isCc = input.type == AccountType.CREDIT_CARD
        val supportsGmf = input.type == AccountType.SAVINGS || input.type == AccountType.DEPOSIT
        val entity = AccountEntity(
            id = UUID.randomUUID().toString(),
            bankCode = bankCode,
            name = input.name.trim(),
            productType = input.type.name,
            initialBalanceMinor = input.initialBalanceMinor,
            cutoffDate = input.cutoffDate,
            currency = "COP",
            status = STATUS_ACTIVE,
            createdAt = now,
            updatedAt = now,
            billingClosingDay = if (isCc) input.billingClosingDay else null,
            paymentDueDay = if (isCc) input.paymentDueDay else null,
            gmfEnabled = if (supportsGmf) input.gmfEnabled else false,
        )
        database.accountDao().insert(entity)
        return attachCreditCardCycleIfNeeded(entity.toRecord(entity.initialBalanceMinor), now)
    }

    override fun updateAccount(input: UpdateAccountInput): AccountRecord {
        val existing = database.accountDao().getById(input.id)
            ?: throw NoSuchElementException("Account not found: ${input.id}")

        input.billingClosingDay?.let {
            require(it in 1..31) { "El día de corte debe estar entre 1 y 31." }
        }
        input.paymentDueDay?.let {
            require(it in 1..31) { "El día límite de pago debe estar entre 1 y 31." }
        }
        val nextType = input.type?.name ?: existing.productType
        val isCc = nextType == AccountType.CREDIT_CARD.name
        val supportsGmf = nextType == AccountType.SAVINGS.name || nextType == AccountType.DEPOSIT.name
        val now = clockUtcMillis()
        val updated = existing.copy(
            bankCode = input.bankCode?.trim()?.uppercase() ?: existing.bankCode,
            name = input.name?.trim()?.also { require(it.isNotEmpty()) { "Account name must not be blank" } }
                ?: existing.name,
            productType = nextType,
            initialBalanceMinor = input.initialBalanceMinor ?: existing.initialBalanceMinor,
            cutoffDate = input.cutoffDate ?: existing.cutoffDate,
            status = input.archived?.let { if (it) STATUS_ARCHIVED else STATUS_ACTIVE } ?: existing.status,
            updatedAt = now,
            billingClosingDay = if (isCc) (input.billingClosingDay ?: existing.billingClosingDay) else null,
            paymentDueDay = if (isCc) (input.paymentDueDay ?: existing.paymentDueDay) else null,
            gmfEnabled = if (supportsGmf) (input.gmfEnabled ?: existing.gmfEnabled) else false,
        )
        database.accountDao().update(updated)
        val totals = database.transactionDao().sumConfirmedForSingleAccountAfterCutoff(updated.id)
        return attachCreditCardCycleIfNeeded(updated.toRecord(computeBalanceFromTotals(updated, totals)), now)
    }

    override fun archiveAccount(id: String, archived: Boolean): AccountRecord =
        updateAccount(UpdateAccountInput(id = id, archived = archived))

    override fun getCategories(type: CategoryType?): List<CategoryRecord> {
        val entities = if (type == null) {
            database.categoryDao().getAll()
        } else {
            database.categoryDao().getByType(type.name)
        }
        return entities.map { it.toRecord() }
    }

    override fun createCategory(input: CreateCategoryInput): CategoryRecord {
        FinanceValidators.validateCreateCategory(input)
        val now = clockUtcMillis()
        val entity = CategoryEntity(
            id = UUID.randomUUID().toString(),
            name = input.name.trim(),
            type = input.type.name,
            icon = input.icon.trim(),
            color = input.color.trim(),
            isSystem = false,
            createdAt = now,
            updatedAt = now,
        )
        database.categoryDao().insert(entity)
        return entity.toRecord()
    }

    override fun updateCategory(input: UpdateCategoryInput): CategoryRecord {
        val existing = database.categoryDao().getById(input.id)
            ?: throw NoSuchElementException("Category not found: ${input.id}")
        val updated = existing.copy(
            name = input.name?.trim()?.also { require(it.isNotEmpty()) { "Category name must not be blank" } }
                ?: existing.name,
            icon = input.icon?.trim()?.also { require(it.isNotEmpty()) { "Category icon must not be blank" } }
                ?: existing.icon,
            color = input.color?.trim()?.also { require(it.isNotEmpty()) { "Category color must not be blank" } }
                ?: existing.color,
            updatedAt = clockUtcMillis(),
        )
        database.categoryDao().update(updated)
        return updated.toRecord()
    }

    override fun deleteCategory(id: String) {
        val existing = database.categoryDao().getById(id)
            ?: throw NoSuchElementException("Category not found: $id")
        require(!existing.isSystem) { "No puedes eliminar una categoría base del sistema." }
        val txCount = database.transactionDao().countByCategoryId(id)
        require(txCount == 0) { "No puedes eliminar esta categoría porque tiene movimientos asociados." }
        database.categoryDao().deleteCustomById(id)
    }

    override fun getTransactions(query: TransactionQuery): List<TransactionRecord> {
        val accountsById = database.accountDao().getAll().associateBy { it.id }
        val categoriesById = database.categoryDao().getAll().associateBy { it.id }
        val effectiveLimit = query.limit?.takeIf { it > 0 } ?: DEFAULT_MAX_QUERY_ROWS
        val effectiveOffset = query.offset.coerceAtLeast(0)

        val rows = database.transactionDao().queryFilteredTransactions(
            includeArchivedAccounts = query.includeArchivedAccounts,
            bankCode = query.bankCode?.trim()?.takeIf { it.isNotEmpty() },
            accountId = query.accountId?.trim()?.takeIf { it.isNotEmpty() },
            categoryId = query.categoryId?.trim()?.takeIf { it.isNotEmpty() },
            type = query.type?.name,
            status = query.status?.name,
            fromUtcMillis = query.fromUtcMillis,
            toUtcMillis = query.toUtcMillis,
            search = query.search?.trim()?.takeIf { it.isNotEmpty() },
            limit = effectiveLimit,
            offset = effectiveOffset,
        )

        if (rows.isEmpty()) return emptyList()

        val sourcesByTxId = rows.map { it.id }
            .chunked(SQLITE_BIND_CHUNK_SIZE)
            .flatMap { chunk -> database.transactionSourceDao().getByTransactionIds(chunk) }
            .groupBy { it.transactionId }

        return rows.map { tx ->
            val acc = accountsById[tx.accountId]
            val cat = tx.categoryId?.let { categoriesById[it] }
            val sources = sourcesByTxId[tx.id].orEmpty().map {
                TransactionSourceRecord(
                    id = it.id,
                    sourceType = it.sourceType,
                    sourceIdentifier = it.sourceIdentifier,
                    createdAt = it.createdAt,
                )
            }
            tx.toRecord(
                bankCode = acc?.bankCode,
                accountName = acc?.name,
                categoryName = cat?.name,
                sources = sources,
            )
        }
    }

    override fun createTransaction(input: CreateTransactionInput): TransactionRecord {
        FinanceValidators.validateCreateTransaction(input)
        val account = database.accountDao().getById(input.accountId.trim())
            ?: throw NoSuchElementException("Account not found: ${input.accountId}")

        val cleanCategoryId = input.categoryId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanCategoryId != null) {
            require(database.categoryDao().getById(cleanCategoryId) != null) {
                "Category not found: $cleanCategoryId"
            }
        }

        val now = clockUtcMillis()
        val txId = UUID.randomUUID().toString()
        val sourceType = input.sourceType.trim().uppercase()
        val sourceId = input.sourceIdentifier?.trim()?.takeIf { it.isNotEmpty() } ?: txId

        val entity = TransactionEntity(
            id = txId,
            accountId = account.id,
            categoryId = cleanCategoryId,
            direction = input.direction.name,
            type = input.type.name,
            amountMinor = input.amountMinor,
            currency = "COP",
            description = input.description.trim(),
            reference = input.reference?.trim()?.takeIf { it.isNotEmpty() },
            transactionAt = input.transactionAt,
            status = input.status.name,
            createdAt = now,
            updatedAt = now,
        )
        val sourceEntity = TransactionSourceEntity(
            id = UUID.randomUUID().toString(),
            transactionId = txId,
            sourceType = sourceType,
            sourceIdentifier = sourceId,
            payloadHash = null,
            createdAt = now,
        )

        database.runInTransaction {
            database.transactionDao().insert(entity)
            database.transactionSourceDao().insert(sourceEntity)
        }

        val categoryName = cleanCategoryId?.let { database.categoryDao().getById(it)?.name }
        return entity.toRecord(
            bankCode = account.bankCode,
            accountName = account.name,
            categoryName = categoryName,
            sources = listOf(
                TransactionSourceRecord(
                    id = sourceEntity.id,
                    sourceType = sourceEntity.sourceType,
                    sourceIdentifier = sourceEntity.sourceIdentifier,
                    createdAt = sourceEntity.createdAt,
                ),
            ),
        )
    }

    override fun updateTransaction(input: UpdateTransactionInput): TransactionRecord {
        require(input.id.isNotBlank()) { "id must not be blank" }
        val existing = database.transactionDao().getById(input.id)
            ?: throw NoSuchElementException("Transaction not found: ${input.id}")

        input.amountMinor?.let { require(it > 0L) { "amountMinor must be greater than 0" } }
        input.description?.let { require(it.isNotBlank()) { "description must not be blank" } }

        val updated = existing.copy(
            accountId = input.accountId?.trim() ?: existing.accountId,
            categoryId = if (input.categoryId != null) {
                input.categoryId.trim().takeIf { it.isNotEmpty() }
            } else {
                existing.categoryId
            },
            direction = input.direction?.name ?: existing.direction,
            type = input.type?.name ?: existing.type,
            description = input.description?.trim() ?: existing.description,
            status = input.status?.name ?: existing.status,
            amountMinor = input.amountMinor ?: existing.amountMinor,
            reference = if (input.reference != null) {
                input.reference.trim().takeIf { it.isNotEmpty() }
            } else {
                existing.reference
            },
            transactionAt = input.transactionAt ?: existing.transactionAt,
            updatedAt = clockUtcMillis(),
        )
        database.transactionDao().update(updated)

        val account = database.accountDao().getById(updated.accountId)
        val cat = updated.categoryId?.let { database.categoryDao().getById(it) }
        val sources = database.transactionSourceDao().getByTransaction(updated.id).map {
            TransactionSourceRecord(
                id = it.id,
                sourceType = it.sourceType,
                sourceIdentifier = it.sourceIdentifier,
                createdAt = it.createdAt,
            )
        }
        return updated.toRecord(
            bankCode = account?.bankCode,
            accountName = account?.name,
            categoryName = cat?.name,
            sources = sources,
        )
    }

    override fun voidTransaction(id: String): TransactionRecord =
        updateTransaction(UpdateTransactionInput(id = id, status = TransactionStatus.REVERSED))

    override fun getDashboard(query: DashboardQuery): DashboardData {
        val activeAccounts = getAccounts(includeArchived = false)
        val categories = database.categoryDao().getAll().map { it.toRecord() }
        val now = clockUtcMillis()
        val anchorMillis = query.toUtcMillis ?: now
        val anchorYm = YearMonth.from(Instant.ofEpochMilli(anchorMillis).atZone(FinancialCalculator.BOGOTA_ZONE))
        val sixMonthsStartMillis = anchorYm.minusMonths(5)
            .atDay(1)
            .atStartOfDay(FinancialCalculator.BOGOTA_ZONE)
            .toInstant()
            .toEpochMilli()
        val anchorEndMillis = anchorYm.plusMonths(1)
            .atDay(1)
            .atStartOfDay(FinancialCalculator.BOGOTA_ZONE)
            .toInstant()
            .toEpochMilli() - 1L

        val minWindowFrom = query.fromUtcMillis?.let { minOf(it, sixMonthsStartMillis) }
        val maxWindowTo = query.toUtcMillis?.let { maxOf(it, anchorEndMillis) }

        val windowTxs = database.transactionDao()
            .getConfirmedInRange(minWindowFrom, maxWindowTo)
            .map { it.toRecord() }

        val availableCashMinor = activeAccounts
            .filter { it.type != AccountType.CREDIT_CARD }
            .sumOf { it.currentBalanceMinor }
        val totalDebtMinor = activeAccounts
            .filter { it.type == AccountType.CREDIT_CARD }
            .sumOf { it.currentBalanceMinor.coerceAtLeast(0L) }

        val confirmedInPeriod = windowTxs.filter { tx ->
            (query.fromUtcMillis == null || tx.transactionAt >= query.fromUtcMillis) &&
                (query.toUtcMillis == null || tx.transactionAt <= query.toUtcMillis)
        }
        val incomeMinor = confirmedInPeriod
            .filter { it.type == TransactionType.INCOME }
            .sumOf { it.amountMinor }
        val grossExpenseMinor = confirmedInPeriod
            .filter { it.type == TransactionType.EXPENSE }
            .sumOf { it.amountMinor }
        val refundsMinor = confirmedInPeriod
            .filter { it.type == TransactionType.REFUND }
            .sumOf { it.amountMinor }
        val netExpenseMinor = (grossExpenseMinor - refundsMinor).coerceAtLeast(0L)
        val netFlowMinor = incomeMinor - netExpenseMinor
        val savingsRatePercent = if (incomeMinor > 0L) {
            (netFlowMinor * 100.0) / incomeMinor.toDouble()
        } else {
            0.0
        }

        val monthlyComparison = FinancialCalculator.computeMonthlyComparison(
            transactions = windowTxs,
            anchorUtcMillis = anchorMillis,
            monthsCount = 6,
        )
        val categoryMap = categories.associateBy { it.id }
        val expensesByCategory = FinancialCalculator.computeExpensesByCategory(confirmedInPeriod, categoryMap)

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

    override fun getAnnualIncomeTaxSummary(taxYear: Int): AnnualIncomeTaxSummary {
        val (fromUtc, toUtc) = FinancialCalculator.taxYearBoundsUtc(taxYear)
        val allAccounts = database.accountDao().getAll().map { it.toRecord(it.initialBalanceMinor) }
        val yearTransactions = database.transactionDao()
            .queryFilteredTransactions(
                includeArchivedAccounts = true,
                bankCode = null,
                accountId = null,
                categoryId = null,
                type = null,
                status = null,
                fromUtcMillis = fromUtc,
                toUtcMillis = toUtc,
                search = null,
                limit = DEFAULT_MAX_QUERY_ROWS,
                offset = 0,
            )
            .map { it.toRecord() }

        return FinancialCalculator.computeAnnualIncomeTaxSummary(
            accounts = allAccounts,
            transactions = yearTransactions,
            taxYear = taxYear,
        )
    }

    private fun computeBalanceFromTotals(
        account: AccountEntity,
        totals: List<AccountDirectionTotal>,
    ): Long {
        val credits = totals
            .filter { it.direction == TransactionDirection.CREDIT.name }
            .sumOf { it.totalMinor }
        val debits = totals
            .filter { it.direction == TransactionDirection.DEBIT.name }
            .sumOf { it.totalMinor }
        return if (account.productType == AccountType.CREDIT_CARD.name) {
            account.initialBalanceMinor + debits - credits
        } else {
            account.initialBalanceMinor + credits - debits
        }
    }

    private fun attachCreditCardCycleIfNeeded(record: AccountRecord, nowUtcMillis: Long): AccountRecord {
        if (record.type != AccountType.CREDIT_CARD || record.billingClosingDay == null) {
            return record
        }
        val (cycleStart, cycleEnd) = FinancialCalculator.creditCardCycleBoundsUtc(
            record.billingClosingDay,
            nowUtcMillis,
        )
        val cycleTxs = database.transactionDao()
            .getConfirmedInRange(cycleStart, cycleEnd)
            .filter { it.accountId == record.id }
            .map { it.toRecord() }
        val (_, _, statementAmount) = FinancialCalculator.computeCreditCardStatementCycle(
            account = record,
            transactions = cycleTxs,
            nowUtcMillis = nowUtcMillis,
        )
        return record.copy(
            statementBalanceMinor = statementAmount,
            statementCycleStartUtcMillis = cycleStart,
            statementCycleEndUtcMillis = cycleEnd,
        )
    }

    private fun AccountEntity.toRecord(balanceMinor: Long): AccountRecord =
        AccountRecord(
            id = id,
            bankCode = bankCode,
            name = name,
            type = AccountType.valueOf(productType),
            initialBalanceMinor = initialBalanceMinor,
            cutoffDate = cutoffDate,
            currentBalanceMinor = balanceMinor,
            currency = currency,
            archived = status == STATUS_ARCHIVED,
            billingClosingDay = billingClosingDay,
            paymentDueDay = paymentDueDay,
            gmfEnabled = gmfEnabled,
        )

    private fun CategoryEntity.toRecord(): CategoryRecord =
        CategoryRecord(
            id = id,
            name = name,
            type = CategoryType.valueOf(type),
            icon = icon,
            color = color,
            isSystem = isSystem,
        )

    private fun TransactionEntity.toRecord(
        bankCode: String? = null,
        accountName: String? = null,
        categoryName: String? = null,
        sources: List<TransactionSourceRecord> = emptyList(),
    ): TransactionRecord =
        TransactionRecord(
            id = id,
            accountId = accountId,
            categoryId = categoryId,
            direction = TransactionDirection.valueOf(direction),
            type = TransactionType.valueOf(type),
            amountMinor = amountMinor,
            currency = currency,
            description = description,
            reference = reference,
            transactionAt = transactionAt,
            status = TransactionStatus.valueOf(status),
            createdAt = createdAt,
            updatedAt = updatedAt,
            bankCode = bankCode,
            accountName = accountName,
            categoryName = categoryName,
            sources = sources,
        )

    companion object {
        private const val STATUS_ACTIVE = "ACTIVE"
        private const val STATUS_ARCHIVED = "ARCHIVED"
        private const val SQLITE_BIND_CHUNK_SIZE = 400
        private const val DEFAULT_MAX_QUERY_ROWS = 50_000
    }
}
