package com.handsfree.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.handsfree.data.FlowCatalog
import com.handsfree.data.HistoryEntry
import com.handsfree.data.HistoryStatus
import com.handsfree.designsystem.components.CarrierBadge
import com.handsfree.designsystem.components.HandsfreeCard
import com.handsfree.designsystem.components.StatusBadge
import com.handsfree.designsystem.components.StatusTone
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    history: List<HistoryEntry>,
    isRunning: Boolean,
    onRunAgain: (HistoryEntry) -> Unit,
    onExportCsv: () -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onClearAll: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    var showClearConfirm by remember { mutableStateOf(false) }
    var carrierFilter by remember { mutableStateOf<String?>(null) }
    val filtered = history.filter { carrierFilter == null || it.mccMnc == carrierFilter }
    val formatter = DateTimeFormatter.ofPattern("MMM d · HH:mm")
        .withZone(ZoneId.systemDefault())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = HandsfreeTheme.spacing.screenPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(HandsfreeTheme.spacing.md),
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "History",
                style = HandsfreeTypography.Display,
                color = colors.textPrimary,
            )
            if (history.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = onExportCsv) {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(" Export", style = HandsfreeTypography.Label)
                    }
                    IconButton(onClick = { showClearConfirm = true }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear history",
                            tint = colors.error,
                        )
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    null to "All",
                    "620-02" to "Telecel",
                    "620-01" to "MTN",
                    "620-03" to "AT",
                ).forEach { (code, label) ->
                    FilterChip(
                        selected = carrierFilter == code,
                        onClick = { carrierFilter = code },
                        label = { Text(label, style = HandsfreeTypography.Label) },
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ReceiptLong,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(34.dp),
                    )
                    Text(
                        text = "No history yet",
                        style = HandsfreeTypography.Title,
                        color = colors.textPrimary,
                    )
                }
            }
        } else {
            filtered.forEach { entry ->
                val (badgeLabel, tone) = when (entry.status) {
                    HistoryStatus.CONFIRMED -> "Confirmed" to StatusTone.CONFIRMED
                    HistoryStatus.FAILED -> "Failed" to StatusTone.ERROR
                    HistoryStatus.PENDING -> "Pending" to StatusTone.PENDING
                    HistoryStatus.HALTED -> "Halted" to StatusTone.ERROR
                    HistoryStatus.STOPPED -> "Stopped" to StatusTone.NEUTRAL
                    HistoryStatus.UNKNOWN -> "Done" to StatusTone.NEUTRAL
                }
                val carrierLabel = FlowCatalog.shortCarrierLabel(entry.mccMnc)
                HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CarrierBadge(carrierLabel, entry.mccMnc)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusBadge(badgeLabel, tone)
                            IconButton(
                                onClick = { onDeleteEntry(entry.id) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete entry",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.flowTitle,
                            style = HandsfreeTypography.Title,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = formatter.format(Instant.ofEpochMilli(entry.timestampMs)),
                            style = HandsfreeTypography.tabular(HandsfreeTypography.Label),
                            color = colors.textSecondary,
                        )
                    }
                    val metaParts = buildList {
                        entry.amountGhs?.let { add("GHS ${String.format(Locale.US, "%.2f", it)}") }
                        entry.feeGhs?.let { add("Fee ${String.format(Locale.US, "%.2f", it)}") }
                        entry.txId?.let { add("Ref $it") }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = HandsfreeTypography.tabular(HandsfreeTypography.Caption),
                            color = colors.brandPrimary,
                        )
                    }
                    entry.receiptText?.let { receipt ->
                        Text(
                            text = receipt,
                            style = HandsfreeTypography.Body,
                            color = colors.textPrimary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            enabled = !isRunning,
                            onClick = { onRunAgain(entry) },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(" Again", style = HandsfreeTypography.Label)
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = colors.card,
            title = { Text("Clear history?", style = HandsfreeTypography.Headline) },
            text = {
                Text(
                    text = "Delete all ${history.size} items?",
                    style = HandsfreeTypography.Body,
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAll()
                    }
                ) {
                    Text("Delete", color = colors.error, style = HandsfreeTypography.Title)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = colors.textSecondary, style = HandsfreeTypography.Title)
                }
            },
        )
    }
}
