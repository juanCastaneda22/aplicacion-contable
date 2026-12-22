package com.personalfinance.repositories

import android.util.Base64
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.database.entities.ClassificationRuleEntity
import com.personalfinance.database.entities.ImportEntity
import com.personalfinance.database.entities.ReconciliationEntity
import com.personalfinance.database.entities.TransactionEntity
import com.personalfinance.database.entities.TransactionSourceEntity
import com.personalfinance.database.entities.TransferEntity
import com.personalfinance.domain.classification.ClassificationEngine
import com.personalfinance.domain.classification.ClassificationRuleRecord
import com.personalfinance.domain.classification.RuleMatchType
import com.personalfinance.domain.deduplication.ExistingSourceRef
import com.personalfinance.domain.deduplication.ExistingTxSnapshot
import com.personalfinance.domain.models.MovementPipeline
import com.personalfinance.domain.models.PipelineDecision
import com.personalfinance.domain.reconciliation.ReconciliationPreview
import com.personalfinance.domain.reconciliation.ReconciliationRecord
import com.personalfinance.domain.reconciliation.ReconciliationService
import com.personalfinance.domain.transfers.TransferConfidence
import com.personalfinance.domain.transfers.TransferDetector
import com.personalfinance.importers.ImportHistoryRecord
import com.personalfinance.importers.PreviewRowStatus
import com.personalfinance.importers.StatementFormat
import com.personalfinance.importers.StatementImportPreview
import com.personalfinance.importers.StatementImportService
import com.personalfinance.integrations.NormalizedMovement
import com.personalfinance.notifications.ProcessingOutcome
import java.util.UUID

data class SuggestedTransferView(
    val id: String,
    val debitTransactionId: String,
    val creditTransactionId: String,
    val debitAccountId: String,
    val creditAccountId: String,
    val debitAccountName: String,
    val creditAccountName: String,
    val amountMinor: Long,
    val transactionAt: Long,
    val isCreditCardPayment: Boolean,
    val confidence: String,
    val status: String, // SUGGESTED | CONFIRMED | REJECTED
)

/**
 * Coordinates Fase 3 automation operations atomically against encrypted Room/SQLite.
 */
class AutomationRepository(
    private val database: FinanceDatabase,
    private val financeRepository: FinanceRepository = RoomFinanceRepository(database),
    private val importService: StatementImportService = StatementImportService(),
    private val transferDetector: TransferDetector = TransferDetector(),
    private val reconciliationService: ReconciliationService = ReconciliationService(),
    private val pipeline: MovementPipeline = MovementPipeline(),
    private val clockUtcMillis: () -> Long = { System.currentTimeMillis() },
) {
    fun getClassificationRules(): List<ClassificationRuleRecord> {
        ensureDefaultRulesSeeded()
        return database.classificationRuleDao().getAll().map {
            ClassificationRuleRecord(
                id = it.id,
                pattern = it.pattern,
                matchType = RuleMatchType.valueOf(it.matchType),
                categoryId = it.categoryId,
                priority = it.priority,
                enabled = it.enabled,
            )
        }
    }

    fun createClassificationRule(
        pattern: String,
        matchType: RuleMatchType,
        categoryId: String,
        priority: Int = 95,
    ): ClassificationRuleRecord {
        val cleanPattern = pattern.trim()
        require(cleanPattern.isNotEmpty()) { "pattern is required" }
        require(database.categoryDao().getById(categoryId) != null) { "Category not found: $categoryId" }
        if (matchType == RuleMatchType.REGEX) {
            runCatching { Regex(cleanPattern) }.getOrElse {
                throw IllegalArgumentException("Invalid regex pattern")
            }
        }
        val now = clockUtcMillis()
        val entity = ClassificationRuleEntity(
            id = UUID.randomUUID().toString(),
            pattern = cleanPattern,
            matchType = matchType.name,
            categoryId = categoryId,
            priority = priority,
            enabled = true,
            createdAt = now,
            updatedAt = now,
        )
        database.classificationRuleDao().insert(entity)
        return ClassificationRuleRecord(entity.id, entity.pattern, matchType, entity.categoryId, entity.priority, true)
    }

    fun ingestNotificationMovement(movement: NormalizedMovement): ProcessingOutcome {
        val rules = getClassificationRules()
        val accounts = financeRepository.getAccounts(includeArchived = false)
            .filter { it.bankCode.equals(movement.bank.name, ignoreCase = true) }
        val targetAccountId = if (accounts.size == 1) accounts.first().id else null

        val existingSources = database.transactionSourceDao().getAll().map {
            ExistingSourceRef(it.transactionId, it.sourceType, it.sourceIdentifier, it.payloadHash)
        }
        val existingTxs = database.transactionDao().getAll().map {
            ExistingTxSnapshot(
                it.id,
                it.accountId,
                it.amountMinor,
                TransactionDirection.valueOf(it.direction),
                it.description,
                it.reference,
                it.transactionAt,
            )
        }

        val decision = pipeline.evaluate(movement, targetAccountId, existingSources, existingTxs, rules)
        return when (decision) {
            is PipelineDecision.IgnoreDuplicate -> ProcessingOutcome.IGNORED
            is PipelineDecision.LinkExistingSource -> {
                database.transactionSourceDao().insert(
                    TransactionSourceEntity(
                        id = UUID.randomUUID().toString(),
                        transactionId = decision.existingTransactionId,
                        sourceType = movement.sourceType,
                        sourceIdentifier = movement.sourceIdentifier,
                        payloadHash = decision.payloadHash,
                        createdAt = clockUtcMillis(),
                    ),
                )
                ProcessingOutcome.PROCESSED
            }
            is PipelineDecision.SavePendingReview -> {
                if (targetAccountId != null) {
                    val now = clockUtcMillis()
                    val txId = UUID.randomUUID().toString()
                    database.runInTransaction {
                        database.transactionDao().insert(
                            TransactionEntity(
                                id = txId,
                                accountId = targetAccountId,
                                categoryId = decision.suggestedCategoryId,
                                direction = movement.direction.name,
                                type = movement.type.name,
                                amountMinor = movement.amountMinor,
                                currency = movement.currency,
                                description = movement.description,
                                reference = movement.reference,
                                transactionAt = movement.transactionAtUtcMillis,
                                status = TransactionStatus.PENDING.name,
                                createdAt = now,
                                updatedAt = now,
                            ),
                        )
                        database.transactionSourceDao().insert(
                            TransactionSourceEntity(
                                id = UUID.randomUUID().toString(),
                                transactionId = txId,
                                sourceType = movement.sourceType,
                                sourceIdentifier = movement.sourceIdentifier,
                                payloadHash = decision.payloadHash,
                                createdAt = now,
                            ),
                        )
                    }
                }
                ProcessingOutcome.PENDING_REVIEW
            }
            is PipelineDecision.SaveMovement -> {
                val now = clockUtcMillis()
                val txId = UUID.randomUUID().toString()
                database.runInTransaction {
                    database.transactionDao().insert(
                        TransactionEntity(
                            id = txId,
                            accountId = targetAccountId!!,
                            categoryId = decision.categoryId,
                            direction = movement.direction.name,
                            type = movement.type.name,
                            amountMinor = movement.amountMinor,
                            currency = movement.currency,
                            description = movement.description,
                            reference = movement.reference,
                            transactionAt = movement.transactionAtUtcMillis,
                            status = decision.status.name,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    database.transactionSourceDao().insert(
                        TransactionSourceEntity(
                            id = UUID.randomUUID().toString(),
                            transactionId = txId,
                            sourceType = movement.sourceType,
                            sourceIdentifier = movement.sourceIdentifier,
                            payloadHash = decision.payloadHash,
                            createdAt = now,
                        ),
                    )
                }
                ProcessingOutcome.PROCESSED
            }
        }
    }

    fun getSuggestedTransfers(): List<SuggestedTransferView> {
        val accounts = financeRepository.getAccounts(includeArchived = false)
        val accountMap = accounts.associateBy { it.id }
        val transactions = financeRepository.getTransactions(TransactionQuery(includeArchivedAccounts = false))
        val txMap = transactions.associateBy { it.id }

        val stored = database.transferDao().getAll()
        val linkedIds = stored.flatMap { listOf(it.debitTransactionId, it.creditTransactionId) }.toSet()

        // Persist newly detected pairs as SUGGESTED.
        val detected = transferDetector.detectMatches(accounts, transactions, linkedIds)
        val now = clockUtcMillis()
        detected.forEach { match ->
            database.transferDao().insert(
                TransferEntity(
                    id = UUID.randomUUID().toString(),
                    debitTransactionId = match.debitTransactionId,
                    creditTransactionId = match.creditTransactionId,
                    status = "SUGGESTED",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }

        return database.transferDao().getAll().mapNotNull { entity ->
            val debitTx = txMap[entity.debitTransactionId] ?: return@mapNotNull null
            val creditTx = txMap[entity.creditTransactionId] ?: return@mapNotNull null
            val debitAcc = accountMap[debitTx.accountId] ?: return@mapNotNull null
            val creditAcc = accountMap[creditTx.accountId] ?: return@mapNotNull null
            val isCc = creditAcc.type == AccountType.CREDIT_CARD
            val confidence = if (isCc || (!debitTx.reference.isNullOrBlank() && debitTx.reference == creditTx.reference)) {
                TransferConfidence.HIGH.name
            } else {
                TransferConfidence.SUGGESTED.name
            }
            SuggestedTransferView(
                id = entity.id,
                debitTransactionId = debitTx.id,
                creditTransactionId = creditTx.id,
                debitAccountId = debitAcc.id,
                creditAccountId = creditAcc.id,
                debitAccountName = debitAcc.name,
                creditAccountName = creditAcc.name,
                amountMinor = debitTx.amountMinor,
                transactionAt = debitTx.transactionAt,
                isCreditCardPayment = isCc,
                confidence = confidence,
                status = entity.status,
            )
        }
    }

    fun confirmTransfer(transferId: String) {
        val transfer = database.transferDao().getAll().firstOrNull { it.id == transferId }
            ?: throw NoSuchElementException("Transfer not found: $transferId")
        val now = clockUtcMillis()
        database.runInTransaction {
            val debit = database.transactionDao().getById(transfer.debitTransactionId)
            val credit = database.transactionDao().getById(transfer.creditTransactionId)
            if (debit != null) {
                database.transactionDao().update(debit.copy(type = TransactionType.TRANSFER.name, updatedAt = now))
            }
            if (credit != null) {
                database.transactionDao().update(credit.copy(type = TransactionType.TRANSFER.name, updatedAt = now))
            }
            database.transferDao().update(transfer.copy(status = "CONFIRMED", updatedAt = now))
        }
    }

    fun dismissTransfer(transferId: String) {
        val transfer = database.transferDao().getAll().firstOrNull { it.id == transferId }
            ?: throw NoSuchElementException("Transfer not found: $transferId")
        database.transferDao().update(transfer.copy(status = "REJECTED", updatedAt = clockUtcMillis()))
    }

    fun previewStatementImport(
        accountId: String,
        fileName: String,
        format: StatementFormat,
        contentBase64: String,
    ): StatementImportPreview {
        require(database.accountDao().getById(accountId) != null) { "Account not found: $accountId" }
        val bytes = Base64.decode(contentBase64, Base64.DEFAULT)
        val existingHashes = database.importDao().getAll().map { it.fileHashSha256 }.toSet()
        val existingSources = database.transactionSourceDao().getAll().map {
            ExistingSourceRef(it.transactionId, it.sourceType, it.sourceIdentifier, it.payloadHash)
        }
        val existingTxs = database.transactionDao().getAll().map {
            ExistingTxSnapshot(
                it.id,
                it.accountId,
                it.amountMinor,
                TransactionDirection.valueOf(it.direction),
                it.description,
                it.reference,
                it.transactionAt,
            )
        }
        return importService.buildPreview(
            accountId = accountId,
            fileName = fileName,
            format = format,
            contentBytes = bytes,
            existingFileHashes = existingHashes,
            existingSources = existingSources,
            existingTransactions = existingTxs,
            rules = getClassificationRules(),
        )
    }

    fun confirmStatementImport(
        accountId: String,
        fileName: String,
        format: StatementFormat,
        contentBase64: String,
    ): ImportHistoryRecord {
        val preview = previewStatementImport(accountId, fileName, format, contentBase64)
        require(preview.supported) { preview.errorMessage ?: "Unsupported statement format" }
        require(!preview.alreadyImported) { preview.errorMessage ?: "File already imported" }

        val now = clockUtcMillis()
        var importedCount = 0
        val importEntity = ImportEntity(
            id = UUID.randomUUID().toString(),
            accountId = accountId,
            fileName = fileName.trim(),
            fileFormat = format.name,
            fileHashSha256 = preview.fileHashSha256,
            status = "COMPLETED",
            importedCount = 0,
            createdAt = now,
        )

        database.runInTransaction {
            preview.items.forEach { item ->
                when (item.status) {
                    PreviewRowStatus.LINK_SOURCE -> {
                        val existingId = item.matchedTransactionId ?: return@forEach
                        database.transactionSourceDao().insert(
                            TransactionSourceEntity(
                                id = UUID.randomUUID().toString(),
                                transactionId = existingId,
                                sourceType = "IMPORT_${format.name}",
                                sourceIdentifier = item.sourceIdentifier,
                                payloadHash = item.payloadHash,
                                createdAt = now,
                            ),
                        )
                    }
                    PreviewRowStatus.NEW -> {
                        val r = item.row
                        val txId = UUID.randomUUID().toString()
                        database.transactionDao().insert(
                            TransactionEntity(
                                id = txId,
                                accountId = accountId,
                                categoryId = item.suggestedCategoryId,
                                direction = r.direction!!.name,
                                type = r.type!!.name,
                                amountMinor = r.amountMinor!!,
                                currency = "COP",
                                description = r.description,
                                reference = r.reference,
                                transactionAt = r.transactionAtUtcMillis!!,
                                status = TransactionStatus.CONFIRMED.name,
                                createdAt = now,
                                updatedAt = now,
                            ),
                        )
                        database.transactionSourceDao().insert(
                            TransactionSourceEntity(
                                id = UUID.randomUUID().toString(),
                                transactionId = txId,
                                sourceType = "IMPORT_${format.name}",
                                sourceIdentifier = item.sourceIdentifier,
                                payloadHash = item.payloadHash,
                                createdAt = now,
                            ),
                        )
                        importedCount++
                    }
                    PreviewRowStatus.PENDING_REVIEW -> {
                        val r = item.row
                        if (r.amountMinor != null && r.amountMinor > 0L && r.transactionAtUtcMillis != null && r.direction != null && r.type != null) {
                            val txId = UUID.randomUUID().toString()
                            database.transactionDao().insert(
                                TransactionEntity(
                                    id = txId,
                                    accountId = accountId,
                                    categoryId = item.suggestedCategoryId,
                                    direction = r.direction.name,
                                    type = r.type.name,
                                    amountMinor = r.amountMinor,
                                    currency = "COP",
                                    description = r.description,
                                    reference = r.reference,
                                    transactionAt = r.transactionAtUtcMillis,
                                    status = TransactionStatus.PENDING.name,
                                    createdAt = now,
                                    updatedAt = now,
                                ),
                            )
                            database.transactionSourceDao().insert(
                                TransactionSourceEntity(
                                    id = UUID.randomUUID().toString(),
                                    transactionId = txId,
                                    sourceType = "IMPORT_${format.name}",
                                    sourceIdentifier = item.sourceIdentifier,
                                    payloadHash = item.payloadHash,
                                    createdAt = now,
                                ),
                            )
                            importedCount++
                        }
                    }
                    PreviewRowStatus.DUPLICATE -> Unit
                }
            }
            database.importDao().insert(importEntity.copy(importedCount = importedCount))
        }

        return ImportHistoryRecord(
            id = importEntity.id,
            accountId = importEntity.accountId,
            fileName = importEntity.fileName,
            fileFormat = importEntity.fileFormat,
            fileHashSha256 = importEntity.fileHashSha256,
            status = importEntity.status,
            importedCount = importedCount,
            createdAt = now,
        )
    }

    fun getImportHistory(): List<ImportHistoryRecord> =
        database.importDao().getAll().map {
            ImportHistoryRecord(it.id, it.accountId, it.fileName, it.fileFormat, it.fileHashSha256, it.status, it.importedCount, it.createdAt)
        }

    fun previewReconciliation(accountId: String, realBalanceMinor: Long): ReconciliationPreview {
        val account = financeRepository.getAccounts(includeArchived = true)
            .firstOrNull { it.id == accountId }
            ?: throw NoSuchElementException("Account not found: $accountId")
        val txs = financeRepository.getTransactions(TransactionQuery(accountId = accountId, includeArchivedAccounts = true))
        return reconciliationService.preview(account, txs, realBalanceMinor)
    }

    fun confirmReconciliation(
        accountId: String,
        realBalanceMinor: Long,
        applyAdjustment: Boolean,
        notes: String?,
    ): ReconciliationRecord {
        val preview = previewReconciliation(accountId, realBalanceMinor)
        val now = clockUtcMillis()
        var adjTxId: String? = null
        val recId = UUID.randomUUID().toString()

        database.runInTransaction {
            if (applyAdjustment && preview.differenceMinor != 0L && preview.suggestedAdjustmentDirection != null) {
                adjTxId = UUID.randomUUID().toString()
                val reason = notes?.trim()?.takeIf { it.isNotEmpty() } ?: "Ajuste de conciliación"
                database.transactionDao().insert(
                    TransactionEntity(
                        id = adjTxId!!,
                        accountId = accountId,
                        categoryId = null,
                        direction = preview.suggestedAdjustmentDirection.name,
                        type = TransactionType.ADJUSTMENT.name,
                        amountMinor = preview.suggestedAdjustmentAmountMinor,
                        currency = "COP",
                        description = reason,
                        reference = "REC-${recId.take(8)}",
                        transactionAt = now,
                        status = TransactionStatus.CONFIRMED.name,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                database.transactionSourceDao().insert(
                    TransactionSourceEntity(
                        id = UUID.randomUUID().toString(),
                        transactionId = adjTxId!!,
                        sourceType = "RECONCILIATION",
                        sourceIdentifier = recId,
                        payloadHash = null,
                        createdAt = now,
                    ),
                )
            }
            database.reconciliationDao().insert(
                ReconciliationEntity(
                    id = recId,
                    accountId = accountId,
                    reconciledAt = now,
                    realBalanceMinor = preview.realBalanceMinor,
                    calculatedBalanceMinor = preview.calculatedBalanceMinor,
                    differenceMinor = preview.differenceMinor,
                    adjustmentTransactionId = adjTxId,
                    notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                    createdAt = now,
                ),
            )
        }

        return ReconciliationRecord(
            id = recId,
            accountId = accountId,
            accountName = preview.accountName,
            reconciledAt = now,
            realBalanceMinor = preview.realBalanceMinor,
            calculatedBalanceMinor = preview.calculatedBalanceMinor,
            differenceMinor = preview.differenceMinor,
            adjustmentTransactionId = adjTxId,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = now,
        )
    }

    fun getReconciliations(accountId: String? = null): List<ReconciliationRecord> {
        val accMap = database.accountDao().getAll().associateBy { it.id }
        val entities = if (accountId.isNullOrBlank()) {
            database.reconciliationDao().getAll()
        } else {
            database.reconciliationDao().getByAccount(accountId)
        }
        return entities.map {
            ReconciliationRecord(
                id = it.id,
                accountId = it.accountId,
                accountName = accMap[it.accountId]?.name,
                reconciledAt = it.reconciledAt,
                realBalanceMinor = it.realBalanceMinor,
                calculatedBalanceMinor = it.calculatedBalanceMinor,
                differenceMinor = it.differenceMinor,
                adjustmentTransactionId = it.adjustmentTransactionId,
                notes = it.notes,
                createdAt = it.createdAt,
            )
        }
    }

    private fun ensureDefaultRulesSeeded() {
        if (database.classificationRuleDao().getAll().isNotEmpty()) return
        val now = clockUtcMillis()
        ClassificationEngine.DEFAULT_RULES.forEach { r ->
            database.classificationRuleDao().insert(
                ClassificationRuleEntity(
                    id = r.id,
                    pattern = r.pattern,
                    matchType = r.matchType.name,
                    categoryId = r.categoryId,
                    priority = r.priority,
                    enabled = r.enabled,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }
}
