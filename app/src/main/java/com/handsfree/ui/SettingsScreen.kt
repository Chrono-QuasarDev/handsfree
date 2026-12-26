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
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
        Text(
            text = "All preferences are stored strictly on this device.",
            style = HandsfreeTypography.Body,
            color = colors.textSecondary,
        )

        // Automation service status
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.AccessibilityNew, title = "Automation service")
            Text(
                text = if (automationEnabled) {
                    "Handsfree Accessibility service is active and listening only to phone USSD dialogs during manual runs."
                } else {
                    "Turn on 'Handsfree — automation' in Accessibility settings so Handsfree can step through USSD menus."
                },
                style = HandsfreeTypography.Body,
                color = colors.textSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrustStatusPill(
                    isReady = automationEnabled,
                    readyText = "Service ON",
                    actionText = "Service OFF",
                    onClick = onOpenAccessibilitySettings,
                )
                OutlinedButton(onClick = onOpenAccessibilitySettings) {
                    Text("Open settings", style = HandsfreeTypography.Label)
                }
            }
        }

        // Step pacing
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.Speed, title = "Step pacing")
            Text(
                text = "Pause between automated replies so you can read each menu and cancel if needed.",
                style = HandsfreeTypography.Body,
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
                        selected = userPrefs.stepDelayMs == delayVal,
                        onClick = { onStepDelayChange(delayVal) },
                        label = { Text(label, style = HandsfreeTypography.Label) },
                    )
                }
            }
        }

        // Appearance & sunlight contrast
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
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Contrast,
                        contentDescription = null,
                        tint = colors.brandPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "Sunlight high-contrast",
                            style = HandsfreeTypography.Title,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "Stronger borders and darker ink for bright outdoor screens.",
                            style = HandsfreeTypography.Caption,
                            color = colors.textSecondary,
                        )
                    }
                }
                Switch(
                    checked = userPrefs.highContrastMode,
                    onCheckedChange = onHighContrastChange,
                )
            }
        }

        // Dual-SIM routing
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.SimCard, title = "SIM routing")
            if (availableSims.isEmpty()) {
                Text(
                    text = "System default SIM is used. Handsfree intentionally does not request READ_PHONE_STATE; Android lets you choose a SIM when dialing on dual-SIM devices.",
                    style = HandsfreeTypography.Body,
                    color = colors.textSecondary,
                )
            } else {
                Text(
                    text = "Active SIMs: ${availableSims.joinToString(" · ") { it.label }}",
                    style = HandsfreeTypography.Label,
                    color = colors.textSecondary,
                )
                SUPPORTED_CARRIERS.forEach { (mccMnc, carrierName) ->
                    val preferredSubId = userPrefs.preferredSimByCarrier[mccMnc]
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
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

        // Trust & privacy guarantees
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.Lock, title = "Trust & privacy")
            InfoRow(
                icon = Icons.Rounded.WifiOff,
                title = "Zero INTERNET permission",
                subtitle = "Verified automatically in CI. Nothing leaves your phone.",
            )
            InfoRow(
                icon = Icons.Rounded.Lock,
                title = "Backups disabled (allowBackup=false)",
                subtitle = "Session data and preferences are excluded from cloud backups.",
            )
            InfoRow(
                icon = Icons.Rounded.Lock,
                title = "AES-256 encrypted ledger & flows",
                subtitle = "History, saved flows, and favorites use SQLCipher with a Keystore-wrapped key.",
            )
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = colors.brandPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "Prominent Accessibility Disclosure",
                            style = HandsfreeTypography.Title,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "Review what Handsfree reads and never reads.",
                            style = HandsfreeTypography.Caption,
                            color = colors.textSecondary,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.textSecondary,
                )
            }
        }

        // OEM battery-killer tips
        HandsfreeCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Rounded.BatteryAlert, title = "Keep service reliable")
            Text(
                text = "Some Android skins stop Accessibility services in the background. If automation turns OFF after locking your screen:",
                style = HandsfreeTypography.Body,
                color = colors.textSecondary,
            )
            Text(
                text = "• Samsung One UI: App info → Battery → Unrestricted.\n• Tecno / Infinix / itel (HiOS / XOS): Phone Master → Auto-start → Allow Handsfree.\n• Xiaomi / Redmi (MIUI / HyperOS): App info → Battery saver → No restrictions.",
                style = HandsfreeTypography.Label,
                color = colors.textPrimary,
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
private fun InfoRow(icon: ImageVector, title: String, subtitle: String) {
    val colors = HandsfreeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.confirmed,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = HandsfreeTypography.Title, color = colors.textPrimary)
            Text(text = subtitle, style = HandsfreeTypography.Caption, color = colors.textSecondary)
        }
    }
}
