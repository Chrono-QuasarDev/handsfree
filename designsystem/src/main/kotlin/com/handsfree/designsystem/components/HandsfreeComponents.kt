package com.handsfree.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography

enum class StatusTone {
    CONFIRMED,
    PENDING,
    PIN_HANDOFF,
    ERROR,
    NEUTRAL,
}

@Composable
fun HandsfreeCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val cardModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier
    }
    Surface(
        modifier = cardModifier,
        shape = HandsfreeTheme.shapes.card,
        color = colors.card,
        border = BorderStroke(HandsfreeTheme.borderWidth, colors.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(HandsfreeTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(HandsfreeTheme.spacing.xs),
            content = content,
        )
    }
}

@Composable
fun TrustStatusPill(
    isReady: Boolean,
    readyText: String = "Ready · Offline",
    actionText: String = "Enable Automation",
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HandsfreeTheme.colors
    val bg = if (isReady) colors.confirmedContainer else colors.errorContainer
    val fg = if (isReady) colors.confirmed else colors.error
    val icon = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber

    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = HandsfreeTheme.shapes.pill,
        color = bg,
        border = BorderStroke(HandsfreeTheme.borderWidth, fg.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (isReady) readyText else actionText,
                style = HandsfreeTypography.Label.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun CarrierBadge(
    carrierName: String,
    mccMnc: String,
    modifier: Modifier = Modifier,
) {
    val colors = HandsfreeTheme.colors
    val accent = colors.carrierAccent(mccMnc)
    Surface(
        modifier = modifier,
        shape = HandsfreeTheme.shapes.pill,
        color = colors.elevated,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Text(
                text = carrierName,
                style = HandsfreeTypography.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun PinShieldPill(
    text: String = "PIN stays yours",
    modifier: Modifier = Modifier,
) {
    val colors = HandsfreeTheme.colors
    Surface(
        modifier = modifier,
        shape = HandsfreeTheme.shapes.pill,
        color = colors.pinHandoffContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = colors.pinHandoff,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = text,
                style = HandsfreeTypography.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.pinHandoff,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun StatusBadge(
    label: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
) {
    val colors = HandsfreeTheme.colors
    val (bg, fg) = when (tone) {
        StatusTone.CONFIRMED -> colors.confirmedContainer to colors.confirmed
        StatusTone.PENDING -> colors.pendingContainer to colors.pending
        StatusTone.PIN_HANDOFF -> colors.pinHandoffContainer to colors.pinHandoff
        StatusTone.ERROR -> colors.errorContainer to colors.error
        StatusTone.NEUTRAL -> colors.elevated to colors.textSecondary
    }
    Surface(
        modifier = modifier,
        shape = HandsfreeTheme.shapes.pill,
        color = bg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (tone == StatusTone.ERROR) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp),
                )
            }
            Text(
                text = label,
                style = HandsfreeTypography.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun HandsfreePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val colors = HandsfreeTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = HandsfreeTheme.spacing.primaryButtonHeight),
        shape = HandsfreeTheme.shapes.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.brandPrimary,
            contentColor = colors.onBrandPrimary,
            disabledContainerColor = colors.elevated,
            disabledContentColor = colors.textSecondary.copy(alpha = 0.62f),
        ),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = HandsfreeTypography.Title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = HandsfreeTheme.colors
    val alpha = if (enabled) 1f else 0.62f
    Surface(
        modifier = modifier
            .heightIn(min = HandsfreeTheme.spacing.quickTileMinHeight)
            .clickable(enabled = enabled, onClick = onClick),
        shape = HandsfreeTheme.shapes.card,
        color = colors.card,
        border = BorderStroke(HandsfreeTheme.borderWidth, colors.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor.copy(alpha = alpha),
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = HandsfreeTypography.Title.copy(fontSize = 14.sp),
                    color = colors.textPrimary.copy(alpha = alpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = HandsfreeTypography.Caption,
                    color = colors.textSecondary.copy(alpha = alpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Privacy-hardened text field modeled on Bitwarden's IncognitoInput:
 * disables keyboard personalized learning & autocorrect for amounts, codes, and phone numbers.
 */
@Composable
fun IncognitoInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    isError: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    showLockIcon: Boolean = false,
) {
    val colors = HandsfreeTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label, style = HandsfreeTypography.Label) },
        supportingText = supportingText?.let { msg ->
            { Text(msg, style = HandsfreeTypography.Caption) }
        },
        leadingIcon = if (showLockIcon) {
            {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.textSecondary,
                )
            }
        } else null,
        singleLine = true,
        isError = isError,
        shape = HandsfreeTheme.shapes.input,
        textStyle = HandsfreeTypography.tabular(HandsfreeTypography.Body),
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            autoCorrectEnabled = false,
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.brandPrimary,
            unfocusedBorderColor = colors.cardBorder,
            focusedLabelColor = colors.brandPrimary,
            cursorColor = colors.brandPrimary,
            focusedTextColor = colors.textPrimary,
            unfocusedTextColor = colors.textPrimary,
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowStepStrip(
    steps: List<String>,
    modifier: Modifier = Modifier,
) {
    val colors = HandsfreeTheme.colors
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        steps.forEachIndexed { index, step ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = HandsfreeTheme.shapes.pill,
                    color = colors.elevated,
                ) {
                    Text(
                        text = step,
                        style = HandsfreeTypography.Caption.copy(fontWeight = FontWeight.Medium),
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1,
                    )
                }
                if (index < steps.lastIndex) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.textSecondary.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}
