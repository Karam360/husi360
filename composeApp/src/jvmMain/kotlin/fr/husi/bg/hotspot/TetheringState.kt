package fr.husi.bg.hotspot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** `TetheringManager.TETHERING_*`. */
object TetheringType {
    const val WIFI = 0
    const val USB = 1
    const val BLUETOOTH = 2
    const val NCM = 4
    const val ETHERNET = 5

    private val USB_INTERFACE = Regex("(rndis|usb)\\d*")
    private val NCM_INTERFACE = Regex("ncm\\d*")
    private val ETHERNET_INTERFACE = Regex("eth\\d+")
    private val BLUETOOTH_INTERFACE = Regex("bt-pan\\d*")

    /**
     * Tells the type from the interface name, for tethering modules that report names only.
     * Hotspot interfaces are named differently by every vendor, so they are what is left.
     */
    fun ofInterface(name: String): Int = when {
        USB_INTERFACE.matches(name) -> USB
        NCM_INTERFACE.matches(name) -> NCM
        ETHERNET_INTERFACE.matches(name) -> ETHERNET
        BLUETOOTH_INTERFACE.matches(name) -> BLUETOOTH
        else -> WIFI
    }
}

/** What Android's tethering reports about itself. Networks are identified by their handle. */
data class TetheringState(
    val upstream: Long? = null,
    val tetheredTypes: Set<Int> = emptySet(),
) {
    fun isRunning(method: SharingMethod): Boolean = method.reportedTypes.any(tetheredTypes::contains)
}

enum class HotspotRoute(
    /** How long this may last while sharing before sharing ends. */
    val patience: Duration,
) {
    ThroughQanat(Duration.INFINITE),

    /** No device can be connected, so there is nothing to route. */
    NoHotspot(Duration.INFINITE),

    /** Tethered, but Android forwards nowhere. Nothing leaks, so there is time to recover. */
    Nowhere(60.seconds),

    /** Devices reach the internet without Qanat. */
    Elsewhere(2.seconds),
}

fun TetheringState.routeVia(sharedNetwork: Long): HotspotRoute = when {
    tetheredTypes.isEmpty() -> HotspotRoute.NoHotspot
    upstream == null -> HotspotRoute.Nowhere
    upstream == sharedNetwork -> HotspotRoute.ThroughQanat
    else -> HotspotRoute.Elsewhere
}
