package fr.husi.bg.hotspot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.bg.BackendState
import fr.husi.bg.ShizukuAvailability
import fr.husi.bg.ShizukuState

/** Everything a screen needs to show hotspot sharing and to turn it on and off. */
@Immutable
data class HotspotControl(
    val status: HotspotStatus,
    /** False until the service process has told its status. */
    val isKnown: Boolean,
    val isQanatConnected: Boolean,
    val shizuku: ShizukuAvailability,
    /** Whether a computer is at the other end of the USB cable. */
    val isUsbConnected: Boolean,
    val setSharing: (SharingMethod, Boolean) -> Unit,
) {
    fun isSharing(method: SharingMethod): Boolean = status[method].isActive

    fun canStart(method: SharingMethod): Boolean =
        isKnown && status[method] == HotspotPhase.Off &&
                isQanatConnected && shizuku == ShizukuAvailability.Granted &&
                (method != SharingMethod.Usb || isUsbConnected)
}

@Composable
fun rememberHotspotControl(): HotspotControl {
    val context = LocalContext.current
    val connection = remember(context) { HotspotSharingConnection(context.applicationContext) }
    LifecycleStartEffect(connection) {
        connection.connect()
        onStopOrDispose { connection.disconnect() }
    }
    LifecycleResumeEffect(Unit) {
        ShizukuState.refresh()
        onPauseOrDispose {}
    }
    val status by connection.status.collectAsStateWithLifecycle()
    val service by BackendState.status.collectAsStateWithLifecycle()
    val isUsbConnected by remember(context) { context.applicationContext.usbConnections() }
        .collectAsStateWithLifecycle(initialValue = false)
    val shizuku by ShizukuState.availability.collectAsStateWithLifecycle()
    return HotspotControl(
        status = status ?: HotspotStatus(),
        isKnown = status != null,
        isQanatConnected = service.state.connected,
        shizuku = shizuku,
        isUsbConnected = isUsbConnected,
        setSharing = connection::setSharing,
    )
}
