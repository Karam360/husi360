package fr.husi.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

object PreferenceGroupDefaults {
    /**
     * Radius of the group as a whole. The pair of radii is spelled out here rather than taken from
     * [MaterialTheme.shapes] so that the outer and inner corners cannot drift apart.
     */
    val GroupCornerRadius = 20.dp

    /** Radius of a single row. Rows at the edges are rounded up by the group's clip. */
    val ItemCornerRadius = 4.dp

    val groupShape: Shape
        @Composable get() = RoundedCornerShape(GroupCornerRadius)

    val itemShape: Shape
        @Composable get() = RoundedCornerShape(ItemCornerRadius)

    /** Fill of a card that belongs to a preference list. Plain rows have no fill. */
    val itemContainerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceBright

    /** Ground that a preference list sits on: the page itself. [ProvidePreferenceLocals] paints it. */
    val screenContainerColor: Color
        @Composable get() = MaterialTheme.colorScheme.background

    /** Rows follow each other without a gap. */
    val ItemSpacing = 0.dp

    /** Height every row reaches, so that rows without an icon match rows with one. */
    val ItemMinHeight = 56.dp

    /** Arrangement for a nested column of rows, such as the body of an `AnimatedVisibility`. */
    val itemArrangement: Arrangement.Vertical = Arrangement.spacedBy(ItemSpacing)
}

/**
 * Container of a single preference row.
 *
 * Rows lie flat on the page, as in Shizzi's settings, so the surface only keeps their height.
 */
@Composable
fun PreferenceItemSurface(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.heightIn(min = PreferenceGroupDefaults.ItemMinHeight),
        shape = PreferenceGroupDefaults.itemShape,
        color = Color.Transparent,
        content = content,
    )
}
