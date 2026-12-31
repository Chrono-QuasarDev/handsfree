package com.handsfree.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.handsfree.data.HistoryStatus
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Dedicated full-screen USSD instrument (zero duplicate back arrows):
 * - Header shows ONLY flow title, carrier dot, and entry code
 * - Running state: breathing concentric pulse ring + rotating arc + live elapsed timer + thumb Stop pill
 * - Outcome state: momentum-spring status badge + path-drawn animated checkmark synced with haptic pulse + Retry / Done pills
 * - System back wired cleanly via BackHandler
 */
@Composable
fun UssdFlowSessionScreen(
    session: ActiveFlowSession,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current

    BackHandler {
        if (session.isRunning) onStop() else onBack()
    }

    var elapsedSeconds by remember(session.startedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(session.isRunning, session.startedAtMs) {
        val origin = if (session.startedAtMs > 0L) session.startedAtMs else System.currentTimeMillis()
        while (session.isRunning) {
            elapsedSeconds = ((System.currentTimeMillis() - origin) / 1_000L).coerceAtLeast(0L)
            delay(500L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        // Quiet title header — NO duplicate top-left back arrow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(colors.carrierAccent(session.flow.mccMnc)),
            )
            Text(
                text = session.flow.title,
                style = HandsfreeTypography.Headline,
                color = colors.textPrimary,
            )
        }

        // Centered visual state
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = session.isRunning,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(tween(240)) + scaleIn(initialScale = 0.94f)) togetherWith fadeOut(tween(180))
                    }
                },
                label = "session_state",
            ) { running ->
                if (running) {
                    RunningStateView(
                        elapsedSeconds = elapsedSeconds,
                        hasPinStep = session.flow.noPinWarning == null,
                    )
                } else {
                    OutcomeStateView(session = session)
                }
            }
        }

        // Single consistent bottom thumb-zone action area
        if (session.isRunning) {
            OutlinedButton(
                onClick = {
                    haptics.tick()
                    onStop()
                },
                shape = HandsfreeTheme.shapes.pill,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = "Stop",
                    style = HandsfreeTypography.Title,
                    color = colors.textPrimary,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        haptics.tick()
                        onRetry()
                    },
                    shape = HandsfreeTheme.shapes.pill,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) {
                    Text(
                        text = "Retry",
                        style = HandsfreeTypography.Title,
                        color = colors.textPrimary,
                    )
                }
                Button(
                    onClick = {
                        haptics.tick()
                        onBack()
                    },
                    shape = HandsfreeTheme.shapes.pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brandPrimary,
                        contentColor = colors.onBrandPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) {
                    Text(
                        text = "Done",
                        style = HandsfreeTypography.Title,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun RunningStateView(
    elapsedSeconds: Long,
    hasPinStep: Boolean,
) {
    val colors = HandsfreeTheme.colors
    val reduceMotion = LocalReduceMotion.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.padding(horizontal = 12.dp),
    ) {
        if (reduceMotion) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(colors.brandContainer),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(colors.brandPrimary),
                )
            }
        } else {
            val infinite = rememberInfiniteTransition(label = "ussd_pulse")
            val pulseScale by infinite.animateFloat(
                initialValue = 0.85f,
                targetValue = 1.25f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1_600, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "pulse_scale",
            )
            val pulseAlpha by infinite.animateFloat(
                initialValue = 0.35f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1_600, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "pulse_alpha",
            )
            val sweepAngle by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1_150, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "arc_angle",
            )

            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(124.dp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseR = size.minDimension * 0.36f
                    drawCircle(
                        color = colors.brandPrimary.copy(alpha = pulseAlpha),
                        radius = baseR * pulseScale,
                        center = center,
                    )
                    drawCircle(
                        color = colors.brandContainer,
                        radius = baseR,
                        center = center,
                    )
                    val stroke = 4.dp.toPx()
                    val arcSize = baseR * 2f - stroke
                    drawArc(
                        color = colors.brandPrimary,
                        startAngle = sweepAngle,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(center.x - arcSize / 2f, center.y - arcSize / 2f),
                        size = Size(arcSize, arcSize),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Running…",
                style = HandsfreeTypography.Headline,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = String.format(Locale.US, "%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60),
                style = HandsfreeTypography.tabular(HandsfreeTypography.Label),
                color = colors.textSecondary,
            )
        }

        Text(
            text = if (hasPinStep) {
                "Follow the prompt. Enter your PIN if asked."
            } else {
                "Watch the USSD prompt on screen."
            },
            style = HandsfreeTypography.Body,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun OutcomeStateView(session: ActiveFlowSession) {
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current

    val status = session.outcomeStatus ?: HistoryStatus.UNKNOWN
    val isPinGate = status == HistoryStatus.HALTED &&
        session.summary.contains("PinGate", ignoreCase = true)
    val (badgeBg, badgeFg, headingText) = when {
        isPinGate -> Triple(colors.brandContainer, colors.brandPrimary, "Enter your PIN")
        status == HistoryStatus.CONFIRMED -> Triple(colors.confirmedContainer, colors.confirmed, "${session.flow.shortTitle} Complete")
        status == HistoryStatus.FAILED -> Triple(colors.errorContainer, colors.error, "${session.flow.shortTitle} Failed")
        status == HistoryStatus.HALTED -> Triple(colors.errorContainer, colors.error, "${session.flow.shortTitle} Stopped")
        status == HistoryStatus.PENDING -> Triple(colors.pendingContainer, colors.pending, "${session.flow.shortTitle} Pending")
        status == HistoryStatus.STOPPED -> Triple(colors.elevated, colors.textSecondary, "Cancelled")
        else -> Triple(colors.brandContainer, colors.brandPrimary, "${session.flow.shortTitle} Done")
    }

    val badgeScale = remember { Animatable(if (reduceMotion) 1f else 0.7f) }
    val checkProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }

    // Synchronized haptic + visual arrival on the exact same frame
    LaunchedEffect(status, isPinGate) {
        if (!isPinGate && (status == HistoryStatus.CONFIRMED || status == HistoryStatus.FAILED || status == HistoryStatus.HALTED)) {
            haptics.confirmPulse()
        }
        if (!reduceMotion) {
            badgeScale.animateTo(1f, HandsfreeMotion.outcomeSpring())
            if (!isPinGate && (status == HistoryStatus.CONFIRMED || status == HistoryStatus.UNKNOWN)) {
                checkProgress.animateTo(1f, tween(340))
            }
        }
    }

    val metaParts = buildList {
        session.amountGhs?.let { add("GHS ${String.format(Locale.US, "%.2f", it)}") }
        session.feeGhs?.let { add("Fee ${String.format(Locale.US, "%.2f", it)}") }
        session.txId?.let { add("Ref $it") }
    }
    val rawReceipt = session.receiptText?.takeIf { it.isNotBlank() }
    val hideDetails = isCancelledHalt(status, session.summary)
    val friendlyReason = if (hideDetails) {
        null
    } else {
        humanizeSessionSummary(session.summary, status, rawReceipt)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .graphicsLayer {
                    scaleX = badgeScale.value
                    scaleY = badgeScale.value
                }
                .clip(CircleShape)
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isPinGate -> Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(36.dp),
                )
                status == HistoryStatus.CONFIRMED || status == HistoryStatus.UNKNOWN -> AnimatedCheckmark(
                    progress = checkProgress.value,
                    color = badgeFg,
                    modifier = Modifier.size(38.dp),
                )
                status == HistoryStatus.FAILED || status == HistoryStatus.HALTED -> Icon(
                    imageVector = Icons.Rounded.PriorityHigh,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(38.dp),
                )
                status == HistoryStatus.PENDING -> Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(36.dp),
                )
                else -> Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(36.dp),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = headingText,
                style = HandsfreeTypography.Headline,
                color = badgeFg,
                textAlign = TextAlign.Center,
            )
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = HandsfreeTypography.tabular(HandsfreeTypography.Label.copy(fontWeight = FontWeight.SemiBold)),
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            if (!hideDetails && rawReceipt != null && friendlyReason != null) {
                Text(
                    text = friendlyReason,
                    style = HandsfreeTypography.Label,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }

        if (!hideDetails) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.card,
            ) {
                Text(
                    text = rawReceipt ?: friendlyReason ?: session.summary,
                    style = HandsfreeTypography.Body,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                )
            }
        }
    }
}

private val OPTION_NOT_FOUND_REGEX = Regex("""Option not found for '[^']+' \(([^)]+)\)""", RegexOption.IGNORE_CASE)

/**
 * True when the user stopped the flow or dismissed the carrier USSD dialog mid-step
 * (which causes reply/send node lookup to fail because the dialog is already gone).
 */
internal fun isCancelledHalt(
    status: HistoryStatus,
    statusText: String,
): Boolean {
    if (status == HistoryStatus.STOPPED) return true
    if (status != HistoryStatus.HALTED) return false
    val clean = statusText.removePrefix("Halted:").trim()
    return clean.startsWith("Failed to set reply text", ignoreCase = true) ||
        clean.startsWith("Failed to click Send", ignoreCase = true)
}

/**
 * Translates internal runner halt reasons into plain English so developer jargon
 * (NoRule, step_3, PinGate, DialRefused, input=null) never leaks into consumer UI.
 */
internal fun humanizeSessionSummary(
    statusText: String,
    status: HistoryStatus,
    receiptText: String?,
): String? {
    val clean = statusText.removePrefix("Halted:").trim()
    val optionMatch = OPTION_NOT_FOUND_REGEX.find(clean)
    return when {
        status == HistoryStatus.CONFIRMED -> null
        status == HistoryStatus.STOPPED -> "You stopped this flow."
        clean.startsWith("Failed to set reply text", ignoreCase = true) ||
            clean.startsWith("Failed to click Send", ignoreCase = true) ->
            "Stopped before finishing."
        optionMatch != null -> {
            val wanted = optionMatch.groupValues[1].trim()
            "\"$wanted\" wasn't offered — finish on the prompt below."
        }
        clean.contains("NoRule", ignoreCase = true) ||
            clean.contains("Unrecognized screen", ignoreCase = true) ->
            if (receiptText.isNullOrBlank()) "The network returned an unexpected reply."
            else "The network didn't return the expected menu."
        clean.contains("PinGate", ignoreCase = true) ->
            "Enter your PIN directly on the carrier prompt."
        clean.contains("Timeout", ignoreCase = true) ->
            "Timed out waiting for the network."
        clean.contains("DialRefused", ignoreCase = true) ->
            "Couldn't dial. Check Phone permission."
        status == HistoryStatus.FAILED ->
            if (receiptText.isNullOrBlank()) "The network couldn't complete this request." else null
        status == HistoryStatus.HALTED ->
            clean.ifBlank { "Stopped before finishing. Check the prompt below." }
        else -> null
    }
}

@Composable
private fun AnimatedCheckmark(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p1 = Offset(w * 0.2f, h * 0.52f)
        val p2 = Offset(w * 0.42f, h * 0.74f)
        val p3 = Offset(w * 0.82f, h * 0.30f)

        val seg1Len = 0.38f
        val path = Path().apply {
            moveTo(p1.x, p1.y)
            if (progress <= seg1Len) {
                val t = (progress / seg1Len).coerceIn(0f, 1f)
                lineTo(p1.x + (p2.x - p1.x) * t, p1.y + (p2.y - p1.y) * t)
            } else {
                lineTo(p2.x, p2.y)
                val t = ((progress - seg1Len) / (1f - seg1Len)).coerceIn(0f, 1f)
                lineTo(p2.x + (p3.x - p2.x) * t, p2.y + (p3.y - p2.y) * t)
            }
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = 4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}
