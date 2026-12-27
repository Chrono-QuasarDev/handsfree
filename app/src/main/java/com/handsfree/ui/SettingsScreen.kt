package com.handsfree.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handsfree.data.ThemeMode
import com.handsfree.data.UserPrefs
import com.handsfree.designsystem.components.CarrierBadge
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.telecom.SimProfile

private val SUPPORTED_CARRIERS = listOf(
    "620-02" to "Telecel",
    "620-01" to "MTN",
    "620-03" to "AT",
)

private val SPEED_OPTIONS = listOf(
    0L to Pair("Fast", "Instant replies"),
    1_000L to Pair("Normal", "Balanced pacing"),
    2_000L to Pair("Slow", "Extra safe for slow networks"),
)

private val THEME_OPTIONS = listOf(
    ThemeMode.SYSTEM to Pair("System", "Matches your phone"),
    ThemeMode.LIGHT to Pair("Light", "Bright daylight theme"),
    ThemeMode.DARK to Pair("Dark", "Easy on the eyes"),
)

private enum class SettingsSheet {
    SPEED,
    THEME,
    SIM_ROUTING,
    BATTERY_TIPS,
}

/**
 * Pushed Settings screen (3-tab shell) modeled on iOS Settings, Bitwarden, Mihon, Seal, and StreetComplete:
 * - Single back action (top-left circular arrow + BackHandler)
 * - Self-disappearing Automation banner when disabled
 * - Zero chip soup: value subtitles open clean modal picker sheets with checkmarks
 * - Single-owner toggle row for High contrast
 * - SIM routing hidden on single-SIM devices
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    automationEnabled: Boolean,
    userPrefs: UserPrefs,
    availableSims: List<SimProfile>,
    onBack: () -> Unit,
    onOpenAutomation: () -> Unit,
    onStepDelayChange: (Long) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    onPreferredSimChange: (mccMnc: String, subscriptionId: Int?) -> Unit,
    onPinWidget: () -> Unit,
    onOpenDisclosure: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    var activeSheet by remember { mutableStateOf<SettingsSheet?>(null) }

    BackHandler(enabled = activeSheet == null, onBack = onBack)

    val speedLabel = SPEED_OPTIONS.firstOrNull { it.first == userPrefs.stepDelayMs }?.second?.first ?: "Normal"
    val themeLabel = THEME_OPTIONS.firstOrNull { it.first == userPrefs.themeMode }?.second?.first ?: "System"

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
            Text(
                text = "Settings",
                style = HandsfreeTypography.Display,
                color = colors.textPrimary,
            )
        }

        // Self-disappearing setup banner (Seal pattern)
        AnimatedVisibility(
            visible = !automationEnabled,
            enter = expandVertically(HandsfreeMotion.defaultSpring()) + fadeIn(),
            exit = shrinkVertically(HandsfreeMotion.defaultSpring()) + fadeOut(),
        ) {
            GroupedSection {
                GroupedNavRow(
                    title = "Turn on automation",
                    subtitle = "Required to step through menus automatically",
                    icon = Icons.Rounded.AccessibilityNew,
                    iconTint = colors.error,
                    onClick = {
                        haptics.tick()
                        onOpenAutomation()
                    },
                )
            }
        }

        GroupedSection(title = "General") {
            GroupedNavRow(
                title = "Automation",
                subtitle = null,
                icon = Icons.Rounded.AccessibilityNew,
                iconTint = if (automationEnabled) colors.confirmed else colors.error,
                trailingValue = if (automationEnabled) "On" else "Off",
                showDivider = true,
                onClick = {
                    haptics.tick()
                    onOpenAutomation()
                },
            )
            GroupedNavRow(
                title = "Speed",
                subtitle = null,
                icon = Icons.Rounded.Speed,
                iconTint = colors.brandPrimary,
                trailingValue = speedLabel,
                showDivider = true,
                onClick = {
                    haptics.tick()
                    activeSheet = SettingsSheet.SPEED
                },
            )
            if (availableSims.size >= 2) {
                GroupedNavRow(
                    title = "SIM routing",
                    subtitle = null,
                    icon = Icons.Rounded.SimCard,
                    iconTint = colors.brandPrimary,
                    trailingValue = if (userPrefs.preferredSimByCarrier.isEmpty()) "Auto" else "Custom",
                    showDivider = true,
                    onClick = {
                        haptics.tick()
                        activeSheet = SettingsSheet.SIM_ROUTING
                    },
                )
            }
            GroupedNavRow(
                title = "Home widget",
                subtitle = "Pin quick shortcut to your home screen",
                icon = Icons.Rounded.Widgets,
                iconTint = colors.brandPrimary,
                showDivider = false,
                onClick = {
                    haptics.tick()
                    onPinWidget()
                },
            )
        }

        GroupedSection(title = "Appearance") {
            GroupedNavRow(
                title = "Theme",
                subtitle = null,
                icon = Icons.Rounded.DarkMode,
                iconTint = colors.brandPrimary,
                trailingValue = themeLabel,
                showDivider = true,
                onClick = {
                    haptics.tick()
                    activeSheet = SettingsSheet.THEME
                },
            )
            GroupedToggleRow(
                title = "High contrast",
                subtitle = "Stronger text and borders in sunlight",
                icon = Icons.Rounded.Contrast,
                iconTint = colors.brandPrimary,
                checked = userPrefs.highContrastMode,
                onCheckedChange = onHighContrastChange,
                showDivider = false,
            )
        }

        GroupedSection(title = "Privacy & Help") {
            GroupedNavRow(
                title = "Accessibility disclosure",
                subtitle = "How Handsfree reads USSD menus",
                icon = Icons.Rounded.Lock,
                iconTint = colors.pinHandoff,
                showDivider = true,
                onClick = {
                    haptics.tick()
                    onOpenDisclosure()
                },
            )
            GroupedNavRow(
                title = "Battery tips",
                subtitle = "Keep automation from pausing",
                icon = Icons.Rounded.BatteryChargingFull,
                iconTint = colors.pending,
                showDivider = false,
                onClick = {
                    haptics.tick()
                    activeSheet = SettingsSheet.BATTERY_TIPS
                },
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    activeSheet?.let { sheet ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle(color = colors.cardBorder) },
            shape = HandsfreeTheme.shapes.sheet,
            containerColor = colors.card,
            contentColor = colors.textPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (sheet) {
                    SettingsSheet.SPEED -> {
                        Text("Speed", style = HandsfreeTypography.Headline, color = colors.textPrimary)
                        SPEED_OPTIONS.forEachIndexed { index, (delayVal, meta) ->
                            OptionCheckRow(
                                title = meta.first,
                                subtitle = meta.second,
                                selected = userPrefs.stepDelayMs == delayVal,
                                showDivider = index < SPEED_OPTIONS.lastIndex,
                                onClick = {
                                    haptics.tick()
                                    onStepDelayChange(delayVal)
                                    activeSheet = null
                                },
                            )
                        }
                    }
                    SettingsSheet.THEME -> {
                        Text("Theme", style = HandsfreeTypography.Headline, color = colors.textPrimary)
                        THEME_OPTIONS.forEachIndexed { index, (mode, meta) ->
                            OptionCheckRow(
                                title = meta.first,
                                subtitle = meta.second,
                                selected = userPrefs.themeMode == mode,
                                showDivider = index < THEME_OPTIONS.lastIndex,
                                onClick = {
                                    haptics.tick()
                                    onThemeModeChange(mode)
                                    activeSheet = null
                                },
                            )
                        }
                    }
                    SettingsSheet.SIM_ROUTING -> {
                        Text("SIM routing", style = HandsfreeTypography.Headline, color = colors.textPrimary)
                        val simOptions = listOf<Pair<Int?, String>>(null to "Auto") +
                            availableSims.map { it.subscriptionId to it.label }
                        SUPPORTED_CARRIERS.forEach { (mccMnc, carrierName) ->
                            val preferred = userPrefs.preferredSimByCarrier[mccMnc]
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CarrierBadge(carrierName, mccMnc)
                                SegmentedControl(
                                    options = simOptions,
                                    selected = preferred,
                                    onSelect = { subId -> onPreferredSimChange(mccMnc, subId) },
                                )
                            }
                        }
                    }
                    SettingsSheet.BATTERY_TIPS -> {
                        Text("Battery tips", style = HandsfreeTypography.Headline, color = colors.textPrimary)
                        Text(
                            text = "If automation turns off in the background, allow Handsfree to run freely:",
                            style = HandsfreeTypography.Body,
                            color = colors.textSecondary,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            TipRow("Samsung", "Battery → Unrestricted", showDivider = true)
                            TipRow("Tecno / Infinix", "Allow auto-start", showDivider = true)
                            TipRow("Xiaomi / Redmi", "Battery saver → No restrictions", showDivider = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionCheckRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = HandsfreeTypography.Title.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (selected) colors.brandPrimary else colors.textPrimary,
                )
                Text(
                    text = subtitle,
                    style = HandsfreeTypography.Label,
                    color = colors.textSecondary,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = colors.brandPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        if (showDivider) {
            InsetRowDivider(startDp = 0, endDp = 0)
        }
    }
}

@Composable
private fun TipRow(
    brand: String,
    setting: String,
    showDivider: Boolean,
) {
    val colors = HandsfreeTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = brand,
                style = HandsfreeTypography.Title.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
            )
            Text(
                text = setting,
                style = HandsfreeTypography.Label,
                color = colors.textSecondary,
            )
        }
        if (showDivider) {
            InsetRowDivider(startDp = 0, endDp = 0)
        }
    }
}
