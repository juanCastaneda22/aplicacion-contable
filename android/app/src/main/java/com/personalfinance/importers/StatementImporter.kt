package com.personalfinance.importers

import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType

enum class StatementFormat(val label: String) {
    CSV("CSV (plantilla común)"),
    PDF_NEQUI("PDF Nequi"),
    PDF_NU("PDF Nu"),
    PDF_CAJA_SOCIAL("PDF Banco Caja Social"),
    XLSX("Excel XLSX"),
}

data class ParsedStatementRow(
    val rowNumber: Int,
    val transactionAtUtcMillis: Long?,
    val description: String,
    val amountMinor: Long?,
    val direction: TransactionDirection?,
    val type: TransactionType?,
    val reference: String? = null,
    val status: TransactionStatus = TransactionStatus.CONFIRMED,
    val issueReason: String? = null,
)

data class StatementParseResult(
    val format: StatementFormat,
    val supported: Boolean,
    val errorMessage: String? = null,
    val rows: List<ParsedStatementRow> = emptyList(),
)

interface StatementImporter {
    val format: StatementFormat
    fun parse(fileName: String, contentBytes: ByteArray): StatementParseResult
}
