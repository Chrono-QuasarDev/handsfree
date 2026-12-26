package com.handsfree.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExporterTest {

    @Test
    fun exportsHeaderAndEscapedReceiptFields() {
        val entries = listOf(
            HistoryEntry(
                id = 1L,
                flowId = "telecel-gh-buy-flexi-data",
                flowTitle = "Telecel Flexi Data",
                mccMnc = "620-02",
                entryCode = "*700#",
                timestampMs = 1_700_000_000_000L,
                status = HistoryStatus.CONFIRMED,
                summary = "Done",
                receiptText = "Bought \"56 MB\"\nTxID: ABC123",
                txId = "ABC123",
                amountGhs = 1.0,
                feeGhs = 0.0,
                simLabel = "SIM 2 · Telecel",
            )
        )
        val csv = CsvExporter.exportHistory(entries)
        assertTrue(csv.startsWith("Timestamp,Network,Flow,EntryCode,Status,AmountGHS,FeeGHS,TxID,SIM,Summary,Receipt\n"))
        assertTrue(csv.contains("\"620-02\""))
        assertTrue(csv.contains("\"1.00\""))
        assertTrue(csv.contains("\"0.00\""))
        assertTrue(csv.contains("\"ABC123\""))
        assertTrue(csv.contains("\"Bought \"\"56 MB\"\" TxID: ABC123\""))
    }

    @Test
    fun neutralizesSpreadsheetFormulaInjection() {
        val escaped = CsvExporter.escapeCell("=CMD|' /C calc'!A0")
        assertTrue(escaped.startsWith("\"'=CMD"))
        val plus = CsvExporter.escapeCell("+1+1")
        assertTrue(plus.startsWith("\"'+1+1"))
        val normal = CsvExporter.escapeCell("Telecel Ghana")
        assertFalse(normal.contains("'"))
    }
}
