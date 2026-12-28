package fr.husi.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.keyboard_arrow_right
import me.zhanghai.compose.preference.PreferenceDefaults
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

object PreferenceGroupDefaults {
    /**
     * Outer corner radius for standalone cards (such as PeerSectionCard) that visually pair with
     * segmented preference groups.
     */
    val GroupCornerRadius = 20.dp

    val groupShape: Shape
        @Composable get() = RoundedCornerShape(GroupCornerRadius)

    /** Fill of a card that belongs to a preference list. Plain rows have no fill. */
    val itemContainerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceBright

    /** Ground that a preference list sits on: the page itself. [ProvidePreferenceLocals] paints it. */
    val screenContainerColor: Color
        @Composable get() = MaterialTheme.colorScheme.background

    /** Rows follow each other without a gap. */
    val ItemSpacing = 0.dp

    /** Gap between preference sections. */
    val SectionGap: Dp = PreferenceDefaults.SectionGap

    /** Rows lie flat on the page, as in Shizzi's settings: no fill of their own. */
    val itemColors: ListItemColors
        @Composable get() = ListItemDefaults.segmentedColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
        )

    /** Arrangement for a nested column of rows, such as the body of an `AnimatedVisibility`. */
    val itemArrangement: Arrangement.Vertical = Arrangement.spacedBy(ItemSpacing)
}

/** The name of the group of rows under it, in small capitals. */
@Composable
fun PreferenceSection(title: StringResource) {
    PreferenceCategory(text = { Text(stringResource(title).uppercase()) })
}

/** A [PreferenceSection] at the top of the group it names. */
fun PreferenceGroupScope.section(title: StringResource) {
    item("section_${title.key}", PreferenceType.CATEGORY) { PreferenceSection(title) }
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
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        onClick = onClick,
    )
}
