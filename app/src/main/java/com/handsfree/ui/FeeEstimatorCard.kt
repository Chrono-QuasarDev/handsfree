package com.handsfree.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.handsfree.core.engine.GhanaFeeEstimator
import com.handsfree.core.engine.MoMoTransferType
import com.handsfree.designsystem.components.IncognitoInput
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy
import java.util.Locale

private val FEE_CARRIERS = listOf(
    "620-01" to "MTN",
    "620-02" to "Telecel",
    "620-03" to "AT",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeeEstimatorCard(
    availableSims: List<SimProfile> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val carrierOptions = remember(availableSims) {
        val allowed = SimRoutingPolicy.accessibleCarriers(availableSims)
        if (allowed == null) {
            FEE_CARRIERS
        } else {
            FEE_CARRIERS.filter { it.first in allowed }.ifEmpty { FEE_CARRIERS }
        }
    }
    var expanded by remember { mutableStateOf(false) }
    var selectedCarrier by remember { mutableStateOf(carrierOptions.first().first) }
    val effectiveCarrier = selectedCarrier.takeIf { code -> carrierOptions.any { it.first == code } }
        ?: carrierOptions.first().first
    var selectedType by remember { mutableStateOf(MoMoTransferType.P2P_ON_NET) }
    var amountText by remember { mutableStateOf("100") }

    val amount = amountText.trim().toDoubleOrNull() ?: 0.0
    val estimate = GhanaFeeEstimator.estimate(effectiveCarrier, selectedType, amount)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else HandsfreeMotion.floatSpring(),
        label = "fee_chevron_rotation",
    )
    val interactionSource = remember { MutableInteractionSource() }

    GroupedSection(title = "Tools", modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(interactionSource, targetScale = 0.985f)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = androidx.compose.material3.ripple(
                            color = colors.brandPrimary.copy(alpha = 0.1f),
                        ),
                        onClick = {
                            haptics.tick()
                            expanded = !expanded
                        },
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.brandPrimary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Calculate,
                        contentDescription = null,
                        tint = colors.brandPrimary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "MoMo fee estimator",
                        style = HandsfreeTypography.Title.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "0% E-Levy",
                        style = HandsfreeTypography.Label,
                        color = colors.confirmed,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (reduceMotion) fadeIn(snap()) else expandVertically(HandsfreeMotion.defaultSpring()) + fadeIn(),
                exit = if (reduceMotion) fadeOut(snap()) else shrinkVertically(HandsfreeMotion.defaultSpring()) + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    InsetRowDivider(startDp = 0, endDp = 0)
                    if (carrierOptions.size > 1) {
                        SegmentedControl(
                            options = carrierOptions,
                            selected = effectiveCarrier,
                            onSelect = { selectedCarrier = it },
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MoMoTransferType.entries.forEach { type ->
                            FilterChip(
                                selected = selectedType == type,
                                onClick = {
                                    haptics.tick()
                                    selectedType = type
                                },
                                label = { Text(type.label, style = HandsfreeTypography.Caption) },
                            )
                        }
                    }
                    IncognitoInput(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = "Amount (GHS)",
                        keyboardType = KeyboardType.Decimal,
                    )
                    AnimatedContent(
                        targetState = estimate,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "fee_totals",
                    ) { current ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Est. fee",
                                    style = HandsfreeTypography.Label,
                                    color = colors.textSecondary,
                                )
                                Text(
                                    text = "GHS ${String.format(Locale.US, "%.2f", current.operatorFeeGhs)}",
                                    style = HandsfreeTypography.tabular(HandsfreeTypography.Title),
                                    color = colors.textPrimary,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Est. total",
                                    style = HandsfreeTypography.Title,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = "GHS ${String.format(Locale.US, "%.2f", current.totalGhs)}",
                                    style = HandsfreeTypography.tabular(HandsfreeTypography.Headline),
                                    color = colors.brandPrimary,
                                )
                            }
                        }
                    }
                    Text(
                        text = "Estimate only. Check carrier prompt before confirming.",
                        style = HandsfreeTypography.Caption,
                        color = colors.textSecondary,
                    )
                }
            }
        }
    }
}
