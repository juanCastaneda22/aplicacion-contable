package com.personalfinance.importers

/**
 * Placeholder bank PDF / XLSX importers.
 * Per PLAN_DESARROLLO.md (Fase 3.6): PDF/XLSX structures must NOT be invented.
 * These adapters safely report that real anonymized statement samples are pending validation
 * and never modify account balances.
 */
class NequiPdfImporter : StatementImporter {
    override val format: StatementFormat = StatementFormat.PDF_NEQUI
    override fun parse(fileName: String, contentBytes: ByteArray): StatementParseResult =
        StatementParseResult(
            format = format,
            supported = false,
            errorMessage = "El importador PDF de Nequi requiere un extracto real anonimizado para validar su estructura. Usa la plantilla CSV mientras tanto.",
        )
}

class NuPdfImporter : StatementImporter {
    override val format: StatementFormat = StatementFormat.PDF_NU
    override fun parse(fileName: String, contentBytes: ByteArray): StatementParseResult =
        StatementParseResult(
            format = format,
            supported = false,
            errorMessage = "El importador PDF de Nu requiere un extracto real anonimizado para validar su estructura. Usa la plantilla CSV mientras tanto.",
        )
}

class CajaSocialPdfImporter : StatementImporter {
    override val format: StatementFormat = StatementFormat.PDF_CAJA_SOCIAL
    override fun parse(fileName: String, contentBytes: ByteArray): StatementParseResult =
        StatementParseResult(
            format = format,
            supported = false,
            errorMessage = "El importador PDF de Banco Caja Social requiere un extracto real anonimizado para validar su estructura. Usa la plantilla CSV mientras tanto.",
        )
}

class XlsxStatementImporter : StatementImporter {
    override val format: StatementFormat = StatementFormat.XLSX
    override fun parse(fileName: String, contentBytes: ByteArray): StatementParseResult =
        StatementParseResult(
            format = format,
            supported = false,
            errorMessage = "El importador XLSX (prioridad media) está pendiente de validación de formato. Usa la plantilla CSV mientras tanto.",
        )
}
