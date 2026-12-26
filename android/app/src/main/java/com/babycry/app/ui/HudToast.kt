package com.babycry.app.ui

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import com.babycry.app.R
import com.babycry.app.Ui

/** In-window glass toast with polite live-region semantics and 2.4s dwell. */
object HudToast {
    private const val TAG = "babycry_hud_toast"
    private val pending = HashMap<ViewGroup, Runnable>()

    fun show(host: ViewGroup, text: String) {
        val ctx = host.context
        pending.remove(host)?.let { host.removeCallbacks(it) }
        host.findViewWithTag<View>(TAG)?.let { host.removeView(it) }

        val tv = TextView(ctx)
        tv.text = text
        tv.textSize = 13f
        tv.setTextColor(Ui.color(ctx, R.color.baby_on_surface))
        tv.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        tv.gravity = Gravity.CENTER
        tv.includeFontPadding = false
        val padH = Ui.dp(ctx, 16); val padV = Ui.dp(ctx, 10)
        tv.setPadding(padH, padV, padH, padV)
        tv.background = Ui.rounded(ctx, R.color.baby_glass_strong, 999, R.color.baby_cyan_line, 1)
        tv.elevation = Ui.dp(ctx, 8).toFloat()
        tv.tag = TAG
        tv.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        tv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        tv.maxLines = 2

        val lp: ViewGroup.LayoutParams = if (host is FrameLayout) {
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = Ui.dp(ctx, 72)
            }
        } else {
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        host.addView(tv, lp)

        val reduced = Motion.isReduced(ctx)
        if (!reduced) {
            tv.alpha = 0f
            tv.translationY = Ui.dp(ctx, 8).toFloat()
            tv.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(240L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        val removeRunnable = Runnable {
            pending.remove(host)
            if (!reduced) {
                tv.animate()
                    .alpha(0f)
                    .translationY(Ui.dp(ctx, 8).toFloat())
                    .setDuration(200L)
                    .withEndAction { host.removeView(tv) }
                    .start()
            } else {
                host.removeView(tv)
            }
        }
        pending[host] = removeRunnable
        host.postDelayed(removeRunnable, 2400L)
    }

    fun clear(host: ViewGroup) {
        pending.remove(host)?.let { host.removeCallbacks(it) }
        host.findViewWithTag<View>(TAG)?.let { host.removeView(it) }
    }
}
