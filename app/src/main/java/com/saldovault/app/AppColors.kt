package com.saldovault.app

import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color

/** Ink, cool neutral surfaces and a jade accent. Appearance selection remains the user's saved setting. */
internal fun vaultColorScheme(dark: Boolean): ColorScheme = if (dark) {
    darkColorScheme(
        primary = Color(0xFF78DFCA), onPrimary = Color(0xFF062D29),
        primaryContainer = Color(0xFF123D3B), onPrimaryContainer = Color(0xFFD7F9F0),
        secondary = Color(0xFF78DFCA), onSecondary = Color(0xFF062D29),
        secondaryContainer = Color(0xFF123D3B), onSecondaryContainer = Color(0xFFD7F9F0),
        tertiary = Color(0xFFB3C9DD), onTertiary = Color(0xFF173248),
        tertiaryContainer = Color(0xFF263F54), onTertiaryContainer = Color(0xFFD8E9F8),
        background = Color(0xFF0C151F), onBackground = Color(0xFFEDF4FA),
        surface = Color(0xFF142231), onSurface = Color(0xFFEDF4FA),
        surfaceVariant = Color(0xFF213443), onSurfaceVariant = Color(0xFFBFCDD9),
        outline = Color(0xFF86998B), outlineVariant = Color(0xFF617267),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
        errorContainer = Color(0xFF4A211D), onErrorContainer = Color(0xFFFFDAD4),
        inverseSurface = Color(0xFFEDF4FA), inverseOnSurface = Color(0xFF202E27),
        inversePrimary = Color(0xFF006454), surfaceTint = Color.Transparent,
        surfaceDim = Color(0xFF0C151F), surfaceBright = Color(0xFF34433A),
        surfaceContainerLowest = Color(0xFF08111A), surfaceContainerLow = Color(0xFF142231),
        surfaceContainer = Color(0xFF1B2C3B), surfaceContainerHigh = Color(0xFF213244),
        surfaceContainerHighest = Color(0xFF2A3D4D),
    )
} else {
    lightColorScheme(
        primary = Color(0xFF006454), onPrimary = Color.White,
        primaryContainer = Color(0xFFDDF4EB), onPrimaryContainer = Color(0xFF10463C),
        secondary = Color(0xFF006454), onSecondary = Color.White,
        secondaryContainer = Color(0xFFDDF4EB), onSecondaryContainer = Color(0xFF10463C),
        tertiary = Color(0xFF315D79), onTertiary = Color.White,
        tertiaryContainer = Color(0xFFE1EDF6), onTertiaryContainer = Color(0xFF183B55),
        background = Color(0xFFF3F6FA), onBackground = Color(0xFF13283A),
        surface = Color.White, onSurface = Color(0xFF13283A),
        surfaceVariant = Color(0xFFE9EFF5), onSurfaceVariant = Color(0xFF43596A),
        outline = Color(0xFF6E8073), outlineVariant = Color(0xFF7D9183),
        error = Color(0xFFA3332D), onError = Color.White,
        errorContainer = Color(0xFFFBE5E1), onErrorContainer = Color(0xFF6B211B),
        inverseSurface = Color(0xFF213244), inverseOnSurface = Color(0xFFEDF4FA),
        inversePrimary = Color(0xFF78DFCA), surfaceTint = Color.Transparent,
        surfaceDim = Color(0xFFDCE4DD), surfaceBright = Color.White,
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F8FB),
        surfaceContainer = Color(0xFFF0F4F0), surfaceContainerHigh = Color(0xFFE9EFF5),
        surfaceContainerHighest = Color(0xFFE1E8E2),
    )
}
