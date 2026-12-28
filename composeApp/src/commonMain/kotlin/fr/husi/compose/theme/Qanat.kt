/*
 * The colours are those of Shizzi (https://github.com/carlelieser/shizzi), MIT License,
 * Copyright (c) 2026 Carlos Santos. The full notice is in QanatLook.kt.
 */

package fr.husi.compose.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Qanat's own look: teal on warm grey. The sand colour of the Qanat mark is the tertiary colour.
 *
 * The bright teal is too light for text on a light background, so [accentLight] is only for filled
 * areas and icons, and the light scheme's primary colour is a darker teal.
 */
object Qanat {
    val accentLight = Color(0xFF14B8A6)
    val accentDark = Color(0xFF2DD4BF)
    val onAccent = Color(0xFF000000)

    internal val lightScheme = lightColorScheme(
        primary = Color(0xFF0F766E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF99F6E4),
        onPrimaryContainer = Color(0xFF042F2E),
        secondary = Color(0xFF57534E),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFCCFBF1),
        onSecondaryContainer = Color(0xFF134E4A),
        tertiary = Color(0xFF92400E),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFDE68A),
        onTertiaryContainer = Color(0xFF451A03),
        error = Color(0xFFB91C1C),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFEE2E2),
        onErrorContainer = Color(0xFF7F1D1D),
        background = Color(0xFFFAFAF9),
        onBackground = Color(0xFF0C0A09),
        surface = Color(0xFFFAFAF9),
        onSurface = Color(0xFF0C0A09),
        surfaceVariant = Color(0xFFE7E5E4),
        onSurfaceVariant = Color(0xFF57534E),
        // Grey, or Material mixes the teal into dialogs and other raised surfaces.
        surfaceTint = Color(0xFF78716C),
        outline = Color(0xFF78716C),
        outlineVariant = Color(0xFFD6D3D1),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFF292524),
        inverseOnSurface = Color(0xFFFAFAF9),
        inversePrimary = Color(0xFF5EEAD4),
        surfaceDim = Color(0xFFE7E5E4),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFF5F5F4),
        surfaceContainerHigh = Color(0xFFF5F5F4),
        surfaceContainerHighest = Color(0xFFE7E5E4),
    )

    internal val darkScheme = darkColorScheme(
        primary = accentDark,
        onPrimary = onAccent,
        primaryContainer = Color(0xFF115E59),
        onPrimaryContainer = Color(0xFFCCFBF1),
        secondary = Color(0xFFD6D3D1),
        onSecondary = Color(0xFF1C1917),
        secondaryContainer = Color(0xFF134E4A),
        onSecondaryContainer = Color(0xFFCCFBF1),
        tertiary = Color(0xFFE0B872),
        onTertiary = Color(0xFF1C1917),
        tertiaryContainer = Color(0xFF78350F),
        onTertiaryContainer = Color(0xFFFDE68A),
        error = Color(0xFFFCA5A5),
        onError = Color(0xFF450A0A),
        errorContainer = Color(0xFF7F1D1D),
        onErrorContainer = Color(0xFFFEE2E2),
        background = Color(0xFF0C0A09),
        onBackground = Color(0xFFFAFAF9),
        surface = Color(0xFF0C0A09),
        onSurface = Color(0xFFFAFAF9),
        surfaceVariant = Color(0xFF292524),
        onSurfaceVariant = Color(0xFFA8A29E),
        surfaceTint = Color(0xFFA8A29E),
        outline = Color(0xFF8A827C),
        outlineVariant = Color(0xFF44403C),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFFFAFAF9),
        inverseOnSurface = Color(0xFF1C1917),
        inversePrimary = Color(0xFF0F766E),
        surfaceDim = Color(0xFF0C0A09),
        surfaceBright = Color(0xFF292524),
        surfaceContainerLowest = Color(0xFF0C0A09),
        surfaceContainerLow = Color(0xFF1C1917),
        surfaceContainer = Color(0xFF1C1917),
        surfaceContainerHigh = Color(0xFF292524),
        surfaceContainerHighest = Color(0xFF35302C),
    )
}
