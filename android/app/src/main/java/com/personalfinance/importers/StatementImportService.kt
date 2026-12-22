package com.personalfinance.importers

import com.personalfinance.domain.classification.ClassificationEngine
import com.personalfinance.domain.classification.ClassificationRuleRecord
import com.personalfinance.domain.deduplication.DeduplicationCandidate
import com.personalfinance.domain.deduplication.DeduplicationDecision
import com.personalfinance.domain.deduplication.DeduplicationEngine
import com.personalfinance.domain.deduplication.ExistingSourceRef
import com.personalfinance.domain.deduplication.ExistingTxSnapshot
import com.personalfinance.domain.deduplication.Sha256Hasher
import com.personalfinance.repositories.TransactionType

enum class PreviewRowStatus {
    NEW,
    DUPLICATE,
    LINK_SOURCE,
    PENDING_REVIEW,
}

data class PreviewStatementItem(
    val rowNumber: Int,
    val status: PreviewRowStatus,
    val row: ParsedStatementRow,
    val suggestedCategoryId: String?,
    val matchedTransactionId: String? = null,
    val sourceIdentifier: String,
    val payloadHash: String,
)

data class StatementImportPreview(
    val fileName: String,
    val format: StatementFormat,
    val fileHashSha256: String,
    val alreadyImported: Boolean,
    val supported: Boolean,
    val errorMessage: String? = null,
    val totalFound: Int = 0,
    val newCount: Int = 0,
    val duplicateCount: Int = 0,
    val pendingCount: Int = 0,
    val newIncomeMinor: Long = 0L,
    val newExpenseMinor: Long = 0L,
    val items: List<PreviewStatementItem> = emptyList(),
)

data class ImportHistoryRecord(
    val id: String,
    val accountId: String,
    val fileName: String,
    val fileFormat: String,
    val fileHashSha256: String,
    val status: String,
    val importedCount: Int,
    val createdAt: Long,
)

class StatementImportService(
    private val importers: List<StatementImporter> = listOf(
        CsvStatementImporter(),
        NequiPdfImporter(),
        NuPdfImporter(),
        CajaSocialPdfImporter(),
        XlsxStatementImporter(),
    ),
    private val deduplicationEngine: DeduplicationEngine = DeduplicationEngine(),
    private val classificationEngine: ClassificationEngine = ClassificationEngine(),
) {
    fun buildPreview(
        accountId: String,
        fileName: String,
        format: StatementFormat,
        contentBytes: ByteArray,
        existingFileHashes: Set<String>,
        existingSources: List<ExistingSourceRef>,
        existingTransactions: List<ExistingTxSnapshot>,
        rules: List<ClassificationRuleRecord>,
    ): StatementImportPreview {
        val fileHash = Sha256Hasher.sha256Hex(contentBytes)
        if (existingFileHashes.contains(fileHash)) {
            return StatementImportPreview(
                fileName = fileName,
                format = format,
                fileHashSha256 = fileHash,
                alreadyImported = true,
                supported = true,
                errorMessage = "Este archivo ya fue importado anteriormente (mismo SHA-256).",
            )
        }

        val importer = importers.firstOrNull { it.format == format }
            ?: return StatementImportPreview(
                fileName = fileName,
                format = format,
                fileHashSha256 = fileHash,
                alreadyImported = false,
                supported = false,
                errorMessage = "Formato de extracto no soportado.",
            )

        val parseResult = importer.parse(fileName, contentBytes)
        if (!parseResult.supported) {
            return StatementImportPreview(
                fileName = fileName,
                format = format,
                fileHashSha256 = fileHash,
                alreadyImported = false,
                supported = false,
                errorMessage = parseResult.errorMessage,
            )
        }

        val items = parseResult.rows.map { row ->
            val sourceId = "${fileHash.take(16)}:row-${row.rowNumber}"
            val payloadHash = Sha256Hasher.sha256Hex(
                "$accountId|${row.transactionAtUtcMillis}|${row.amountMinor}|${row.direction}|${row.description}|${row.reference.orEmpty()}|${row.rowNumber}",
            )
            val suggestedCategory = classificationEngine.classify(row.description, rules)

            if (row.issueReason != null || row.transactionAtUtcMillis == null || row.amountMinor == null || row.direction == null || row.type == null) {
                return@map PreviewStatementItem(
                    rowNumber = row.rowNumber,
                    status = PreviewRowStatus.PENDING_REVIEW,
                    row = row,
                    suggestedCategoryId = suggestedCategory,
                    sourceIdentifier = sourceId,
                    payloadHash = payloadHash,
                )
            }

            val dedup = deduplicationEngine.evaluate(
                candidate = DeduplicationCandidate(
                    accountId = accountId,
                    amountMinor = row.amountMinor,
                    direction = row.direction,
                    description = row.description,
                    reference = row.reference,
                    transactionAt = row.transactionAtUtcMillis,
                    sourceType = "IMPORT_${format.name}",
                    sourceIdentifier = sourceId,
                    payloadHash = payloadHash,
                ),
                existingSources = existingSources,
                existingTransactions = existingTransactions,
            )

            when (dedup) {
                is DeduplicationDecision.IgnoreRepeat -> PreviewStatementItem(
                    row.rowNumber, PreviewRowStatus.DUPLICATE, row, suggestedCategory, dedup.existingTransactionId, sourceId, payloadHash,
                )
                is DeduplicationDecision.LinkSource -> PreviewStatementItem(
                    row.rowNumber, PreviewRowStatus.LINK_SOURCE, row, suggestedCategory, dedup.existingTransactionId, sourceId, payloadHash,
                )
                is DeduplicationDecision.PossibleDuplicate -> PreviewStatementItem(
                    row.rowNumber, PreviewRowStatus.PENDING_REVIEW, row, suggestedCategory, dedup.candidateTransactionId, sourceId, payloadHash,
                )
                DeduplicationDecision.Unique -> PreviewStatementItem(
                    row.rowNumber, PreviewRowStatus.NEW, row, suggestedCategory, null, sourceId, payloadHash,
                )
            }
        }

        val newItems = items.filter { it.status == PreviewRowStatus.NEW }
        val newIncome = newItems.filter { it.row.type == TransactionType.INCOME }.sumOf { it.row.amountMinor ?: 0L }
        val newExpense = newItems.filter { it.row.type == TransactionType.EXPENSE }.sumOf { it.row.amountMinor ?: 0L }

        return StatementImportPreview(
            fileName = fileName,
            format = format,
            fileHashSha256 = fileHash,
            alreadyImported = false,
            supported = true,
            totalFound = items.size,
            newCount = newItems.size,
            duplicateCount = items.count { it.status == PreviewRowStatus.DUPLICATE || it.status == PreviewRowStatus.LINK_SOURCE },
            pendingCount = items.count { it.status == PreviewRowStatus.PENDING_REVIEW },
            newIncomeMinor = newIncome,
            newExpenseMinor = newExpense,
            items = items,
        )
    }
}
