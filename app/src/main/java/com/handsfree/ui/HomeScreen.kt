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
 * - Quiet header with Settings gear button (no redundant Settings tab, no loud Ready pill when healthy)
 * - Self-dismissing Automation banner visible ONLY when automation is off (Seal pattern)
 * - Primary grouped Services list (1-tap launch for zero-input flows, pre-checked against active SIMs)
 * - Latest run preview ONLY when history exists
 * - Post-E-Levy Fee Estimator with animated sliding carrier control
 */
@Composable
fun HomeScreen(
    automationEnabled: Boolean,
    isRunning: Boolean,
    availableSims: List<SimProfile>,
    savedFlowsCount: Int,
    latestHistory: HistoryEntry?,
    onOpenSettings: () -> Unit,
    onFixAutomation: () -> Unit,
    onLaunchFlow: (CatalogFlow) -> Unit,
    onNavigateTab: (AppTab) -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val telecel = FlowCatalog.bundled[0]
    val mtn = FlowCatalog.bundled[1]
    val hasTelecelSim = SimRoutingPolicy.hasMatchingSim(availableSims, telecel.mccMnc)
    val hasMtnSim = SimRoutingPolicy.hasMatchingSim(availableSims, mtn.mccMnc)
    val totalFlows = FlowCatalog.allBuiltIn.size + savedFlowsCount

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

        GroupedSection(title = "Services") {
            GroupedNavRow(
                title = telecel.title,
                subtitle = "${telecel.description} · ${telecel.defaultEntry}",
                icon = Icons.Rounded.Bolt,
                iconTint = colors.carrierTelecel,
                enabled = !isRunning && hasTelecelSim,
                showDivider = true,
                showChevron = hasTelecelSim,
                trailingValue = if (hasTelecelSim) null else "No ${telecel.networkName} SIM",
                onClick = {
                    haptics.tick()
                    onLaunchFlow(telecel)
                },
            )
            GroupedNavRow(
                title = mtn.title,
                subtitle = "${mtn.description} · ${mtn.defaultEntry}",
                icon = Icons.Rounded.DataUsage,
                iconTint = colors.carrierMtn,
                enabled = !isRunning && hasMtnSim,
                showDivider = true,
                showChevron = hasMtnSim,
                trailingValue = if (hasMtnSim) null else "No ${mtn.networkName} SIM",
                onClick = {
                    haptics.tick()
                    onLaunchFlow(mtn)
                },
            )
            GroupedNavRow(
                title = "All flows",
                subtitle = "$totalFlows built-in & saved",
                icon = Icons.Rounded.Apps,
                iconTint = colors.brandPrimary,
                showDivider = false,
                onClick = {
                    haptics.tick()
                    onNavigateTab(AppTab.FLOWS)
                },
            )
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

        FeeEstimatorCard()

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
