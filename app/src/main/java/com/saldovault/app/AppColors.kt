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
        tertiary = Color(0xFFF2CF8C), onTertiary = Color(0xFF392B10),
        tertiaryContainer = Color(0xFF45361E), onTertiaryContainer = Color(0xFFFFE6B2),
        background = Color(0xFF0B131E), onBackground = Color(0xFFEDF4FA),
        surface = Color(0xFF142332), onSurface = Color(0xFFEDF4FA),
        surfaceVariant = Color(0xFF213443), onSurfaceVariant = Color(0xFFBFCDD9),
        outline = Color(0xFF96A7B8), outlineVariant = Color(0xFF506279),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
        errorContainer = Color(0xFF4A211D), onErrorContainer = Color(0xFFFFDAD4),
        inverseSurface = Color(0xFFEDF4FA), inverseOnSurface = Color(0xFF202E27),
        inversePrimary = Color(0xFF006557), surfaceTint = Color.Transparent,
        surfaceDim = Color(0xFF0B131E), surfaceBright = Color(0xFF384853),
        surfaceContainerLowest = Color(0xFF08111A), surfaceContainerLow = Color(0xFF142332),
        surfaceContainer = Color(0xFF1B2C3B), surfaceContainerHigh = Color(0xFF213244),
        surfaceContainerHighest = Color(0xFF2A3D4D),
    )
} else {
    lightColorScheme(
        primary = Color(0xFF006557), onPrimary = Color.White,
        primaryContainer = Color(0xFFDCF4ED), onPrimaryContainer = Color(0xFF094D43),
        secondary = Color(0xFF006557), onSecondary = Color.White,
        secondaryContainer = Color(0xFFDCF4ED), onSecondaryContainer = Color(0xFF094D43),
        tertiary = Color(0xFF775311), onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFF0D2), onTertiaryContainer = Color(0xFF624306),
        background = Color(0xFFF3F6F9), onBackground = Color(0xFF13283A),
        surface = Color.White, onSurface = Color(0xFF13283A),
        surfaceVariant = Color(0xFFE9EFF5), onSurfaceVariant = Color(0xFF43596A),
        outline = Color(0xFF647889), outlineVariant = Color(0xFFA5B5C4),
        error = Color(0xFFB13446), onError = Color.White,
        errorContainer = Color(0xFFFBE5E1), onErrorContainer = Color(0xFF6B211B),
        inverseSurface = Color(0xFF213244), inverseOnSurface = Color(0xFFEDF4FA),
        inversePrimary = Color(0xFF78DFCA), surfaceTint = Color.Transparent,
        surfaceDim = Color(0xFFDDE6ED), surfaceBright = Color.White,
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F8FB),
        surfaceContainer = Color(0xFFEFF4F8), surfaceContainerHigh = Color(0xFFE9EFF5),
        surfaceContainerHighest = Color(0xFFDFE8EF),
    )
}
