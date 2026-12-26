package com.babycry.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import com.babycry.app.R
import com.babycry.app.Ui

/**
 * Three-layer deep-space backdrop: static gradient (View background), cached grid bitmap,
 * and a slow 7s scan band. Reduced-motion hides the scan band but keeps the grid.
 */
class BackdropView(ctx: Context) : View(ctx) {

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Ui.color(ctx, R.color.baby_grid)
    }
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var gridBitmap: Bitmap? = null
    private var animator: ValueAnimator? = null
    private var bandY = -1f
    private var reducedMotion = false
    private var windowVisible = true

    init {
        setBackgroundResource(R.drawable.bg_sentinel_backdrop)
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    fun setReducedMotion(reduced: Boolean) {
        if (reducedMotion == reduced) return
        reducedMotion = reduced
        if (reduced) {
            stopAnimator()
            bandY = -1f
        } else {
            startAnimator()
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGrid(w, h)
        if (!reducedMotion && w > 0 && h > 0) startAnimator()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (windowVisible && !reducedMotion && width > 0 && height > 0) startAnimator()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == VISIBLE
        if (windowVisible) {
            if (!reducedMotion && width > 0 && height > 0) startAnimator()
        } else {
            stopAnimator()
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimator()
        super.onDetachedFromWindow()
    }

    private fun rebuildGrid(w: Int, h: Int) {
        gridBitmap?.recycle()
        gridBitmap = null
        if (w <= 0 || h <= 0) return
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val step = dp(40f)
        var x = step
        while (x < w) {
            c.drawLine(x, 0f, x, h.toFloat(), gridPaint)
            x += step
        }
        var y = step
        while (y < h) {
            c.drawLine(0f, y, w.toFloat(), y, gridPaint)
            y += step
        }
        gridBitmap = bmp
    }

    private fun startAnimator() {
        if (reducedMotion || !windowVisible || width <= 0 || height <= 0) return
        if (animator?.isRunning == true) return
        val h = height.toFloat()
        val bandH = dp(120f)
        animator = ValueAnimator.ofFloat(-bandH, h).apply {
            duration = 7000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                bandY = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopAnimator() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        gridBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }

        if (reducedMotion) return
        val bandH = dp(120f)
        if (bandY < -bandH) bandY = -bandH
        val primary = Ui.color(context, R.color.baby_primary)
        bandPaint.shader = LinearGradient(
            0f, bandY, 0f, bandY + bandH,
            intArrayOf(
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(primary, 0x0B),
                ColorUtils.setAlphaComponent(primary, 0x14)
            ),
            floatArrayOf(0f, 0.60f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, bandY, w, bandY + bandH, bandPaint)
        bandPaint.shader = null
    }
}
