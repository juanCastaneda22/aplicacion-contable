package com.personalfinance.importers

import com.personalfinance.domain.classification.ClassificationEngine
import com.personalfinance.domain.deduplication.ExistingTxSnapshot
import com.personalfinance.repositories.TransactionDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatementImportTest {

    private val service = StatementImportService()

    @Test
    fun `previews CSV statement detecting new, duplicate reference, and incomplete pending rows`() {
        val csv = """
            date,description,amount,direction,type,reference
            2026-12-01,Compra en D1,45000,DEBIT,EXPENSE,REF-1
            2026-12-02,Pago de nómina,2500000,CREDIT,INCOME,REF-2
            2026-12-03,Fila incompleta,,DEBIT,EXPENSE,
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val existingTxs = listOf(
            ExistingTxSnapshot("tx-existing", "acc-1", 4_500_000L, TransactionDirection.DEBIT, "D1", "REF-1", 1_764_590_400_000L),
        )

        val preview = service.buildPreview(
            accountId = "acc-1",
            fileName = "extracto.csv",
            format = StatementFormat.CSV,
            contentBytes = csv,
            existingFileHashes = emptySet(),
            existingSources = emptyList(),
            existingTransactions = existingTxs,
            rules = ClassificationEngine.DEFAULT_RULES,
        )

        assertTrue(preview.supported)
        assertFalse(preview.alreadyImported)
        assertEquals(3, preview.totalFound)
        assertEquals(1, preview.newCount)
        assertEquals(1, preview.duplicateCount)
        assertEquals(1, preview.pendingCount)
        assertEquals(250_000_000L, preview.newIncomeMinor)
        assertEquals("inc-salario", preview.items[1].suggestedCategoryId)
    }

    @Test
    fun `rejects repeated file by SHA-256 hash`() {
        val bytes = "date,description,amount\n2026-12-01,Test,1000".toByteArray(Charsets.UTF_8)
        val first = service.buildPreview("acc-1", "a.csv", StatementFormat.CSV, bytes, emptySet(), emptyList(), emptyList(), emptyList())
        val repeat = service.buildPreview("acc-1", "a.csv", StatementFormat.CSV, bytes, setOf(first.fileHashSha256), emptyList(), emptyList(), emptyList())
        assertTrue(repeat.alreadyImported)
    }

    @Test
    fun `reports PDF and XLSX formats as pending validation without modifying balances`() {
        val pdfPreview = service.buildPreview("acc-1", "nequi.pdf", StatementFormat.PDF_NEQUI, byteArrayOf(1, 2, 3), emptySet(), emptyList(), emptyList(), emptyList())
        assertFalse(pdfPreview.supported)
        assertTrue(pdfPreview.errorMessage!!.contains("anonimizado"))

        val xlsxPreview = service.buildPreview("acc-1", "bcs.xlsx", StatementFormat.XLSX, byteArrayOf(1, 2, 3), emptySet(), emptyList(), emptyList(), emptyList())
        assertFalse(xlsxPreview.supported)
    }
}
