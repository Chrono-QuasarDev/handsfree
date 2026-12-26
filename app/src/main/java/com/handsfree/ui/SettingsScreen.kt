package com.handsfree.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.handsfree.data.ThemeMode
import com.handsfree.data.UserPrefs
import com.handsfree.designsystem.components.CarrierBadge
import com.handsfree.designsystem.components.HandsfreeCard
import com.handsfree.designsystem.components.TrustStatusPill
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.telecom.SimProfile

private val SUPPORTED_CARRIERS = listOf(
    "620-02" to "Telecel",
    "620-01" to "MTN",
    "620-03" to "AT",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    automationEnabled: Boolean,
    userPrefs: UserPrefs,
    availableSims: List<SimProfile>,
    onOpenAccessibilitySettings: () -> Unit,
    onStepDelayChange: (Long) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    onPreferredSimChange: (mccMnc: String, subscriptionId: Int?) -> Unit,
    onPinWidget: () -> Unit,
    onOpenDisclosure: () -> Unit,
) {
    val colors = HandsfreeTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = HandsfreeTheme.spacing.screenPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(HandsfreeTheme.spacing.md),
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Settings",
            style = HandsfreeTypography.Display,
            color = colors.textPrimary,
        )

        // Automation service status
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.AccessibilityNew, title = "Automation")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrustStatusPill(
                    isReady = automationEnabled,
                    readyText = "ON",
                    actionText = "OFF",
                    onClick = onOpenAccessibilitySettings,
                )
                OutlinedButton(onClick = onOpenAccessibilitySettings) {
                    Text("Open settings", style = HandsfreeTypography.Label)
                }
            }
        }

        // Step pacing
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.Speed, title = "Speed")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    0L to "Fast",
                    1_000L to "Normal",
                    2_000L to "Slow",
                ).forEach { (delayVal, label) ->
                    FilterChip(
                        selected = userPrefs.stepDelayMs == delayVal,
                        onClick = { onStepDelayChange(delayVal) },
                        label = { Text(label, style = HandsfreeTypography.Label) },
                    )
                }
            }
        }

        // Home widget shortcut
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(icon = Icons.Rounded.Widgets, title = "Home widget")
                OutlinedButton(onClick = onPinWidget) {
                    Text("Add", style = HandsfreeTypography.Label)
                }
            }
        }

        // Appearance
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.DarkMode, title = "Appearance")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    ThemeMode.SYSTEM to "System",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.DARK to "Dark",
                ).forEach { (mode, label) ->
                    FilterChip(
                        selected = userPrefs.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        label = { Text(label, style = HandsfreeTypography.Label) },
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = colors.cardBorder,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onHighContrastChange(!userPrefs.highContrastMode) }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Contrast,
                        contentDescription = null,
                        tint = colors.brandPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "High contrast",
                        style = HandsfreeTypography.Title,
                        color = colors.textPrimary,
                    )
                }
                Switch(
                    checked = userPrefs.highContrastMode,
                    onCheckedChange = onHighContrastChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.onBrandPrimary,
                        checkedTrackColor = colors.brandPrimary,
                        uncheckedThumbColor = colors.textSecondary,
                        uncheckedTrackColor = colors.elevated,
                        uncheckedBorderColor = colors.cardBorder,
                    ),
                )
            }
        }

        // SIM routing
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.SimCard, title = "SIM")
            if (availableSims.isEmpty()) {
                Text(
                    text = "Uses your default SIM.",
                    style = HandsfreeTypography.Body,
                    color = colors.textSecondary,
                )
            } else {
                SUPPORTED_CARRIERS.forEach { (mccMnc, carrierName) ->
                    val preferredSubId = userPrefs.preferredSimByCarrier[mccMnc]
                    Column(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CarrierBadge(carrierName, mccMnc)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = preferredSubId == null,
                                onClick = { onPreferredSimChange(mccMnc, null) },
                                label = { Text("Auto", style = HandsfreeTypography.Label) },
                            )
                            availableSims.forEach { sim ->
                                FilterChip(
                                    selected = preferredSubId == sim.subscriptionId,
                                    onClick = { onPreferredSimChange(mccMnc, sim.subscriptionId) },
                                    label = { Text(sim.label, style = HandsfreeTypography.Label) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Privacy
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.Lock, title = "Privacy")
            SimplePrivacyRow(icon = Icons.Rounded.WifiOff, label = "Works offline")
            SimplePrivacyRow(icon = Icons.Rounded.Lock, label = "Stays on this phone")
            SimplePrivacyRow(icon = Icons.Rounded.VerifiedUser, label = "Never reads your PIN")
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = colors.cardBorder,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenDisclosure)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Accessibility disclosure",
                    style = HandsfreeTypography.Title,
                    color = colors.textPrimary,
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.textSecondary,
                )
            }
        }

        // Battery tips
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.BatteryAlert, title = "Keep running")
            Text(
                text = "Samsung: Battery → Unrestricted\nTecno / Infinix: Allow auto-start\nXiaomi: Battery saver → No limits",
                style = HandsfreeTypography.Label,
                color = colors.textSecondary,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String) {
    val colors = HandsfreeTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.brandPrimary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = HandsfreeTypography.Headline,
            color = colors.textPrimary,
        )
    }
}

@Composable
private fun SimplePrivacyRow(icon: ImageVector, label: String) {
    val colors = HandsfreeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.confirmed,
            modifier = Modifier.size(18.dp),
        )
        Text(text = label, style = HandsfreeTypography.Body, color = colors.textPrimary)
    }
}
