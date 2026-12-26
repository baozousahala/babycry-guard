package com.babycry.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CorePaletteTest {

    @Test
    fun standbyPaletteHasFourStopsAndSpecEndpoints() {
        val c = CorePalette.forState(SentinelState.STANDBY)
        assertEquals(4, c.size)
        assertEquals(0xFF5C83B8.toInt(), c.first())
        assertEquals(0xFF122544.toInt(), c.last())
    }

    @Test
    fun listeningPaletteHasFourStopsAndSpecEndpoints() {
        val c = CorePalette.forState(SentinelState.LISTENING)
        assertEquals(4, c.size)
        assertEquals(0xFF6FD8E8.toInt(), c.first())
        assertEquals(0xFF0A3A46.toInt(), c.last())
    }

    @Test
    fun alertPaletteHasFourStopsAndSpecEndpoints() {
        val c = CorePalette.forState(SentinelState.ALERT)
        assertEquals(4, c.size)
        assertEquals(0xFFFF8CA3.toInt(), c.first())
        assertEquals(0xFF4A0C1A.toInt(), c.last())
    }
}
