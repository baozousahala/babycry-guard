package com.babycry.app

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.File
import java.nio.FloatBuffer

/**
 * Thin ONNX Runtime wrapper around the accepted 238 KB cry model.
 * The graph takes raw log-mel windows (B,1,100,64) and applies CMVN internally;
 * output is a single logit per window, converted to a cry probability here.
 */
class CryModel(context: Context) {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession

    init {
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(1)
            setInterOpNumThreads(1)
        }
        val f = File(context.filesDir, "model.onnx")
        context.assets.open("model.onnx").use { input ->
            f.outputStream().use { out -> input.copyTo(out) }
        }
        session = env.createSession(f.absolutePath, opts)
        opts.close()
    }

    /** windows: 100x64 log-mel -> probability in (0,1). */
    fun score(window: Array<FloatArray>): Float {
        val flat = FloatArray(Feat.WIN_FRAMES * Feat.N_MELS)
        for (r in 0 until Feat.WIN_FRAMES)
            System.arraycopy(window[r], 0, flat, r * Feat.N_MELS, Feat.N_MELS)
        val tensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(flat),
            longArrayOf(1, 1, Feat.WIN_FRAMES.toLong(), Feat.N_MELS.toLong())
        )
        val name = session.inputNames.first()
        val inputs = mapOf(name to tensor)
        val result = session.run(inputs)
        val out = (result.get(0) as OnnxTensor).floatBuffer.get(0)
        tensor.close()
        result.close()
        return (1.0 / (1.0 + Math.exp(-out.toDouble()))).toFloat()
    }

    fun close() {
        session.close()
    }
}
