package fr.husi.ui.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import fr.husi.resources.Res
import fr.husi.resources.cancel
import fr.husi.resources.qanat_battery
import fr.husi.resources.qanat_battery_hint
import fr.husi.resources.qanat_kill_switch
import fr.husi.resources.qanat_kill_switch_hint
import fr.husi.resources.qanat_open_settings
import org.jetbrains.compose.resources.stringResource

@Composable
actual fun QanatSystemShortcuts() {
    val context = LocalContext.current
    var hint by remember { mutableStateOf<ShortcutHint?>(null) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = { hint = ShortcutHint.KillSwitch },
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(Res.string.qanat_kill_switch)) }
        OutlinedButton(
            onClick = { hint = ShortcutHint.Battery },
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(Res.string.qanat_battery)) }
    }

    val shown = hint ?: return
    AlertDialog(
        onDismissRequest = { hint = null },
        title = {
            Text(
                stringResource(
                    when (shown) {
                        ShortcutHint.KillSwitch -> Res.string.qanat_kill_switch
                        ShortcutHint.Battery -> Res.string.qanat_battery
                    },
                ),
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(
                        when (shown) {
                            ShortcutHint.KillSwitch -> Res.string.qanat_kill_switch_hint
                            ShortcutHint.Battery -> Res.string.qanat_battery_hint
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    hint = null
                    when (shown) {
                        ShortcutHint.KillSwitch -> context.openVpnSettings()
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

private enum class ShortcutHint { KillSwitch, Battery }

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
