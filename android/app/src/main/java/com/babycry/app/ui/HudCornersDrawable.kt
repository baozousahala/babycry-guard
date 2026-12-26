package com.babycry.app.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable

/**
 * Four L-shaped HUD corner brackets drawn as a View foreground.
 * Pure decoration: it never intercepts touches or contributes to accessibility.
 */
class HudCornersDrawable(
    private val color: Int,
    private val cornerPx: Float,
    private val strokePx: Float,
    private val insetPx: Float
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = this@HudCornersDrawable.color
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val left = b.left + insetPx
        val top = b.top + insetPx
        val right = b.right - insetPx
        val bottom = b.bottom - insetPx
        if (right <= left || bottom <= top) return
        val c = minOf(cornerPx, (right - left) / 2f, (bottom - top) / 2f)

        canvas.drawLine(left, top, left + c, top, paint)
        canvas.drawLine(left, top, left, top + c, paint)

        canvas.drawLine(right, top, right - c, top, paint)
        canvas.drawLine(right, top, right, top + c, paint)

        canvas.drawLine(left, bottom, left + c, bottom, paint)
        canvas.drawLine(left, bottom, left, bottom - c, paint)

        canvas.drawLine(right, bottom, right - c, bottom, paint)
        canvas.drawLine(right, bottom, right, bottom - c, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = -1
    override fun getIntrinsicHeight(): Int = -1
}
