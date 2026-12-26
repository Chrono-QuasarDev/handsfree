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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FavoriteRecipient
import com.handsfree.data.FlowCatalog
import com.handsfree.designsystem.components.TrustStatusPill
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography

/**
 * Calm consumer Home hub inspired by grouped One UI / M3 Expressive lists.
 * No background USSD strip, no session log, no card-box clutter.
 */
@Composable
fun HomeScreen(
    automationEnabled: Boolean,
    isRunning: Boolean,
    savedFlowsCount: Int,
    favorites: List<FavoriteRecipient>,
    activeFavoritePhone: String?,
    onFixAutomation: () -> Unit,
    onLaunchFlow: (CatalogFlow) -> Unit,
    onPickContact: () -> Unit,
    onSelectFavorite: (FavoriteRecipient) -> Unit,
    onDeleteFavorite: (FavoriteRecipient) -> Unit,
    onClearActiveFavorite: () -> Unit,
    onNavigateTab: (AppTab) -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val telecel = FlowCatalog.bundled[0]
    val mtn = FlowCatalog.bundled[1]
    val totalFlows = FlowCatalog.allBuiltIn.size + savedFlowsCount

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = HandsfreeTheme.spacing.screenPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp),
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

        // Main Services group
        GroupedSection(title = "Services") {
            GroupedNavRow(
                title = telecel.title,
                subtitle = "${telecel.description} · ${telecel.defaultEntry}",
                icon = Icons.Rounded.Bolt,
                iconTint = colors.carrierTelecel,
                enabled = !isRunning,
                showDivider = true,
                onClick = { onLaunchFlow(telecel) },
            )
            GroupedNavRow(
                title = mtn.title,
                subtitle = "${mtn.description} · ${mtn.defaultEntry}",
                icon = Icons.Rounded.DataUsage,
                iconTint = colors.carrierMtn,
                enabled = !isRunning,
                showDivider = true,
                onClick = { onLaunchFlow(mtn) },
            )
            GroupedNavRow(
                title = "All USSD Flows",
                subtitle = "$totalFlows flows — balances, bundles & numbers",
                icon = Icons.Rounded.Apps,
                iconTint = colors.brandPrimary,
                showDivider = false,
                onClick = { onNavigateTab(AppTab.FLOWS) },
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
                    style = HandsfreeTypography.Label,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = 12.dp),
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp),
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

        Spacer(modifier = Modifier.height(16.dp))
    }
}
