package com.handsfree.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography

/**
 * Samsung One UI-style reachability layout:
 * - Opens with a spacious centered large title that puts primary cards in the thumb zone
 * - Collapses smoothly as you scroll up into a compact left-aligned toolbar
 * - Re-expands effortlessly when pulling down at the top (or dragging directly on the header)
 * - Sets content minHeight so even concise pages still support the full reachability collapse
 */
@Composable
fun OneUiCollapsingScaffold(
    title: String,
    modifier: Modifier = Modifier,
    contentSpacing: Dp = 20.dp,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HandsfreeTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp

    val expandedHeaderHeight = (screenHeightDp * 0.24f).dp.coerceIn(156.dp, 212.dp)
    val collapsedHeaderHeight = 56.dp
    val maxCollapsePx = with(density) { (expandedHeaderHeight - collapsedHeaderHeight).toPx() }.coerceAtLeast(1f)

    var collapseOffsetPx by remember(title) { mutableFloatStateOf(0f) }
    val scrollState = rememberScrollState()

    val nestedScrollConnection = remember(maxCollapsePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < 0f && collapseOffsetPx < maxCollapsePx) {
                    val consumed = (-delta).coerceAtMost(maxCollapsePx - collapseOffsetPx)
                    collapseOffsetPx += consumed
                    return Offset(0f, -consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta > 0f && collapseOffsetPx > 0f && scrollState.value == 0) {
                    val restored = delta.coerceAtMost(collapseOffsetPx)
                    collapseOffsetPx -= restored
                    return Offset(0f, restored)
                }
                return Offset.Zero
            }
        }
    }

    val headerDragState = rememberDraggableState { delta ->
        if (delta < 0f || scrollState.value == 0) {
            collapseOffsetPx = (collapseOffsetPx - delta).coerceIn(0f, maxCollapsePx)
        }
    }

    val progress = (collapseOffsetPx / maxCollapsePx).coerceIn(0f, 1f)
    val currentHeaderHeight = with(density) {
        (expandedHeaderHeight.toPx() - collapseOffsetPx).toDp()
    }
    val expandedAlpha = if (reduceMotion) {
        if (progress < 0.5f) 1f else 0f
    } else {
        (1f - progress * 2.1f).coerceIn(0f, 1f)
    }
    val compactAlpha = if (reduceMotion) {
        if (progress >= 0.5f) 1f else 0f
    } else {
        ((progress - 0.42f) * 2.1f).coerceIn(0f, 1f)
    }
    val expandedScale = if (reduceMotion) 1f else (1f - progress * 0.10f)
    val expandedShiftY = if (reduceMotion) 0f else with(density) { (-20.dp * progress).toPx() }
    val screenPadding = HandsfreeTheme.spacing.screenPadding

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .nestedScroll(nestedScrollConnection),
    ) {
        val viewportHeight = maxHeight

        Column(modifier = Modifier.fillMaxSize()) {
            // Collapsing One UI header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(currentHeaderHeight)
                    .background(colors.canvas)
                    .draggable(
                        state = headerDragState,
                        orientation = Orientation.Vertical,
                    ),
            ) {
                // Spacious centered display title (fades out as user scrolls up)
                if (expandedAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((currentHeaderHeight - collapsedHeaderHeight).coerceAtLeast(0.dp))
                            .align(Alignment.TopCenter)
                            .padding(horizontal = screenPadding)
                            .graphicsLayer {
                                alpha = expandedAlpha
                                scaleX = expandedScale
                                scaleY = expandedScale
                                translationY = expandedShiftY
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            style = HandsfreeTypography.Display.copy(
                                fontSize = 34.sp,
                                lineHeight = 40.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = colors.textPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Pinned compact toolbar at the bottom of the header (navigation + collapsed title + actions)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(collapsedHeaderHeight)
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = screenPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    navigationIcon?.invoke()
                    Text(
                        text = title,
                        style = HandsfreeTypography.Headline,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer { alpha = compactAlpha },
                    )
                    actions?.invoke()
                }

                // Subtle hairline divider only once collapsed
                if (progress > 0.05f) {
                    HorizontalDivider(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.6.dp)
                            .align(Alignment.BottomCenter)
                            .graphicsLayer { alpha = progress * 0.55f },
                        color = colors.cardBorder,
                    )
                }
            }

            // Scrollable content area
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .defaultMinSize(minHeight = (viewportHeight - collapsedHeaderHeight).coerceAtLeast(0.dp))
                    .padding(horizontal = screenPadding),
                verticalArrangement = Arrangement.spacedBy(contentSpacing),
            ) {
                Spacer(modifier = Modifier.height(2.dp))
                content()
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
