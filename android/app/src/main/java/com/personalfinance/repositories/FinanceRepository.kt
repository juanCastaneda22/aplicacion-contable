package com.personalfinance.repositories

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TransactionDirection { CREDIT, DEBIT }
enum class TransactionType { INCOME, EXPENSE, TRANSFER, REFUND, ADJUSTMENT }
enum class TransactionStatus { PENDING, CONFIRMED, REVERSED, REJECTED }
enum class AccountType { SAVINGS, DEPOSIT, CREDIT_CARD }

data class AccountRecord(
    val id: String,
    val bankCode: String,
    val name: String,
    val type: AccountType,
    val initialBalanceMinor: Long,
    val currentBalanceMinor: Long,
    val currency: String = "COP",
    val archived: Boolean = false,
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
)

data class TransactionQuery(
    val accountId: String? = null,
    val categoryId: String? = null,
    val type: TransactionType? = null,
    val status: TransactionStatus? = null,
    val fromUtcMillis: Long? = null,
    val toUtcMillis: Long? = null,
    val search: String? = null,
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
)

data class UpdateTransactionInput(
    val id: String,
    val categoryId: String? = null,
    val description: String? = null,
    val status: TransactionStatus? = null,
    val amountMinor: Long? = null,
    val reference: String? = null,
)

data class DashboardQuery(
    val fromUtcMillis: Long? = null,
    val toUtcMillis: Long? = null,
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
)

interface FinanceRepository {
    fun getAccounts(): List<AccountRecord>
    fun getTransactions(query: TransactionQuery): List<TransactionRecord>
    fun createTransaction(input: CreateTransactionInput): TransactionRecord
    fun updateTransaction(input: UpdateTransactionInput): TransactionRecord
    fun getDashboard(query: DashboardQuery): DashboardData
}

/**
 * Lightweight in-memory repository facade for Fase 1 contract validation.
 * Will be replaced by the Room + SQLCipher repository in Fase 2 without changing
 * the FinanceBridgePlugin contract.
 */
class InMemoryFinanceRepository(
    private val clockUtcMillis: () -> Long = { System.currentTimeMillis() },
) : FinanceRepository {

    private val accounts = ConcurrentHashMap<String, AccountRecord>()
    private val transactions = ConcurrentHashMap<String, TransactionRecord>()

    override fun getAccounts(): List<AccountRecord> =
        accounts.values.sortedBy { it.name }.map { account ->
            account.copy(currentBalanceMinor = computeAccountBalance(account))
        }

    override fun getTransactions(query: TransactionQuery): List<TransactionRecord> =
        transactions.values
            .asSequence()
            .filter { query.accountId == null || it.accountId == query.accountId }
            .filter { query.categoryId == null || it.categoryId == query.categoryId }
            .filter { query.type == null || it.type == query.type }
            .filter { query.status == null || it.status == query.status }
            .filter { query.fromUtcMillis == null || it.transactionAt >= query.fromUtcMillis }
            .filter { query.toUtcMillis == null || it.transactionAt <= query.toUtcMillis }
            .filter {
                query.search.isNullOrBlank() ||
                    it.description.contains(query.search, ignoreCase = true)
            }
            .sortedByDescending { it.transactionAt }
            .toList()

    override fun createTransaction(input: CreateTransactionInput): TransactionRecord {
        validateCreate(input)
        val now = clockUtcMillis()
        val record = TransactionRecord(
            id = UUID.randomUUID().toString(),
            accountId = input.accountId.trim(),
            categoryId = input.categoryId?.trim()?.takeIf { it.isNotEmpty() },
            direction = input.direction,
            type = input.type,
            amountMinor = input.amountMinor,
            currency = input.currency.trim().uppercase(),
            description = input.description.trim(),
            reference = input.reference?.trim()?.takeIf { it.isNotEmpty() },
            transactionAt = input.transactionAt,
            status = input.status,
            createdAt = now,
            updatedAt = now,
        )
        transactions[record.id] = record
        return record
    }

    override fun updateTransaction(input: UpdateTransactionInput): TransactionRecord {
        require(input.id.isNotBlank()) { "id must not be blank" }
        val existing = transactions[input.id]
            ?: throw NoSuchElementException("Transaction not found: ${input.id}")

        input.amountMinor?.let {
            require(it > 0L) { "amountMinor must be greater than 0" }
        }
        input.description?.let {
            require(it.isNotBlank()) { "description must not be blank" }
        }

        val updated = existing.copy(
            categoryId = input.categoryId?.trim()?.takeIf { it.isNotEmpty() } ?: existing.categoryId,
            description = input.description?.trim() ?: existing.description,
            status = input.status ?: existing.status,
            amountMinor = input.amountMinor ?: existing.amountMinor,
            reference = input.reference?.trim()?.takeIf { it.isNotEmpty() } ?: existing.reference,
            updatedAt = clockUtcMillis(),
        )
        transactions[updated.id] = updated
        return updated
    }

    override fun getDashboard(query: DashboardQuery): DashboardData {
        val currentAccounts = getAccounts().filterNot { it.archived }
        val availableCash = currentAccounts
            .filter { it.type != AccountType.CREDIT_CARD }
            .sumOf { it.currentBalanceMinor }
        val totalDebt = currentAccounts
            .filter { it.type == AccountType.CREDIT_CARD }
            .sumOf { it.currentBalanceMinor.coerceAtLeast(0L) }

        val periodConfirmed = transactions.values
            .asSequence()
            .filter { it.status == TransactionStatus.CONFIRMED }
            .filter { query.fromUtcMillis == null || it.transactionAt >= query.fromUtcMillis }
            .filter { query.toUtcMillis == null || it.transactionAt <= query.toUtcMillis }
            .toList()

        val income = periodConfirmed
            .filter { it.type == TransactionType.INCOME }
            .sumOf { it.amountMinor }

        val grossExpense = periodConfirmed
            .filter { it.type == TransactionType.EXPENSE }
            .sumOf { it.amountMinor }
        val refunds = periodConfirmed
            .filter { it.type == TransactionType.REFUND }
            .sumOf { it.amountMinor }
        val netExpense = (grossExpense - refunds).coerceAtLeast(0L)

        val netFlow = income - netExpense
        val savingsRate = if (income > 0L) (netFlow.toDouble() / income.toDouble()) * 100.0 else 0.0

        return DashboardData(
            availableCashMinor = availableCash,
            totalDebtMinor = totalDebt,
            incomeMinor = income,
            expenseMinor = netExpense,
            netFlowMinor = netFlow,
            savingsRatePercent = savingsRate,
            assetsMinor = availableCash,
            liabilitiesMinor = totalDebt,
            netWorthMinor = availableCash - totalDebt,
        )
    }

    private fun computeAccountBalance(account: AccountRecord): Long {
        val confirmed = transactions.values
            .filter { it.accountId == account.id && it.status == TransactionStatus.CONFIRMED }

        return if (account.type == AccountType.CREDIT_CARD) {
            val charges = confirmed
                .filter { it.direction == TransactionDirection.DEBIT }
                .sumOf { it.amountMinor }
            val payments = confirmed
                .filter { it.direction == TransactionDirection.CREDIT }
                .sumOf { it.amountMinor }
            account.initialBalanceMinor + charges - payments
        } else {
            val credits = confirmed
                .filter { it.direction == TransactionDirection.CREDIT }
                .sumOf { it.amountMinor }
            val debits = confirmed
                .filter { it.direction == TransactionDirection.DEBIT }
                .sumOf { it.amountMinor }
            account.initialBalanceMinor + credits - debits
        }
    }

    private fun validateCreate(input: CreateTransactionInput) {
        require(input.accountId.isNotBlank()) { "accountId must not be blank" }
        require(input.description.isNotBlank()) { "description must not be blank" }
        require(input.amountMinor > 0L) { "amountMinor must be greater than 0" }
        require(input.currency.trim().equals("COP", ignoreCase = true)) {
            "Only COP currency is supported in v1.0.0"
        }
        require(input.transactionAt > 0L) { "transactionAt must be a positive UTC epoch millis" }
    }
}
