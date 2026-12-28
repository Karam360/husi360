package fr.husi.ui.settings

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import fr.husi.bg.hotspot.HotspotTileService
import fr.husi.compose.IconMaskColors
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.material3.Text
import fr.husi.ktx.showToast
import fr.husi.lib.R
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.apps
import fr.husi.resources.tile_add_hotspot
import fr.husi.resources.tile_add_sum
import fr.husi.resources.tile_add_vpn
import fr.husi.resources.tile_already_added
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import fr.husi.bg.TileService as VpnTileService

internal enum class QuickSettingsTile(
    val service: Class<out TileService>,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    val title: StringResource,
) {
    Vpn(VpnTileService::class.java, R.string.tile_title, R.drawable.ic_service_active, Res.string.tile_add_vpn),
    Hotspot(
        HotspotTileService::class.java,
        R.string.hotspot_tile_title,
        R.drawable.ic_tile_hotspot,
        Res.string.tile_add_hotspot,
    ),
}

/** Has Android offer to add a tile, which it does since Android 13. */
internal fun PreferenceGroupScope.addTilePreference(tile: QuickSettingsTile) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    item("add_tile_${tile.name}", PreferenceType.PREFERENCE) { AddTilePreference(tile) }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AddTilePreference(tile: QuickSettingsTile) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Preference(
        title = { Text(stringResource(tile.title)) },
        icon = { MaskedIcon(Res.drawable.apps, color = IconMaskColors.IconCyan) },
        summary = { Text(stringResource(Res.string.tile_add_sum)) },
        onClick = {
            context.requestTile(tile) { result ->
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                    scope.launch {
                        showToast(resolveRepository().getString(Res.string.tile_already_added))
                    }
                }
            }
        },
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Context.requestTile(tile: QuickSettingsTile, onResult: (Int) -> Unit) {
    getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(this, tile.service),
        getString(tile.label),
        Icon.createWithResource(this, tile.icon),
        ContextCompat.getMainExecutor(this),
        onResult,
    )
}
