package com.babycry.app

// Front-end constants. Ported verbatim from src/babycry/config.py so the
// Kotlin detector is arithmetically equivalent to the accepted Python prototype.
object Feat {
    const val SR = 16000
    const val N_FFT = 512
    const val HOP = 160
    const val N_MELS = 64
    const val FMIN = 50.0
    const val FMAX = 7600.0
    const val WIN_FRAMES = 100
    const val LOG_EPS = 1e-6f
}

data class DetectorConfig(
    val threshold: Double = 0.80,
    val notifyThreshold: Double = 0.80,
    val minDurationS: Double = 3.0,
    val cooldownS: Double = 5.0,
    val endSilenceS: Double = 2.0,
    val dropGraceS: Double = 0.6,
    val scoreHopS: Double = 0.5,
    val energyGateDb: Double = -55.0,
    val mergeWithinCooldown: Boolean = true,
    val maxEventS: Double = 300.0
)

// Mirrors the Python Event in detector.py. No cause/intent field exists.
class CryEvent(
    val startS: Double,
    var endS: Double,
    val scores: MutableList<Double> = mutableListOf(),
    val dbs: MutableList<Double> = mutableListOf(),
    var reopened: Int = 0
) {
    val durationS: Double
        get() = maxOf(0.0, endS - startS)

    val meanConfidence: Double
        get() = if (scores.isEmpty()) 0.0 else scores.sum() / scores.size

    val peakConfidence: Double
        get() = scores.maxOrNull() ?: 0.0

    val peakIntensityDb: Double?
        get() = dbs.maxOrNull()

    val meanIntensityDb: Double?
        get() = if (dbs.isEmpty()) null else dbs.sum() / dbs.size

    val mergedSegments: Int
        get() = reopened + 1
}
