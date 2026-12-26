package com.babycry.app.ui

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.animation.ValueAnimator

/** System reduced-motion / "Remove animations" support. No permissions needed. */
object Motion {
    private const val KEY = Settings.Global.ANIMATOR_DURATION_SCALE

    fun isReduced(ctx: Context): Boolean {
        val cr = ctx.contentResolver
        val scale = try {
            Settings.Global.getFloat(cr, KEY, 1f)
        } catch (_: Throwable) {
            1f
        }
        if (scale == 0f) return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            !ValueAnimator.areAnimatorsEnabled()
        } else {
            false
        }
    }

    fun duration(ctx: Context, baseMs: Long): Long = if (isReduced(ctx)) 0L else baseMs

    fun observe(ctx: Context, onChange: (Boolean) -> Unit): ContentObserver {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                onChange(isReduced(ctx))
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                onChange(isReduced(ctx))
            }
        }
        try {
            ctx.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(KEY), false, observer
            )
        } catch (_: Throwable) {
            // Reading/observing is best-effort; the app remains usable.
        }
        return observer
    }

    fun unobserve(ctx: Context, observer: ContentObserver) {
        try {
            ctx.contentResolver.unregisterContentObserver(observer)
        } catch (_: Throwable) {
            // Ignore: already unregistered.
        }
    }
}
