package fr.husi.bg.hotspot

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

    /** The hotspot came up, but Android sent its devices somewhere else. */
    NotRouted,
    HotspotTurnedOff,

    /** Shizuku is gone. Devices still go through Qanat, but only the user can turn the hotspot off. */
    ShizukuStopped,

    /** Sharing ended and Qanat could not turn the hotspot off, so its devices bypass Qanat. */
    HotspotLeftOn,
    Unknown,
}

data class HotspotStatus(
    val phase: HotspotPhase = HotspotPhase.Off,
    val problem: HotspotProblem? = null,
    /** Technical text for a report; not translated. */
    val detail: String? = null,
)
