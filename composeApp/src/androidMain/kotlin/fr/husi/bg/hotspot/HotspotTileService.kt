package fr.husi.bg.hotspot

import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import fr.husi.bg.BackendState
import fr.husi.bg.openAndCollapse
import fr.husi.lib.R
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.hotspot_connect_first
import fr.husi.resources.tile_off
import fr.husi.resources.tile_on
import fr.husi.resources.tile_turning_off
import fr.husi.resources.tile_turning_on
import fr.husi.ui.MainActivityIntents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Turns hotspot sharing on and off. Runs next to [HotspotSharing], in the service process. */
class HotspotTileService : TileService() {

    private val scope = CoroutineScope(Dispatchers.Main.immediate)

    private var listenJob: Job? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ContextCompat.getContextForLanguage(newBase))
    }

    override fun onStartListening() {
        super.onStartListening()
        listenJob?.cancel()
        listenJob = scope.launch {
            combine(HotspotSharing.status, BackendState.status) { sharing, service ->
                sharing[SharingMethod.Hotspot] to service.state.connected
            }.collect { [phase, isConnected] -> show(phase, isConnected) }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        if (isLocked) unlockAndRun(::toggle) else toggle()
    }

    private suspend fun show(phase: HotspotPhase, isConnected: Boolean) {
        val detail = resolveRepository().getString(
            when (phase) {
                HotspotPhase.Off -> if (isConnected) Res.string.tile_off else Res.string.hotspot_connect_first
                HotspotPhase.Starting -> Res.string.tile_turning_on
                HotspotPhase.On -> Res.string.tile_on
                HotspotPhase.Stopping -> Res.string.tile_turning_off
            },
        )
        val tile = qsTile ?: return
        tile.label = getString(R.string.hotspot_tile_title)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = detail
        tile.state = when (phase) {
            HotspotPhase.Off -> Tile.STATE_INACTIVE
            HotspotPhase.Starting, HotspotPhase.On -> Tile.STATE_ACTIVE
            HotspotPhase.Stopping -> Tile.STATE_UNAVAILABLE
        }
        tile.updateTile()
    }

    private fun toggle() {
        when (HotspotSharing.status.value[SharingMethod.Hotspot]) {
            HotspotPhase.Starting, HotspotPhase.On -> HotspotSharing.stop(SharingMethod.Hotspot)
            HotspotPhase.Stopping -> Unit
            HotspotPhase.Off ->
                if (BackendState.status.value.state.connected) {
                    start()
                } else {
                    openAndCollapse(MainActivityIntents.home(this))
                }
        }
    }

    /** What went wrong, like Shizuku not running, needs more room than a tile has. */
    private fun start() {
        HotspotSharing.start(SharingMethod.Hotspot)
        scope.launch {
            val outcome = HotspotSharing.status.first {
                it[SharingMethod.Hotspot] == HotspotPhase.On || it[SharingMethod.Hotspot] == HotspotPhase.Off
            }
            if (outcome[SharingMethod.Hotspot] == HotspotPhase.Off && outcome.problem != null) {
                openAndCollapse(MainActivityIntents.hotspotPage(this@HotspotTileService))
            }
        }
    }
}
