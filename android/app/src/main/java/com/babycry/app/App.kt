package com.babycry.app

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/** App entry point. Applies the saved theme mode (dark is the flagship default). */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        applyTheme(this)
    }

    companion object {
        fun applyTheme(ctx: Context) {
            val mode = Prefs(ctx).themeMode
            AppCompatDelegate.setDefaultNightMode(
                when (mode) {
                    1 -> AppCompatDelegate.MODE_NIGHT_NO
                    2 -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    else -> AppCompatDelegate.MODE_NIGHT_YES
                }
            )
        }
    }
}
