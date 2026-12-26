package com.babycry.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SentinelStateLogicTest {

    @Test
    fun notRunningIsAlwaysStandby() {
        assertEquals(SentinelState.STANDBY, SentinelStateLogic.from(false, "MONITORING", false))
        assertEquals(SentinelState.STANDBY, SentinelStateLogic.from(false, "CRY_ACTIVE", true))
    }

    @Test
    fun runningAndMonitoringIsListening() {
        assertEquals(SentinelState.LISTENING, SentinelStateLogic.from(true, "MONITORING", false))
        assertEquals(SentinelState.LISTENING, SentinelStateLogic.from(true, "CANDIDATE", false))
        assertEquals(SentinelState.LISTENING, SentinelStateLogic.from(true, null, false))
    }

    @Test
    fun runningAndCryActiveIsAlert() {
        assertEquals(SentinelState.ALERT, SentinelStateLogic.from(true, "CRY_ACTIVE", false))
    }

    @Test
    fun runningAndCryingFallbackIsAlert() {
        assertEquals(SentinelState.ALERT, SentinelStateLogic.from(true, "MONITORING", true))
    }
}
