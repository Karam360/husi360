package fr.husi.bg.hotspot

import kotlin.test.Test
import kotlin.test.assertEquals

class HotspotStatusTest {

    @Test
    fun `everything is off at first`() {
        val status = HotspotStatus()
        for (method in SharingMethod.entries) assertEquals(HotspotPhase.Off, status[method])
        assertEquals(emptySet(), status.activeMethods)
    }

    @Test
    fun `one method changes without the other`() {
        val status = HotspotStatus()
            .with(HotspotPhase.On, SharingMethod.Hotspot)
            .with(HotspotPhase.Starting, SharingMethod.Usb)
        assertEquals(HotspotPhase.On, status[SharingMethod.Hotspot])
        assertEquals(HotspotPhase.Starting, status[SharingMethod.Usb])
    }

    @Test
    fun `a method that is stopping no longer counts as active`() {
        val status = HotspotStatus()
            .with(HotspotPhase.On, SharingMethod.Hotspot, SharingMethod.Usb)
            .with(HotspotPhase.Stopping, SharingMethod.Usb)
        assertEquals(setOf(SharingMethod.Hotspot), status.activeMethods)
    }
}
