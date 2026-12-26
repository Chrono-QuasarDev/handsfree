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
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FlowCatalog
import com.handsfree.designsystem.components.HandsfreeCard
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography

/**
 * Dedicated page for ALL USSD flows — bundles, menus, balances, numbers, and saved flows.
 * Uses calm tonal grouped rows with zero capture/debug chrome.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowsScreen(
    selectedFilterMccMnc: String?,
    savedFlows: List<CatalogFlow>,
    isRunning: Boolean,
    libraryMessage: String?,
    onSelectFilter: (String?) -> Unit,
    onLaunchFlow: (CatalogFlow) -> Unit,
    onImportFlowJson: () -> Unit,
    onDeleteSavedFlow: (String) -> Unit,
    onDismissLibraryMessage: () -> Unit,
) {
    val colors = HandsfreeTheme.colors

    val menuFlows = (FlowCatalog.bundled + savedFlows).filter {
        selectedFilterMccMnc == null || it.mccMnc == selectedFilterMccMnc
    }
    val directFlows = FlowCatalog.directCodes.filter {
        selectedFilterMccMnc == null || it.mccMnc == "all" || it.mccMnc == selectedFilterMccMnc
    }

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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Flows",
                style = HandsfreeTypography.Display,
                color = colors.textPrimary,
            )
            OutlinedButton(onClick = onImportFlowJson) {
                Icon(
                    imageVector = Icons.Rounded.FileUpload,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text("  Import", style = HandsfreeTypography.Label)
            }
        }

        libraryMessage?.let { msg ->
            HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = msg,
                        style = HandsfreeTypography.Label,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismissLibraryMessage) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = colors.textSecondary,
                        )
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                null to "All",
                "620-02" to "Telecel",
                "620-01" to "MTN",
                "620-03" to "AT",
            ).forEach { (code, label) ->
                FilterChip(
                    selected = selectedFilterMccMnc == code,
                    onClick = { onSelectFilter(code) },
                    label = { Text(label, style = HandsfreeTypography.Label) },
                )
            }
        }

        if (menuFlows.isNotEmpty()) {
            GroupedSection(title = "Services") {
                menuFlows.forEachIndexed { index, flow ->
                    val icon = when (flow.mccMnc) {
                        "620-02" -> Icons.Rounded.Bolt
                        "620-01" -> Icons.Rounded.DataUsage
                        else -> Icons.Rounded.PlayArrow
                    }
                    GroupedNavRow(
                        title = flow.title,
                        subtitle = flow.description,
                        icon = icon,
                        iconTint = colors.carrierAccent(flow.mccMnc),
                        enabled = !isRunning,
                        showDivider = index < menuFlows.lastIndex,
                        onClick = { onLaunchFlow(flow) },
                        trailing = if (flow.isUserSaved) {
                            {
                                IconButton(
                                    onClick = { onDeleteSavedFlow(flow.id) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete flow",
                                        tint = colors.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else null,
                    )
                }
            }
        }

        if (directFlows.isNotEmpty()) {
            GroupedSection(title = "Balance & Numbers") {
                directFlows.forEachIndexed { index, flow ->
                    val icon = if (flow.id.contains("balance") || flow.id.contains("data")) {
                        Icons.Rounded.AccountBalanceWallet
                    } else {
                        Icons.Rounded.PhoneAndroid
                    }
                    GroupedNavRow(
                        title = flow.title,
                        subtitle = flow.description,
                        icon = icon,
                        iconTint = colors.carrierAccent(flow.mccMnc),
                        enabled = !isRunning,
                        showDivider = index < directFlows.lastIndex,
                        onClick = { onLaunchFlow(flow) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
