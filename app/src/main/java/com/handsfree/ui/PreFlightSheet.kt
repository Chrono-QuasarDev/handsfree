package com.handsfree.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.handsfree.designsystem.components.CarrierBadge
import com.handsfree.designsystem.components.FlowStepStrip
import com.handsfree.designsystem.components.HandsfreePrimaryButton
import com.handsfree.designsystem.components.IncognitoInput
import com.handsfree.designsystem.components.PinShieldPill
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.telecom.SimProfile

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PreFlightSheet(
    state: PreFlightState,
    availableSims: List<SimProfile>,
    stepDelayMs: Long,
    isRunning: Boolean,
    onEntryChange: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onVariableChange: (String, String) -> Unit,
    onSimSelect: (SimProfile?) -> Unit,
    onStepDelayChange: (Long) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val flow = state.flow

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = HandsfreeTheme.shapes.sheet,
        containerColor = colors.card,
        contentColor = colors.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = HandsfreeTheme.spacing.screenPadding)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(HandsfreeTheme.spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CarrierBadge(flow.networkName, flow.mccMnc)
                if (flow.noPinWarning == null) {
                    PinShieldPill(text = "PIN stays yours")
                }
            }

            Text(
                text = flow.title,
                style = HandsfreeTypography.Headline,
                color = colors.textPrimary,
            )

            flow.noPinWarning?.let { warning ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = HandsfreeTheme.shapes.input,
                    color = colors.pendingContainer,
                    border = BorderStroke(HandsfreeTheme.borderWidth, colors.pending.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.pending,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Text(
                            text = warning,
                            style = HandsfreeTypography.Label,
                            color = colors.pending,
                        )
                    }
                }
            }

            Text(
                text = "Planned steps",
                style = HandsfreeTypography.Label,
                color = colors.textSecondary,
            )
            FlowStepStrip(steps = flow.stepsPreview)

            IncognitoInput(
                value = state.entryCode,
                onValueChange = onEntryChange,
                label = "USSD dial code",
                supportingText = if (state.isEntryValid) {
                    "Dialed locally via your phone app."
                } else {
                    "Enter a valid code like *700# or *138#."
                },
                isError = !state.isEntryValid,
                keyboardType = KeyboardType.Phone,
            )

            if (flow.hasAmountInput) {
                val rangeLabel = if (flow.minAmount != null && flow.maxAmount != null) {
                    "GHS ${flow.minAmount} – ${flow.maxAmount}"
                } else {
                    "Enter amount in GHS"
                }
                IncognitoInput(
                    value = state.amountText,
                    onValueChange = onAmountChange,
                    label = "Amount (GHS)",
                    supportingText = if (state.isAmountValid) {
                        "$rangeLabel · No E-Levy (repealed Apr 2025)"
                    } else {
                        "Must be within $rangeLabel."
                    },
                    isError = !state.isAmountValid,
                    keyboardType = KeyboardType.Decimal,
                )
            }

            flow.variables
                .filterNot { PreFlightState.isAmountField(it.name, it.type) }
                .forEach { field ->
                    val raw = state.variableValues[field.name].orEmpty()
                    val isPhoneLike = field.name.contains("phone", ignoreCase = true) ||
                        field.name.contains("recipient", ignoreCase = true) ||
                        field.name.contains("number", ignoreCase = true)
                    val isValid = if (raw.trim().isEmpty()) {
                        !field.required
                    } else {
                        field.pattern?.let { p ->
                            runCatching { Regex(p).matches(raw.trim()) }.getOrDefault(false)
                        } ?: true
                    }
                    IncognitoInput(
                        value = raw,
                        onValueChange = { onVariableChange(field.name, it) },
                        label = field.label,
                        supportingText = if (isValid) {
                            if (field.required) "Required for this flow." else "Optional."
                        } else {
                            "Invalid value for ${field.label}."
                        },
                        isError = !isValid,
                        keyboardType = if (isPhoneLike) KeyboardType.Phone else KeyboardType.Text,
                    )
                }

            if (availableSims.isNotEmpty()) {
                Text(
                    text = "SIM slot",
                    style = HandsfreeTypography.Label,
                    color = colors.textSecondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    availableSims.forEach { sim ->
                        FilterChip(
                            selected = state.selectedSim?.subscriptionId == sim.subscriptionId,
                            onClick = { onSimSelect(sim) },
                            label = { Text(sim.label, style = HandsfreeTypography.Label) },
                        )
                    }
                }
            }

            Text(
                text = "Step pacing",
                style = HandsfreeTypography.Label,
                color = colors.textSecondary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    0L to "Fast (0s)",
                    1_000L to "Normal (1s)",
                    2_000L to "Slow (2s)",
                ).forEach { (delayVal, label) ->
                    FilterChip(
                        selected = stepDelayMs == delayVal,
                        onClick = { onStepDelayChange(delayVal) },
                        label = { Text(label, style = HandsfreeTypography.Label) },
                    )
                }
            }

            Text(
                text = "Independent utility — not affiliated with ${flow.networkName}. The final carrier receipt stays open on screen.",
                style = HandsfreeTypography.Caption,
                color = colors.textSecondary,
            )

            Spacer(modifier = Modifier.height(4.dp))

            HandsfreePrimaryButton(
                text = "Confirm & Dial",
                icon = Icons.Rounded.Phone,
                enabled = state.canConfirm && !isRunning,
                onClick = onConfirm,
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Cancel",
                    style = HandsfreeTypography.Title,
                    color = colors.textSecondary,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
