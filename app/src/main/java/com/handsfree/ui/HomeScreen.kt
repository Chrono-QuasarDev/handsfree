package com.handsfree.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.handsfree.core.engine.UssdOutcomeResolver
import com.handsfree.core.engine.UssdOutcomeStatus
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FavoriteRecipient
import com.handsfree.data.FlowCatalog
import com.handsfree.designsystem.components.CarrierBadge
import com.handsfree.designsystem.components.HandsfreeCard
import com.handsfree.designsystem.components.PinShieldPill
import com.handsfree.designsystem.components.QuickActionTile
import com.handsfree.designsystem.components.StatusBadge
import com.handsfree.designsystem.components.StatusTone
import com.handsfree.designsystem.components.TrustStatusPill
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.exec.FlowUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(
    automationEnabled: Boolean,
    stepDelayMs: Long,
    runnerState: FlowUiState,
    savedFlowsCount: Int,
    favorites: List<FavoriteRecipient>,
    activeFavoritePhone: String?,
    onFixAutomation: () -> Unit,
    onLaunchFlow: (CatalogFlow) -> Unit,
    onStopFlow: () -> Unit,
    onPickContact: () -> Unit,
    onSelectFavorite: (FavoriteRecipient) -> Unit,
    onClearActiveFavorite: () -> Unit,
    onShareLog: (List<String>) -> Unit,
    onNavigateTab: (AppTab) -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val telecel = FlowCatalog.bundled[0]
    val mtn = FlowCatalog.bundled[1]
    val totalFlows = FlowCatalog.bundled.size + savedFlowsCount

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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "Handsfree",
                    style = HandsfreeTypography.Display,
                    color = colors.textPrimary,
                )
                Text(
                    text = "Offline USSD assistant",
                    style = HandsfreeTypography.Label,
                    color = colors.textSecondary,
                )
            }
            TrustStatusPill(
                isReady = automationEnabled,
                onClick = onFixAutomation,
            )
        }

        // Carrier overview card
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Supported networks",
                    style = HandsfreeTypography.Label,
                    color = colors.textSecondary,
                )
                PinShieldPill(text = "PIN stays yours")
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                CarrierBadge("Telecel", "620-02")
                CarrierBadge("MTN", "620-01")
                CarrierBadge("AT", "620-03")
            }
            Text(
                text = "Current status: ${runnerState.statusText}",
                style = HandsfreeTypography.Body,
                color = colors.textPrimary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        // Active run bar
        if (runnerState.isRunning) {
            HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(label = "Running", tone = StatusTone.PENDING)
                    OutlinedButton(onClick = onStopFlow) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Text("Stop")
                    }
                }
                Text(
                    text = runnerState.statusText,
                    style = HandsfreeTypography.Body,
                    color = colors.textPrimary,
                )
            }
        }

        // Last receipt card (in-memory preview + persisted encrypted copy in History)
        runnerState.lastResultText?.let { receipt ->
            val outcome = UssdOutcomeResolver.resolve(runnerState.statusText, receipt)
            val (badgeLabel, badgeTone) = when (outcome.status) {
                UssdOutcomeStatus.CONFIRMED -> "Confirmed" to StatusTone.CONFIRMED
                UssdOutcomeStatus.FAILED -> "Failed" to StatusTone.ERROR
                UssdOutcomeStatus.PENDING -> "Pending" to StatusTone.PENDING
                UssdOutcomeStatus.HALTED -> "Halted" to StatusTone.ERROR
                UssdOutcomeStatus.STOPPED -> "Stopped" to StatusTone.NEUTRAL
                UssdOutcomeStatus.UNKNOWN -> "Received" to StatusTone.NEUTRAL
            }
            val timeLabel = runnerState.lastResultTimestampMs?.let { ts ->
                DateTimeFormatter.ofPattern("HH:mm:ss")
                    .withZone(ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(ts))
            }
            HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(label = badgeLabel, tone = badgeTone)
                    if (timeLabel != null) {
                        Text(
                            text = timeLabel,
                            style = HandsfreeTypography.tabular(HandsfreeTypography.Label),
                            color = colors.textSecondary,
                        )
                    }
                }
                Text(
                    text = receipt,
                    style = HandsfreeTypography.Body,
                    color = colors.textPrimary,
                )
            }
        }

        // Favorites strip (system contact picker — zero READ_CONTACTS permission)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Favorite recipients",
                    style = HandsfreeTypography.Title,
                    color = colors.textPrimary,
                )
                if (activeFavoritePhone != null) {
                    TextButton(onClick = onClearActiveFavorite) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(" Clear", style = HandsfreeTypography.Caption)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssistChip(
                    onClick = onPickContact,
                    label = { Text("Add contact", style = HandsfreeTypography.Label) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
                favorites.forEach { fav ->
                    FilterChip(
                        selected = activeFavoritePhone == fav.phoneNumber,
                        onClick = { onSelectFavorite(fav) },
                        label = {
                            Text(
                                text = fav.label,
                                style = HandsfreeTypography.Label,
                            )
                        },
                    )
                }
            }
            if (activeFavoritePhone != null) {
                Text(
                    text = "Selected for next flow pre-fill: $activeFavoritePhone",
                    style = HandsfreeTypography.tabular(HandsfreeTypography.Caption),
                    color = colors.brandPrimary,
                )
            }
        }

        // 2x2 Quick Actions grid
        Text(
            text = "Quick actions",
            style = HandsfreeTypography.Title,
            color = colors.textPrimary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HandsfreeTheme.spacing.sm),
        ) {
            QuickActionTile(
                title = telecel.shortTitle,
                subtitle = "Telecel · ${telecel.defaultEntry}",
                icon = Icons.Rounded.Bolt,
                accentColor = colors.carrierTelecel,
                enabled = !runnerState.isRunning,
                onClick = { onLaunchFlow(telecel) },
                modifier = Modifier.weight(1f),
            )
            QuickActionTile(
                title = mtn.shortTitle,
                subtitle = "MTN · ${mtn.defaultEntry}",
                icon = Icons.Rounded.DataUsage,
                accentColor = colors.carrierMtn,
                enabled = !runnerState.isRunning,
                onClick = { onLaunchFlow(mtn) },
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HandsfreeTheme.spacing.sm),
        ) {
            QuickActionTile(
                title = "All flows",
                subtitle = "$totalFlows ready",
                icon = Icons.Rounded.AccountBalanceWallet,
                accentColor = colors.brandPrimary,
                onClick = { onNavigateTab(AppTab.FLOWS) },
                modifier = Modifier.weight(1f),
            )
            QuickActionTile(
                title = "Speed & SIM",
                subtitle = "Delay ${stepDelayMs / 1000.0}s",
                icon = Icons.Rounded.Tune,
                accentColor = colors.pinHandoff,
                onClick = { onNavigateTab(AppTab.SETTINGS) },
                modifier = Modifier.weight(1f),
            )
        }

        // Privacy-safe session log preview
        if (runnerState.logLines.isNotEmpty()) {
            HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Last session log",
                        style = HandsfreeTypography.Title,
                        color = colors.textPrimary,
                    )
                    TextButton(onClick = { onShareLog(runnerState.logLines) }) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        Text("Share")
                    }
                }
                Text(
                    text = runnerState.logLines.joinToString("\n"),
                    style = HandsfreeTypography.MonoCode,
                    color = colors.textSecondary,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
