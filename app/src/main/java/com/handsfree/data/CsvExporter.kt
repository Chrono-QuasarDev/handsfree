package com.handsfree.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Pure JVM CSV serializer with formula-injection neutralization for safe ledger exports.
 */
object CsvExporter {

    private val TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.systemDefault())

    fun exportHistory(entries: List<HistoryEntry>): String {
        val header = "Timestamp,Network,Flow,EntryCode,Status,AmountGHS,FeeGHS,TxID,SIM,Summary,Receipt"
        val rows = entries.map { entry ->
            listOf(
                TIMESTAMP_FORMATTER.format(Instant.ofEpochMilli(entry.timestampMs)),
                entry.mccMnc,
                entry.flowTitle,
                entry.entryCode,
                entry.status.name,
                entry.amountGhs?.let { "%.2f".format(it) }.orEmpty(),
                entry.feeGhs?.let { "%.2f".format(it) }.orEmpty(),
                entry.txId.orEmpty(),
                entry.simLabel.orEmpty(),
                entry.summary,
                entry.receiptText.orEmpty().replace('\n', ' ').replace('\r', ' '),
            ).joinToString(",") { escapeCell(it) }
        }
        return (listOf(header) + rows).joinToString("\n")
    }

    internal fun escapeCell(raw: String): String {
        // Guard against spreadsheet formula injection on exported receipt text.
        val neutralized = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        val escaped = neutralized.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
