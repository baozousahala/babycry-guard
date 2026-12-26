package com.babycry.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.AnticipateOvershootInterpolator
import android.widget.Switch
import androidx.core.graphics.ColorUtils
import com.babycry.app.R
import com.babycry.app.Ui
import kotlin.math.abs

/** Capsule toggle with Checkable/Switch accessibility semantics. */
class ToggleView(ctx: Context) : View(ctx) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var animator: ValueAnimator? = null

    private var checkedState = false
    private var knobProgress = 0f

    var onCheckedChange: ((Boolean) -> Unit)? = null

    var isChecked: Boolean
        get() = checkedState
        set(value) = setChecked(value, true)

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setWillNotDraw(false)
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(dp(54f).toInt(), widthMeasureSpec),
            resolveSize(dp(30f).toInt(), heightMeasureSpec)
        )
    }

    fun setChecked(b: Boolean, animate: Boolean = true) {
        val changed = checkedState != b
        checkedState = b
        val target = if (b) 1f else 0f
        animator?.cancel()
        animator = null
        if (animate && !Motion.isReduced(context) && abs(knobProgress - target) > 0.001f) {
            animator = ValueAnimator.ofFloat(knobProgress, target).apply {
                duration = 260L
                interpolator = AnticipateOvershootInterpolator(0.5f)
                addUpdateListener { anim ->
                    knobProgress = anim.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            knobProgress = target
        }
        if (changed) invalidate()
    }

    fun setEnabled2(enabled: Boolean) {
        isEnabled = enabled
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.45f
        isClickable = enabled
        invalidate()
    }

    fun toggle() {
        if (!isEnabled) return
        val next = !checkedState
        setChecked(next, true)
        onCheckedChange?.invoke(next)
    }

    override fun performClick(): Boolean {
        if (!isEnabled) return false
        toggle()
        super.performClick()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Switch::class.java.name
        info.isCheckable = true
        info.isChecked = checkedState
    }

    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val stroke = dp(1f)
        val radius = h / 2f
        val inset = stroke / 2f

        trackPaint.color = Ui.color(
            context,
            if (checkedState) R.color.baby_primary_soft else R.color.baby_glass
        )
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, radius, radius, trackPaint)
        strokePaint.color = Ui.color(
            context,
            if (checkedState) R.color.baby_cyan_line else R.color.baby_hairline
        )
        strokePaint.strokeWidth = stroke
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, radius, radius, strokePaint)

        val knobR = dp(11f)
        val startX = dp(4f) + knobR
        val endX = w - dp(4f) - knobR
        val knobX = startX + (endX - startX) * knobProgress.coerceIn(0f, 1f)
        val knobY = h / 2f
        val knobColor = Ui.color(
            context,
            if (checkedState) R.color.baby_primary else R.color.baby_on_surface_dim
        )
        if (checkedState) {
            knobPaint.color = ColorUtils.setAlphaComponent(knobColor, 0x33)
            canvas.drawCircle(knobX, knobY, knobR + dp(2f), knobPaint)
        }
        knobPaint.color = knobColor
        canvas.drawCircle(knobX, knobY, knobR, knobPaint)
    }
}
