package com.handsfree.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic color tokens modeled on BitwardenTheme + SealTheme's high-contrast mode.
 * Calibrated for bright Ghana midday sunlight, budget LCD panels, and clear trust hierarchy.
 */
@Immutable
data class HandsfreeColorScheme(
    val isDark: Boolean,
    val isHighContrast: Boolean,
    val brandPrimary: Color,
    val onBrandPrimary: Color,
    val brandContainer: Color,
    val onBrandContainer: Color,
    val canvas: Color,
    val card: Color,
    val cardBorder: Color,
    val elevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val confirmed: Color,
    val confirmedContainer: Color,
    val pending: Color,
    val pendingContainer: Color,
    val pinHandoff: Color,
    val pinHandoffContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val carrierMtn: Color,
    val carrierTelecel: Color,
    val carrierAt: Color,
) {
    fun carrierAccent(mccMnc: String): Color = when (mccMnc) {
        "620-01" -> carrierMtn
        "620-02" -> carrierTelecel
        "620-03" -> carrierAt
        else -> brandPrimary
    }

    fun toMaterialColorScheme(): ColorScheme = if (isDark) {
        darkColorScheme(
            primary = brandPrimary,
            onPrimary = onBrandPrimary,
            primaryContainer = brandContainer,
            onPrimaryContainer = onBrandContainer,
            secondary = brandPrimary,
            onSecondary = onBrandPrimary,
            secondaryContainer = brandContainer,
            onSecondaryContainer = onBrandContainer,
            tertiary = pinHandoff,
            onTertiary = canvas,
            tertiaryContainer = pinHandoffContainer,
            onTertiaryContainer = textPrimary,
            background = canvas,
            onBackground = textPrimary,
            surface = card,
            onSurface = textPrimary,
            surfaceVariant = elevated,
            onSurfaceVariant = textSecondary,
            surfaceContainerLowest = canvas,
            surfaceContainerLow = card,
            surfaceContainer = elevated,
            surfaceContainerHigh = elevated,
            surfaceContainerHighest = elevated,
            outline = cardBorder,
            outlineVariant = cardBorder,
            error = error,
            errorContainer = errorContainer,
            onErrorContainer = textPrimary,
        )
    } else {
        lightColorScheme(
            primary = brandPrimary,
            onPrimary = onBrandPrimary,
            primaryContainer = brandContainer,
            onPrimaryContainer = onBrandContainer,
            secondary = brandPrimary,
            onSecondary = onBrandPrimary,
            secondaryContainer = brandContainer,
            onSecondaryContainer = onBrandContainer,
            tertiary = pinHandoff,
            onTertiary = Color.White,
            tertiaryContainer = pinHandoffContainer,
            onTertiaryContainer = textPrimary,
            background = canvas,
            onBackground = textPrimary,
            surface = card,
            onSurface = textPrimary,
            surfaceVariant = elevated,
            onSurfaceVariant = textSecondary,
            surfaceContainerLowest = canvas,
            surfaceContainerLow = card,
            surfaceContainer = elevated,
            surfaceContainerHigh = elevated,
            surfaceContainerHighest = elevated,
            outline = cardBorder,
            outlineVariant = cardBorder,
            error = error,
            errorContainer = errorContainer,
            onErrorContainer = textPrimary,
        )
    }
}

fun lightHandsfreeColorScheme(highContrast: Boolean = false): HandsfreeColorScheme =
    HandsfreeColorScheme(
        isDark = false,
        isHighContrast = highContrast,
        brandPrimary = if (highContrast) Color(0xFF064E3B) else Color(0xFF0B6B53),
        onBrandPrimary = Color.White,
        brandContainer = Color(0xFFD6F2E8),
        onBrandContainer = Color(0xFF063C2E),
        canvas = if (highContrast) Color(0xFFFFFFFF) else Color(0xFFF2F5F4),
        card = Color(0xFFFFFFFF),
        cardBorder = if (highContrast) Color(0xFF33443E) else Color(0xFFDCE4E1),
        elevated = if (highContrast) Color(0xFFE3EBE7) else Color(0xFFE8EEEC),
        textPrimary = if (highContrast) Color(0xFF000000) else Color(0xFF0E1916),
        textSecondary = if (highContrast) Color(0xFF1F2E29) else Color(0xFF4A5D57),
        confirmed = Color(0xFF137333),
        confirmedContainer = Color(0xFFE6F4EA),
        pending = Color(0xFFA55C00),
        pendingContainer = Color(0xFFFEF3E0),
        pinHandoff = Color(0xFF1A56DB),
        pinHandoffContainer = Color(0xFFE8F0FE),
        error = Color(0xFFB3261E),
        errorContainer = Color(0xFFFCE8E6),
        carrierMtn = Color(0xFF8F6500),
        carrierTelecel = Color(0xFFC92A2A),
        carrierAt = Color(0xFF1971C2),
    )

fun darkHandsfreeColorScheme(highContrast: Boolean = false): HandsfreeColorScheme =
    HandsfreeColorScheme(
        isDark = true,
        isHighContrast = highContrast,
        brandPrimary = if (highContrast) Color(0xFF74E8C7) else Color(0xFF52D6B0),
        onBrandPrimary = Color(0xFF00382B),
        brandContainer = Color(0xFF0E3D31),
        onBrandContainer = Color(0xFFA8F0D9),
        canvas = if (highContrast) Color(0xFF000000) else Color(0xFF0E1311),
        card = if (highContrast) Color(0xFF0D1411) else Color(0xFF161E1B),
        cardBorder = if (highContrast) Color(0xFF8AA199) else Color(0xFF283530),
        elevated = Color(0xFF1F2A26),
        textPrimary = if (highContrast) Color(0xFFFFFFFF) else Color(0xFFE8F0ED),
        textSecondary = if (highContrast) Color(0xFFD0DDD8) else Color(0xFF9FB1AA),
        confirmed = Color(0xFF81C995),
        confirmedContainer = Color(0xFF132B1A),
        pending = Color(0xFFFFB84D),
        pendingContainer = Color(0xFF332200),
        pinHandoff = Color(0xFF8AB4F8),
        pinHandoffContainer = Color(0xFF12233E),
        error = Color(0xFFF2B8B5),
        errorContainer = Color(0xFF3A1715),
        carrierMtn = Color(0xFFFFD43B),
        carrierTelecel = Color(0xFFFF6B6B),
        carrierAt = Color(0xFF66A8FF),
    )
