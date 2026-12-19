package com.babycry.app

import android.content.Context

/** Small SharedPreferences wrapper for onboarding/consent/profile/theme flags. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("babycry_prefs", Context.MODE_PRIVATE)

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    var guardianConsent: Boolean
        get() = sp.getBoolean("guardian_consent", false)
        set(v) = sp.edit().putBoolean("guardian_consent", v).apply()

    var privacyConsent: Boolean
        get() = sp.getBoolean("privacy_consent", false)
        set(v) = sp.edit().putBoolean("privacy_consent", v).apply()

    var micGranted: Boolean
        get() = sp.getBoolean("mic_granted", false)
        set(v) = sp.edit().putBoolean("mic_granted", v).apply()

    var manualMode: Boolean
        get() = sp.getBoolean("manual_mode", false)
        set(v) = sp.edit().putBoolean("manual_mode", v).apply()

    var nickname: String
        get() = sp.getString("nickname", "宝宝") ?: "宝宝"
        set(v) = sp.edit().putString("nickname", v).apply()

    var birthDate: String
        get() = sp.getString("birth_date", "") ?: ""
        set(v) = sp.edit().putString("birth_date", v).apply()

    var sex: String
        get() = sp.getString("sex", "unspecified") ?: "unspecified"
        set(v) = sp.edit().putString("sex", v).apply()

    /** 0 = dark (default flagship), 1 = light, 2 = follow system. */
    var themeMode: Int
        get() = sp.getInt("theme_mode", 0)
        set(v) = sp.edit().putInt("theme_mode", v).apply()

    /** Whether the app already tried to configure quiet hours / notify channel. */
    var notifiedConsentShown: Boolean
        get() = sp.getBoolean("notif_consent_shown", false)
        set(v) = sp.edit().putBoolean("notif_consent_shown", v).apply()
}
