package com.privacyexpense.tracker

import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionStatus
import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.data.security.CsvExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExportHelperTest {
    @Test
    fun quotesEveryFieldAndNeutralizesFormulaPrefixes() {
        assertEquals("\"'=CMD()\"", CsvExportHelper.escapeAndNeutralizeCell("=CMD()"))
        assertEquals("\"'+123\"", CsvExportHelper.escapeAndNeutralizeCell("+123"))
        assertEquals("\"'-123\"", CsvExportHelper.escapeAndNeutralizeCell("-123"))
        assertEquals("\"'@SUM(A1)\"", CsvExportHelper.escapeAndNeutralizeCell("@SUM(A1)"))
        assertEquals("\"\"\"Quoted\"\"\"", CsvExportHelper.escapeAndNeutralizeCell("\"Quoted\""))
    }

    @Test
    fun buildsQuotedCsvWithAllColumns() {
        val tx = Transaction(
            id = 7L,
            amount = 150.0,
            type = TransactionType.DEBIT,
            merchant = "=HYPERLINK(\"http://evil\")",
            categoryName = "Food",
            sourceApp = "PhonePe",
            transactionTime = 1700000000000L,
            status = TransactionStatus.SAVED
        )
        val csv = CsvExportHelper.buildTransactionsCsv(listOf(tx))
        val lines = csv.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("\"ID\",\"Amount\",\"Type\""))
        assertTrue(lines[1].contains("\"'=HYPERLINK(\"\"http://evil\"\")\""))
        assertTrue(lines[1].contains("\"Food\""))
    }
}
