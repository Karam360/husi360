@file:OptIn(ExperimentalLayoutApi::class, ExperimentalStdlibApi::class)

package fr.husi.ui.configuration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.database.ProxyEntity
import fr.husi.resources.Res
import fr.husi.resources.action_vless
import fr.husi.resources.cancel
import fr.husi.resources.close
import fr.husi.resources.no_results
import fr.husi.resources.profile_category_proxy
import fr.husi.resources.search
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** A way to add profiles that does not start from an empty editor, such as importing. */
internal data class AddProfileImportAction(
    val text: String,
    val icon: DrawableResource,
    val onClick: () -> Unit,
)

private data class ProfileTypeEntry(
    val title: StringResource,
    val type: Int,
)

private data class ProfileTypeSection(
    val title: StringResource,
    val entries: List<ProfileTypeEntry>,
)

// Qanat connects to VLESS servers only; links of other types can still be imported.
private val profileTypeSections = listOf(
    ProfileTypeSection(
        title = Res.string.profile_category_proxy,
        entries = listOf(
            ProfileTypeEntry(Res.string.action_vless, ProxyEntity.TYPE_VLESS),
        ),
    ),
)

/**
 * Lets the user add a profile, either through one of [importActions] or by picking a
 * profile type to open an empty editor for. The sheet dismisses itself before running
 * the chosen action.
 */
@Composable
internal fun AddProfileSheet(
    importActions: List<AddProfileImportAction>,
    onDismiss: () -> Unit,
    onSelectType: (type: Int) -> Unit,
) {
    val searchState = rememberTextFieldState()
    val query = searchState.text.trim()
    val visibleSections = profileTypeSections.mapNotNull { section ->
        val entries = section.entries.filter { entry ->
            stringResource(entry.title).contains(query, ignoreCase = true)
        }
        ifOrNull(entries.isNotEmpty()) {
            section.copy(entries = entries)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (action in importActions) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            action.onClick()
                        },
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    ) {
                        Icon(
                            imageVector = vectorResource(action.icon),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(action.text)
                    }
                }
            }

            OutlinedTextField(
                state = searchState,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(Res.string.search)) },
                leadingIcon = { Icon(vectorResource(Res.drawable.search), null) },
                trailingIcon = ifOrNull(searchState.text.isNotEmpty()) {
                    {
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.close),
                            contentDescription = stringResource(Res.string.cancel),
                            onClick = { searchState.clearText() },
                        )
                    }
                },
                lineLimits = TextFieldLineLimits.SingleLine,
            )

            if (visibleSections.isEmpty()) {
                Text(
                    text = stringResource(Res.string.no_results),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            for (section in visibleSections) {
                ProfileTypeSectionContent(
                    section = section,
                    onSelectType = { type ->
                        onDismiss()
                        onSelectType(type)
                    },
                )
            }
        }
    }
}

@Composable
private fun ProfileTypeSectionContent(
    section: ProfileTypeSection,
    onSelectType: (type: Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(section.title),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (entry in section.entries) {
                SuggestionChip(
                    onClick = { onSelectType(entry.type) },
                    label = { Text(stringResource(entry.title)) },
                )
            }
        }
    }
}
