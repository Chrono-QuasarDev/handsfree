package com.handsfree.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FlowCatalog
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy

private val CARRIER_FILTER_OPTIONS = listOf<Pair<String?, String>>(
    null to "All",
    "620-02" to "Telecel",
    "620-01" to "MTN",
    "620-03" to "AT",
)

/**
 * Dedicated library for ALL USSD flows — multi-step bundles, menus, balances, numbers, and saved flows.
 * Pre-checks active SIMs so flows for missing carriers are clearly disabled before tapping.
 */
@Composable
fun FlowsScreen(
    selectedFilterMccMnc: String?,
    availableSims: List<SimProfile>,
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
    val haptics = LocalHapticFeedback.current
    var pendingDeleteFlow by remember { mutableStateOf<CatalogFlow?>(null) }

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
                text = "Flows",
                style = HandsfreeTypography.Display,
                color = colors.textPrimary,
            )
            CircularIconButton(
                icon = Icons.Rounded.FileUpload,
                contentDescription = "Import flow",
                onClick = {
                    haptics.tick()
                    onImportFlowJson()
                },
            )
        }

        AnimatedVisibility(
            visible = libraryMessage != null,
            enter = expandVertically(HandsfreeMotion.defaultSpring()) + fadeIn(),
            exit = shrinkVertically(HandsfreeMotion.defaultSpring()) + fadeOut(),
        ) {
            libraryMessage?.let { msg ->
                GroupedSection {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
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
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        SegmentedControl(
            options = CARRIER_FILTER_OPTIONS,
            selected = selectedFilterMccMnc,
            onSelect = onSelectFilter,
        )

        AnimatedContent(
            targetState = selectedFilterMccMnc,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "flows_filter_content",
        ) { filter ->
            val menuFlows = (FlowCatalog.bundled + savedFlows).filter {
                filter == null || it.mccMnc == filter
            }
            val directFlows = FlowCatalog.directCodes.filter {
                filter == null || it.mccMnc == "all" || it.mccMnc == filter
            }

            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                if (menuFlows.isNotEmpty()) {
                    GroupedSection(title = "Services") {
                        menuFlows.forEachIndexed { index, flow ->
                            val hasSim = SimRoutingPolicy.hasMatchingSim(availableSims, flow.mccMnc)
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
                                enabled = !isRunning && hasSim,
                                showDivider = index < menuFlows.lastIndex,
                                showChevron = hasSim && flow.requiresPreFlight,
                                trailingValue = when {
                                    !hasSim -> "No ${flow.networkName} SIM"
                                    flow.requiresPreFlight -> null
                                    else -> flow.defaultEntry
                                },
                                onClick = {
                                    haptics.tick()
                                    onLaunchFlow(flow)
                                },
                                trailing = if (flow.isUserSaved) {
                                    {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (!hasSim) {
                                                Text(
                                                    text = "No ${flow.networkName} SIM",
                                                    style = HandsfreeTypography.Caption,
                                                    color = colors.textSecondary,
                                                )
                                            }
                                            IconButton(
                                                onClick = { pendingDeleteFlow = flow },
                                                modifier = Modifier.size(40.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Delete flow",
                                                    tint = colors.error,
                                                    modifier = Modifier.size(19.dp),
                                                )
                                            }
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
                            val hasSim = SimRoutingPolicy.hasMatchingSim(availableSims, flow.mccMnc)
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
                                enabled = !isRunning && hasSim,
                                showDivider = index < directFlows.lastIndex,
                                showChevron = false,
                                trailingValue = if (hasSim) flow.defaultEntry else "No ${flow.networkName} SIM",
                                onClick = {
                                    haptics.tick()
                                    onLaunchFlow(flow)
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    pendingDeleteFlow?.let { flow ->
        AlertDialog(
            onDismissRequest = { pendingDeleteFlow = null },
            containerColor = colors.card,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text("Remove flow?", style = HandsfreeTypography.Headline) },
            text = {
                Text(
                    text = "Delete \"${flow.title}\" from your library?",
                    style = HandsfreeTypography.Body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteFlow = null
                        onDeleteSavedFlow(flow.id)
                    },
                ) {
                    Text("Remove", color = colors.error, style = HandsfreeTypography.Title)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFlow = null }) {
                    Text("Cancel", color = colors.textSecondary, style = HandsfreeTypography.Title)
                }
            },
        )
    }
}
