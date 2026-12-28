package com.handsfree.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import kotlin.math.roundToInt

/**
 * Centered floating pill navigation bar inspired by Apple's floating capsule tab bars:
 * - Compact 264dp width keeps Home, Flows, and History comfortably within one thumb's reach
 * - Single inner active pill slides continuously between tabs with an interruptible spring
 *   (never disappears on one tab and pops in on another)
 * - Soft translucent capsule surface with subtle specular rim and ambient shadow
 */
@Composable
fun FloatingPillNavBar(
    tabs: List<AppTab>,
    selectedTab: AppTab,
    iconForTab: (AppTab) -> ImageVector,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val colors = HandsfreeTheme.colors
    val haptics = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current

    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val outerWidth = 264.dp
    val innerPadding = 5.dp
    val pillHeight = 62.dp

    val containerColor = if (colors.isHighContrast) {
        colors.card
    } else {
        colors.card.copy(alpha = if (colors.isDark) 0.90f else 0.92f)
    }
    val rimColor = if (colors.isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        colors.cardBorder.copy(alpha = 0.72f)
    }

    val slideSpec = if (reduceMotion) {
        snap()
    } else {
        spring<Float>(
            dampingRatio = 0.84f,
            stiffness = 430f,
        )
    }

    Surface(
        modifier = modifier
            .width(outerWidth)
            .height(pillHeight),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(0.8.dp, rimColor),
        shadowElevation = if (colors.isDark) 8.dp else 12.dp,
        tonalElevation = 0.dp,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(innerPadding),
        ) {
            val slotWidth = maxWidth / tabs.size
            val slotWidthPx = with(density) { slotWidth.toPx() }
            val indicatorOffsetPx by animateFloatAsState(
                targetValue = slotWidthPx * selectedIndex,
                animationSpec = slideSpec,
                label = "nav_pill_offset",
            )

            // Continuous sliding active pill indicator (shared object across all tabs)
            Box(
                modifier = Modifier
                    .offset { IntOffset(x = indicatorOffsetPx.roundToInt(), y = 0) }
                    .width(slotWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(colors.brandContainer),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
            ) {
                tabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val interactionSource = remember(tab) { MutableInteractionSource() }
                    val targetContentColor = if (isSelected) colors.brandPrimary else colors.textSecondary
                    val contentColor by animateColorAsState(
                        targetValue = targetContentColor,
                        animationSpec = if (reduceMotion) snap() else spring(stiffness = 460f),
                        label = "nav_item_color_${tab.name}",
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressScale(interactionSource, targetScale = 0.93f)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    if (!isSelected) {
                                        haptics.tick()
                                        onSelectTab(tab)
                                    }
                                },
                            )
                            .semantics { this.selected = isSelected },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        Icon(
                            imageVector = iconForTab(tab),
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(21.dp),
                        )
                        Text(
                            text = tab.label,
                            style = HandsfreeTypography.Caption.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
