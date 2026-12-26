package com.handsfree.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ExpandLess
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.handsfree.core.engine.GhanaFeeEstimator
import com.handsfree.core.engine.MoMoTransferType
import com.handsfree.designsystem.components.HandsfreeCard
import com.handsfree.designsystem.components.IncognitoInput
import com.handsfree.designsystem.components.StatusBadge
import com.handsfree.designsystem.components.StatusTone
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeeEstimatorCard(modifier: Modifier = Modifier) {
    val colors = HandsfreeTheme.colors
    var expanded by remember { mutableStateOf(false) }
    var selectedCarrier by remember { mutableStateOf("620-01") }
    var selectedType by remember { mutableStateOf(MoMoTransferType.P2P_ON_NET) }
    var amountText by remember { mutableStateOf("100") }

    val amount = amountText.trim().toDoubleOrNull() ?: 0.0
    val estimate = GhanaFeeEstimator.estimate(selectedCarrier, selectedType, amount)

    HandsfreeCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Calculate,
                    contentDescription = null,
                    tint = colors.brandPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = "MoMo fee estimator",
                        style = HandsfreeTypography.Title,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "No E-Levy · post-Apr 2025 tariffs",
                        style = HandsfreeTypography.Caption,
                        color = colors.textSecondary,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusBadge(label = "0% Levy", tone = StatusTone.CONFIRMED)
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = colors.textSecondary,
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "620-01" to "MTN",
                        "620-02" to "Telecel",
                        "620-03" to "AT",
                    ).forEach { (code, label) ->
                        FilterChip(
                            selected = selectedCarrier == code,
                            onClick = { selectedCarrier = code },
                            label = { Text(label, style = HandsfreeTypography.Label) },
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MoMoTransferType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Est. operator fee",
                        style = HandsfreeTypography.Label,
                        color = colors.textSecondary,
                    )
                    Text(
                        text = "GHS ${String.format(Locale.US, "%.2f", estimate.operatorFeeGhs)}",
                        style = HandsfreeTypography.tabular(HandsfreeTypography.Title),
                        color = colors.textPrimary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "E-Levy",
                        style = HandsfreeTypography.Label,
                        color = colors.textSecondary,
                    )
                    Text(
                        text = "GHS 0.00",
                        style = HandsfreeTypography.tabular(HandsfreeTypography.Label),
                        color = colors.confirmed,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Est. total debit",
                        style = HandsfreeTypography.Title,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "GHS ${String.format(Locale.US, "%.2f", estimate.totalGhs)}",
                        style = HandsfreeTypography.tabular(HandsfreeTypography.Headline),
                        color = colors.brandPrimary,
                    )
                }
                Text(
                    text = "${estimate.note}. Carrier prompt is always final.",
                    style = HandsfreeTypography.Caption,
                    color = colors.textSecondary,
                )
            }
        }
    }
}
