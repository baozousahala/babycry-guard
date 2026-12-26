package com.babycry.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.babycry.app.ui.HudCornersDrawable
import com.google.android.material.button.MaterialButton
import java.util.Locale

/**
 * Small programmatic view helpers for the v3 "信号哨兵" visual system.
 * Everything reads the light/dark tokens from resources, so it switches with night mode.
 */
object Ui {

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()
    fun color(c: Context, res: Int): Int = ContextCompat.getColor(c, res)

    /** Set a themed scrollable content root and return its vertical LinearLayout. */
    fun content(activity: AppCompatActivity, bottomPaddingDp: Int = 32): LinearLayout {
        val scroll = ScrollView(activity)
        scroll.setBackgroundResource(R.drawable.bg_sentinel_backdrop)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        val padH = dp(activity, 20)
        root.setPadding(padH, dp(activity, 20), padH, dp(activity, bottomPaddingDp))
        scroll.addView(root, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        activity.setContentView(scroll)
        return root
    }

    fun rounded(c: Context, fillRes: Int, cornerDp: Int, strokeRes: Int = 0, strokeDp: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(c, cornerDp).toFloat()
        g.setColor(color(c, fillRes))
        if (strokeRes != 0) g.setStroke(dp(c, strokeDp), color(c, strokeRes))
        return g
    }

    fun text(
        c: Context, s: String, sizeSp: Float, colorRes: Int,
        bold: Boolean = false, gravity: Int = Gravity.START or Gravity.TOP
    ): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sizeSp
        t.setTextColor(color(c, colorRes))
        if (bold) t.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        t.gravity = gravity
        t.includeFontPadding = true
        return t
    }

    /** Tabular monospace text for readings, timestamps and English kickers. */
    fun mono(
        c: Context,
        s: String,
        sizeSp: Float,
        colorRes: Int,
        bold: Boolean = false,
        letterSpacingEm: Float = 0.06f
    ): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sizeSp
        t.setTextColor(color(c, colorRes))
        t.typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
        t.fontFeatureSettings = "tnum"
        t.letterSpacing = letterSpacingEm
        t.includeFontPadding = true
        return t
    }

    /** English eyebrow label, 11sp mono, uppercase, +0.08em tracking. */
    fun kicker(c: Context, upper: String, colorRes: Int = R.color.baby_primary): TextView {
        val t = mono(c, upper.uppercase(Locale.ROOT), 11f, colorRes, letterSpacingEm = 0.08f)
        t.isAllCaps = true
        return t
    }

    fun vspace(c: Context, dp: Int): View {
        val v = View(c)
        v.layoutParams = LinearLayout.LayoutParams(1, dp(c, dp))
        return v
    }

    fun hspace(c: Context, dp: Int): View {
        val v = View(c)
        v.layoutParams = LinearLayout.LayoutParams(dp(c, dp), 1)
        return v
    }

    /** Four L-shaped HUD brackets attached as a foreground (API 23+). */
    fun hud(v: View, insetDp: Int = 5) {
        val c = v.context
        v.foreground = HudCornersDrawable(
            color(c, R.color.baby_cyan_line),
            dp(c, 13).toFloat(),
            dp(c, 1).toFloat(),
            dp(c, insetDp).toFloat()
        )
    }

    private fun styledCard(c: Context, paddingDp: Int, cornerDp: Int): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(c, 12)
        l.layoutParams = lp
        l.background = rounded(c, R.color.baby_glass, cornerDp, R.color.baby_glass_border, 1)
        val p = dp(c, paddingDp)
        l.setPadding(p, p, p, p)
        hud(l)
        return l
    }

    /** Translucent glass card (blur fallback for minSdk 24) with HUD corners. */
    fun glassCard(c: Context, paddingDp: Int = 14, cornerDp: Int = 14): LinearLayout =
        styledCard(c, paddingDp, cornerDp)

    /** Vertical surface card used by retained pages; v3 defaults keep them skinned. */
    fun card(c: Context, paddingDp: Int = 14, cornerDp: Int = 14): LinearLayout =
        styledCard(c, paddingDp, cornerDp)

    private fun pillButton(
        c: Context,
        label: String,
        fillRes: Int,
        onColorRes: Int,
        heightDp: Int,
        outlined: Boolean
    ): MaterialButton {
        val b = MaterialButton(c)
        b.text = label
        b.isAllCaps = false
        b.textSize = 15f
        b.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        b.cornerRadius = dp(c, 999)
        b.backgroundTintList = ColorStateList.valueOf(color(c, fillRes))
        if (outlined) {
            b.strokeWidth = dp(c, 1)
            b.strokeColor = ColorStateList.valueOf(color(c, R.color.baby_hairline))
        }
        b.setTextColor(color(c, onColorRes))
        b.minHeight = dp(c, heightDp)
        b.minimumHeight = dp(c, heightDp)
        b.insetTop = 0
        b.insetBottom = 0
        b.elevation = 0f
        b.stateListAnimator = null
        return b
    }

    fun button(c: Context, label: String, fillRes: Int, onColorRes: Int, heightDp: Int = 48): MaterialButton =
        pillButton(c, label, fillRes, onColorRes, heightDp, outlined = false)

    fun primaryButton(c: Context, label: String): MaterialButton =
        pillButton(c, label, R.color.baby_primary, R.color.baby_on_primary, 48, outlined = false)

    fun ghostButton(c: Context, label: String): MaterialButton =
        pillButton(c, label, R.color.baby_glass, R.color.baby_on_surface_dim, 48, outlined = true)

    fun attentionButton(c: Context, label: String): MaterialButton =
        pillButton(c, label, R.color.baby_attention, R.color.baby_on_primary, 48, outlined = false)

    fun dangerButton(c: Context, label: String): MaterialButton =
        pillButton(c, label, R.color.baby_danger, R.color.baby_on_primary, 48, outlined = false)

    fun primaryPillButton(c: Context, label: String): MaterialButton =
        pillButton(c, label, R.color.baby_primary, R.color.baby_on_primary, 44, outlined = false)

    fun ghostPillButton(c: Context, label: String): MaterialButton =
        pillButton(c, label, R.color.baby_glass, R.color.baby_on_surface_dim, 44, outlined = true)

    /** Capsule chip. v3 styling uses cyan-soft selection and hairline glass unselected. */
    @Suppress("UNUSED_PARAMETER")
    fun chip(c: Context, label: String, fillRes: Int, textRes: Int, selected: Boolean = false): TextView {
        val t = TextView(c)
        t.text = label
        t.textSize = 13f
        t.gravity = Gravity.CENTER
        t.includeFontPadding = false
        val padH = dp(c, 14); val padV = dp(c, 9)
        t.setPadding(padH, padV, padH, padV)
        t.setTextColor(color(c, if (selected) R.color.baby_primary else R.color.baby_on_surface_dim))
        t.typeface = Typeface.create(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
        t.background = if (selected) {
            rounded(c, R.color.baby_primary_soft, 999, R.color.baby_cyan_line, 1)
        } else {
            rounded(c, R.color.baby_glass, 999, R.color.baby_hairline, 1)
        }
        t.minimumWidth = dp(c, 44)
        t.minimumHeight = dp(c, 40)
        t.isClickable = true
        return t
    }

    /** Tiny purple provenance pill for parent-entered causes. */
    fun sourcePill(c: Context, label: String): TextView {
        val t = TextView(c)
        t.text = label
        t.textSize = 10f
        t.setTextColor(color(c, R.color.baby_secondary))
        t.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        t.letterSpacing = 0.04f
        t.includeFontPadding = false
        t.gravity = Gravity.CENTER_VERTICAL
        val dotSize = dp(c, 8)
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color(c, R.color.baby_secondary))
            setSize(dotSize, dotSize)
            setBounds(0, 0, dotSize, dotSize)
        }
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
        t.compoundDrawablePadding = dp(c, 5)
        val padH = dp(c, 10); val padV = dp(c, 5)
        t.setPadding(padH, padV, padH, padV)
        t.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(c, 999).toFloat()
            setColor(color(c, R.color.baby_secondary_soft))
            setStroke(dp(c, 1), ColorUtils.setAlphaComponent(color(c, R.color.baby_secondary), 0x66))
        }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.marginStart = dp(c, 6)
        t.layoutParams = lp
        return t
    }

    /** Compact source/state badge used on timeline event cards. */
    fun badge(c: Context, label: String, kind: String): TextView {
        val t = TextView(c)
        t.text = label
        t.textSize = 10f
        t.gravity = Gravity.CENTER
        t.includeFontPadding = false
        t.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        t.letterSpacing = 0.04f
        val dx = dp(c, 9); val dy = dp(c, 4)
        t.setPadding(dx, dy, dx, dy)
        val bg = when (kind) {
            "manual" -> GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(c, 999).toFloat()
                setColor(color(c, R.color.baby_secondary_soft))
                setStroke(dp(c, 1), ColorUtils.setAlphaComponent(color(c, R.color.baby_secondary), 0x66))
            }
            "non" -> GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(c, 999).toFloat()
                setColor(ColorUtils.setAlphaComponent(color(c, R.color.baby_on_surface_faint), 0x1F))
                setStroke(dp(c, 1), color(c, R.color.baby_hairline))
            }
            else -> GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(c, 999).toFloat()
                setColor(color(c, R.color.baby_primary_soft))
                setStroke(dp(c, 1), color(c, R.color.baby_cyan_line))
            }
        }
        t.background = bg
        t.setTextColor(color(c, when (kind) {
            "manual" -> R.color.baby_secondary
            "non" -> R.color.baby_on_surface_dim
            else -> R.color.baby_primary
        }))
        return t
    }

    /** Section header with optional right-aligned mono count. */
    fun sectionHead(c: Context, title: String, count: String? = null): LinearLayout {
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(text(c, title, 16f, R.color.baby_on_surface, bold = true))
        if (count != null) {
            val spacer = View(c)
            row.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
            row.addView(mono(c, count, 10f, R.color.baby_on_surface_dim))
        }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(c, 18)
        lp.bottomMargin = dp(c, 9)
        row.layoutParams = lp
        return row
    }

    /** Notice bar: info / warn / danger / ok. */
    fun notice(c: Context, kind: String, title: String, body: String): LinearLayout {
        val (fillRes, iconRes) = when (kind) {
            "warn" -> R.color.baby_attention_soft to R.color.baby_attention
            "danger" -> R.color.baby_danger_soft to R.color.baby_danger
            "ok" -> R.color.baby_success_soft to R.color.baby_success
            else -> R.color.baby_primary_soft to R.color.baby_primary
        }
        val l = LinearLayout(c)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        l.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10))
        l.background = rounded(c, fillRes, 12, R.color.baby_hairline, 1)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(c, 10)
        l.layoutParams = lp

        val icon = TextView(c)
        icon.text = when (kind) {
            "warn" -> "⚠"
            "danger" -> "!"
            "ok" -> "✓"
            else -> "ℹ"
        }
        icon.textSize = 16f
        icon.setTextColor(color(c, iconRes))
        icon.gravity = Gravity.CENTER
        icon.setPadding(0, 0, dp(c, 10), 0)
        l.addView(icon)

        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        val tt = text(c, title, 13f, iconRes, bold = true)
        col.addView(tt)
        if (body.isNotEmpty()) {
            val b = text(c, body, 12f, R.color.baby_on_surface_dim)
            b.setLineSpacing(0f, 1.25f)
            col.addView(b)
        }
        l.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return l
    }

    fun sectionTitle(c: Context, s: String): TextView {
        val t = text(c, s, 15f, R.color.baby_on_surface, bold = true)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(c, 18)
        lp.bottomMargin = dp(c, 8)
        t.layoutParams = lp
        return t
    }
}
