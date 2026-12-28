package fr.husi.compose.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

internal expect fun isDynamicThemeSupported(): Boolean

const val DEFAULT = QANAT

@Composable
internal expect fun rememberDynamicColorScheme(isDarkMode: Boolean): ColorScheme?

@Composable
expect fun rememberPlatformSystemDarkMode(): Boolean
