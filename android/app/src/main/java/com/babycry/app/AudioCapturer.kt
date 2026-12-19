package com.babycry.app

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/** Live microphone capture at 16 kHz mono PCM16, converted to float in [-1,1]. */
class AudioCapturer {
    private var rec: AudioRecord? = null
    @Volatile var running = false
        private set

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(
            Feat.SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val bufSize = maxOf(minBuf, Feat.SR / 4)
        val r = AudioRecord(
            MediaRecorder.AudioSource.MIC, Feat.SR,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize
        )
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            return false
        }
        rec = r
        running = true
        r.startRecording()
        return true
    }

    /** Blocking read into [out]; returns samples read (or -1 on error). */
    fun read(out: FloatArray): Int {
        val r = rec ?: return -1
        val tmp = ShortArray(out.size)
        val n = r.read(tmp, 0, tmp.size)
        if (n <= 0) return n
        for (i in 0 until n) out[i] = tmp[i] / 32768f
        return n
    }

    fun stop() {
        running = false
        rec?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        rec = null
    }
}
