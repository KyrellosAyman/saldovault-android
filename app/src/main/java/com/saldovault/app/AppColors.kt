package com.saldovault.app

import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color

/** Original neutral/green palette. Appearance selection remains the user's saved setting. */
internal fun vaultColorScheme(dark: Boolean): ColorScheme = if (dark) {
    darkColorScheme(
        primary = Color(0xFFA3D2B5), onPrimary = Color(0xFF10291F),
        primaryContainer = Color(0xFF233D30), onPrimaryContainer = Color(0xFFD9EBDE),
        secondary = Color(0xFFA3D2B5), onSecondary = Color(0xFF10291F),
        secondaryContainer = Color(0xFF233D30), onSecondaryContainer = Color(0xFFD9EBDE),
        tertiary = Color(0xFFB3C9DD), onTertiary = Color(0xFF173248),
        tertiaryContainer = Color(0xFF263F54), onTertiaryContainer = Color(0xFFD8E9F8),
        background = Color(0xFF111916), onBackground = Color(0xFFE7EFE9),
        surface = Color(0xFF17211C), onSurface = Color(0xFFE7EFE9),
        surfaceVariant = Color(0xFF263C30), onSurfaceVariant = Color(0xFFB9C7BD),
        outline = Color(0xFF86998B), outlineVariant = Color(0xFF617267),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
        errorContainer = Color(0xFF4A211D), onErrorContainer = Color(0xFFFFDAD4),
        inverseSurface = Color(0xFFE7EFE9), inverseOnSurface = Color(0xFF202E27),
        inversePrimary = Color(0xFF275F50), surfaceTint = Color.Transparent,
        surfaceDim = Color(0xFF111916), surfaceBright = Color(0xFF34433A),
        surfaceContainerLowest = Color(0xFF0D1510), surfaceContainerLow = Color(0xFF17211C),
        surfaceContainer = Color(0xFF1D2B22), surfaceContainerHigh = Color(0xFF26362B),
        surfaceContainerHighest = Color(0xFF304237),
    )
} else {
    lightColorScheme(
        primary = Color(0xFF275F50), onPrimary = Color.White,
        primaryContainer = Color(0xFFE4EEE7), onPrimaryContainer = Color(0xFF1A4738),
        secondary = Color(0xFF275F50), onSecondary = Color.White,
        secondaryContainer = Color(0xFFE4EEE7), onSecondaryContainer = Color(0xFF1A4738),
        tertiary = Color(0xFF315D79), onTertiary = Color.White,
        tertiaryContainer = Color(0xFFE1EDF6), onTertiaryContainer = Color(0xFF183B55),
        background = Color(0xFFF5F7F5), onBackground = Color(0xFF202E2B),
        surface = Color.White, onSurface = Color(0xFF202E2B),
        surfaceVariant = Color(0xFFE9EEE9), onSurfaceVariant = Color(0xFF52645A),
        outline = Color(0xFF6E8073), outlineVariant = Color(0xFF7D9183),
        error = Color(0xFFA3332D), onError = Color.White,
        errorContainer = Color(0xFFFBE5E1), onErrorContainer = Color(0xFF6B211B),
        inverseSurface = Color(0xFF26362B), inverseOnSurface = Color(0xFFE7EFE9),
        inversePrimary = Color(0xFFA3D2B5), surfaceTint = Color.Transparent,
        surfaceDim = Color(0xFFDCE4DD), surfaceBright = Color.White,
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8FAF8),
        surfaceContainer = Color(0xFFF0F4F0), surfaceContainerHigh = Color(0xFFE9EEE9),
        surfaceContainerHighest = Color(0xFFE1E8E2),
    )
}
