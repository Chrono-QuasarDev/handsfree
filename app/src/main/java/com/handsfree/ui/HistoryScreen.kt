package com.handsfree.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.handsfree.data.FlowCatalog
import com.handsfree.data.HistoryEntry
import com.handsfree.designsystem.components.StatusBadge
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HISTORY_FILTER_OPTIONS = listOf<Pair<String?, String>>(
    null to "All",
    "620-02" to "Telecel",
    "620-01" to "MTN",
    "620-03" to "AT",
)

/**
 * Calm grouped receipt log inspired by iOS Wallet / Recents:
 * - Tapping a row expands inline with a critically damped spring to reveal carrier text & actions
 * - Sliding segmented carrier picker matching FlowsScreen
 * - Single-surface tonal list instead of stacked card soup
 */
@Composable
fun HistoryScreen(
    history: List<HistoryEntry>,
    availableSims: List<SimProfile>,
    isRunning: Boolean,
    onRunAgain: (HistoryEntry) -> Unit,
    onExportCsv: () -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onClearAll: () -> Unit,
    onBrowseFlows: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    var showClearConfirm by remember { mutableStateOf(false) }
    var carrierFilter by remember { mutableStateOf<String?>(null) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    val formatter = remember {
        DateTimeFormatter.ofPattern("MMM d · HH:mm").withZone(ZoneId.systemDefault())
    }

    val allowedCarriers = remember(availableSims) {
        SimRoutingPolicy.accessibleCarriers(availableSims)
    }
    val filterOptions = remember(allowedCarriers, history) {
        if (allowedCarriers == null) {
            HISTORY_FILTER_OPTIONS
        } else {
            val present = allowedCarriers + history.map { it.mccMnc }
            HISTORY_FILTER_OPTIONS.filter { (code, _) -> code == null || code in present }
        }
    }
    val effectiveFilter = carrierFilter?.takeIf { code -> filterOptions.any { it.first == code } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = HandsfreeTheme.spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(modifier = Modifier.height(6.dp))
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularIconButton(
                        icon = Icons.Rounded.FileDownload,
                        contentDescription = "Export CSV",
                        onClick = {
                            haptics.tick()
                            onExportCsv()
                        },
                    )
                    CircularIconButton(
                        icon = Icons.Rounded.DeleteSweep,
                        contentDescription = "Clear history",
                        iconTint = colors.error,
                        onClick = {
                            haptics.tick()
                            showClearConfirm = true
                        },
                    )
                }
            }
        }

        if (history.isNotEmpty() && filterOptions.size > 2) {
            SegmentedControl(
                options = filterOptions,
                selected = effectiveFilter,
                onSelect = { carrierFilter = it },
            )
        }

        AnimatedContent(
            targetState = effectiveFilter,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "history_filter_content",
        ) { filter ->
            val filtered = history.filter { filter == null || it.mccMnc == filter }
            if (filtered.isEmpty()) {
                GroupedSection {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(colors.elevated),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ReceiptLong,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (history.isEmpty()) "No runs yet" else "No matching runs",
                            style = HandsfreeTypography.Title,
                            color = colors.textPrimary,
                        )
                        if (history.isEmpty()) {
                            TextButton(onClick = onBrowseFlows) {
                                Text(
                                    text = "Browse flows",
                                    style = HandsfreeTypography.Label.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.brandPrimary,
                                )
                            }
                        }
                    }
                }
            } else {
                GroupedSection {
                    filtered.forEachIndexed { index, entry ->
                        val isExpanded = expandedId == entry.id
                        val (badgeLabel, tone) = entry.status.toBadge()
                        val accent = colors.carrierAccent(entry.mccMnc)
                        val interactionSource = remember { MutableInteractionSource() }
                        val metaParts = buildList {
                            entry.amountGhs?.let { add("GHS ${String.format(Locale.US, "%.2f", it)}") }
                            entry.feeGhs?.let { add("Fee ${String.format(Locale.US, "%.2f", it)}") }
                            entry.txId?.let { add("Ref $it") }
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressScale(interactionSource, targetScale = 0.99f)
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = androidx.compose.material3.ripple(
                                            color = colors.brandPrimary.copy(alpha = 0.1f),
                                        ),
                                        onClick = {
                                            haptics.tick()
                                            expandedId = if (isExpanded) null else entry.id
                                        },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(accent),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = entry.flowTitle,
                                            style = HandsfreeTypography.Title.copy(fontWeight = FontWeight.Medium),
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${FlowCatalog.shortCarrierLabel(entry.mccMnc)} · ${formatter.format(Instant.ofEpochMilli(entry.timestampMs))}",
                                            style = HandsfreeTypography.tabular(HandsfreeTypography.Caption),
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    StatusBadge(label = badgeLabel, tone = tone)
                                }

                                AnimatedVisibility(
                                    visible = isExpanded,
                                    enter = if (reduceMotion) fadeIn(snap()) else expandVertically(HandsfreeMotion.defaultSpring()) + fadeIn(),
                                    exit = if (reduceMotion) fadeOut(snap()) else shrinkVertically(HandsfreeMotion.defaultSpring()) + fadeOut(),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 22.dp, top = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (metaParts.isNotEmpty()) {
                                            Text(
                                                text = metaParts.joinToString(" · "),
                                                style = HandsfreeTypography.tabular(HandsfreeTypography.Label),
                                                color = colors.brandPrimary,
                                            )
                                        }
                                        if (!isCancelledHalt(entry.status, entry.summary)) {
                                            val rawDetail = entry.receiptText?.takeIf { it.isNotBlank() }
                                            val detailText = rawDetail
                                                ?: humanizeSessionSummary(entry.summary, entry.status, null)
                                                ?: entry.summary
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = colors.canvas,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(
                                                    text = detailText,
                                                    style = HandsfreeTypography.Body,
                                                    color = colors.textPrimary,
                                                    modifier = Modifier.padding(12.dp),
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            TextButton(
                                                onClick = {
                                                    expandedId = null
                                                    onDeleteEntry(entry.id)
                                                },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = null,
                                                    tint = colors.error,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Text(" Remove", color = colors.error, style = HandsfreeTypography.Label)
                                            }
                                            val hasSimForEntry = SimRoutingPolicy.hasMatchingSim(availableSims, entry.mccMnc)
                                            TextButton(
                                                enabled = !isRunning && hasSimForEntry,
                                                onClick = {
                                                    haptics.tick()
                                                    onRunAgain(entry)
                                                },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Replay,
                                                    contentDescription = null,
                                                    tint = if (hasSimForEntry && !isRunning) colors.brandPrimary else colors.textSecondary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Text(
                                                    text = if (hasSimForEntry) " Again" else " No ${FlowCatalog.shortCarrierLabel(entry.mccMnc)} SIM",
                                                    color = if (hasSimForEntry && !isRunning) colors.brandPrimary else colors.textSecondary,
                                                    style = HandsfreeTypography.Label,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (index < filtered.lastIndex) {
                                InsetRowDivider(startDp = 38)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = colors.card,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text("Clear history?", style = HandsfreeTypography.Headline) },
            text = {
                Text(
                    text = "Delete all ${history.size} saved runs?",
                    style = HandsfreeTypography.Body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        expandedId = null
                        onClearAll()
                    },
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
