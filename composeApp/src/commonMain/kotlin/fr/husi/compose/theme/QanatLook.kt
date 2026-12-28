/*
 * Type sizes, corners, raised surfaces and the shimmer are adapted from Shizzi
 * (https://github.com/carlelieser/shizzi).
 *
 * MIT License
 *
 * Copyright (c) 2026 Carlos Santos
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package fr.husi.compose.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.husi.resources.Res
import fr.husi.resources.google_sans_400
import fr.husi.resources.google_sans_500
import fr.husi.resources.google_sans_700
import org.jetbrains.compose.resources.Font

/** Fill and content of the one thing on a screen that should stand out, such as the connect button. */
@Immutable
data class AccentColors(
    val accent: Color,
    val onAccent: Color,
)

val LocalAccentColors = compositionLocalOf { AccentColors(Qanat.accentLight, Qanat.onAccent) }

/** Corner of everything that is raised from the page: cards, buttons and dialogs. */
val RaisedSurfaceShape: Shape = RoundedCornerShape(20.dp)

private val RaisedSurfaceElevation = 3.dp
private const val PRESSED_SCALE = 0.97f
private const val SHIMMER_MILLIS = 1400

internal val QanatShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Google Sans with Latin and Arabic letters; other scripts fall back to the system's font.
 *
 * No style sets letter spacing, because it would pull joined Arabic letters apart.
 */
@Composable
internal fun qanatTypography(): Typography {
    val regular = Font(Res.font.google_sans_400, FontWeight.Normal)
    val medium = Font(Res.font.google_sans_500, FontWeight.Medium)
    val bold = Font(Res.font.google_sans_700, FontWeight.Bold)
    return remember(regular, medium, bold) {
        val family = FontFamily(regular, medium, bold)
        fun style(size: Int, lineHeight: Int, weight: FontWeight) = TextStyle(
            fontFamily = family,
            fontSize = size.sp,
            lineHeight = lineHeight.sp,
            fontWeight = weight,
            letterSpacing = TextUnit.Unspecified,
        )
        Typography(
            displayLarge = style(57, 64, FontWeight.Bold),
            displayMedium = style(45, 52, FontWeight.Bold),
            displaySmall = style(36, 44, FontWeight.Bold),
            headlineLarge = style(32, 40, FontWeight.Bold),
            headlineMedium = style(28, 36, FontWeight.Bold),
            headlineSmall = style(22, 28, FontWeight.Bold),
            titleLarge = style(22, 28, FontWeight.Bold),
            titleMedium = style(17, 24, FontWeight.Medium),
            titleSmall = style(14, 20, FontWeight.Medium),
            bodyLarge = style(16, 24, FontWeight.Normal),
            bodyMedium = style(14, 20, FontWeight.Normal),
            bodySmall = style(12, 16, FontWeight.Normal),
            labelLarge = style(14, 20, FontWeight.Medium),
            labelMedium = style(12, 16, FontWeight.Medium),
            labelSmall = style(12, 16, FontWeight.Medium),
        )
    }
}

/** A rounded surface that floats over the page and gives way a little while it is pressed. */
@Composable
fun Modifier.raisedSurface(
    fill: Color,
    interactionSource: InteractionSource,
    shape: Shape = RaisedSurfaceShape,
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) PRESSED_SCALE else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "raisedSurfaceScale",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .shadow(elevation = RaisedSurfaceElevation, shape = shape)
        .clip(shape)
        .background(fill)
}

/** Sweeps a band of light over the content while [isActive]. */
@Composable
fun Modifier.shimmer(
    isActive: Boolean,
    highlight: Color,
): Modifier {
    if (!isActive) return this
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SHIMMER_MILLIS, easing = LinearEasing),
        ),
        label = "shimmerSweep",
    )
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val band = size.width * 0.6f
            val head = progress * (size.width + band * 2f) - band
            drawRect(
                brush = Brush.linearGradient(
                    0f to Color.Transparent,
                    0.5f to highlight,
                    1f to Color.Transparent,
                    start = Offset(head, 0f),
                    end = Offset(head + band, 0f),
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
}
