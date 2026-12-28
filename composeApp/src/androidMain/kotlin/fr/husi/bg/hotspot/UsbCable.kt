package fr.husi.bg.hotspot

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import fr.husi.ktx.broadcastReceiver
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** `UsbManager.ACTION_USB_STATE`. Android keeps its last value for whoever asks later. */
private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
private const val EXTRA_CONNECTED = "connected"

private val Intent.isUsbConnected: Boolean
    get() = getBooleanExtra(EXTRA_CONNECTED, false)

/** Whether the USB cable leads to a computer, rather than to a charger or to nothing. */
internal fun Context.isUsbConnected(): Boolean =
    registerReceiver(null, IntentFilter(ACTION_USB_STATE))?.isUsbConnected ?: false

internal fun Context.usbConnections(): Flow<Boolean> = callbackFlow {
    val receiver = broadcastReceiver { _, intent -> val _ = trySend(intent.isUsbConnected) }
    val _ = ContextCompat.registerReceiver(
        this@usbConnections,
        receiver,
        IntentFilter(ACTION_USB_STATE),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    awaitClose { unregisterReceiver(receiver) }
}
