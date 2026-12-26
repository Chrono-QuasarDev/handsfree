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
    Spacer(modifier = Modifier.height(20.dp))
    Box(
        modifier = Modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(colors.brandContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.VerifiedUser,
            contentDescription = null,
            tint = colors.brandPrimary,
            modifier = Modifier.size(32.dp),
        )
    }
    Text(
        text = "USSD, hands-free.",
        style = HandsfreeTypography.Display,
        color = colors.textPrimary,
    )
    Text(
        text = "Telecel, MTN, and AT — faster and offline.",
        style = HandsfreeTypography.Body,
        color = colors.textSecondary,
    )
    HandsfreeCard {
        TrustRow(icon = Icons.Rounded.WifiOff, title = "Works offline")
        TrustRow(icon = Icons.Rounded.Lock, title = "Never reads your PIN")
        TrustRow(icon = Icons.Rounded.Speed, title = "Paced to stay safe")
    }
    Spacer(modifier = Modifier.height(8.dp))
    HandsfreePrimaryButton(text = "Continue", onClick = onNext)
}

@Composable
private fun SimSetupStep(
    availableSims: List<SimProfile>,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    Spacer(modifier = Modifier.height(12.dp))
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
        text = "Your SIM",
        style = HandsfreeTypography.Display,
        color = colors.textPrimary,
    )
    HandsfreeCard {
        if (availableSims.isEmpty()) {
            TrustRow(
                icon = Icons.Rounded.CheckCircle,
                title = "Uses your default SIM",
            )
        } else {
            availableSims.forEach { sim ->
                TrustRow(
                    icon = Icons.Rounded.SimCard,
                    title = sim.label,
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    HandsfreePrimaryButton(text = "Next", onClick = onNext)
    OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
        Text("Back", style = HandsfreeTypography.Title)
    }
}

/**
 * Play-required Accessibility prominent disclosure — written in plain, short human language.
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
    Text(
        text = "Accessibility access",
        style = HandsfreeTypography.Headline,
        color = colors.textPrimary,
    )
    HandsfreeCard {
        Text(
            text = "Only used when you tap Run.",
            style = HandsfreeTypography.Title,
            color = colors.textPrimary,
        )
        Text(
            text = "• Reads active phone USSD menus\n• Taps the steps you confirmed\n• Stops before PIN prompts\n• Never reads other apps or sends data",
            style = HandsfreeTypography.Body,
            color = colors.textSecondary,
        )
    }
    Spacer(modifier = Modifier.height(4.dp))
    HandsfreePrimaryButton(
        text = if (automationEnabled) "Done" else "Agree & enable",
        onClick = onAgreeAndEnable,
    )
    TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Not now",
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
) {
    val colors = HandsfreeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.brandPrimary,
            modifier = Modifier.size(20.dp),
        )
        Text(text = title, style = HandsfreeTypography.Title, color = colors.textPrimary)
    }
}
