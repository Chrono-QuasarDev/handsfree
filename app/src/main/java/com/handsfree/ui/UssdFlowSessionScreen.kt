package com.handsfree.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.handsfree.data.HistoryStatus
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import java.util.Locale

/**
 * Dedicated full-screen page for ALL USSD flow runs (running + outcome/error).
 * Calm surface, circular back button, centered status indicator, exact carrier response,
 * and balanced Retry / Back pill actions.
 */
@Composable
fun UssdFlowSessionScreen(
    session: ActiveFlowSession,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = HandsfreeTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        // Minimal top bar — circular back button + flow title only (no version stamp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.elevated),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(
                    onClick = if (session.isRunning) onStop else onBack,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column {
                Text(
                    text = session.flow.title,
                    style = HandsfreeTypography.Headline.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary,
                )
                Text(
                    text = session.entryCode,
                    style = HandsfreeTypography.tabular(HandsfreeTypography.Caption),
                    color = colors.textSecondary,
                )
            }
        }

        // Centered body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            if (session.isRunning) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(44.dp),
                        strokeWidth = 3.5.dp,
                        color = colors.brandPrimary,
                        trackColor = colors.elevated,
                    )
                    Text(
                        text = "Running…",
                        style = HandsfreeTypography.Headline.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = if (session.flow.noPinWarning == null) {
                            "Follow the prompt. Enter your PIN if asked."
                        } else {
                            "Follow the USSD prompt below."
                        },
                        style = HandsfreeTypography.Body,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onStop,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, colors.cardBorder),
                    ) {
                        Text(
                            text = "Stop",
                            style = HandsfreeTypography.Title.copy(fontWeight = FontWeight.Medium),
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                    }
                }
            } else {
                val status = session.outcomeStatus ?: HistoryStatus.UNKNOWN
                val (badgeBg, badgeFg, badgeIcon, headingText) = when (status) {
                    HistoryStatus.CONFIRMED -> Quad(
                        colors.confirmedContainer,
                        colors.confirmed,
                        Icons.Rounded.Check,
                        "${session.flow.shortTitle} Complete",
                    )
                    HistoryStatus.FAILED -> Quad(
                        colors.errorContainer,
                        colors.error,
                        Icons.Rounded.PriorityHigh,
                        "${session.flow.shortTitle} Failed",
                    )
                    HistoryStatus.HALTED -> Quad(
                        colors.errorContainer,
                        colors.error,
                        Icons.Rounded.PriorityHigh,
                        "${session.flow.shortTitle} Stopped",
                    )
                    HistoryStatus.PENDING -> Quad(
                        colors.pendingContainer,
                        colors.pending,
                        Icons.Rounded.Schedule,
                        "${session.flow.shortTitle} Pending",
                    )
                    HistoryStatus.STOPPED -> Quad(
                        colors.elevated,
                        colors.textSecondary,
                        Icons.Rounded.Close,
                        "Cancelled",
                    )
                    HistoryStatus.UNKNOWN -> Quad(
                        colors.elevated,
                        colors.brandPrimary,
                        Icons.Rounded.Check,
                        "${session.flow.shortTitle} Done",
                    )
                }

                val message = session.receiptText?.takeIf { it.isNotBlank() }
                    ?: session.summary

                val metaParts = buildList {
                    session.amountGhs?.let { add("GHS ${String.format(Locale.US, "%.2f", it)}") }
                    session.feeGhs?.let { add("Fee ${String.format(Locale.US, "%.2f", it)}") }
                    session.txId?.let { add("Ref $it") }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(badgeBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Text(
                        text = headingText,
                        style = HandsfreeTypography.Headline.copy(fontWeight = FontWeight.Medium),
                        color = badgeFg,
                        textAlign = TextAlign.Center,
                    )
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = HandsfreeTypography.tabular(HandsfreeTypography.Label),
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Text(
                        text = message,
                        style = HandsfreeTypography.Body,
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = onRetry,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Text(
                                text = "Retry",
                                style = HandsfreeTypography.Title.copy(fontWeight = FontWeight.Medium),
                                color = colors.textPrimary,
                            )
                        }
                        Button(
                            onClick = onBack,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.brandPrimary,
                                contentColor = colors.onBrandPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Text(
                                text = "Back",
                                style = HandsfreeTypography.Title.copy(fontWeight = FontWeight.Medium),
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
