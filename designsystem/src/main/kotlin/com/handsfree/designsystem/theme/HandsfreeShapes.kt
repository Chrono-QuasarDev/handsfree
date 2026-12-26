package com.handsfree.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class HandsfreeSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val screenPadding: Dp = 16.dp,
    val primaryButtonHeight: Dp = 56.dp,
    val quickTileMinHeight: Dp = 96.dp,
)

@Immutable
data class HandsfreeShapes(
    val card: RoundedCornerShape = RoundedCornerShape(16.dp),
    val button: RoundedCornerShape = RoundedCornerShape(14.dp),
    val input: RoundedCornerShape = RoundedCornerShape(12.dp),
    val pill: RoundedCornerShape = RoundedCornerShape(999.dp),
    val sheet: RoundedCornerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
) {
    fun toMaterialShapes(): Shapes = Shapes(
        small = RoundedCornerShape(8.dp),
        medium = input,
        large = card,
        extraLarge = sheet,
    )
}
