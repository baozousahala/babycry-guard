package com.babycry.app

import android.content.Context
import android.content.res.ColorStateList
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
import com.google.android.material.button.MaterialButton

/**
 * Small programmatic view helpers for the v2 "夜灯" visual system. Everything
 * reads the light/dark tokens from resources, so it switches with night mode.
 */
object Ui {

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()
    fun color(c: Context, res: Int): Int = ContextCompat.getColor(c, res)

    /** Set a themed scrollable content root and return its vertical LinearLayout. */
    fun content(activity: AppCompatActivity, bottomPaddingDp: Int = 32): LinearLayout {
        val scroll = ScrollView(activity)
        scroll.setBackgroundColor(color(activity, R.color.baby_bg))
        scroll.isFillViewport = true
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        val pad = dp(activity, 16)
        root.setPadding(pad, dp(activity, 20), pad, dp(activity, bottomPaddingDp))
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

    /** Vertical surface card with rounded corners + padding. */
    fun card(c: Context, paddingDp: Int = 20, cornerDp: Int = 16): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(c, 16)
        l.layoutParams = lp
        l.background = rounded(c, R.color.baby_surface, cornerDp)
        l.setPadding(dp(c, paddingDp), dp(c, paddingDp), dp(c, paddingDp), dp(c, paddingDp))
        return l
    }

    fun button(c: Context, label: String, fillRes: Int, onColorRes: Int, heightDp: Int = 52): MaterialButton {
        val b = MaterialButton(c)
        b.text = label
        b.isAllCaps = false
        b.textSize = 16f
        b.cornerRadius = dp(c, 12)
        b.backgroundTintList = ColorStateList.valueOf(color(c, fillRes))
        b.setTextColor(color(c, onColorRes))
        b.minHeight = dp(c, heightDp)
        b.minimumHeight = dp(c, heightDp)
        b.stateListAnimator = null
        b.insetTop = 0
        b.insetBottom = 0
        return b
    }

    fun primaryButton(c: Context, label: String): MaterialButton =
        button(c, label, R.color.baby_primary, R.color.baby_on_primary)

    fun ghostButton(c: Context, label: String): MaterialButton =
        button(c, label, R.color.baby_surface_2, R.color.baby_on_surface)

    fun attentionButton(c: Context, label: String): MaterialButton =
        button(c, label, R.color.baby_attention, R.color.baby_on_primary)

    fun dangerButton(c: Context, label: String): MaterialButton =
        button(c, label, R.color.baby_danger, R.color.baby_on_primary)

    /** Capsule chip. */
    fun chip(c: Context, label: String, fillRes: Int, textRes: Int, selected: Boolean = false): TextView {
        val t = TextView(c)
        t.text = label
        t.textSize = 13f
        t.gravity = Gravity.CENTER
        val padH = dp(c, 14); val padV = dp(c, 8)
        t.setPadding(padH, padV, padH, padV)
        t.setTextColor(color(c, if (selected) textRes else R.color.baby_on_surface))
        t.background = rounded(c, if (selected) fillRes else R.color.baby_surface_2, 999,
            if (selected) 0 else R.color.baby_outline, 1)
        t.minimumWidth = dp(c, 44)
        t.minimumHeight = dp(c, 40)
        t.isClickable = true
        return t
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
        l.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        l.background = rounded(c, fillRes, 12)
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(c, 12)
        l.layoutParams = lp

        val icon = TextView(c)
        icon.text = when (kind) {
            "warn" -> "⚠"
            "danger" -> "!"
            "ok" -> "✓"
            else -> "ℹ"
        }
        icon.textSize = 18f
        icon.setTextColor(color(c, iconRes))
        icon.gravity = Gravity.CENTER
        icon.setPadding(0, 0, dp(c, 12), 0)
        l.addView(icon)

        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        val tt = text(c, title, 14f, iconRes, bold = true)
        col.addView(tt)
        if (body.isNotEmpty()) col.addView(text(c, body, 13f, R.color.baby_on_surface_dim))
        l.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return l
    }

    fun sectionTitle(c: Context, s: String): TextView {
        val t = text(c, s, 15f, R.color.baby_on_surface, bold = true)
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(c, 20)
        lp.bottomMargin = dp(c, 8)
        t.layoutParams = lp
        return t
    }
}
