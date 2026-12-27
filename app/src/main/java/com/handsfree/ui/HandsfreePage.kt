package com.handsfree.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Apple rubber-band curve (WWDC 2018 Designing Fluid Interfaces):
 * progressive resistance past a boundary so overscroll feels soft and physical.
 */
private fun rubberband(overshoot: Float, dimension: Float, constant: Float = 0.55f): Float {
    if (overshoot <= 0f || dimension <= 0f) return 0f
    return (overshoot * dimension * constant) / (dimension + constant * abs(overshoot))
}

/**
 * Unified, single-surface scrollable page following Apple HIG + Taste craft:
 * - Zero header/body separation (no separate header container, no hard divider)
 * - Left-aligned Display title on the exact same top row as actions / back button
 * - Pulling down at the top smoothly enlarges the title downward with rubber-band resistance
 *   and settles back to the original resting layout via a critically damped spring
 * - Soft scroll-edge canvas fade appears only when content scrolls past the top edge
 */
@Composable
fun HandsfreeScrollPage(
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
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val screenPadding = HandsfreeTheme.spacing.screenPadding

    val maxPullPx = with(density) { 180.dp.toPx() }
    val pullRawPx = remember(title) { Animatable(0f) }

    val nestedScrollConnection = remember(reduceMotion, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (reduceMotion) return Offset.Zero
                val current = pullRawPx.value
                if (current > 0f && available.y < 0f && source == NestedScrollSource.UserInput) {
                    val next = (current + available.y).coerceAtLeast(0f)
                    val consumed = next - current
                    scope.launch { pullRawPx.snapTo(next) }
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (reduceMotion) return Offset.Zero
                if (available.y > 0f && scrollState.value == 0 && source == NestedScrollSource.UserInput) {
                    val next = (pullRawPx.value + available.y).coerceAtMost(maxPullPx * 2f)
                    scope.launch { pullRawPx.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }
        }
    }

    val rubberPx = if (reduceMotion) 0f else rubberband(pullRawPx.value, maxPullPx)
    val pullRatio = (rubberPx / (maxPullPx * 0.5f)).coerceIn(0f, 1f)
    val titleScale = 1f + (0.16f * pullRatio)
    val titleShiftY = rubberPx * 0.58f
    val edgeFadeAlpha = (scrollState.value / with(density) { 36.dp.toPx() }).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .nestedScroll(nestedScrollConnection)
            // Read-only final pass listener: detects finger lift on slow or fast drags
            // without ever consuming taps, clicks, or scroll flings.
            .pointerInput(reduceMotion) {
                if (reduceMotion) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        if (event.changes.none { it.pressed } && pullRawPx.value > 0f) {
                            scope.launch {
                                pullRawPx.animateTo(0f, HandsfreeMotion.floatSpring())
                            }
                        }
                    }
                }
            },
    ) {
        val viewportHeight = maxHeight

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .defaultMinSize(minHeight = viewportHeight + 1.dp)
                .padding(horizontal = screenPadding),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Unified top row — left-aligned title on the same row as Back / Settings / Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                navigationIcon?.invoke()
                Text(
                    text = title,
                    style = HandsfreeTypography.Display,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = titleScale
                            scaleY = titleScale
                            translationY = titleShiftY
                        },
                )
                actions?.invoke()
            }

            // Body flows seamlessly right below the title and breathes down on overscroll
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = rubberPx },
                verticalArrangement = Arrangement.spacedBy(contentSpacing),
                content = content,
            )

            Spacer(modifier = Modifier.height(24.dp))
        }

        // Soft scroll-edge canvas fade (only visible while content scrolls under the top edge)
        if (edgeFadeAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .align(Alignment.TopCenter)
                    .graphicsLayer { alpha = edgeFadeAlpha }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(colors.canvas, Color.Transparent),
                        ),
                    ),
            )
        }
    }
}
