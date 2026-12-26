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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.handsfree.BuildConfig
import com.handsfree.capture.CaptureUiState
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FlowCatalog
import com.handsfree.designsystem.components.CarrierBadge
import com.handsfree.designsystem.components.FlowStepStrip
import com.handsfree.designsystem.components.HandsfreeCard
import com.handsfree.designsystem.components.HandsfreePrimaryButton
import com.handsfree.designsystem.components.PinShieldPill
import com.handsfree.designsystem.components.StatusBadge
import com.handsfree.designsystem.components.StatusTone
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowsScreen(
    selectedFilterMccMnc: String?,
    savedFlows: List<CatalogFlow>,
    isRunning: Boolean,
    captureState: CaptureUiState,
    generatedSummary: String?,
    libraryMessage: String?,
    onSelectFilter: (String?) -> Unit,
    onLaunchFlow: (CatalogFlow) -> Unit,
    onImportFlowJson: () -> Unit,
    onDeleteSavedFlow: (String) -> Unit,
    onDismissLibraryMessage: () -> Unit,
    onToggleCapture: () -> Unit,
    onShareCapture: (File) -> Unit,
    onGenerateFlow: (File) -> Unit,
    onSaveCapturedFlow: (File) -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val allFlows = (FlowCatalog.bundled + savedFlows).filter {
        selectedFilterMccMnc == null || it.mccMnc == selectedFilterMccMnc
    }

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
                Text("  Import JSON", style = HandsfreeTypography.Label)
            }
        }
        Text(
            text = "Verified flows plus your local saved `.fsm.json` library. Zero rebuild needed.",
            style = HandsfreeTypography.Body,
            color = colors.textSecondary,
        )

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
                            contentDescription = "Dismiss message",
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

        allFlows.forEach { flow ->
            HandsfreeCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = if (!isRunning) ({ onLaunchFlow(flow) }) else null,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CarrierBadge(flow.networkName, flow.mccMnc)
                        if (flow.isUserSaved) {
                            StatusBadge(label = "Saved", tone = StatusTone.CONFIRMED)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = flow.defaultEntry,
                            style = HandsfreeTypography.MonoCode,
                            color = colors.textSecondary,
                        )
                        if (flow.isUserSaved) {
                            IconButton(
                                onClick = { onDeleteSavedFlow(flow.id) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete saved flow",
                                    tint = colors.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Text(
                    text = flow.title,
                    style = HandsfreeTypography.Headline,
                    color = colors.textPrimary,
                )
                Text(
                    text = flow.description,
                    style = HandsfreeTypography.Body,
                    color = colors.textSecondary,
                )
                FlowStepStrip(steps = flow.stepsPreview)
                if (flow.noPinWarning == null) {
                    PinShieldPill(text = "Stops before any PIN")
                }
                Spacer(modifier = Modifier.height(4.dp))
                HandsfreePrimaryButton(
                    text = "Review & Run",
                    icon = Icons.Rounded.PlayArrow,
                    enabled = !isRunning,
                    onClick = { onLaunchFlow(flow) },
                )
            }
        }

        // Developer capture & auto-FSM generator (debug builds only)
        if (BuildConfig.DEBUG) {
            HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Record new flow (Debug only)",
                    style = HandsfreeTypography.Title,
                    color = colors.textPrimary,
                )
                Text(
                    text = captureState.statusText,
                    style = HandsfreeTypography.Label,
                    color = colors.textSecondary,
                )
                OutlinedButton(
                    onClick = onToggleCapture,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.FiberManualRecord, contentDescription = null)
                    Text(
                        text = if (captureState.isArmed) "  Disarm capture" else "  Arm capture",
                        style = HandsfreeTypography.Title,
                    )
                }
                captureState.lastCaptureFile?.let { file ->
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { onSaveCapturedFlow(file) }) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Save to My Flows")
                        }
                        OutlinedButton(onClick = { onShareCapture(file) }) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Capture")
                        }
                        OutlinedButton(onClick = { onGenerateFlow(file) }) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Share FSM")
                        }
                    }
                }
                generatedSummary?.let { msg ->
                    Text(
                        text = msg,
                        style = HandsfreeTypography.Caption,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
