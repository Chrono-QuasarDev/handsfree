package com.handsfree.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handsfree.designsystem.components.HandsfreePrimaryButton
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography

/**
 * 2-step onboarding (Welcome -> Accessibility disclosure) with BackHandler,
 * directional step transitions, single top-left back arrow, and calm grouped rows.
 */
@Composable
fun OnboardingHost(
    step: OnboardingStep,
    automationEnabled: Boolean,
    isStandaloneReview: Boolean = false,
    onStepChange: (OnboardingStep) -> Unit,
    onAcceptAndOpenSettings: () -> Unit,
    onFinishWithoutEnabling: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val colors = HandsfreeTheme.colors
    val reduceMotion = LocalReduceMotion.current

    val backAction: (() -> Unit)? = when {
        onBack != null -> onBack
        !isStandaloneReview && step == OnboardingStep.DISCLOSURE -> ({ onStepChange(OnboardingStep.WELCOME) })
        else -> null
    }

    if (backAction != null) {
        BackHandler(onBack = backAction)
    }

    val progressTarget = if (step == OnboardingStep.WELCOME) 0.5f else 1f
    val progress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = if (reduceMotion) snap() else HandsfreeMotion.floatSpring(),
        label = "onboarding_progress",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = HandsfreeTheme.spacing.screenPadding),
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // Top chrome: single circular back button when applicable + animated pill progress bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (backAction != null) {
                CircularIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = backAction,
                )
            }
            if (!isStandaloneReview) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(HandsfreeTheme.shapes.pill)
                        .background(colors.elevated),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(5.dp)
                            .clip(HandsfreeTheme.shapes.pill)
                            .background(colors.brandPrimary),
                    )
                }
            }
        }

        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val slideIn = slideInHorizontally(HandsfreeMotion.offsetSpring()) { w ->
                        if (forward) w / 4 else -w / 4
                    } + fadeIn()
                    val slideOut = slideOutHorizontally(HandsfreeMotion.offsetSpring()) { w ->
                        if (forward) -w / 4 else w / 4
                    } + fadeOut()
                    slideIn togetherWith slideOut
                }
            },
            label = "onboarding_step",
        ) { currentStep ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                when (currentStep) {
                    OnboardingStep.WELCOME -> WelcomeStep(
                        onNext = { onStepChange(OnboardingStep.DISCLOSURE) },
                    )
                    OnboardingStep.DISCLOSURE -> DisclosureStep(
                        automationEnabled = automationEnabled,
                        isStandaloneReview = isStandaloneReview,
                        onAgreeAndEnable = onAcceptAndOpenSettings,
                        onNotNow = onFinishWithoutEnabling,
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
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
            modifier = Modifier.size(32.dp),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    }
    GroupedSection {
        TrustFeatureRow(icon = Icons.Rounded.WifiOff, tint = colors.brandPrimary, title = "Works offline", showDivider = true)
        TrustFeatureRow(icon = Icons.Rounded.Lock, tint = colors.pinHandoff, title = "Never reads your PIN", showDivider = true)
        TrustFeatureRow(icon = Icons.Rounded.Speed, tint = colors.brandPrimary, title = "Paced to stay safe", showDivider = false)
    }
    Spacer(modifier = Modifier.height(8.dp))
    HandsfreePrimaryButton(
        text = "Continue",
        onClick = {
            haptics.tick()
            onNext()
        },
    )
}

@Composable
private fun DisclosureStep(
    automationEnabled: Boolean,
    isStandaloneReview: Boolean,
    onAgreeAndEnable: () -> Unit,
    onNotNow: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(colors.pinHandoffContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.AccessibilityNew,
            contentDescription = null,
            tint = colors.pinHandoff,
            modifier = Modifier.size(30.dp),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Accessibility access",
            style = HandsfreeTypography.Display,
            color = colors.textPrimary,
        )
        Text(
            text = "Only runs when you tap a flow.",
            style = HandsfreeTypography.Body,
            color = colors.textSecondary,
        )
    }
    GroupedSection {
        TrustFeatureRow(icon = Icons.Rounded.PhoneAndroid, tint = colors.brandPrimary, title = "Reads active USSD menus", showDivider = true)
        TrustFeatureRow(icon = Icons.Rounded.TouchApp, tint = colors.brandPrimary, title = "Taps the steps you confirm", showDivider = true)
        TrustFeatureRow(icon = Icons.Rounded.Lock, tint = colors.pinHandoff, title = "Stops before PIN prompts", showDivider = true)
        TrustFeatureRow(icon = Icons.Rounded.WifiOff, tint = colors.confirmed, title = "Never reads other apps or sends data", showDivider = false)
    }
    Spacer(modifier = Modifier.height(8.dp))
    HandsfreePrimaryButton(
        text = if (automationEnabled) "Done" else "Agree & enable",
        onClick = {
            haptics.confirmPulse()
            onAgreeAndEnable()
        },
    )
    if (!isStandaloneReview && !automationEnabled) {
        TextButton(
            onClick = {
                haptics.tick()
                onNotNow()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Not now",
                style = HandsfreeTypography.Title.copy(fontWeight = FontWeight.Medium),
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun TrustFeatureRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    showDivider: Boolean,
) {
    val colors = HandsfreeTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = title,
                style = HandsfreeTypography.Title.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
            )
        }
        if (showDivider) {
            InsetRowDivider(startDp = 64)
        }
    }
}
