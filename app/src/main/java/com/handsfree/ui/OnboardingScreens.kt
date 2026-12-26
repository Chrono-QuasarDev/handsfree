package com.handsfree.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handsfree.designsystem.components.HandsfreeCard
import com.handsfree.designsystem.components.HandsfreePrimaryButton
import com.handsfree.designsystem.components.PinShieldPill
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.telecom.SimProfile

@Composable
fun OnboardingHost(
    step: OnboardingStep,
    availableSims: List<SimProfile>,
    automationEnabled: Boolean,
    isStandaloneReview: Boolean = false,
    onStepChange: (OnboardingStep) -> Unit,
    onAcceptAndOpenSettings: () -> Unit,
    onFinishWithoutEnabling: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val colors = HandsfreeTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(HandsfreeTheme.spacing.screenPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(HandsfreeTheme.spacing.md),
    ) {
        if (!isStandaloneReview) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OnboardingStep.entries.forEach { item ->
                    val active = item.ordinal <= step.ordinal
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(HandsfreeTheme.shapes.pill)
                            .background(if (active) colors.brandPrimary else colors.elevated),
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.height(4.dp))
        }

        when (step) {
            OnboardingStep.WELCOME -> WelcomeStep(
                onNext = { onStepChange(OnboardingStep.SIM_SETUP) },
            )
            OnboardingStep.SIM_SETUP -> SimSetupStep(
                availableSims = availableSims,
                onBack = { onStepChange(OnboardingStep.WELCOME) },
                onNext = { onStepChange(OnboardingStep.DISCLOSURE) },
            )
            OnboardingStep.DISCLOSURE -> DisclosureStep(
                automationEnabled = automationEnabled,
                onBack = onBack ?: if (isStandaloneReview) null else {
                    { onStepChange(OnboardingStep.SIM_SETUP) }
                },
                onAgreeAndEnable = onAcceptAndOpenSettings,
                onNotNow = onFinishWithoutEnabling,
            )
        }
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    val colors = HandsfreeTheme.colors
    Spacer(modifier = Modifier.height(16.dp))
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(colors.brandContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.VerifiedUser,
            contentDescription = null,
            tint = colors.brandPrimary,
            modifier = Modifier.size(34.dp),
        )
    }
    Text(
        text = "USSD typed for you.\nYour PIN stays yours.",
        style = HandsfreeTypography.Display,
        color = colors.textPrimary,
    )
    Text(
        text = "Skip slow, repetitive USSD menus on Telecel, MTN, and AT — completely offline, with you in control before every dial.",
        style = HandsfreeTypography.Body,
        color = colors.textSecondary,
    )
    HandsfreeCard {
        TrustRow(
            icon = Icons.Rounded.WifiOff,
            title = "Zero internet permission",
            subtitle = "Android itself blocks this build from sending anything off your phone.",
        )
        TrustRow(
            icon = Icons.Rounded.Lock,
            title = "Never reads or saves your PIN",
            subtitle = "Automation stops before any password/PIN prompt and leaves the carrier receipt open.",
        )
        TrustRow(
            icon = Icons.Rounded.Speed,
            title = "Paced so you can follow along",
            subtitle = "Choose Fast (0s), Normal (1s), or Slow (2s) between steps.",
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    HandsfreePrimaryButton(text = "Get started", onClick = onNext)
    Text(
        text = "Independent utility — not affiliated with MTN Ghana, Telecel Ghana, or AT Ghana.",
        style = HandsfreeTypography.Caption,
        color = colors.textSecondary,
    )
}

@Composable
private fun SimSetupStep(
    availableSims: List<SimProfile>,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    Spacer(modifier = Modifier.height(8.dp))
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(colors.brandContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.SimCard,
            contentDescription = null,
            tint = colors.brandPrimary,
            modifier = Modifier.size(28.dp),
        )
    }
    Text(
        text = "SIM & network setup",
        style = HandsfreeTypography.Display,
        color = colors.textPrimary,
    )
    Text(
        text = "Handsfree keeps permissions minimal and never asks for READ_PHONE_STATE unless needed. When dialing, your phone's default SIM is used unless you pick a slot on dual-SIM phones.",
        style = HandsfreeTypography.Body,
        color = colors.textSecondary,
    )
    HandsfreeCard {
        if (availableSims.isEmpty()) {
            TrustRow(
                icon = Icons.Rounded.CheckCircle,
                title = "System default SIM ready",
                subtitle = "On dual-SIM phones, Android lets you pick MTN or Telecel when dialing.",
            )
        } else {
            availableSims.forEach { sim ->
                TrustRow(
                    icon = Icons.Rounded.SimCard,
                    title = sim.label,
                    subtitle = sim.mccMnc?.let { "Network code: $it" } ?: sim.carrierName.ifBlank { "Active SIM" },
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    HandsfreePrimaryButton(text = "Continue to safety disclosure", onClick = onNext)
    OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
        Text("Back", style = HandsfreeTypography.Title)
    }
}

/**
 * Prominent Disclosure & Affirmative Consent screen complying with Google Play
 * AccessibilityService API Policy (answer/10964491).
 */
@Composable
private fun DisclosureStep(
    automationEnabled: Boolean,
    onBack: (() -> Unit)?,
    onAgreeAndEnable: () -> Unit,
    onNotNow: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    Spacer(modifier = Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(colors.pinHandoffContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AccessibilityNew,
                contentDescription = null,
                tint = colors.pinHandoff,
                modifier = Modifier.size(28.dp),
            )
        }
        PinShieldPill(text = "Prominent Disclosure")
    }
    Text(
        text = "How Handsfree uses Accessibility",
        style = HandsfreeTypography.Headline,
        color = colors.textPrimary,
    )
    HandsfreeCard {
        Text(
            text = "What data is read",
            style = HandsfreeTypography.Title,
            color = colors.textPrimary,
        )
        Text(
            text = "Only the text of active USSD dialogs from your phone dialer while a flow you manually started is running (scoped strictly to phone/telephony packages).",
            style = HandsfreeTypography.Body,
            color = colors.textSecondary,
        )
        Text(
            text = "How it is used",
            style = HandsfreeTypography.Title,
            color = colors.textPrimary,
        )
        Text(
            text = "Solely on-device to match the next menu option or input box you confirmed in the Pre-Flight Review sheet. It never initiates actions on its own.",
            style = HandsfreeTypography.Body,
            color = colors.textSecondary,
        )
        Text(
            text = "What Handsfree never does",
            style = HandsfreeTypography.Title,
            color = colors.textPrimary,
        )
        Text(
            text = "• Never reads other apps, messages, or notifications\n• Never logs keystrokes or reads/stores your PIN\n• Never draws gesture taps or hides carrier PIN prompts\n• Never uploads any data (no INTERNET permission in this build)",
            style = HandsfreeTypography.Body,
            color = colors.textSecondary,
        )
    }
    Spacer(modifier = Modifier.height(4.dp))
    HandsfreePrimaryButton(
        text = if (automationEnabled) "Done (Service is ON)" else "I agree & open Accessibility settings",
        onClick = onAgreeAndEnable,
    )
    TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Not now — continue without automation",
            style = HandsfreeTypography.Label.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textSecondary,
        )
    }
    if (onBack != null) {
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Back", style = HandsfreeTypography.Title)
        }
    }
}

@Composable
private fun TrustRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    val colors = HandsfreeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.brandPrimary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = HandsfreeTypography.Title, color = colors.textPrimary)
            Text(text = subtitle, style = HandsfreeTypography.Body, color = colors.textSecondary)
        }
    }
}
