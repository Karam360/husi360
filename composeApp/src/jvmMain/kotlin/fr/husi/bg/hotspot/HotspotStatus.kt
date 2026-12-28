package fr.husi.bg.hotspot

/** A way to share Qanat's connection that the user can turn on by itself. */
enum class SharingMethod(
    /** What Android is asked to start. */
    val type: Int,
    /** What Android may then report as running. */
    val reportedTypes: Set<Int>,
) {
    Hotspot(TetheringType.WIFI, setOf(TetheringType.WIFI)),
    Usb(TetheringType.USB, setOf(TetheringType.USB, TetheringType.NCM)),
}

enum class HotspotPhase { Off, Starting, On, Stopping }

/** Why sharing is not running, or, while it is [HotspotPhase.On], what the user should know. */
enum class HotspotProblem {
    /** Qanat has no connection to share. */
    NotConnected,
    ShizukuNotReady,
    ShizukuTooOld,

    /** This phone's Android has no way to route its hotspot through an app. */
    NotSupported,
    HotspotNotStarted,

    /** There is no computer at the other end of the USB cable. */
    UsbNotConnected,
    UsbNotStarted,

    /** The hotspot came up, but Android sent its devices somewhere else. */
    NotRouted,
    HotspotTurnedOff,
    UsbTurnedOff,

    /** Shizuku is gone. Devices still go through Qanat, but only the user can turn the hotspot off. */
    ShizukuStopped,

    /** Sharing ended and Qanat could not turn the hotspot off, so its devices bypass Qanat. */
    HotspotLeftOn,
    Unknown,
}

data class HotspotStatus(
    private val phases: Map<SharingMethod, HotspotPhase> = emptyMap(),
    val problem: HotspotProblem? = null,
    /** Technical text for a report; not translated. */
    val detail: String? = null,
) {
    operator fun get(method: SharingMethod): HotspotPhase = phases[method] ?: HotspotPhase.Off

    fun with(phase: HotspotPhase, vararg methods: SharingMethod) = copy(phases = phases + methods.associateWith { phase })

    /** The methods that are on, or on their way there. */
    val activeMethods: Set<SharingMethod>
        get() = SharingMethod.entries.filterTo(LinkedHashSet()) { get(it).isActive }
}

val HotspotPhase.isActive: Boolean
    get() = this == HotspotPhase.Starting || this == HotspotPhase.On
