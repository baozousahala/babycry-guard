package com.babycry.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Offline fidelity / sanity checks that run on the JVM (no Android, no native).
 * The expected values below were produced by the accepted Python prototype
 * (src/babycry/features.py) on the exact same synthetic input, so a pass means the
 * Kotlin log-mel front end is arithmetically equivalent to the Python one.
 */
class MelDetectorTest {

    @Test
    fun windowAndFilterbankShape() {
        assertEquals(512, Mel.window.size)
        assertEquals(0.0f, Mel.window[0], 1e-6f)
        assertEquals(64, Mel.fb.size)
        assertEquals(257, Mel.fb[0].size)
    }

    @Test
    fun filterbankMatchesPython() {
        var sum = 0.0
        for (row in Mel.fb) for (v in row) sum += v
        // Python reference: sum(fb) == 237.000002243
        assertEquals(237.000002243, sum, 1e-3)
    }

    @Test
    fun logMelFrameMatchesPython() {
        val frame = FloatArray(512) { i -> (sin(2.0 * PI * 440.0 * i / 16000.0) * 0.5).toFloat() }
        val mel = Mel.logMelFrame(frame)
        // Python reference: sum of 64 mel bins == -722.279914383
        var sum = 0.0
        for (v in mel) sum += v
        assertEquals(-722.279914383, sum, 1e-2)
        // Spot-check the first bins against Python.
        assertEquals(-12.275088310f, mel[0], 1e-3f)
        assertEquals(-11.571959496f, mel[1], 1e-3f)
        assertEquals(-10.862204552f, mel[2], 1e-3f)
        assertEquals(-10.134529114f, mel[3], 1e-3f)
    }

    @Test
    fun detectorEmitsEvent() {
        val det = EventDetector(DetectorConfig()) // threshold 0.8, min 3s, cooldown 5s
        // 9 above-threshold decisions spanning 0.0..4.0 s (0.5 s hop).
        for (k in 0..8) det.push(k * 0.5, 0.9, -20.0)
        // 8 below-threshold decisions to close the event (2.0 s end-silence).
        for (k in 9..16) det.push(k * 0.5, 0.1, -20.0)
        val events = det.finish()
        assertEquals(1, events.size)
        val ms = events[0].durationS * 1000
        assertTrue("duration=$ms", ms in 4000.0..5000.0)
    }
}
