package com.handsfree.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.handsfree.designsystem.components.FlowStepStrip
import com.handsfree.designsystem.components.HandsfreePrimaryButton
import com.handsfree.designsystem.components.IncognitoInput
import com.handsfree.designsystem.components.PinShieldPill
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy

/**
 * Full-screen pushed setup page for flows requiring user input:
 * - Single top-left circular back arrow + BackHandler
 * - Zero exposed USSD codes or code-editing controls
 * - Grouped tonal inputs with dynamic amount-tiered choices (e.g., Telecel 0-4 / 5-19 / 20+)
 * - Sticky bottom Dial bar respecting both IME and navigation bar insets
 */
@Composable
fun FlowSetupScreen(
    state: PreFlightState,
    availableSims: List<SimProfile>,
    isRunning: Boolean,
    onAmountChange: (String) -> Unit,
    onVariableChange: (String, String) -> Unit,
    onSimSelect: (SimProfile?) -> Unit,
    onPickContact: (fieldName: String) -> Unit,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val flow = state.flow

    BackHandler(onBack = onBack)

    val parsedAmount = state.amountText.trim().toDoubleOrNull()
    val mismatchedSim = state.selectedSim?.takeIf {
        SimRoutingPolicy.isCarrierMismatch(it, flow.mccMnc)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .imePadding(),
    ) {
        // Scrollable content area
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HandsfreeTheme.spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Single circular back arrow + title + carrier
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = {
                        haptics.tick()
                        onBack()
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = flow.title,
                        style = HandsfreeTypography.Headline,
                        color = colors.textPrimary,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(colors.carrierAccent(flow.mccMnc)),
                        )
                        Text(
                            text = flow.networkName,
                            style = HandsfreeTypography.Label,
                            color = colors.textSecondary,
                        )
                    }
                }
            }

            if (flow.noPinWarning == null) {
                PinShieldPill(text = "PIN stays yours")
            }

            if (mismatchedSim != null) {
                val simCarrier = SimRoutingPolicy.carrierNameFor(
                    SimRoutingPolicy.detectKnownCarrier(mismatchedSim),
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = HandsfreeTheme.shapes.input,
                    color = colors.errorContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "This flow is for ${flow.networkName}, not $simCarrier.",
                            style = HandsfreeTypography.Label,
                            color = colors.error,
                        )
                    }
                }
            }

            // Inputs section
            GroupedSection(title = "Details") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {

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
                                null
                            } else {
                                "Enter $rangeLabel"
                            },
                            isError = !state.isAmountValid,
                            keyboardType = KeyboardType.Decimal,
                        )
                    }

                    flow.variables
                        .filterNot { PreFlightState.isAmountField(it.name, it.type) }
                        .forEach { field ->
                            val raw = state.variableValues[field.name].orEmpty()
                            val options = field.resolvedChoices(parsedAmount)
                            if (options.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = field.label,
                                        style = HandsfreeTypography.Label,
                                        color = colors.textSecondary,
                                    )
                                    AnimatedContent(
                                        targetState = options,
                                        transitionSpec = {
                                            if (reduceMotion) {
                                                fadeIn(snap()) togetherWith fadeOut(snap())
                                            } else {
                                                fadeIn() togetherWith fadeOut()
                                            }
                                        },
                                        label = "dynamic_bundle_tier",
                                    ) { tierOptions ->
                                        val tierSelected = raw.takeIf { v -> tierOptions.any { it.first == v } }
                                            ?: tierOptions.first().first
                                        SegmentedControl(
                                            options = tierOptions,
                                            selected = tierSelected,
                                            onSelect = { chosen -> onVariableChange(field.name, chosen) },
                                        )
                                    }
                                }
                                return@forEach
                            }
                            val isPhoneLike = field.name.contains("phone", ignoreCase = true) ||
                                field.name.contains("recipient", ignoreCase = true) ||
                                field.name.contains("number", ignoreCase = true) ||
                                field.type.equals("phone", ignoreCase = true)
                            val trimmed = raw.trim()
                            val hasPatternError = trimmed.isNotEmpty() && (
                                field.pattern?.let { p ->
                                    !runCatching { Regex(p).matches(trimmed) }.getOrDefault(false)
                                } ?: false
                                )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                IncognitoInput(
                                    value = raw,
                                    onValueChange = { onVariableChange(field.name, it) },
                                    label = field.label,
                                    supportingText = when {
                                        hasPatternError -> "Invalid ${field.label.lowercase()}"
                                        field.name.equals("reference", ignoreCase = true) && trimmed.isEmpty() -> "Optional · defaults to Handsfree"
                                        else -> null
                                    },
                                    isError = hasPatternError,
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
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "SIM",
                                style = HandsfreeTypography.Label,
                                color = colors.textSecondary,
                            )
                            SegmentedControl(
                                options = availableSims.map { it.subscriptionId to it.label },
                                selected = state.selectedSim?.subscriptionId ?: availableSims.first().subscriptionId,
                                onSelect = { subId ->
                                    onSimSelect(availableSims.firstOrNull { it.subscriptionId == subId })
                                },
                            )
                        }
                    }
                }
            }

            // Quiet preview of automated steps
            GroupedSection(title = "Steps") {
                Box(modifier = Modifier.padding(16.dp)) {
                    FlowStepStrip(steps = flow.stepsPreview)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        // Sticky bottom action bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (colors.isHighContrast) colors.card else colors.card.copy(alpha = 0.94f)),
        ) {
            HorizontalDivider(
                modifier = Modifier.height(0.6.dp),
                color = colors.cardBorder.copy(alpha = if (colors.isHighContrast) 0.9f else 0.55f),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = HandsfreeTheme.spacing.screenPadding, vertical = 14.dp),
            ) {
                HandsfreePrimaryButton(
                    text = "Dial",
                    icon = Icons.Rounded.Phone,
                    enabled = state.canConfirm && !isRunning,
                    onClick = {
                        haptics.confirmPulse()
                        onConfirm()
                    },
                )
            }
        }
    }
}
