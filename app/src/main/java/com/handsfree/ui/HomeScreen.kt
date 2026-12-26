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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.handsfree.BuildConfig
import com.handsfree.core.engine.GhanaShortcodes
import com.handsfree.core.engine.Tier1Shortcode
import com.handsfree.core.engine.UssdOutcomeResolver
import com.handsfree.core.engine.UssdOutcomeStatus
import com.handsfree.data.CachedBalance
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FavoriteRecipient
import com.handsfree.data.FlowCatalog
import com.handsfree.data.RelativeTimeFormatter
import com.handsfree.designsystem.components.HandsfreeCard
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
    lastBalance: CachedBalance?,
    isCheckingBalance: Boolean,
    silentBalanceError: String?,
    onFixAutomation: () -> Unit,
    onRunSilentShortcode: (Tier1Shortcode) -> Unit,
    onLaunchFlow: (CatalogFlow) -> Unit,
    onStopFlow: () -> Unit,
    onPickContact: () -> Unit,
    onSelectFavorite: (FavoriteRecipient) -> Unit,
    onDeleteFavorite: (FavoriteRecipient) -> Unit,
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
            Text(
                text = "Handsfree",
                style = HandsfreeTypography.Display,
                color = colors.textPrimary,
            )
            TrustStatusPill(
                isReady = automationEnabled,
                readyText = "Ready",
                actionText = "Turn on",
                onClick = onFixAutomation,
            )
        }

        // Quick balance check strip
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Quick check",
                    style = HandsfreeTypography.Title,
                    color = colors.textPrimary,
                )
                if (isCheckingBalance) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.brandPrimary,
                    )
                } else if (lastBalance != null) {
                    Text(
                        text = RelativeTimeFormatter.formatAge(lastBalance.timestampMs),
                        style = HandsfreeTypography.tabular(HandsfreeTypography.Caption),
                        color = colors.textSecondary,
                    )
                }
            }

            if (lastBalance != null) {
                Text(
                    text = lastBalance.text,
                    style = HandsfreeTypography.Body,
                    color = colors.textPrimary,
                )
            }

            silentBalanceError?.let { err ->
                Text(
                    text = err,
                    style = HandsfreeTypography.Caption,
                    color = colors.error,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GhanaShortcodes.all.forEach { shortcode ->
                    AssistChip(
                        enabled = !isCheckingBalance,
                        onClick = { onRunSilentShortcode(shortcode) },
                        label = {
                            Text(
                                text = shortcode.label,
                                style = HandsfreeTypography.Label,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        },
                    )
                }
            }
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
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.brandPrimary,
                    trackColor = colors.elevated,
                )
                Text(
                    text = runnerState.statusText,
                    style = HandsfreeTypography.Body,
                    color = colors.textPrimary,
                )
            }
        }

        // Last receipt card
        runnerState.lastResultText?.let { receipt ->
            val outcome = UssdOutcomeResolver.resolve(runnerState.statusText, receipt)
            val (badgeLabel, badgeTone) = when (outcome.status) {
                UssdOutcomeStatus.CONFIRMED -> "Confirmed" to StatusTone.CONFIRMED
                UssdOutcomeStatus.FAILED -> "Failed" to StatusTone.ERROR
                UssdOutcomeStatus.PENDING -> "Pending" to StatusTone.PENDING
                UssdOutcomeStatus.HALTED -> "Halted" to StatusTone.ERROR
                UssdOutcomeStatus.STOPPED -> "Stopped" to StatusTone.NEUTRAL
                UssdOutcomeStatus.UNKNOWN -> "Done" to StatusTone.NEUTRAL
            }
            val timeLabel = runnerState.lastResultTimestampMs?.let { ts ->
                DateTimeFormatter.ofPattern("HH:mm")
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

        // 2x2 Quick Actions grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HandsfreeTheme.spacing.sm),
        ) {
            QuickActionTile(
                title = telecel.shortTitle,
                subtitle = "Telecel",
                icon = Icons.Rounded.Bolt,
                accentColor = colors.carrierTelecel,
                enabled = !runnerState.isRunning,
                onClick = { onLaunchFlow(telecel) },
                modifier = Modifier.weight(1f),
            )
            QuickActionTile(
                title = mtn.shortTitle,
                subtitle = "MTN",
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
                subtitle = "$totalFlows available",
                icon = Icons.Rounded.AccountBalanceWallet,
                accentColor = colors.brandPrimary,
                onClick = { onNavigateTab(AppTab.FLOWS) },
                modifier = Modifier.weight(1f),
            )
            QuickActionTile(
                title = "Settings",
                subtitle = when (stepDelayMs) {
                    0L -> "Fast"
                    2_000L -> "Slow"
                    else -> "Normal"
                },
                icon = Icons.Rounded.Tune,
                accentColor = colors.pinHandoff,
                onClick = { onNavigateTab(AppTab.SETTINGS) },
                modifier = Modifier.weight(1f),
            )
        }

        // Favorites strip
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Favorites",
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
                    label = { Text("Add", style = HandsfreeTypography.Label) },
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
                        label = { Text(fav.label, style = HandsfreeTypography.Label) },
                    )
                }
            }
            if (activeFavoritePhone != null) {
                val selectedFav = favorites.firstOrNull { it.phoneNumber == activeFavoritePhone }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Using $activeFavoritePhone",
                        style = HandsfreeTypography.tabular(HandsfreeTypography.Caption),
                        color = colors.brandPrimary,
                    )
                    if (selectedFav != null) {
                        TextButton(onClick = { onDeleteFavorite(selectedFav) }) {
                            Text(
                                text = "Remove",
                                style = HandsfreeTypography.Caption,
                                color = colors.error,
                            )
                        }
                    }
                }
            }
        }

        // MoMo Fee Estimator
        FeeEstimatorCard()

        // Developer session log (debug builds only — never shown to consumers)
        if (BuildConfig.DEBUG && runnerState.logLines.isNotEmpty()) {
            HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Session log (Debug)",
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
