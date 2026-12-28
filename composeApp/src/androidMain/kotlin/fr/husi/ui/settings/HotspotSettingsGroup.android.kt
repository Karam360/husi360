package fr.husi.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import fr.husi.bg.SHIZUKU_PACKAGE
import fr.husi.bg.ShizukuAvailability
import fr.husi.bg.ShizukuState
import fr.husi.bg.hotspot.HotspotControl
import fr.husi.bg.hotspot.HotspotPhase
import fr.husi.bg.hotspot.HotspotSharing
import fr.husi.bg.hotspot.SharingMethod
import fr.husi.bg.hotspot.message
import fr.husi.bg.hotspot.rememberHotspotControl
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.PreferenceGroup
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.hotspot_about
import fr.husi.resources.hotspot_about_sum
import fr.husi.resources.hotspot_connect_first
import fr.husi.resources.hotspot_off
import fr.husi.resources.hotspot_old_android
import fr.husi.resources.hotspot_on
import fr.husi.resources.hotspot_problem_usb_not_connected
import fr.husi.resources.hotspot_sharing
import fr.husi.resources.hotspot_shizuku
import fr.husi.resources.hotspot_shizuku_ask
import fr.husi.resources.hotspot_shizuku_install
import fr.husi.resources.hotspot_shizuku_ready
import fr.husi.resources.hotspot_shizuku_start
import fr.husi.resources.hotspot_shizuku_update
import fr.husi.resources.hotspot_starting
import fr.husi.resources.hotspot_stopping
import fr.husi.resources.hotspot_usb
import fr.husi.resources.hotspot_usb_off
import fr.husi.resources.hotspot_usb_on
import fr.husi.resources.hotspot_usb_starting
import fr.husi.resources.hotspot_usb_stopping
import fr.husi.resources.hotspot_wifi
import fr.husi.resources.info
import fr.husi.resources.security
import fr.husi.resources.usb
import fr.husi.resources.warning
import fr.husi.resources.wifi
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val SHIZUKU_WEBSITE = "https://shizuku.rikka.app/"

internal fun LazyListScope.hotspotSettings() {
    item(key = "hotspot") {
        HotspotSettingsGroup()
    }
}

@Composable
private fun HotspotSettingsGroup() {
    if (!HotspotSharing.mayBeSupported) {
        Preference(
            title = { Text(stringResource(Res.string.hotspot_sharing)) },
            icon = { MaskedIcon(Res.drawable.wifi, color = IconMaskColors.IconLightBlue) },
            summary = { Text(stringResource(Res.string.hotspot_old_android)) },
            enabled = false,
        )
        return
    }

    val control = rememberHotspotControl()
    val problem = control.status.problem
    val detail = control.status.detail
    PreferenceGroup(modifier = Modifier.padding(vertical = 4.dp)) {
        item("sharing_hotspot", PreferenceType.SWITCH) {
            SharingPreference(
                method = SharingMethod.Hotspot,
                control = control,
                title = Res.string.hotspot_wifi,
                icon = Res.drawable.wifi,
                summary = when (control.status[SharingMethod.Hotspot]) {
                    HotspotPhase.Off -> Res.string.hotspot_off
                    HotspotPhase.Starting -> Res.string.hotspot_starting
                    HotspotPhase.On -> Res.string.hotspot_on
                    HotspotPhase.Stopping -> Res.string.hotspot_stopping
                },
            )
        }
        item("sharing_usb", PreferenceType.SWITCH) {
            SharingPreference(
                method = SharingMethod.Usb,
                control = control,
                title = Res.string.hotspot_usb,
                icon = Res.drawable.usb,
                summary = when (control.status[SharingMethod.Usb]) {
                    HotspotPhase.Off -> if (control.isUsbConnected) {
                        Res.string.hotspot_usb_off
                    } else {
                        Res.string.hotspot_problem_usb_not_connected
                    }
                    HotspotPhase.Starting -> Res.string.hotspot_usb_starting
                    HotspotPhase.On -> Res.string.hotspot_usb_on
                    HotspotPhase.Stopping -> Res.string.hotspot_usb_stopping
                },
            )
        }
        if (problem != null) {
            item("problem", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(problem.message)) },
                    icon = {
                        MaskedIcon(
                            Res.drawable.warning,
                            color = IconMaskColors.IconCoral,
                            shape = IconMaskShapes.risk(),
                        )
                    },
                    summary = detail?.let { { Text(it) } },
                )
            }
        }
        item("shizuku", PreferenceType.PREFERENCE) {
            ShizukuPreference(control.shizuku)
        }
        addTilePreference(QuickSettingsTile.Hotspot)
        item("hotspot_about", PreferenceType.PREFERENCE) {
            Preference(
                title = { Text(stringResource(Res.string.hotspot_about)) },
                icon = { MaskedIcon(Res.drawable.info, color = IconMaskColors.IconWarmGray) },
                summary = { Text(stringResource(Res.string.hotspot_about_sum)) },
            )
        }
    }
}

@Composable
private fun SharingPreference(
    method: SharingMethod,
    control: HotspotControl,
    title: StringResource,
    icon: DrawableResource,
    summary: StringResource,
) {
    val isWaitingForQanat = control.status[method] == HotspotPhase.Off && !control.isQanatConnected
    SwitchPreference(
        value = control.isSharing(method),
        onValueChange = { control.setSharing(method, it) },
        title = { Text(stringResource(title)) },
        enabled = control.isSharing(method) || control.canStart(method),
        icon = { MaskedIcon(icon, color = IconMaskColors.IconLightBlue) },
        summary = {
            Text(stringResource(if (isWaitingForQanat) Res.string.hotspot_connect_first else summary))
        },
    )
}

@Composable
private fun ShizukuPreference(availability: ShizukuAvailability) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    fun openShizuku() {
        val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (launch == null) uriHandler.openUri(SHIZUKU_WEBSITE) else context.startActivity(launch)
    }

    val summary = when (availability) {
        ShizukuAvailability.NotInstalled -> Res.string.hotspot_shizuku_install
        ShizukuAvailability.NotRunning -> Res.string.hotspot_shizuku_start
        ShizukuAvailability.Unsupported -> Res.string.hotspot_shizuku_update
        ShizukuAvailability.NotGranted -> Res.string.hotspot_shizuku_ask
        ShizukuAvailability.Granted -> Res.string.hotspot_shizuku_ready
    }
    Preference(
        title = { Text(stringResource(Res.string.hotspot_shizuku)) },
        icon = {
            MaskedIcon(
                Res.drawable.security,
                color = IconMaskColors.IconLavender,
                shape = IconMaskShapes.risk(),
            )
        },
        summary = { Text(stringResource(summary)) },
        onClick = {
            if (availability == ShizukuAvailability.NotGranted) {
                scope.launch { val _ = ShizukuState.requestPermission() }
            } else {
                openShizuku()
            }
        },
    )
}
