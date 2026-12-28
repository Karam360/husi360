package fr.husi.compose

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import me.zhanghai.compose.preference.ListPreferenceType
import me.zhanghai.compose.preference.ListPreference as BaseListPreference
import me.zhanghai.compose.preference.MultiSelectListPreference as BaseMultiSelectListPreference
import me.zhanghai.compose.preference.Preference as BasePreference
import me.zhanghai.compose.preference.SliderPreference as BaseSliderPreference
import me.zhanghai.compose.preference.SwitchPreference as BaseSwitchPreference
import me.zhanghai.compose.preference.TextFieldPreference as BaseTextFieldPreference
import me.zhanghai.compose.preference.TwoTargetSwitchPreference as BaseTwoTargetSwitchPreference

/**
 * [me.zhanghai.compose.preference.TextFieldPreferenceDefaults] is `internal` so we copy out.
 */
object PreferenceTextFieldDefaults {
    val TextField: @Composable (
        state: TextFieldState,
        onOk: () -> Unit,
    ) -> Unit = { state, onOk ->
        SingleLineTextField(state, onOk)
    }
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
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    widgetContainer: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) = PreferenceItemSurface {
    BasePreference(
        title = title,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
        widgetContainer = widgetContainer,
        onClick = onClick,
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun SwitchPreference(
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
) = PreferenceItemSurface {
    BaseSwitchPreference(
        value = value,
        onValueChange = onValueChange,
        title = title,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun TwoTargetSwitchPreference(
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    switchEnabled: Boolean = enabled,
    onClick: (() -> Unit)? = null,
) = PreferenceItemSurface {
    BaseTwoTargetSwitchPreference(
        value = value,
        onValueChange = onValueChange,
        title = title,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
        switchEnabled = switchEnabled,
        onClick = onClick,
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun <T> ListPreference(
    value: T,
    onValueChange: (T) -> Unit,
    values: List<T>,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    type: ListPreferenceType = ListPreferenceType.ALERT_DIALOG,
    valueToText: @Composable (T) -> AnnotatedString = { AnnotatedString(it.toString()) },
) = PreferenceItemSurface {
    BaseListPreference(
        value = value,
        onValueChange = onValueChange,
        values = values,
        title = title,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
        type = type,
        valueToText = valueToText,
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun <T> MultiSelectListPreference(
    value: Set<T>,
    onValueChange: (Set<T>) -> Unit,
    values: List<T>,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueToText: @Composable (T) -> AnnotatedString = { AnnotatedString(it.toString()) },
) = PreferenceItemSurface {
    BaseMultiSelectListPreference(
        value = value,
        onValueChange = onValueChange,
        values = values,
        title = title,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
        valueToText = valueToText,
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun <T> TextFieldPreference(
    value: T,
    onValueChange: (T) -> Unit,
    title: @Composable () -> Unit,
    textToValue: (String) -> T?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueToText: (T) -> String = { it.toString() },
    textField: @Composable (
        state: TextFieldState,
        onOk: () -> Unit,
    ) -> Unit = PreferenceTextFieldDefaults.TextField,
) = PreferenceItemSurface {
    BaseTextFieldPreference(
        value = value,
        onValueChange = onValueChange,
        title = title,
        textToValue = textToValue,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
        valueToText = valueToText,
        textField = textField,
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun SliderPreference(
    value: Float,
    onValueChange: (Float) -> Unit,
    sliderValue: Float,
    onSliderValueChange: (Float) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    valueSteps: Int = 0,
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueText: @Composable (() -> Unit)? = null,
) = PreferenceItemSurface {
    BaseSliderPreference(
        value = value,
        onValueChange = onValueChange,
        sliderValue = sliderValue,
        onSliderValueChange = onSliderValueChange,
        title = title,
        modifier = modifier,
        valueRange = valueRange,
        valueSteps = valueSteps,
        enabled = enabled,
        summary = summary,
        valueText = valueText,
    )
}
