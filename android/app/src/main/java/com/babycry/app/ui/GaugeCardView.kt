package com.babycry.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.babycry.app.R
import com.babycry.app.Ui
import java.util.Locale
import kotlin.math.abs

/** Rounded track + gradient fill. Reused by gauges and the review rank bars. */
class GaugeTrackView(
    ctx: Context,
    private val tintRes: Int,
    trackHeightDp: Int = 4
) : View(ctx) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Ui.color(ctx, R.color.baby_hairline)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var animator: ValueAnimator? = null

    var fill: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    init {
        minimumHeight = Ui.dp(ctx, trackHeightDp)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        canvas.drawRoundRect(0f, 0f, w, h, r, r, trackPaint)
        if (fill <= 0f) return
        val tint = Ui.color(context, tintRes)
        fillPaint.shader = LinearGradient(
            0f, 0f, w, 0f,
            intArrayOf(tint, ColorUtils.blendARGB(tint, Color.WHITE, 0.40f)),
            null, Shader.TileMode.CLAMP
        )
        val fw = (w * fill).coerceAtLeast(h)
        canvas.drawRoundRect(0f, 0f, fw, h, r, r, fillPaint)
        fillPaint.shader = null
    }

    fun setFill(target: Float, animate: Boolean = true) {
        val t = target.coerceIn(0f, 1f)
        animator?.cancel()
        if (animate && !Motion.isReduced(context) && abs(t - fill) > 0.002f) {
            animator = ValueAnimator.ofFloat(fill, t).apply {
                duration = 600L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    fill = anim.animatedValue as Float
                }
                start()
            }
        } else {
            animator = null
            fill = t
        }
    }
}

/** Glass gauge card: label, tabular-num reading with small unit, and gradient track. */
class GaugeCardView(
    ctx: Context,
    label: String,
    private val tintRes: Int
) : LinearLayout(ctx) {

    private val labelText = label
    private val valueTv: TextView
    private val track: GaugeTrackView
    private var lastKey: String? = null

    init {
        orientation = VERTICAL
        background = Ui.rounded(ctx, R.color.baby_glass, 14, R.color.baby_glass_border, 1)
        val p = Ui.dp(ctx, 12)
        setPadding(p, p, p, p)
        minimumHeight = Ui.dp(ctx, 88)
        Ui.hud(this)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isFocusable = true

        val labelView = Ui.mono(ctx, label.uppercase(Locale.ROOT), 10f, R.color.baby_on_surface_dim)
        labelView.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(labelView)

        valueTv = Ui.mono(ctx, "--.-", 26f, R.color.baby_on_surface, bold = true, letterSpacingEm = 0.0f)
        valueTv.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val vlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        vlp.topMargin = Ui.dp(ctx, 4)
        addView(valueTv, vlp)

        track = GaugeTrackView(ctx, tintRes, 4)
        val tlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 4))
        tlp.topMargin = Ui.dp(ctx, 8)
        addView(track, tlp)
    }

    fun bind(valueText: String, unit: String, fill: Float, animate: Boolean = true) {
        val key = "$valueText|$unit"
        if (key != lastKey) {
            lastKey = key
            val full = if (unit.isEmpty()) valueText else "$valueText $unit"
            val sp = SpannableString(full)
            if (unit.isNotEmpty()) {
                val start = valueText.length
                sp.setSpan(RelativeSizeSpan(0.5f), start, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sp.setSpan(
                    ForegroundColorSpan(Ui.color(context, R.color.baby_on_surface_dim)),
                    start, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            valueTv.text = sp
            val desc = if (unit.isEmpty()) "$labelText $valueText" else "$labelText $valueText$unit"
            contentDescription = desc
            valueTv.contentDescription = desc
        }
        track.setFill(fill.coerceIn(0f, 1f), animate)
    }
}
