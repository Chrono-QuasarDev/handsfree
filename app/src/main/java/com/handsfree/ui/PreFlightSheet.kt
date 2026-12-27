package com.handsfree.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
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

/**
 * Clean pre-flight sheet shown ONLY for flows that require user input.
 * - Drag handle + swipe/outside/back dismiss (no redundant Cancel button)
 * - No duplicate Speed picker (lives strictly in Settings)
 * - Conditional SIM SegmentedControl (only on 2+ SIM phones)
 * - Verified entry code read-only by default with quiet Edit toggle
 * - Contact picker right beside phone input fields
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreFlightSheet(
    state: PreFlightState,
    availableSims: List<SimProfile>,
    isRunning: Boolean,
    onEntryChange: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onVariableChange: (String, String) -> Unit,
    onSimSelect: (SimProfile?) -> Unit,
    onPickContact: (fieldName: String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val flow = state.flow
    var editingEntry by remember(flow.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.cardBorder) },
        shape = HandsfreeTheme.shapes.sheet,
        containerColor = colors.card,
        contentColor = colors.textPrimary,
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CarrierBadge(flow.networkName, flow.mccMnc)
                if (flow.noPinWarning == null) {
                    PinShieldPill(text = "PIN stays yours")
                } else {
                    Text(
                        text = state.entryCode,
                        style = HandsfreeTypography.MonoCode,
                        color = colors.textSecondary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = flow.title,
                    style = HandsfreeTypography.Headline,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (!editingEntry) {
                    TextButton(onClick = { editingEntry = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(" Code", style = HandsfreeTypography.Caption, color = colors.textSecondary)
                    }
                }
            }

            flow.noPinWarning?.let { warning ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = HandsfreeTheme.shapes.input,
                    color = colors.pendingContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.pending,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = warning,
                            style = HandsfreeTypography.Label,
                            color = colors.pending,
                        )
                    }
                }
            }

            FlowStepStrip(steps = flow.stepsPreview)

            AnimatedVisibility(
                visible = editingEntry || !state.isEntryValid,
                enter = expandVertically(HandsfreeMotion.defaultSpring()) + fadeIn(),
                exit = shrinkVertically(HandsfreeMotion.defaultSpring()) + fadeOut(),
            ) {
                IncognitoInput(
                    value = state.entryCode,
                    onValueChange = onEntryChange,
                    label = "USSD code",
                    supportingText = if (state.isEntryValid) null else "Use format like *700#",
                    isError = !state.isEntryValid,
                    keyboardType = KeyboardType.Phone,
                )
            }

            if (flow.hasAmountInput) {
                val rangeLabel = if (flow.minAmount != null && flow.maxAmount != null) {
                    "GHS ${flow.minAmount} – ${flow.maxAmount}"
                } else {
                    "Amount in GHS"
                }
                IncognitoInput(
                    value = state.amountText,
                    onValueChange = onAmountChange,
                    label = "Amount (GHS)",
                    supportingText = if (state.isAmountValid) {
                        "$rangeLabel · 0% E-Levy"
                    } else {
                        "Enter $rangeLabel"
                    },
                    isError = !state.isAmountValid,
                    keyboardType = KeyboardType.Decimal,
                )
            }

            val mismatchedSim = state.selectedSim?.takeIf {
                com.handsfree.telecom.SimRoutingPolicy.isCarrierMismatch(it, flow.mccMnc)
            }
            if (mismatchedSim != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = HandsfreeTheme.shapes.input,
                    color = colors.errorContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "This flow is for ${flow.networkName}, not ${com.handsfree.telecom.SimRoutingPolicy.carrierNameFor(com.handsfree.telecom.SimRoutingPolicy.detectKnownCarrier(mismatchedSim))}.",
                            style = HandsfreeTypography.Label,
                            color = colors.error,
                        )
                    }
                }
            }

            flow.variables
                .filterNot { PreFlightState.isAmountField(it.name, it.type) }
                .forEach { field ->
                    val raw = state.variableValues[field.name].orEmpty()
                    if (field.choices.isNotEmpty()) {
                        val selectedValue = raw.ifBlank { field.choices.first().first }
                        androidx.compose.foundation.layout.Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = field.label,
                                style = HandsfreeTypography.Label,
                                color = colors.textSecondary,
                            )
                            SegmentedControl(
                                options = field.choices,
                                selected = selectedValue,
                                onSelect = { chosen -> onVariableChange(field.name, chosen) },
                            )
                        }
                        return@forEach
                    }
                    val isPhoneLike = field.name.contains("phone", ignoreCase = true) ||
                        field.name.contains("recipient", ignoreCase = true) ||
                        field.name.contains("number", ignoreCase = true) ||
                        field.type.equals("phone", ignoreCase = true)
                    val isValid = if (raw.trim().isEmpty()) {
                        !field.required
                    } else {
                        field.pattern?.let { p ->
                            runCatching { Regex(p).matches(raw.trim()) }.getOrDefault(false)
                        } ?: true
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IncognitoInput(
                            value = raw,
                            onValueChange = { onVariableChange(field.name, it) },
                            label = field.label,
                            supportingText = if (isValid) null else "Invalid ${field.label.lowercase()}",
                            isError = !isValid,
                            keyboardType = if (isPhoneLike) KeyboardType.Phone else KeyboardType.Text,
                            modifier = Modifier.weight(1f),
                        )
                        if (isPhoneLike) {
                            IconButton(
                                onClick = {
                                    haptics.tick()
                                    onPickContact(field.name)
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(colors.elevated, HandsfreeTheme.shapes.input),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PersonAdd,
                                    contentDescription = "Pick contact",
                                    tint = colors.brandPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

            if (availableSims.size >= 2) {
                SegmentedControl(
                    options = availableSims.map { it.subscriptionId to it.label },
                    selected = state.selectedSim?.subscriptionId ?: availableSims.first().subscriptionId,
                    onSelect = { subId ->
                        onSimSelect(availableSims.firstOrNull { it.subscriptionId == subId })
                    },
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            HandsfreePrimaryButton(
                text = "Dial",
                icon = Icons.Rounded.Phone,
                enabled = state.canConfirm && !isRunning,
                onClick = {
                    haptics.confirmPulse()
                    onConfirm()
                },
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
