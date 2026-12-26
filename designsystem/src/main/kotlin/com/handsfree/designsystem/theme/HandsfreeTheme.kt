package com.handsfree.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val LocalHandsfreeColors = staticCompositionLocalOf { lightHandsfreeColorScheme() }
private val LocalHandsfreeSpacing = staticCompositionLocalOf { HandsfreeSpacing() }
private val LocalHandsfreeShapes = staticCompositionLocalOf { HandsfreeShapes() }

/**
 * Static accessor for semantic Handsfree tokens (modeled on BitwardenTheme).
 */
object HandsfreeTheme {
    val colors: HandsfreeColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalHandsfreeColors.current

    val spacing: HandsfreeSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalHandsfreeSpacing.current

    val shapes: HandsfreeShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalHandsfreeShapes.current

    val borderWidth: Dp
        @Composable
        @ReadOnlyComposable
        get() = if (colors.isHighContrast) 1.5.dp else 1.dp
}

@Composable
fun HandsfreeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    highContrast: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) {
        darkHandsfreeColorScheme(highContrast = highContrast)
    } else {
        lightHandsfreeColorScheme(highContrast = highContrast)
    }
    val spacing = HandsfreeSpacing()
    val shapes = HandsfreeShapes()

    CompositionLocalProvider(
        LocalHandsfreeColors provides colorScheme,
        LocalHandsfreeSpacing provides spacing,
        LocalHandsfreeShapes provides shapes,
    ) {
        MaterialTheme(
            colorScheme = colorScheme.toMaterialColorScheme(),
            typography = HandsfreeTypography.Material,
            shapes = shapes.toMaterialShapes(),
            content = content,
        )
    }
}
