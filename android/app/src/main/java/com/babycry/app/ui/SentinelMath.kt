package com.babycry.app.ui

import kotlin.math.sin

/** Fixed four-stop palettes for the radial sentinel core (inspection/light theme shared). */
object CorePalette {
    private val STANDBY = intArrayOf(
        0xFF5C83B8.toInt(), 0xFF3B6FB5.toInt(), 0xFF1E3A63.toInt(), 0xFF122544.toInt()
    )
    private val LISTENING = intArrayOf(
        0xFF6FD8E8.toInt(), 0xFF2DD4E8.toInt(), 0xFF12707F.toInt(), 0xFF0A3A46.toInt()
    )
    private val ALERT = intArrayOf(
        0xFFFF8CA3.toInt(), 0xFFFF4D6D.toInt(), 0xFF8A1230.toInt(), 0xFF4A0C1A.toInt()
    )

    fun forState(state: SentinelState): IntArray = when (state) {
        SentinelState.STANDBY -> STANDBY.copyOf()
        SentinelState.LISTENING -> LISTENING.copyOf()
        SentinelState.ALERT -> ALERT.copyOf()
    }
}

data class BarData(
    val heights: FloatArray,
    val max: Int,
    val isEmpty: Boolean,
    val total: Int
)

/** Pure math helpers for the v3 sentinel UI. No android.* dependencies. */
object SentinelMath {
    const val AMP_STANDBY = 0.35f
    const val AMP_LISTENING = 0.80f
    const val AMP_ALERT = 0.95f

    fun amp(state: SentinelState): Float = when (state) {
        SentinelState.STANDBY -> AMP_STANDBY
        SentinelState.LISTENING -> AMP_LISTENING
        SentinelState.ALERT -> AMP_ALERT
    }

    /**
     * [t] is elapsed time / 260. [phase] lets the view add a deterministic
     * per-bar pseudo-random offset without changing the pure formula.
     */
    fun waveHeight(
        state: SentinelState,
        t: Float,
        i: Int,
        reduced: Boolean,
        phase: Float = 0f
    ): Float {
        if (reduced) return (0.30f + (i % 7) * 0.08f).coerceIn(0f, 1f)
        val raw = 0.18f + (0.5f + 0.5f * sin(t + phase + i * 0.4f)) * amp(state)
        return raw.coerceIn(0f, 1f)
    }

    fun gaugePercent(score: Float): Float = (score.coerceIn(0f, 1f) * 100f)

    /** Maps the measured dB range [-80, 0] to a gauge fill in [0, 1]. */
    fun dbFill(db: Float): Float = ((db + 80f) / 80f).coerceIn(0f, 1f)

    /**
     * A source pill is required for manual records, and also when a detector
     * event has parent-backfilled causes (causes are always manual records).
     */
    fun showsSourcePill(source: String, causes: List<String>): Boolean =
        source == "manual" || causes.isNotEmpty()

    /**
     * 24 hourly buckets normalized to [0, 1]. [BarData.max] is never zero
     * (it falls back to 1) so empty data never divides by zero.
     */
    fun bars(byHour: Map<Int, Int>): BarData {
        val raw = IntArray(24) { hour ->
            (byHour[hour] ?: 0).coerceAtLeast(0)
        }
        val rawMax = raw.maxOrNull() ?: 0
        val divisor = rawMax.coerceAtLeast(1)
        val heights = FloatArray(24) { i -> raw[i].toFloat() / divisor.toFloat() }
        return BarData(
            heights = heights,
            max = divisor,
            isEmpty = rawMax == 0,
            total = raw.sum()
        )
    }

    fun barHeights(byHour: Map<Int, Int>): FloatArray = bars(byHour).heights
}
