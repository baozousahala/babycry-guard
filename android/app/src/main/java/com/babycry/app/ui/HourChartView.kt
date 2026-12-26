package com.babycry.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.ColorUtils
import com.babycry.app.R
import com.babycry.app.Ui
import java.util.Locale
import kotlin.math.max

/** 24-hour descriptive bar chart drawn directly on Canvas. */
class HourChartView(ctx: Context) : View(ctx) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Ui.color(ctx, R.color.baby_hairline)
        strokeWidth = resources.displayMetrics.density
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.color(ctx, R.color.baby_on_surface_faint)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, resources.displayMetrics)
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }

    private var data: BarData = SentinelMath.bars(emptyMap())
    private var currentHour = 0
    private var reduceMotion = false
    private val rect = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setWillNotDraw(false)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = Ui.dp(context, 100)
        setMeasuredDimension(
            resolveSize(Ui.dp(context, 280), widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec)
        )
    }

    fun setData(byHour: Map<Int, Int>, currentHour: Int, reduceMotion: Boolean) {
        data = SentinelMath.bars(byHour)
        this.currentHour = currentHour.coerceIn(0, 23)
        this.reduceMotion = reduceMotion
        val peak = if (data.isEmpty) 0 else {
            var best = 0
            var bestValue = -1
            for (h in 0 until 24) {
                val v = (byHour[h] ?: 0).coerceAtLeast(0)
                if (v > bestValue) {
                    bestValue = v
                    best = h
                }
            }
            best
        }
        contentDescription = context.getString(R.string.review_hour_chart_a11y, data.total, peak)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val dp = resources.displayMetrics.density
        val baseline = h - 18f * dp
        val topLimit = 6f * dp
        val available = max(1f, baseline - topLimit)
        val slot = w / 24f
        val barW = slot * 0.62f
        val radius = 3f * dp

        // baseline
        canvas.drawLine(0f, baseline, w, baseline, axisPaint)

        val primary = Ui.color(context, R.color.baby_primary)
        val secondary = Ui.color(context, R.color.baby_secondary)
        val hairline = Ui.color(context, R.color.baby_hairline)
        val currentOutline = ColorUtils.blendARGB(primary, Color.WHITE, 0.35f)

        for (hour in 0 until 24) {
            val count = data.heights[hour]
            val left = hour * slot + (slot - barW) / 2f
            val right = left + barW
            val isEmpty = count <= 0f
            val barH = if (isEmpty) 2f * dp else max(4f * dp, count * available)
            rect.set(left, baseline - barH, right, baseline)
            if (hour == currentHour) {
                // Current hour stays highlighted even when it has no events yet (2dp marker).
                barPaint.color = primary
                barPaint.style = Paint.Style.FILL
                canvas.drawRoundRect(rect, radius, radius, barPaint)
                strokePaint.color = currentOutline
                strokePaint.strokeWidth = 1f * dp
                canvas.drawRoundRect(rect, radius, radius, strokePaint)
            } else if (isEmpty) {
                barPaint.color = hairline
                barPaint.style = Paint.Style.FILL
                canvas.drawRoundRect(rect, radius, radius, barPaint)
            } else {
                barPaint.color = ColorUtils.setAlphaComponent(secondary, 102)
                barPaint.style = Paint.Style.FILL
                canvas.drawRoundRect(rect, radius, radius, barPaint)
            }
            if (hour % 3 == 0) {
                val label = String.format(Locale.US, "%02d时", hour)
                // Keep edge labels inside the canvas (the 00时 tick otherwise clips its first digit).
                val halfLabel = labelPaint.measureText(label) / 2f
                val maxX = (w - halfLabel).coerceAtLeast(halfLabel)
                val x = (hour * slot + slot / 2f).coerceIn(halfLabel, maxX)
                canvas.drawText(label, x, h - 3f * dp, labelPaint)
            }
        }
    }
}
