package com.handsfree.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FlowCatalog
import com.handsfree.data.HistoryEntry
import com.handsfree.data.HistoryStatus
import com.handsfree.data.RelativeTimeFormatter
import com.handsfree.designsystem.components.StatusBadge
import com.handsfree.designsystem.components.StatusTone
import com.handsfree.designsystem.theme.HandsfreeTheme

import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy

/**
 * Calm consumer Home hub (3-tab shell) with Samsung One UI reachability header:
 * - Spacious centered title collapsing smoothly on scroll
 * - Settings gear pinned cleanly to the toolbar
 * - Self-dismissing Automation banner visible ONLY when automation is off
 * - Primary grouped Services list scoped to active SIM(s)
 * - Latest run preview ONLY when history exists
 */
@Composable
fun HomeScreen(
    automationEnabled: Boolean,
    isRunning: Boolean,
    availableSims: List<SimProfile>,
    latestHistory: HistoryEntry?,
    onOpenSettings: () -> Unit,
    onFixAutomation: () -> Unit,
    onLaunchFlow: (CatalogFlow) -> Unit,
    onNavigateTab: (AppTab) -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val visibleServices = FlowCatalog.bundled.filter {
        SimRoutingPolicy.isFlowVisibleForSims(availableSims, it.mccMnc)
    }

    OneUiCollapsingScaffold(
        title = "Handsfree",
        contentSpacing = 22.dp,
        actions = {
            CircularIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Settings",
                onClick = {
                    haptics.tick()
                    onOpenSettings()
                },
            )
        },
    ) {
        // Self-disappearing setup prompt (shows ONLY when automation is off)
        AnimatedVisibility(
            visible = !automationEnabled,
            enter = expandVertically(HandsfreeMotion.defaultSpring()) + fadeIn(),
            exit = shrinkVertically(HandsfreeMotion.defaultSpring()) + fadeOut(),
        ) {
            GroupedSection {
                GroupedNavRow(
                    title = "Turn on automation",
                    subtitle = "Step through USSD menus automatically",
                    icon = Icons.Rounded.AccessibilityNew,
                    iconTint = colors.error,
                    onClick = {
                        haptics.tick()
                        onFixAutomation()
                    },
                )
            }
        }

        if (visibleServices.isNotEmpty()) {
            GroupedSection(title = "Services") {
                visibleServices.forEachIndexed { index, flow ->
                    val icon = when (flow.mccMnc) {
                        "620-02" -> Icons.Rounded.Bolt
                        "620-01" -> Icons.Rounded.DataUsage
                        else -> Icons.Rounded.Apps
                    }
                    GroupedNavRow(
                        title = flow.title,
                        subtitle = "${flow.description} · ${flow.defaultEntry}",
                        icon = icon,
                        iconTint = colors.carrierAccent(flow.mccMnc),
                        enabled = !isRunning,
                        showDivider = index < visibleServices.lastIndex,
                        onClick = {
                            haptics.tick()
                            onLaunchFlow(flow)
                        },
                    )
                }
            }
        }

        latestHistory?.let { entry ->
            val (label, tone) = entry.status.toBadge()
            val relTime = RelativeTimeFormatter.formatAge(entry.timestampMs)
            GroupedSection(title = "Last run") {
                GroupedNavRow(
                    title = entry.flowTitle,
                    subtitle = relTime,
                    icon = Icons.Rounded.History,
                    iconTint = colors.carrierAccent(entry.mccMnc),
                    onClick = {
                        haptics.tick()
                        onNavigateTab(AppTab.HISTORY)
                    },
                    trailing = {
                        StatusBadge(label = label, tone = tone)
                    },
                )
            }
        }
    }
}

internal fun HistoryStatus.toBadge(): Pair<String, StatusTone> = when (this) {
    HistoryStatus.CONFIRMED -> "Confirmed" to StatusTone.CONFIRMED
    HistoryStatus.FAILED -> "Failed" to StatusTone.ERROR
    HistoryStatus.PENDING -> "Pending" to StatusTone.PENDING
    HistoryStatus.HALTED -> "Halted" to StatusTone.ERROR
    HistoryStatus.STOPPED -> "Stopped" to StatusTone.NEUTRAL
    HistoryStatus.UNKNOWN -> "Done" to StatusTone.NEUTRAL
}
