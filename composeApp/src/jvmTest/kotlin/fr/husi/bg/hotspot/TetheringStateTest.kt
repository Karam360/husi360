package fr.husi.bg.hotspot

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TetheringStateTest {

    private companion object {
        const val SHARED_NETWORK = 101L
        const val MOBILE_DATA = 100L
    }

    private val hotspotOn = setOf(TetheringType.WIFI)

    @Test
    fun `devices on the shared network go through Qanat`() {
        val state = TetheringState(upstream = SHARED_NETWORK, tetheredTypes = hotspotOn)
        assertEquals(HotspotRoute.ThroughQanat, state.routeVia(SHARED_NETWORK))
    }

    @Test
    fun `any other upstream bypasses Qanat`() {
        val state = TetheringState(upstream = MOBILE_DATA, tetheredTypes = hotspotOn)
        assertEquals(HotspotRoute.Elsewhere, state.routeVia(SHARED_NETWORK))
    }

    @Test
    fun `a hotspot without an upstream leads nowhere`() {
        val state = TetheringState(upstream = null, tetheredTypes = hotspotOn)
        assertEquals(HotspotRoute.Nowhere, state.routeVia(SHARED_NETWORK))
    }

    @Test
    fun `an upstream does not matter while nothing is tethered`() {
        val state = TetheringState(upstream = MOBILE_DATA, tetheredTypes = emptySet())
        assertEquals(HotspotRoute.NoHotspot, state.routeVia(SHARED_NETWORK))
    }

    @Test
    fun `a leak is tolerated for less time than a dead end`() {
        assertTrue(HotspotRoute.Elsewhere.patience < HotspotRoute.Nowhere.patience)
    }

    @Test
    fun `USB sharing runs over either kind of USB network`() {
        assertTrue(TetheringState(tetheredTypes = setOf(TetheringType.USB)).isRunning(SharingMethod.Usb))
        assertTrue(TetheringState(tetheredTypes = setOf(TetheringType.NCM)).isRunning(SharingMethod.Usb))
        assertFalse(TetheringState(tetheredTypes = hotspotOn).isRunning(SharingMethod.Usb))
    }

    @Test
    fun `interface names tell the tethering type`() {
        val typeByName = mapOf(
            "wlan1" to TetheringType.WIFI,
            "swlan0" to TetheringType.WIFI,
            "ap0" to TetheringType.WIFI,
            "softap0" to TetheringType.WIFI,
            "rndis0" to TetheringType.USB,
            "usb0" to TetheringType.USB,
            "ncm0" to TetheringType.NCM,
            "eth0" to TetheringType.ETHERNET,
            "bt-pan" to TetheringType.BLUETOOTH,
        )
        for ((key, value) in typeByName) {
            assertEquals(value, TetheringType.ofInterface(key), key)
        }
    }
}
