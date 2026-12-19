package com.babycry.app

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.sin

/**
 * Deterministic log-mel front end, a direct port of src/babycry/features.py and
 * the StreamScorer in src/babycry/pipeline.py. Kept dependency-free and explicit
 * so the arithmetic matches the accepted Python prototype.
 *
 * Conventions: mono 16 kHz, periodic Hann, n_fft=512, hop=160, center=False
 * framing, 64 HTK mel bands 50..7600 Hz with unit-peak triangular filters,
 * natural log with eps=1e-6. CMVN is applied inside the ONNX graph, not here.
 */
object Mel {
    private val N_FFT = Feat.N_FFT
    private val HOP = Feat.HOP
    private val N_MELS = Feat.N_MELS
    private val N_FREQ = N_FFT / 2 + 1

    // Periodic Hann window: 0.5 - 0.5*cos(2*pi*k/N).
    val window: FloatArray = FloatArray(N_FFT) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / N_FFT)).toFloat()
    }

    // HTK-style triangular mel filterbank, unit peak (Slaney area norm NOT used).
    val fb: Array<FloatArray> = melFilterbank()

    private fun hzToMel(hz: Double): Double = 2595.0 * log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (Math.pow(10.0, mel / 2595.0) - 1.0)

    private fun melFilterbank(): Array<FloatArray> {
        val pts = DoubleArray(N_MELS + 2)
        val mLow = hzToMel(Feat.FMIN)
        val mHigh = hzToMel(Feat.FMAX)
        for (i in pts.indices) pts[i] = melToHz(mLow + (mHigh - mLow) * i / (N_MELS + 1))
        val bins = IntArray(pts.size) { k ->
            min(N_FREQ - 1, max(0, floor((N_FFT + 1) * pts[k] / Feat.SR).toInt()))
        }
        val out = Array(N_MELS) { FloatArray(N_FREQ) }
        for (i in 0 until N_MELS) {
            var lo = bins[i]
            var mid = bins[i + 1]
            var hi = bins[i + 2]
            if (mid <= lo) mid = lo + 1
            if (hi <= mid) hi = mid + 1
            hi = min(hi, N_FREQ - 1)
            for (k in lo until mid) out[i][k] = ((k - lo).toDouble() / max(mid - lo, 1)).toFloat()
            for (k in mid until hi) out[i][k] = ((hi - k).toDouble() / max(hi - mid, 1)).toFloat()
        }
        return out
    }

    // In-place iterative radix-2 complex FFT.
    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wRe = cos(ang); val wIm = sin(ang)
            val half = len shr 1
            var i = 0
            while (i < n) {
                var curRe = 1.0; var curIm = 0.0
                for (k in 0 until half) {
                    val a = i + k; val b = i + k + half
                    val vRe = re[b] * curRe - im[b] * curIm
                    val vIm = re[b] * curIm + im[b] * curRe
                    val uRe = re[a]; val uIm = im[a]
                    re[a] = uRe + vRe; im[a] = uIm + vIm
                    re[b] = uRe - vRe; im[b] = uIm - vIm
                    val nRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    private val reBuf = DoubleArray(N_FFT)
    private val imBuf = DoubleArray(N_FFT)
    private val powBuf = DoubleArray(N_FREQ)

    /** One 512-sample frame -> 64 natural-log mel energies. */
    fun logMelFrame(frame: FloatArray): FloatArray {
        for (i in 0 until N_FFT) {
            reBuf[i] = frame[i].toDouble() * window[i].toDouble()
            imBuf[i] = 0.0
        }
        fft(reBuf, imBuf)
        for (k in 0 until N_FREQ) powBuf[k] = reBuf[k] * reBuf[k] + imBuf[k] * imBuf[k]
        val out = FloatArray(N_MELS)
        for (m in 0 until N_MELS) {
            var s = 0.0
            val row = fb[m]
            for (k in 0 until N_FREQ) s += powBuf[k] * row[k]
            out[m] = ln(s + Feat.LOG_EPS).toFloat()
        }
        return out
    }
}

/** One model decision: 1.0 s window (100 x 64 log-mel) + window-level energy dB. */
data class ScoredWindow(val t: Double, val window: Array<FloatArray>, val db: Double)

/**
 * Streaming scorer, a direct port of StreamScorer in pipeline.py: turns a
 * sample stream into (t, 1s window, db) decisions every 0.5 s.
 */
class StreamScorer(private val scoreHopS: Double = 0.5) {
    private var buf = FloatArray(0)
    private var absStart = 0L
    private var framesEmitted = 0L
    private var nextWin = 0L
    private val stride = max(1, Math.round(scoreHopS * Feat.SR / Feat.HOP.toDouble()).toInt())
    private val pending = ArrayList<FloatArray>()
    private val pendingDb = ArrayList<Double>()

    fun push(samples: FloatArray): List<ScoredWindow> {
        if (samples.isNotEmpty()) {
            val nb = FloatArray(buf.size + samples.size)
            System.arraycopy(buf, 0, nb, 0, buf.size)
            System.arraycopy(samples, 0, nb, buf.size, samples.size)
            buf = nb
        }
        val availEnd = absStart + buf.size
        val nPossible = if (availEnd < Feat.N_FFT) 0L else 1 + (availEnd - Feat.N_FFT) / Feat.HOP
        val nNew = (nPossible - framesEmitted).toInt()
        if (nNew > 0) {
            val base = (framesEmitted * Feat.HOP - absStart).toInt()
            val frame = FloatArray(Feat.N_FFT)
            for (j in 0 until nNew) {
                val off = base + j * Feat.HOP
                System.arraycopy(buf, off, frame, 0, Feat.N_FFT)
                var sq = 0.0
                for (i in 0 until Feat.N_FFT) sq += frame[i].toDouble() * frame[i]
                val fdb = 10.0 * log10(sq / Feat.N_FFT + 1e-10)
                pending.add(Mel.logMelFrame(frame))
                pendingDb.add(fdb)
            }
            framesEmitted = nPossible
            val consumed = (framesEmitted * Feat.HOP - absStart).toInt()
            if (consumed > 0) {
                val nb = FloatArray(buf.size - consumed)
                System.arraycopy(buf, consumed, nb, 0, nb.size)
                buf = nb
                absStart += consumed
            }
        }
        val pendBase = framesEmitted - pending.size
        val out = ArrayList<ScoredWindow>()
        while (nextWin + Feat.WIN_FRAMES <= framesEmitted) {
            val off = (nextWin - pendBase).toInt()
            val win = Array(Feat.WIN_FRAMES) { r -> pending[off + r] }
            var acc = 0.0
            for (k in 0 until Feat.WIN_FRAMES) acc += Math.pow(10.0, pendingDb[off + k] / 10.0)
            val db = 10.0 * log10(acc / Feat.WIN_FRAMES + 1e-12)
            out.add(ScoredWindow(nextWin * Feat.HOP / Feat.SR.toDouble(), win, db))
            nextWin += stride
        }
        val keep = max(0, (nextWin - pendBase).toInt())
        if (keep > 0) {
            pending.subList(0, keep).clear()
            pendingDb.subList(0, keep).clear()
        }
        return out
    }
}


