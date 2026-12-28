package com.handsfree.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Extra bottom clearance provided by the floating pill navigation bar on tab screens
 * so the final card always scrolls cleanly above the pill.
 */
val LocalFloatingNavBottomPadding = compositionLocalOf { 0.dp }

/**
 * Apple rubber-band curve applied ONLY past the resting/expanded boundaries so travel
 * between the two states tracks smoothly without feeling like thick glue.
 */
private fun boundaryRubberband(overshoot: Float, dimension: Float, constant: Float = 0.55f): Float {
    if (overshoot == 0f || dimension <= 0f) return 0f
    val sign = if (overshoot > 0f) 1f else -1f
    val mag = abs(overshoot)
    return sign * (mag * dimension * constant) / (dimension + constant * mag)
}

/**
 * Unified, single-surface scrollable page following Apple fluid interface physics:
 * - Zero header/body separation (no separate header container, no hard divider)
 * - Left-aligned Display title on the exact same top row as actions / back button
 * - Smooth two-state pull-down reachability header (0.88x direct tracking inside travel,
 *   light rubber-band only past boundaries, velocity-aware snap to Resting or Expanded)
 * - Staggered 3-frame title handoff when scrolling up into content
 */
@Composable
fun HandsfreeScrollPage(
    title: String,
    modifier: Modifier = Modifier,
    contentSpacing: Dp = 20.dp,
    actionsReservedWidth: Dp = 44.dp,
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
    val floatingBottomPadding = LocalFloatingNavBottomPadding.current

    val maxExpandPx = with(density) { 156.dp.toPx() }
    val maxOvershootPx = with(density) { 44.dp.toPx() }
    val dragGain = 0.88f
    val velocityThresholdPx = with(density) { 420.dp.toPx() }

    // Synchronous float state for zero-lag 1:1 finger tracking; Animatable drives settle springs.
    var expansionPx by remember(title) { mutableFloatStateOf(0f) }
    var settleJob by remember(title) { mutableStateOf<Job?>(null) }

    fun cancelSettle() {
        settleJob?.cancel()
        settleJob = null
    }

    fun settleTo(targetPx: Float, initialVelocity: Float) {
        cancelSettle()
        val start = expansionPx
        if (abs(targetPx - start) < 0.5f) {
            expansionPx = targetPx
            return
        }
        val anim = Animatable(start)
        settleJob = scope.launch {
            anim.animateTo(
                targetValue = targetPx,
                initialVelocity = initialVelocity.coerceIn(-2_400f, 2_400f),
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 340f,
                ),
            ) {
                expansionPx = value
            }
            expansionPx = targetPx
            settleJob = null
        }
    }

    val nestedScrollConnection = remember(reduceMotion, maxExpandPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (reduceMotion) return Offset.Zero
                val dy = available.y
                if (source != NestedScrollSource.UserInput) return Offset.Zero

                // Pulling down while at top: expand smoothly at 0.88x direct response (no thick glue)
                if (dy > 0f && scrollState.value == 0) {
                    cancelSettle()
                    val delta = dy * dragGain
                    expansionPx = (expansionPx + delta).coerceAtMost(maxExpandPx + maxOvershootPx * 3f)
                    return Offset(0f, dy)
                }

                // Pushing up while expanded: collapse smoothly back toward resting 0 before scrolling list
                if (dy < 0f && expansionPx > 0f) {
                    cancelSettle()
                    val next = expansionPx + dy * dragGain
                    return if (next >= 0f) {
                        expansionPx = next
                        Offset(0f, dy)
                    } else {
                        val consumedY = -(expansionPx / dragGain)
                        expansionPx = 0f
                        Offset(0f, consumedY)
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (reduceMotion) return Velocity.Zero
                if (expansionPx <= 0f) return Velocity.Zero

                val current = expansionPx.coerceIn(0f, maxExpandPx + maxOvershootPx)
                val vY = available.y
                val shouldExpand = when {
                    // Intentional quick swipe down opens generously (ignores tiny accidental bumps)
                    vY > velocityThresholdPx && current >= maxExpandPx * 0.14f -> true
                    // Intentional swipe up tucks right back to resting layout
                    vY < -velocityThresholdPx -> false
                    // Slow deliberate drag settles based on position past ~40%
                    else -> current >= maxExpandPx * 0.40f
                }
                val target = if (shouldExpand) maxExpandPx else 0f
                settleTo(target, vY * dragGain)
                // Consume vertical fling while snapping the header so the list doesn't jump underneath
                return Velocity(0f, vY)
            }
        }
    }

    val displayOffsetPx = if (reduceMotion) {
        0f
    } else if (expansionPx <= maxExpandPx) {
        expansionPx.coerceAtLeast(0f)
    } else {
        maxExpandPx + boundaryRubberband(expansionPx - maxExpandPx, maxOvershootPx)
    }
    val expandRatio = (displayOffsetPx / maxExpandPx).coerceIn(0f, 1.15f)
    val titleScale = 1f + (0.18f * expandRatio)
    val titleShiftY = displayOffsetPx * 0.48f

    // Staggered 3-frame handoff on scroll-up (never shows two overlapping titles):
    // 4..36dp: large title gently fades & scales out as it scrolls away
    // 32..60dp: compact inline title softly fades in beside pinned controls
    val largeExitStartPx = with(density) { 4.dp.toPx() }
    val largeExitEndPx = with(density) { 36.dp.toPx() }
    val compactEnterStartPx = with(density) { 32.dp.toPx() }
    val compactEnterEndPx = with(density) { 60.dp.toPx() }
    val scrollPx = scrollState.value.toFloat()

    val largeFadeOut = (1f - ((scrollPx - largeExitStartPx) / (largeExitEndPx - largeExitStartPx))).coerceIn(0f, 1f)
    val compactFadeIn = ((scrollPx - compactEnterStartPx) / (compactEnterEndPx - compactEnterStartPx)).coerceIn(0f, 1f)
    val edgeFadeAlpha = ((scrollPx - largeExitStartPx) / with(density) { 28.dp.toPx() }).coerceIn(0f, 1f)
    val pinnedRowHeight = 56.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .nestedScroll(nestedScrollConnection),
    ) {
        val viewportHeight = maxHeight

        // Single continuous scrolling body — zero separate header container or hard divider
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .defaultMinSize(minHeight = viewportHeight + 1.dp)
                .padding(horizontal = screenPadding),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Large left-aligned title lives inside the scrolling body itself.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pinnedRowHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (navigationIcon != null) {
                    Spacer(modifier = Modifier.width(44.dp))
                }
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
                            val scrollScale = if (reduceMotion) 1f else 0.94f + 0.06f * largeFadeOut
                            scaleX = titleScale * scrollScale
                            scaleY = titleScale * scrollScale
                            translationY = titleShiftY
                            alpha = largeFadeOut
                        },
                )
                if (actions != null) {
                    Spacer(modifier = Modifier.width(actionsReservedWidth))
                }
            }

            // Body flows seamlessly right below the title and glides down cleanly on expand
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = displayOffsetPx },
                verticalArrangement = Arrangement.spacedBy(contentSpacing),
                content = content,
            )

            Spacer(
                modifier = Modifier
                    .height(24.dp + floatingBottomPadding)
                    .then(
                        if (floatingBottomPadding > 0.dp) Modifier.navigationBarsPadding() else Modifier,
                    ),
            )
        }

        // Soft scroll-edge canvas fade (only visible while content scrolls behind pinned controls)
        if (edgeFadeAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pinnedRowHeight + 22.dp)
                    .align(Alignment.TopCenter)
                    .graphicsLayer { alpha = edgeFadeAlpha }
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to colors.canvas,
                                0.72f to colors.canvas.copy(alpha = 0.94f),
                                1f to Color.Transparent,
                            ),
                        ),
                    ),
            )
        }

        // Pinned top controls + staggered compact inline title (100% transparent at rest — one with the body)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(pinnedRowHeight)
                .padding(horizontal = screenPadding)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    .graphicsLayer {
                        alpha = compactFadeIn
                        translationY = if (reduceMotion) 0f else (1f - compactFadeIn) * with(density) { 6.dp.toPx() }
                    },
            )
            actions?.invoke()
        }
    }
}
