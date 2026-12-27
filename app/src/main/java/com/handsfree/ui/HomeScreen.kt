package com.handsfree.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
import com.handsfree.designsystem.theme.HandsfreeTypography

import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy

/**
 * Calm consumer Home hub (3-tab shell):
 * - Quiet header with Settings gear button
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = HandsfreeTheme.spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Handsfree",
                style = HandsfreeTypography.Display,
                color = colors.textPrimary,
            )
            CircularIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Settings",
                onClick = {
                    haptics.tick()
                    onOpenSettings()
                },
            )
        }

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

        Spacer(modifier = Modifier.height(20.dp))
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
