package com.babycry.app.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils

/**
 * The sentinel core: 4-stop radial orb, two rings, glow and three pulse ripples.
 * One animation clock drives all motion; reduced-motion freezes it to a static frame.
 */
class SentinelCoreView(ctx: Context) : View(ctx) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val argb = ArgbEvaluator()
    private var state = SentinelState.STANDBY
    private var reducedMotion = false
    private var windowVisible = true
    private var colors = CorePalette.forState(SentinelState.STANDBY)
    private var colorAnimator: ValueAnimator? = null
    private var frameAnimator: ValueAnimator? = null
    private var stateChangedAt = SystemClock.uptimeMillis()

    init {
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = dp(150f).toInt()
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val wSize = MeasureSpec.getSize(widthMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val hSize = MeasureSpec.getSize(heightMeasureSpec)
        val w = if (wMode == MeasureSpec.UNSPECIFIED) desired else minOf(wSize, desired)
        val h = if (hMode == MeasureSpec.UNSPECIFIED) desired else minOf(hSize, desired)
        val size = minOf(w, h).coerceAtLeast(1)
        setMeasuredDimension(size, size)
    }

    fun setState(s: SentinelState, animate: Boolean = true) {
        val target = CorePalette.forState(s)
        if (s == state && colors.contentEquals(target)) return
        val from = colors.copyOf()
        state = s
        stateChangedAt = SystemClock.uptimeMillis()
        colorAnimator?.cancel()
        colorAnimator = null
        if (!animate || reducedMotion) {
            colors = target
        } else {
            colorAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 300L
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { anim ->
                    val f = anim.animatedValue as Float
                    colors = IntArray(4) { i -> argb.evaluate(f, from[i], target[i]) as Int }
                    invalidate()
                }
                start()
            }
        }
        invalidate()
    }

    fun setReducedMotion(reduced: Boolean) {
        if (reducedMotion == reduced) return
        reducedMotion = reduced
        if (reduced) {
            colorAnimator?.cancel()
            colorAnimator = null
            colors = CorePalette.forState(state)
            stopFrameAnimator()
        } else {
            startFrameAnimator()
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (windowVisible && !reducedMotion) startFrameAnimator()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == VISIBLE
        if (windowVisible) {
            if (!reducedMotion) startFrameAnimator()
        } else {
            stopFrameAnimator()
        }
    }

    override fun onDetachedFromWindow() {
        stopFrameAnimator()
        colorAnimator?.cancel()
        colorAnimator = null
        super.onDetachedFromWindow()
    }

    private fun startFrameAnimator() {
        if (reducedMotion || !windowVisible || frameAnimator?.isRunning == true) return
        frameAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { invalidate() }
            start()
        }
    }

    private fun stopFrameAnimator() {
        frameAnimator?.cancel()
        frameAnimator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        val half = minOf(w, h) / 2f
        // Base radius keeps the outer dashed ring at 0.96 * half so everything fits.
        val r = half * 0.75f
        val orbR = r * 0.72f
        val innerR = r * 1.12f
        val outerR = r * 1.28f
        val now = SystemClock.uptimeMillis()

        // 1) glow (no setShadowLayer: stays on hardware layer)
        val glowAlpha = when (state) {
            SentinelState.STANDBY -> 0.35f
            SentinelState.LISTENING -> 0.45f
            SentinelState.ALERT -> 0.55f
        }
        val glowScale = when (state) {
            SentinelState.STANDBY -> 1.20f
            SentinelState.LISTENING -> 1.35f
            SentinelState.ALERT -> 1.50f
        }
        val glowR = (r * glowScale).coerceAtLeast(1f)
        val glowColor = ColorUtils.setAlphaComponent(colors[1], (glowAlpha * 255f).toInt())
        glowPaint.alpha = 255
        glowPaint.style = Paint.Style.FILL
        glowPaint.shader = RadialGradient(
            cx, cy, glowR,
            intArrayOf(glowColor, Color.TRANSPARENT),
            floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowR, glowPaint)
        glowPaint.shader = null

        // 2) pulse ripples (behind the rings/orb, matching the design)
        if (!reducedMotion) {
            val periodMs = when (state) {
                SentinelState.STANDBY -> 4200L
                SentinelState.LISTENING -> 2400L
                SentinelState.ALERT -> 900L
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1.2f)
            paint.pathEffect = null
            val basePhase = (now % periodMs).toFloat() / periodMs.toFloat()
            for (k in 0..2) {
                val p = (basePhase + k / 3f) % 1f
                val radius = orbR + (outerR - orbR) * p
                val alpha = (0.70f * (1f - p)).coerceIn(0f, 1f)
                paint.color = ColorUtils.setAlphaComponent(colors[1], (alpha * 255f).toInt())
                canvas.drawCircle(cx, cy, radius, paint)
            }
        }

        // 3) solid inner ring
        paint.style = Paint.Style.STROKE
        paint.pathEffect = null
        paint.strokeWidth = dp(1.2f)
        paint.color = when (state) {
            SentinelState.STANDBY -> Color.argb(64, 120, 150, 200)
            SentinelState.LISTENING -> ColorUtils.setAlphaComponent(colors[1], 77)
            SentinelState.ALERT -> ColorUtils.setAlphaComponent(colors[1], 90)
        }
        canvas.drawCircle(cx, cy, innerR, paint)

        // 4) dashed outer ring with state-dependent speed / direction
        val periodMs = when (state) {
            SentinelState.STANDBY -> 26000L
            SentinelState.LISTENING -> 14000L
            SentinelState.ALERT -> 3200L
        }
        val direction = if (state == SentinelState.STANDBY) -1f else 1f
        val rotation = if (reducedMotion) 0f else {
            val elapsed = ((now - stateChangedAt) % periodMs).toFloat() / periodMs.toFloat()
            elapsed * 360f * direction
        }
        paint.strokeWidth = dp(1.5f)
        paint.pathEffect = DashPathEffect(floatArrayOf(dp(3f), dp(4.5f)), 0f)
        paint.color = when (state) {
            SentinelState.STANDBY -> Color.argb(64, 120, 150, 200)
            SentinelState.LISTENING -> ColorUtils.setAlphaComponent(colors[1], 115)
            SentinelState.ALERT -> ColorUtils.setAlphaComponent(colors[1], 166)
        }
        canvas.save()
        canvas.rotate(rotation, cx, cy)
        canvas.drawCircle(cx, cy, outerR, paint)
        canvas.restore()
        paint.pathEffect = null

        // 5) 4-stop radial core orb, highlight center at 38% / 32%
        val ocx = cx - orbR * 0.12f
        val ocy = cy - orbR * 0.12f
        paint.style = Paint.Style.FILL
        paint.pathEffect = null
        paint.alpha = 255
        paint.shader = RadialGradient(
            ocx, ocy, r,
            colors,
            floatArrayOf(0f, 0.35f, 0.70f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, orbR, paint)
        paint.shader = null
        paint.alpha = 255
    }
}
