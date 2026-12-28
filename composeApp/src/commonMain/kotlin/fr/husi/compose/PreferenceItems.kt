package fr.husi.compose

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SliderState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import me.zhanghai.compose.preference.ListPreferenceType
import me.zhanghai.compose.preference.PreferenceAlertDialogDefaults
import me.zhanghai.compose.preference.ListPreference as BaseListPreference
import me.zhanghai.compose.preference.MultiSelectListPreference as BaseMultiSelectListPreference
import me.zhanghai.compose.preference.Preference as BasePreference
import me.zhanghai.compose.preference.SliderPreference as BaseSliderPreference
import me.zhanghai.compose.preference.SwitchPreference as BaseSwitchPreference
import me.zhanghai.compose.preference.TextFieldPreference as BaseTextFieldPreference
import me.zhanghai.compose.preference.TwoTargetSwitchPreference as BaseTwoTargetSwitchPreference

object PreferenceTextFieldDefaults {
    val TextField: @Composable (
        state: TextFieldState,
        onOk: () -> Unit,
    ) -> Unit = { state, onOk ->
        SingleLineTextField(state, onOk)
    }
}

@Composable
private fun preferenceShapes(): ListItemShapes = ListItemDefaults.segmentedShapes(index = 0, count = 1)

/** The title of a row, a little stronger than husi's. */
private fun rowTitle(title: @Composable () -> Unit): @Composable () -> Unit = {
    ProvideTextStyle(MaterialTheme.typography.titleMedium, title)
}

/**
 * The rows of this file show text only, like the rows of Shizzi's settings. They still take an
 * icon, so that the many call sites stay the same as husi's, and leave it out.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun Preference(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = preferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    widgetContainer: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) = BasePreference(
    shapes = shapes,
    colors = PreferenceGroupDefaults.itemColors,
    title = rowTitle(title),
    modifier = modifier,
    enabled = enabled,
    summary = summary,
    widget = widgetContainer,
    onClick = onClick,
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun SwitchPreference(
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = preferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    thumbContent: @Composable (() -> Unit)? = null,
) = BaseSwitchPreference(
    shapes = shapes,
    colors = PreferenceGroupDefaults.itemColors,
    value = value,
    onValueChange = onValueChange,
    title = rowTitle(title),
    modifier = modifier,
    enabled = enabled,
    summary = summary,
    thumbContent = thumbContent,
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun TwoTargetSwitchPreference(
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = preferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    switchEnabled: Boolean = enabled,
    thumbContent: @Composable ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
) = BaseTwoTargetSwitchPreference(
    shapes = shapes,
    colors = PreferenceGroupDefaults.itemColors,
    value = value,
    onValueChange = onValueChange,
    title = rowTitle(title),
    modifier = modifier,
    enabled = enabled,
    summary = summary,
    switchEnabled = switchEnabled,
    thumbContent = thumbContent,
    onClick = onClick,
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun <T> ListPreference(
    value: T,
    onValueChange: (T) -> Unit,
    values: List<T>,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = preferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    type: ListPreferenceType = ListPreferenceType.ALERT_DIALOG,
    valueToText: @Composable (T) -> AnnotatedString = { AnnotatedString(it.toString()) },
    alertDialogDismissButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogOutlinedDismissButton,
) = BaseListPreference(
    shapes = shapes,
    colors = PreferenceGroupDefaults.itemColors,
    value = value,
    onValueChange = onValueChange,
    values = values,
    title = rowTitle(title),
    modifier = modifier,
    enabled = enabled,
    summary = summary,
    type = type,
    valueToText = valueToText,
    alertDialogDismissButton = alertDialogDismissButton,
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun <T> MultiSelectListPreference(
    value: Set<T>,
    onValueChange: (Set<T>) -> Unit,
    values: List<T>,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = preferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueToText: @Composable (T) -> AnnotatedString = { AnnotatedString(it.toString()) },
    alertDialogConfirmButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogFilledConfirmButton,
    alertDialogDismissButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogOutlinedDismissButton,
) = BaseMultiSelectListPreference(
    shapes = shapes,
    colors = PreferenceGroupDefaults.itemColors,
    value = value,
    onValueChange = onValueChange,
    values = values,
    title = rowTitle(title),
    modifier = modifier,
    enabled = enabled,
    summary = summary,
    valueToText = valueToText,
    alertDialogConfirmButton = alertDialogConfirmButton,
    alertDialogDismissButton = alertDialogDismissButton,
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun <T> TextFieldPreference(
    value: T,
    onValueChange: (T) -> Unit,
    title: @Composable () -> Unit,
    textToValue: (String) -> T?,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = preferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueToText: (T) -> String = { it.toString() },
    alertDialogConfirmButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogFilledConfirmButton,
    alertDialogDismissButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogOutlinedDismissButton,
    textField: @Composable (
        state: TextFieldState,
        onOk: () -> Unit,
    ) -> Unit = PreferenceTextFieldDefaults.TextField,
) = BaseTextFieldPreference(
    shapes = shapes,
    colors = PreferenceGroupDefaults.itemColors,
    value = value,
    onValueChange = onValueChange,
    title = rowTitle(title),
    textToValue = textToValue,
    modifier = modifier,
    enabled = enabled,
    summary = summary,
    valueToText = valueToText,
    alertDialogConfirmButton = alertDialogConfirmButton,
    alertDialogDismissButton = alertDialogDismissButton,
    textField = textField,
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun SliderPreference(
    value: Float,
    onValueChange: (Float) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = preferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueText: @Composable (() -> Unit)? = null,
    sliderState: SliderState = rememberSliderState(value),
    onSliderValueChange: (Float) -> Unit = { sliderState.value = it },
) = BaseSliderPreference(
    shapes = shapes,
    colors = PreferenceGroupDefaults.itemColors,
    value = value,
    onValueChange = onValueChange,
    title = rowTitle(title),
    modifier = modifier,
    enabled = enabled,
    summary = summary,
    valueText = valueText,
    sliderState = sliderState,
    onSliderValueChange = onSliderValueChange,
)
