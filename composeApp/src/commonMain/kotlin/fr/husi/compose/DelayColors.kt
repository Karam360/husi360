package fr.husi.compose

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import fr.husi.compose.theme.LocalAppDarkMode

private val GoodLight = Color(0xFF15803D)
private val GoodDark = Color(0xFF4ADE80)
private val SlowLight = Color(0xFFB45309)
private val SlowDark = Color(0xFFFBBF24)

@Composable
fun colorForUrlTestDelay(urlTestDelay: Int): Color {
    val isDarkMode = LocalAppDarkMode.current
    return when (urlTestDelay) {
        in Short.MIN_VALUE..0 -> MaterialTheme.colorScheme.onSurfaceVariant
        in 1..800 -> if (isDarkMode) GoodDark else GoodLight
        in 801..1500 -> if (isDarkMode) SlowDark else SlowLight
        else -> MaterialTheme.colorScheme.error
    }
}
