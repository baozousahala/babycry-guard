package com.babycry.app.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SentinelMathTest {

    @Test
    fun gaugePercentConvertsAndClamps() {
        assertEquals(91.0f, SentinelMath.gaugePercent(0.91f), 0.0001f)
        assertEquals(0.0f, SentinelMath.gaugePercent(-0.4f), 0.0001f)
        assertEquals(100.0f, SentinelMath.gaugePercent(1.4f), 0.0001f)
    }

    @Test
    fun dbFillUsesMinus80Floor() {
        assertEquals(0.0f, SentinelMath.dbFill(-80f), 0.0001f)
        assertEquals(0.5f, SentinelMath.dbFill(-40f), 0.0001f)
        assertEquals(1.0f, SentinelMath.dbFill(0f), 0.0001f)
        assertEquals(1.0f, SentinelMath.dbFill(3f), 0.0001f)
        // -77.9 is near the floor, not exactly 0: (−77.9 + 80) / 80 = 0.02625.
        assertEquals(0.02625f, SentinelMath.dbFill(-77.9f), 0.0002f)
    }

    @Test
    fun reducedWaveHeightIsFixedSequenceAndInRange() {
        val expected = floatArrayOf(0.30f, 0.38f, 0.46f, 0.54f, 0.62f, 0.70f, 0.78f)
        for (i in expected.indices) {
            assertEquals(expected[i], SentinelMath.waveHeight(SentinelState.ALERT, 12f, i, true), 0.0001f)
        }
    }

    @Test
    fun waveHeightStaysWithinZeroOne() {
        for (state in SentinelState.values()) {
            for (i in 0 until 28) {
                for (t in listOf(-100f, -1f, 0f, 0.7f, 2.3f, 99f)) {
                    val h = SentinelMath.waveHeight(state, t, i, false)
                    assertTrue("h=$h state=$state i=$i t=$t", h >= 0f && h <= 1f)
                }
            }
        }
    }

    @Test
    fun waveHeightAmplitudeDiffersByState() {
        val standby = SentinelMath.waveHeight(SentinelState.STANDBY, 0f, 0, false)
        val listening = SentinelMath.waveHeight(SentinelState.LISTENING, 0f, 0, false)
        val alert = SentinelMath.waveHeight(SentinelState.ALERT, 0f, 0, false)
        assertTrue(alert > listening)
        assertTrue(listening > standby)
    }

    @Test
    fun waveHeightPhaseIsDeterministic() {
        val a = SentinelMath.waveHeight(SentinelState.LISTENING, 1.2f, 3, false, phase = 0.4f)
        val b = SentinelMath.waveHeight(SentinelState.LISTENING, 1.2f, 3, false, phase = 0.4f)
        assertEquals(a, b, 0f)
    }

    @Test
    fun barsEmptyMapHas24ZerosAndSafeMax() {
        val result = SentinelMath.bars(emptyMap())
        assertEquals(24, result.heights.size)
        assertTrue(result.heights.all { it == 0f })
        assertEquals(1, result.max)
        assertTrue(result.isEmpty)
        assertEquals(0, result.total)
    }

    @Test
    fun barsNormalizesAndKeepsCounts() {
        val byHour = mapOf(3 to 2, 4 to 4, 23 to 1)
        val result = SentinelMath.bars(byHour)
        assertEquals(24, result.heights.size)
        assertEquals(0.5f, result.heights[3], 0.0001f)
        assertEquals(1f, result.heights[4], 0.0001f)
        assertEquals(0.25f, result.heights[23], 0.0001f)
        assertEquals(0f, result.heights[5], 0.0001f)
        assertEquals(4, result.max)
        assertFalse(result.isEmpty)
        assertEquals(7, result.total)
    }

    @Test
    fun barHeightsMatchesBarsResult() {
        val byHour = mapOf(0 to 1, 12 to 3)
        assertArrayEquals(SentinelMath.bars(byHour).heights, SentinelMath.barHeights(byHour), 0.0001f)
    }

    @Test
    fun barsIgnoreNegativeCounts() {
        val result = SentinelMath.bars(mapOf(2 to -5, 5 to 2))
        assertEquals(0f, result.heights[2], 0.0001f)
        assertEquals(1f, result.heights[5], 0.0001f)
        assertEquals(2, result.max)
        assertEquals(2, result.total)
    }

    @Test
    fun sourcePillRulesMatchManualProvenance() {
        assertFalse(SentinelMath.showsSourcePill("auto", emptyList()))
        assertTrue(SentinelMath.showsSourcePill("manual", emptyList()))
        assertTrue(SentinelMath.showsSourcePill("auto", listOf("饿了")))
        assertTrue(SentinelMath.showsSourcePill("manual", listOf("饿了")))
    }
}
