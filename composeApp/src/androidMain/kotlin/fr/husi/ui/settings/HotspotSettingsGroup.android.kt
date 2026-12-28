package fr.husi.ui.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.bg.BackendState
import fr.husi.bg.SHIZUKU_PACKAGE
import fr.husi.bg.ShizukuAvailability
import fr.husi.bg.ShizukuState
import fr.husi.bg.hotspot.HotspotPhase
import fr.husi.bg.hotspot.HotspotSharing
import fr.husi.bg.hotspot.HotspotSharingConnection
import fr.husi.bg.hotspot.HotspotStatus
import fr.husi.bg.hotspot.message
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.SwitchPreference
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.resources.Res
import fr.husi.resources.hotspot_about
import fr.husi.resources.hotspot_about_sum
import fr.husi.resources.hotspot_connect_first
import fr.husi.resources.hotspot_off
import fr.husi.resources.hotspot_old_android
import fr.husi.resources.hotspot_on
import fr.husi.resources.hotspot_sharing
import fr.husi.resources.hotspot_shizuku
import fr.husi.resources.hotspot_shizuku_ask
import fr.husi.resources.hotspot_shizuku_install
import fr.husi.resources.hotspot_shizuku_ready
import fr.husi.resources.hotspot_shizuku_start
import fr.husi.resources.hotspot_shizuku_update
import fr.husi.resources.hotspot_starting
import fr.husi.resources.hotspot_stopping
import fr.husi.resources.info
import fr.husi.resources.security
import fr.husi.resources.wifi
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private const val SHIZUKU_WEBSITE = "https://shizuku.rikka.app/"

internal fun LazyListScope.hotspotSettings() {
    preferenceGroup {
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

    val context = LocalContext.current
    val connection = remember(context) { HotspotSharingConnection(context.applicationContext) }
    LifecycleStartEffect(connection) {
        connection.connect()
        onStopOrDispose { connection.disconnect() }
    }
    val status by connection.status.collectAsStateWithLifecycle()
    val service by BackendState.status.collectAsStateWithLifecycle()
    val shizuku by ShizukuState.availability.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        ShizukuState.refresh()
        onPauseOrDispose {}
    }

    val current = status ?: HotspotStatus()
    val isSharing = current.phase == HotspotPhase.On || current.phase == HotspotPhase.Starting
    val canStart = service.state.connected && shizuku == ShizukuAvailability.Granted

    SwitchPreference(
        value = isSharing,
        onValueChange = connection::setSharing,
        title = { Text(stringResource(Res.string.hotspot_sharing)) },
        enabled = status != null && current.phase != HotspotPhase.Stopping && (isSharing || canStart),
        icon = { MaskedIcon(Res.drawable.wifi, color = IconMaskColors.IconLightBlue) },
        summary = { Text(hotspotSummary(current, service.state.connected)) },
    )
    ShizukuPreference(shizuku)
    Preference(
        title = { Text(stringResource(Res.string.hotspot_about)) },
        icon = { MaskedIcon(Res.drawable.info, color = IconMaskColors.IconWarmGray) },
        summary = { Text(stringResource(Res.string.hotspot_about_sum)) },
    )
}

@Composable
private fun hotspotSummary(status: HotspotStatus, isConnected: Boolean): String {
    val state = when (status.phase) {
        HotspotPhase.Off -> if (isConnected) Res.string.hotspot_off else Res.string.hotspot_connect_first
        HotspotPhase.Starting -> Res.string.hotspot_starting
        HotspotPhase.On -> Res.string.hotspot_on
        HotspotPhase.Stopping -> Res.string.hotspot_stopping
    }
    return listOfNotNull(
        stringResource(status.problem?.message ?: state),
        status.detail?.takeIf { status.problem != null },
    ).joinToString("\n")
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
