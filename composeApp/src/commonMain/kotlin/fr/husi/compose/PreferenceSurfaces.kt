package fr.husi.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.keyboard_arrow_right
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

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

/** The name of the group of rows under it, in small capitals. */
@Composable
fun PreferenceSection(title: StringResource) {
    PreferenceCategory(text = { Text(stringResource(title).uppercase()) })
}

/** A row that opens a page of its own, marked with an arrow at its end. */
@Composable
fun LinkPreference(title: String, summary: String? = null, onClick: () -> Unit) {
    Preference(
        title = { Text(title) },
        summary = summary?.let { { Text(it) } },
        widgetContainer = {
            Icon(
                imageVector = vectorResource(Res.drawable.keyboard_arrow_right),
                contentDescription = null,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        onClick = onClick,
    )
}
