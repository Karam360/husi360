package fr.husi.ui.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import fr.husi.Key
import fr.husi.bg.BackendState
import fr.husi.bg.VpnService
import fr.husi.compose.LinkPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceGroup
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.database.DataStore
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.block
import fr.husi.resources.cancel
import fr.husi.resources.qanat_battery
import fr.husi.resources.qanat_battery_hint
import fr.husi.resources.qanat_kill_switch
import fr.husi.resources.qanat_kill_switch_android
import fr.husi.resources.qanat_kill_switch_drop_sum
import fr.husi.resources.qanat_kill_switch_hint
import fr.husi.resources.qanat_open_settings
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
actual fun QanatSystemShortcuts() {
    val context = LocalContext.current
    var hint by remember { mutableStateOf<ShortcutHint?>(null) }
    PreferenceGroup {
        item("kill_switch", PreferenceType.SWITCH) { KillSwitchPreference() }
        item("kill_switch_android", PreferenceType.PREFERENCE) {
            LinkPreference(
                title = stringResource(Res.string.qanat_kill_switch_android),
                onClick = { hint = ShortcutHint.AndroidKillSwitch },
            )
        }
        item("battery", PreferenceType.PREFERENCE) {
            LinkPreference(
                title = stringResource(Res.string.qanat_battery),
                onClick = { hint = ShortcutHint.Battery },
            )
        }
    }

    val shown = hint ?: return
    AlertDialog(
        onDismissRequest = { hint = null },
        title = {
            Text(
                stringResource(
                    when (shown) {
                        ShortcutHint.AndroidKillSwitch -> Res.string.qanat_kill_switch_android
                        ShortcutHint.Battery -> Res.string.qanat_battery
                    },
                ),
            )
        },
        text = {
            Text(
                stringResource(
                    when (shown) {
                        ShortcutHint.AndroidKillSwitch -> Res.string.qanat_kill_switch_hint
                        ShortcutHint.Battery -> Res.string.qanat_battery_hint
                    },
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    hint = null
                    when (shown) {
                        ShortcutHint.AndroidKillSwitch -> context.openVpnSettings()
                        ShortcutHint.Battery -> context.openBatterySettings()
                    }
                },
            ) { Text(stringResource(Res.string.qanat_open_settings)) }
        },
        dismissButton = {
            TextButton(onClick = { hint = null }) { Text(stringResource(Res.string.cancel)) }
        },
    )
}

@Composable
private fun KillSwitchPreference() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isOn by DataStore.killSwitch.collectAsStateWithLifecycle()
    val serviceMode by DataStore.serviceMode.collectAsStateWithLifecycle()
    val isVpn = serviceMode == Key.MODE_VPN
    SwitchPreference(
        value = isOn && isVpn,
        onValueChange = { enabled -> scope.launch { context.setKillSwitch(enabled) } },
        title = { Text(stringResource(Res.string.qanat_kill_switch)) },
        enabled = isVpn,
        icon = { MaskedIcon(Res.drawable.block) },
        summary = { Text(stringResource(Res.string.qanat_kill_switch_drop_sum)) },
    )
}

private suspend fun Context.setKillSwitch(enabled: Boolean) {
    DataStore.killSwitch.set(enabled)
    if (!enabled) {
        if (DataStore.isInternetBlocked.get()) resolveRepository().stopService()
        return
    }
    // A running service learns here that Android should bring it back when its process ends.
    if (BackendState.status.value.state.connected) startService(Intent(this, VpnService::class.java))
}

private enum class ShortcutHint { AndroidKillSwitch, Battery }

private fun Context.openVpnSettings() {
    startFirst(Intent(Settings.ACTION_VPN_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
}

private fun Context.openBatterySettings() {
    startFirst(
        Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
    )
}

/** Starts the first intent the phone can handle; brands remove some settings screens. */
private fun Context.startFirst(vararg intents: Intent) {
    for (intent in intents) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (ignored: ActivityNotFoundException) {
            continue
        }
    }
}
