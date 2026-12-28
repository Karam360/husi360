package fr.husi.bg.hotspot

import fr.husi.resources.Res
import fr.husi.resources.hotspot_problem_left_on
import fr.husi.resources.hotspot_problem_not_connected
import fr.husi.resources.hotspot_problem_not_routed
import fr.husi.resources.hotspot_problem_not_started
import fr.husi.resources.hotspot_problem_not_supported
import fr.husi.resources.hotspot_problem_shizuku_not_ready
import fr.husi.resources.hotspot_problem_shizuku_stopped
import fr.husi.resources.hotspot_problem_shizuku_too_old
import fr.husi.resources.hotspot_problem_turned_off
import fr.husi.resources.hotspot_problem_unknown
import fr.husi.resources.hotspot_problem_usb_not_connected
import fr.husi.resources.hotspot_problem_usb_not_started
import fr.husi.resources.hotspot_problem_usb_turned_off
import org.jetbrains.compose.resources.StringResource

internal val HotspotProblem.message: StringResource
    get() = when (this) {
        HotspotProblem.NotConnected -> Res.string.hotspot_problem_not_connected
        HotspotProblem.ShizukuNotReady -> Res.string.hotspot_problem_shizuku_not_ready
        HotspotProblem.ShizukuTooOld -> Res.string.hotspot_problem_shizuku_too_old
        HotspotProblem.NotSupported -> Res.string.hotspot_problem_not_supported
        HotspotProblem.HotspotNotStarted -> Res.string.hotspot_problem_not_started
        HotspotProblem.UsbNotConnected -> Res.string.hotspot_problem_usb_not_connected
        HotspotProblem.UsbNotStarted -> Res.string.hotspot_problem_usb_not_started
        HotspotProblem.NotRouted -> Res.string.hotspot_problem_not_routed
        HotspotProblem.HotspotTurnedOff -> Res.string.hotspot_problem_turned_off
        HotspotProblem.UsbTurnedOff -> Res.string.hotspot_problem_usb_turned_off
        HotspotProblem.ShizukuStopped -> Res.string.hotspot_problem_shizuku_stopped
        HotspotProblem.HotspotLeftOn -> Res.string.hotspot_problem_left_on
        HotspotProblem.Unknown -> Res.string.hotspot_problem_unknown
    }
