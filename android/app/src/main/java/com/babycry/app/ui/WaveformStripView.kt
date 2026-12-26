package com.babycry.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import com.babycry.app.R
import com.babycry.app.Ui
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** One Canvas view draws all 28 waveform bars (single digitizer, no 28-view hierarchy). */
class WaveformStripView(ctx: Context) : View(ctx) {

    private val bars = 28
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val phases = FloatArray(bars)
    private var state = SentinelState.STANDBY
    private var reducedMotion = false
    private var windowVisible = true
    private var shader: Shader? = null
    private var animator: ValueAnimator? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        setWillNotDraw(false)
        setPhaseSeed(0L)
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    fun setPhaseSeed(seed: Long = 0L) {
        var x = seed xor 0x9E3779B97F4A7C15uL.toLong()
        for (i in 0 until bars) {
            x = x * 6364136223846793005L + 1442695040888963407L
            val u = ((x ushr 33).toInt() and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
            phases[i] = u * 2f * PI.toFloat()
        }
        invalidate()
    }

    fun setState(s: SentinelState) {
        if (state == s) return
        state = s
        rebuildShader()
        invalidate()
    }

    fun setReducedMotion(reduced: Boolean) {
        if (reducedMotion == reduced) return
        reducedMotion = reduced
        if (reduced) stopAnimator() else startAnimator()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredW = dp(280f).toInt()
        val desiredH = dp(48f).toInt()
        setMeasuredDimension(
            resolveSize(desiredW, widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShader()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (windowVisible && !reducedMotion) startAnimator()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == VISIBLE
        if (windowVisible) {
            if (!reducedMotion) startAnimator()
        } else {
            stopAnimator()
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimator()
        super.onDetachedFromWindow()
    }

    private fun startAnimator() {
        if (reducedMotion || !windowVisible || animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 90L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { invalidate() }
            start()
        }
    }

    private fun stopAnimator() {
        animator?.cancel()
        animator = null
    }

    private fun rebuildShader() {
        if (height <= 0) {
            shader = null
            return
        }
        val top = when (state) {
            SentinelState.STANDBY -> 0xFF4C74AA.toInt()
            SentinelState.LISTENING -> Ui.color(context, R.color.baby_primary)
            SentinelState.ALERT -> Ui.color(context, R.color.baby_attention)
        }
        val bottom = ColorUtils.setAlphaComponent(top, 64)
        shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(top, bottom), null, Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val gap = dp(2f)
        val slot = w / bars.toFloat()
        val barW = max(1f, slot - gap)
        val totalW = bars * barW + (bars - 1) * gap
        val startX = (w - totalW) / 2f
        val radius = min(dp(4f), min(barW, h) / 2f)
        val t = SystemClock.uptimeMillis() / 260f
        paint.shader = shader
        if (shader == null) {
            paint.color = when (state) {
                SentinelState.STANDBY -> 0xFF4C74AA.toInt()
                SentinelState.LISTENING -> Ui.color(context, R.color.baby_primary)
                SentinelState.ALERT -> Ui.color(context, R.color.baby_attention)
            }
        }
        for (i in 0 until bars) {
            val frac = SentinelMath.waveHeight(state, t, i, reducedMotion, phases[i])
            val barH = max(1f, frac * h)
            val left = startX + i * (barW + gap)
            val right = left + barW
            val top = h - barH
            canvas.drawRoundRect(left, top, right, h, radius, radius, paint)
        }
        paint.shader = null
    }
}
