package com.personalfinance.repositories

import com.personalfinance.domain.models.FinancialCalculator
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TransactionDirection { CREDIT, DEBIT }
enum class TransactionType { INCOME, EXPENSE, TRANSFER, REFUND, ADJUSTMENT }
enum class TransactionStatus { PENDING, CONFIRMED, REVERSED, REJECTED }
enum class AccountType { SAVINGS, DEPOSIT, CREDIT_CARD, CASH }
enum class CategoryType { INCOME, EXPENSE }

data class AccountRecord(
    val id: String,
    val bankCode: String,
    val name: String,
    val type: AccountType,
    val initialBalanceMinor: Long,
    val cutoffDate: Long = 0L,
    val currentBalanceMinor: Long,
    val currency: String = "COP",
    val archived: Boolean = false,
    val billingClosingDay: Int? = null,
    val paymentDueDay: Int? = null,
    val gmfEnabled: Boolean = false,
    val statementBalanceMinor: Long? = null,
    val statementCycleStartUtcMillis: Long? = null,
    val statementCycleEndUtcMillis: Long? = null,
)

data class CreateAccountInput(
    val bankCode: String,
    val name: String,
    val type: AccountType,
    val initialBalanceMinor: Long,
    val cutoffDate: Long,
    val currency: String = "COP",
    val billingClosingDay: Int? = null,
    val paymentDueDay: Int? = null,
    val gmfEnabled: Boolean = false,
)

data class UpdateAccountInput(
    val id: String,
    val bankCode: String? = null,
    val name: String? = null,
    val type: AccountType? = null,
    val initialBalanceMinor: Long? = null,
    val cutoffDate: Long? = null,
    val archived: Boolean? = null,
    val billingClosingDay: Int? = null,
    val paymentDueDay: Int? = null,
    val gmfEnabled: Boolean? = null,
)

data class CategoryRecord(
    val id: String,
    val name: String,
    val type: CategoryType,
    val icon: String,
    val color: String,
    val isSystem: Boolean = false,
)

data class CreateCategoryInput(
    val name: String,
    val type: CategoryType,
    val icon: String,
    val color: String,
)

data class UpdateCategoryInput(
    val id: String,
    val name: String? = null,
    val icon: String? = null,
    val color: String? = null,
)

data class TransactionSourceRecord(
    val id: String,
    val sourceType: String,
    val sourceIdentifier: String,
    val createdAt: Long,
)

data class TransactionRecord(
    val id: String,
    val accountId: String,
    val categoryId: String?,
    val direction: TransactionDirection,
    val type: TransactionType,
    val amountMinor: Long,
    val currency: String = "COP",
    val description: String,
    val reference: String? = null,
    val transactionAt: Long,
    val status: TransactionStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val bankCode: String? = null,
    val accountName: String? = null,
    val categoryName: String? = null,
    val sources: List<TransactionSourceRecord> = emptyList(),
)

data class TransactionQuery(
    val bankCode: String? = null,
    val accountId: String? = null,
    val categoryId: String? = null,
    val type: TransactionType? = null,
    val status: TransactionStatus? = null,
    val fromUtcMillis: Long? = null,
    val toUtcMillis: Long? = null,
    val search: String? = null,
    val includeArchivedAccounts: Boolean = false,
    val limit: Int? = null,
    val offset: Int = 0,
)

data class CreateTransactionInput(
    val accountId: String,
    val categoryId: String? = null,
    val direction: TransactionDirection,
    val type: TransactionType,
    val amountMinor: Long,
    val currency: String = "COP",
    val description: String,
    val reference: String? = null,
    val transactionAt: Long,
    val status: TransactionStatus = TransactionStatus.CONFIRMED,
    val sourceType: String = "MANUAL",
    val sourceIdentifier: String? = null,
)

data class UpdateTransactionInput(
    val id: String,
    val accountId: String? = null,
    val categoryId: String? = null,
    val direction: TransactionDirection? = null,
    val type: TransactionType? = null,
    val description: String? = null,
    val status: TransactionStatus? = null,
    val amountMinor: Long? = null,
    val reference: String? = null,
    val transactionAt: Long? = null,
)

data class DashboardQuery(
    val fromUtcMillis: Long? = null,
    val toUtcMillis: Long? = null,
)

data class MonthlyComparisonPoint(
    val monthKey: String,
    val label: String,
    val incomeMinor: Long,
    val expenseMinor: Long,
)

data class CategoryExpenseBreakdown(
    val categoryId: String,
    val categoryName: String,
    val color: String,
    val amountMinor: Long,
)

data class DashboardData(
    val availableCashMinor: Long,
    val totalDebtMinor: Long,
    val incomeMinor: Long,
    val expenseMinor: Long,
    val netFlowMinor: Long,
    val savingsRatePercent: Double,
    val assetsMinor: Long,
    val liabilitiesMinor: Long,
    val netWorthMinor: Long,
    val balanceLabel: String = "Saldo registrado",
    val accounts: List<AccountRecord> = emptyList(),
    val monthlyComparison: List<MonthlyComparisonPoint> = emptyList(),
    val expensesByCategory: List<CategoryExpenseBreakdown> = emptyList(),
)

data class BankAnnualIncomeBreakdown(
    val bankCode: String,
    val bankName: String,
    val amountMinor: Long,
    val transactionCount: Int,
)

data class AnnualIncomeTaxSummary(
    val taxYear: Int,
    val declarationYear: Int,
    val uvtVerified: Boolean,
    val uvtValueMinor: Long?,
    val thresholdUvt: Int,
    val thresholdMinor: Long?,
    val totalIncomeMinor: Long,
    val remainingMinor: Long?,
    val progressPercent: Double?,
    val exceededReference: Boolean,
    val confirmedIncomeCount: Int,
    val pendingIncomeCount: Int,
    val excludedTransfersMinor: Long,
    val excludedRefundsAndAdjustmentsMinor: Long,
    val bankSelfTransfersCreditMinor: Long = 0L,
    val estimatedBankConsignmentsMinor: Long = 0L,
    val bankConsignmentsRemainingMinor: Long? = null,
    val bankConsignmentsProgressPercent: Double? = null,
    val bankConsignmentsExceeded: Boolean = false,
    val creditCardConsumptionMinor: Long = 0L,
    val creditCardRefundsMinor: Long = 0L,
    val creditCardTransactionCount: Int = 0,
    val creditCardRemainingMinor: Long? = null,
    val creditCardProgressPercent: Double? = null,
    val creditCardExceeded: Boolean = false,
    val normativeSource: String,
    val byBankBreakdown: List<BankAnnualIncomeBreakdown> = emptyList(),
)

interface FinanceRepository {
    fun getAccounts(includeArchived: Boolean = false): List<AccountRecord>
    fun createAccount(input: CreateAccountInput): AccountRecord
    fun updateAccount(input: UpdateAccountInput): AccountRecord
    fun archiveAccount(id: String, archived: Boolean): AccountRecord

    fun getCategories(type: CategoryType? = null): List<CategoryRecord>
    fun createCategory(input: CreateCategoryInput): CategoryRecord
    fun updateCategory(input: UpdateCategoryInput): CategoryRecord
    fun deleteCategory(id: String)

    fun getTransactions(query: TransactionQuery): List<TransactionRecord>
    fun createTransaction(input: CreateTransactionInput): TransactionRecord
    fun updateTransaction(input: UpdateTransactionInput): TransactionRecord
    fun voidTransaction(id: String): TransactionRecord

    fun getDashboard(query: DashboardQuery): DashboardData
    fun getAnnualIncomeTaxSummary(taxYear: Int = 2026): AnnualIncomeTaxSummary
}

object FinanceValidators {
    private val VALID_BANKS = setOf("NEQUI", "NU", "CAJA_SOCIAL", "CASH")

    fun validateCreateAccount(input: CreateAccountInput) {
        require(VALID_BANKS.contains(input.bankCode.trim().uppercase())) {
            "Unsupported bank code: ${input.bankCode}"
        }
        require(input.name.isNotBlank()) { "Account name must not be blank" }
        require(input.currency.trim().equals("COP", ignoreCase = true)) {
            "Only COP currency is supported in v1.0.0"
        }
        input.billingClosingDay?.let {
            require(it in 1..31) { "El día de corte debe estar entre 1 y 31." }
        }
        input.paymentDueDay?.let {
            require(it in 1..31) { "El día límite de pago debe estar entre 1 y 31." }
        }
    }

    fun validateCreateCategory(input: CreateCategoryInput) {
        require(input.name.isNotBlank()) { "Category name must not be blank" }
        require(input.icon.isNotBlank()) { "Category icon must not be blank" }
        require(input.color.isNotBlank()) { "Category color must not be blank" }
    }

    fun validateCreateTransaction(input: CreateTransactionInput) {
        require(input.accountId.isNotBlank()) { "accountId must not be blank" }
        require(input.description.isNotBlank()) { "description must not be blank" }
        require(input.amountMinor > 0L) { "amountMinor must be greater than 0" }
        require(input.currency.trim().equals("COP", ignoreCase = true)) {
            "Only COP currency is supported in v1.0.0"
        }
        require(input.transactionAt > 0L) { "transactionAt must be a positive UTC epoch millis" }
    }
}

/**
 * In-memory implementation used exclusively for fast JVM unit tests.
 * Production Android builds use [RoomFinanceRepository] backed by Room + SQLCipher.
 */
class InMemoryFinanceRepository(
    private val clockUtcMillis: () -> Long = { System.currentTimeMillis() },
) : FinanceRepository {

    private val accounts = ConcurrentHashMap<String, AccountRecord>()
    private val categories = ConcurrentHashMap<String, CategoryRecord>()
    private val transactions = ConcurrentHashMap<String, TransactionRecord>()

    override fun getAccounts(includeArchived: Boolean): List<AccountRecord> {
        val allTxs = transactions.values.toList()
        val now = clockUtcMillis()
        return accounts.values
            .filter { includeArchived || !it.archived }
            .sortedBy { it.name }
            .map { acc ->
                val balance = FinancialCalculator.computeAccountBalanceMinor(acc, allTxs)
                if (acc.type == AccountType.CREDIT_CARD && acc.billingClosingDay != null) {
                    val (cycleStart, cycleEnd, cycleAmount) =
                        FinancialCalculator.computeCreditCardStatementCycle(acc, allTxs, now)
                    acc.copy(
                        currentBalanceMinor = balance,
                        statementBalanceMinor = cycleAmount,
                        statementCycleStartUtcMillis = cycleStart,
                        statementCycleEndUtcMillis = cycleEnd,
                    )
                } else {
                    acc.copy(currentBalanceMinor = balance)
                }
            }
    }

    override fun createAccount(input: CreateAccountInput): AccountRecord {
        FinanceValidators.validateCreateAccount(input)
        val record = AccountRecord(
            id = UUID.randomUUID().toString(),
            bankCode = input.bankCode.trim().uppercase(),
            name = input.name.trim(),
            type = input.type,
            initialBalanceMinor = input.initialBalanceMinor,
            cutoffDate = input.cutoffDate,
            currentBalanceMinor = input.initialBalanceMinor,
            currency = "COP",
            archived = false,
            billingClosingDay = if (input.type == AccountType.CREDIT_CARD) input.billingClosingDay else null,
            paymentDueDay = if (input.type == AccountType.CREDIT_CARD) input.paymentDueDay else null,
            gmfEnabled = if (input.type == AccountType.SAVINGS || input.type == AccountType.DEPOSIT) input.gmfEnabled else false,
        )
        accounts[record.id] = record
        return record
    }

    override fun updateAccount(input: UpdateAccountInput): AccountRecord {
        val existing = accounts[input.id]
            ?: throw NoSuchElementException("Account not found: ${input.id}")
        input.billingClosingDay?.let {
            require(it in 1..31) { "El día de corte debe estar entre 1 y 31." }
        }
        input.paymentDueDay?.let {
            require(it in 1..31) { "El día límite de pago debe estar entre 1 y 31." }
        }
        val nextType = input.type ?: existing.type
        val updated = existing.copy(
            bankCode = input.bankCode?.trim()?.uppercase() ?: existing.bankCode,
            name = input.name?.trim()?.also { require(it.isNotEmpty()) { "Account name must not be blank" } }
                ?: existing.name,
            type = nextType,
            initialBalanceMinor = input.initialBalanceMinor ?: existing.initialBalanceMinor,
            cutoffDate = input.cutoffDate ?: existing.cutoffDate,
            archived = input.archived ?: existing.archived,
            billingClosingDay = if (nextType == AccountType.CREDIT_CARD) {
                input.billingClosingDay ?: existing.billingClosingDay
            } else {
                null
            },
            paymentDueDay = if (nextType == AccountType.CREDIT_CARD) {
                input.paymentDueDay ?: existing.paymentDueDay
            } else {
                null
            },
            gmfEnabled = if (nextType == AccountType.SAVINGS || nextType == AccountType.DEPOSIT) {
                input.gmfEnabled ?: existing.gmfEnabled
            } else {
                false
            },
        )
        accounts[updated.id] = updated
        return updated.copy(
            currentBalanceMinor = FinancialCalculator.computeAccountBalanceMinor(
                updated,
                transactions.values.toList(),
            ),
        )
    }

    override fun archiveAccount(id: String, archived: Boolean): AccountRecord =
        updateAccount(UpdateAccountInput(id = id, archived = archived))

    override fun getCategories(type: CategoryType?): List<CategoryRecord> =
        categories.values
            .filter { type == null || it.type == type }
            .sortedBy { it.name }

    override fun createCategory(input: CreateCategoryInput): CategoryRecord {
        FinanceValidators.validateCreateCategory(input)
        val record = CategoryRecord(
            id = UUID.randomUUID().toString(),
            name = input.name.trim(),
            type = input.type,
            icon = input.icon.trim(),
            color = input.color.trim(),
            isSystem = false,
        )
        categories[record.id] = record
        return record
    }

    override fun updateCategory(input: UpdateCategoryInput): CategoryRecord {
        val existing = categories[input.id]
            ?: throw NoSuchElementException("Category not found: ${input.id}")
        val updated = existing.copy(
            name = input.name?.trim()?.also { require(it.isNotEmpty()) { "Category name must not be blank" } }
                ?: existing.name,
            icon = input.icon?.trim() ?: existing.icon,
            color = input.color?.trim() ?: existing.color,
        )
        categories[updated.id] = updated
        return updated
    }

    override fun deleteCategory(id: String) {
        val existing = categories[id]
            ?: throw NoSuchElementException("Category not found: $id")
        require(!existing.isSystem) { "No puedes eliminar una categoría base del sistema." }
        val inUse = transactions.values.any { it.categoryId == id }
        require(!inUse) { "No puedes eliminar esta categoría porque tiene movimientos asociados." }
        categories.remove(id)
    }

    override fun getTransactions(query: TransactionQuery): List<TransactionRecord> {
        val base = transactions.values
            .asSequence()
            .filter { tx ->
                val acc = accounts[tx.accountId]
                query.includeArchivedAccounts || acc == null || !acc.archived
            }
            .filter { query.bankCode == null || accounts[it.accountId]?.bankCode.equals(query.bankCode, ignoreCase = true) }
            .filter { query.accountId == null || it.accountId == query.accountId }
            .filter { query.categoryId == null || it.categoryId == query.categoryId }
            .filter { query.type == null || it.type == query.type }
            .filter { query.status == null || it.status == query.status }
            .filter { query.fromUtcMillis == null || it.transactionAt >= query.fromUtcMillis }
            .filter { query.toUtcMillis == null || it.transactionAt <= query.toUtcMillis }
            .filter {
                val q = query.search?.trim()
                q.isNullOrEmpty() ||
                    it.description.contains(q, ignoreCase = true) ||
                    (it.reference?.contains(q, ignoreCase = true) == true)
            }
            .sortedByDescending { it.transactionAt }
            .drop(query.offset.coerceAtLeast(0))

        val sliced = if (query.limit != null && query.limit > 0) base.take(query.limit) else base
        return sliced
            .map { tx ->
                val acc = accounts[tx.accountId]
                val cat = tx.categoryId?.let { categories[it] }
                tx.copy(
                    bankCode = acc?.bankCode,
                    accountName = acc?.name,
                    categoryName = cat?.name,
                )
            }
            .toList()
    }

    override fun createTransaction(input: CreateTransactionInput): TransactionRecord {
        FinanceValidators.validateCreateTransaction(input)
        val now = clockUtcMillis()
        val txId = UUID.randomUUID().toString()
        val source = TransactionSourceRecord(
            id = UUID.randomUUID().toString(),
            sourceType = input.sourceType,
            sourceIdentifier = input.sourceIdentifier ?: txId,
            createdAt = now,
        )
        val record = TransactionRecord(
            id = txId,
            accountId = input.accountId.trim(),
            categoryId = input.categoryId?.trim()?.takeIf { it.isNotEmpty() },
            direction = input.direction,
            type = input.type,
            amountMinor = input.amountMinor,
            currency = "COP",
            description = input.description.trim(),
            reference = input.reference?.trim()?.takeIf { it.isNotEmpty() },
            transactionAt = input.transactionAt,
            status = input.status,
            createdAt = now,
            updatedAt = now,
            sources = listOf(source),
        )
        transactions[record.id] = record
        return record
    }

    override fun updateTransaction(input: UpdateTransactionInput): TransactionRecord {
        require(input.id.isNotBlank()) { "id must not be blank" }
        val existing = transactions[input.id]
            ?: throw NoSuchElementException("Transaction not found: ${input.id}")

        input.amountMinor?.let { require(it > 0L) { "amountMinor must be greater than 0" } }
        input.description?.let { require(it.isNotBlank()) { "description must not be blank" } }

        val updated = existing.copy(
            accountId = input.accountId?.trim() ?: existing.accountId,
            categoryId = input.categoryId?.trim()?.takeIf { it.isNotEmpty() } ?: existing.categoryId,
            direction = input.direction ?: existing.direction,
            type = input.type ?: existing.type,
            description = input.description?.trim() ?: existing.description,
            status = input.status ?: existing.status,
            amountMinor = input.amountMinor ?: existing.amountMinor,
            reference = input.reference?.trim()?.takeIf { it.isNotEmpty() } ?: existing.reference,
            transactionAt = input.transactionAt ?: existing.transactionAt,
            updatedAt = clockUtcMillis(),
        )
        transactions[updated.id] = updated
        return updated
    }

    override fun voidTransaction(id: String): TransactionRecord =
        updateTransaction(UpdateTransactionInput(id = id, status = TransactionStatus.REVERSED))

    override fun getDashboard(query: DashboardQuery): DashboardData =
        FinancialCalculator.computeDashboard(
            accounts = accounts.values.toList(),
            transactions = transactions.values.toList(),
            categories = categories.values.toList(),
            fromUtcMillis = query.fromUtcMillis,
            toUtcMillis = query.toUtcMillis,
            referenceUtcMillis = clockUtcMillis(),
        )

    override fun getAnnualIncomeTaxSummary(taxYear: Int): AnnualIncomeTaxSummary =
        FinancialCalculator.computeAnnualIncomeTaxSummary(
            accounts = accounts.values.toList(),
            transactions = transactions.values.toList(),
            taxYear = taxYear,
        )
}
