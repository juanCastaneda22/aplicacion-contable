package com.personalfinance.importers

import com.personalfinance.integrations.CopAmountParser
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * RFC-4180-safe CSV importer using the common fallback template:
 *   date,description,amount,direction,type,reference
 * Incomplete rows are flagged with issueReason so they enter PENDING review without altering balances.
 */
class CsvStatementImporter : StatementImporter {

    override val format: StatementFormat = StatementFormat.CSV

    override fun parse(fileName: String, contentBytes: ByteArray): StatementParseResult {
        val rawText = contentBytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val lines = rawText.split(Regex("\\r?\\n")).filter { it.isNotBlank() }
        if (lines.isEmpty()) {
            return StatementParseResult(
                format = format,
                supported = false,
                errorMessage = "El archivo CSV está vacío.",
            )
        }

        val header = parseCsvLine(lines.first()).map { it.trim().lowercase() }
        val dateIdx = indexOfAny(header, listOf("date", "fecha"))
        val descIdx = indexOfAny(header, listOf("description", "descripcion", "descripción", "concepto"))
        val amountIdx = indexOfAny(header, listOf("amount", "monto", "valor"))
        val dirIdx = indexOfAny(header, listOf("direction", "direccion", "dirección"))
        val typeIdx = indexOfAny(header, listOf("type", "tipo"))
        val refIdx = indexOfAny(header, listOf("reference", "referencia", "ref"))

        if (dateIdx == -1 || descIdx == -1 || amountIdx == -1) {
            return StatementParseResult(
                format = format,
                supported = false,
                errorMessage = "Formato CSV no reconocido. Columnas requeridas: date, description, amount (opcionales: direction, type, reference).",
            )
        }

        val rows = lines.drop(1).mapIndexed { idx, line ->
            val cols = parseCsvLine(line)
            val rowNum = idx + 2
            val rawDate = cols.getOrNull(dateIdx)?.trim().orEmpty()
            val desc = cols.getOrNull(descIdx)?.trim().orEmpty()
            val rawAmount = cols.getOrNull(amountIdx)?.trim().orEmpty()
            val rawDir = if (dirIdx >= 0) cols.getOrNull(dirIdx)?.trim().orEmpty() else ""
            val rawType = if (typeIdx >= 0) cols.getOrNull(typeIdx)?.trim().orEmpty() else ""
            val ref = if (refIdx >= 0) cols.getOrNull(refIdx)?.trim()?.takeIf { it.isNotEmpty() } else null

            val parsedDate = parseDateToUtcMillis(rawDate)
            val isNegative = rawAmount.startsWith("-")
            val amountMinor = CopAmountParser.parseToMinor(rawAmount.removePrefix("-").removePrefix("+"))

            val direction = when {
                rawDir.equals("CREDIT", true) || rawDir.equals("CREDITO", true) || rawDir.equals("CRÉDITO", true) -> TransactionDirection.CREDIT
                rawDir.equals("DEBIT", true) || rawDir.equals("DEBITO", true) || rawDir.equals("DÉBITO", true) -> TransactionDirection.DEBIT
                isNegative -> TransactionDirection.DEBIT
                amountMinor != null && rawAmount.startsWith("+") -> TransactionDirection.CREDIT
                else -> null
            }

            val type = when {
                rawType.equals("INCOME", true) || rawType.equals("INGRESO", true) -> TransactionType.INCOME
                rawType.equals("EXPENSE", true) || rawType.equals("GASTO", true) -> TransactionType.EXPENSE
                rawType.equals("TRANSFER", true) || rawType.equals("TRANSFERENCIA", true) -> TransactionType.TRANSFER
                rawType.equals("REFUND", true) || rawType.equals("DEVOLUCION", true) || rawType.equals("DEVOLUCIÓN", true) -> TransactionType.REFUND
                rawType.equals("ADJUSTMENT", true) || rawType.equals("AJUSTE", true) -> TransactionType.ADJUSTMENT
                direction == TransactionDirection.CREDIT -> TransactionType.INCOME
                direction == TransactionDirection.DEBIT -> TransactionType.EXPENSE
                else -> null
            }

            val issue = when {
                parsedDate == null -> "INVALID_DATE"
                desc.isEmpty() -> "MISSING_DESCRIPTION"
                amountMinor == null -> "INVALID_AMOUNT"
                direction == null || type == null -> "MISSING_DIRECTION_OR_TYPE"
                else -> null
            }

            ParsedStatementRow(
                rowNumber = rowNum,
                transactionAtUtcMillis = parsedDate,
                description = desc.ifEmpty { "Fila $rowNum sin descripción" },
                amountMinor = amountMinor,
                direction = direction,
                type = type,
                reference = ref,
                status = if (issue == null) TransactionStatus.CONFIRMED else TransactionStatus.PENDING,
                issueReason = issue,
            )
        }

        return StatementParseResult(format = format, supported = true, rows = rows)
    }

    private fun indexOfAny(header: List<String>, candidates: List<String>): Int =
        header.indexOfFirst { col -> candidates.any { col == it } }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    private fun parseDateToUtcMillis(raw: String): Long? {
        if (raw.isEmpty()) return null
        val zone = ZoneId.of("America/Bogota")
        return runCatching { LocalDate.parse(raw).atTime(12, 0).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(raw, DateTimeFormatter.ofPattern("dd/MM/yyyy")).atTime(12, 0).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(raw).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
    }
}
