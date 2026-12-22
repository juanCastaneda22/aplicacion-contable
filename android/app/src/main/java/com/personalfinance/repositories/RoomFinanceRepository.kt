package com.personalfinance.repositories

import com.personalfinance.database.FinanceDatabase
import com.personalfinance.database.entities.AccountEntity
import com.personalfinance.database.entities.CategoryEntity
import com.personalfinance.database.entities.TransactionEntity
import com.personalfinance.database.entities.TransactionSourceEntity
import com.personalfinance.domain.models.FinancialCalculator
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
        val allTxs = database.transactionDao().getAll().map { it.toRecord() }
        return entities.map { entity ->
            val base = entity.toRecord(entity.initialBalanceMinor)
            base.copy(currentBalanceMinor = FinancialCalculator.computeAccountBalanceMinor(base, allTxs))
        }
    }

    override fun createAccount(input: CreateAccountInput): AccountRecord {
        FinanceValidators.validateCreateAccount(input)
        val bankCode = input.bankCode.trim().uppercase()
        require(database.bankDao().getByCode(bankCode) != null) {
            "Bank not found: $bankCode"
        }

        val now = clockUtcMillis()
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
        )
        database.accountDao().insert(entity)
        return entity.toRecord(entity.initialBalanceMinor)
    }

    override fun updateAccount(input: UpdateAccountInput): AccountRecord {
        val existing = database.accountDao().getById(input.id)
            ?: throw NoSuchElementException("Account not found: ${input.id}")

        val updated = existing.copy(
            bankCode = input.bankCode?.trim()?.uppercase() ?: existing.bankCode,
            name = input.name?.trim()?.also { require(it.isNotEmpty()) { "Account name must not be blank" } }
                ?: existing.name,
            productType = input.type?.name ?: existing.productType,
            initialBalanceMinor = input.initialBalanceMinor ?: existing.initialBalanceMinor,
            cutoffDate = input.cutoffDate ?: existing.cutoffDate,
            status = input.archived?.let { if (it) STATUS_ARCHIVED else STATUS_ACTIVE } ?: existing.status,
            updatedAt = clockUtcMillis(),
        )
        database.accountDao().update(updated)
        val allTxs = database.transactionDao().getAll().map { it.toRecord() }
        val base = updated.toRecord(updated.initialBalanceMinor)
        return base.copy(currentBalanceMinor = FinancialCalculator.computeAccountBalanceMinor(base, allTxs))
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

    override fun getTransactions(query: TransactionQuery): List<TransactionRecord> {
        val accountsById = database.accountDao().getAll().associateBy { it.id }
        val categoriesById = database.categoryDao().getAll().associateBy { it.id }
        val sourcesByTxId = database.transactionSourceDao().getAll().groupBy { it.transactionId }

        return database.transactionDao().getAll()
            .asSequence()
            .filter { tx ->
                val acc = accountsById[tx.accountId]
                query.includeArchivedAccounts || (acc != null && acc.status == STATUS_ACTIVE)
            }
            .filter { tx ->
                query.bankCode == null ||
                    accountsById[tx.accountId]?.bankCode.equals(query.bankCode, ignoreCase = true)
            }
            .filter { query.accountId == null || it.accountId == query.accountId }
            .filter { query.categoryId == null || it.categoryId == query.categoryId }
            .filter { query.type == null || it.type == query.type.name }
            .filter { query.status == null || it.status == query.status.name }
            .filter { query.fromUtcMillis == null || it.transactionAt >= query.fromUtcMillis }
            .filter { query.toUtcMillis == null || it.transactionAt <= query.toUtcMillis }
            .filter {
                query.search.isNullOrBlank() ||
                    it.description.contains(query.search, ignoreCase = true)
            }
            .map { tx ->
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
            .toList()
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
        val accounts = database.accountDao().getAll().map { it.toRecord(it.initialBalanceMinor) }
        val transactions = database.transactionDao().getAll().map { it.toRecord() }
        val categories = database.categoryDao().getAll().map { it.toRecord() }

        return FinancialCalculator.computeDashboard(
            accounts = accounts,
            transactions = transactions,
            categories = categories,
            fromUtcMillis = query.fromUtcMillis,
            toUtcMillis = query.toUtcMillis,
            referenceUtcMillis = clockUtcMillis(),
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
    }
}
