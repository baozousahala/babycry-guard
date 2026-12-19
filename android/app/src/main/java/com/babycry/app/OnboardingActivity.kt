package com.babycry.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Forced-order onboarding: welcome -> guardian confirm (unchecked by default) ->
 * privacy consent -> mic permission -> baby profile. Any refusal does not punish
 * the user: mic refusal just enters manual-only mode.
 */
class OnboardingActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var db: AppDb
    private var step = 1

    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        prefs.micGranted = granted
        prefs.manualMode = !granted
        if (granted) db.recordConsent("mic")
        showStep(5)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Prefs(this).onboarded) { launchMain(); return }
        prefs = Prefs(this)
        db = AppDb(this)
        db.ensureBaby()
        showStep(1)
    }

    private fun showStep(n: Int) {
        step = n
        val root = Ui.content(this)
        when (n) {
            1 -> stepWelcome(root)
            2 -> stepGuardian(root)
            3 -> stepPrivacy(root)
            4 -> stepMic(root)
            5 -> stepProfile(root)
        }
    }

    private fun stepWelcome(root: LinearLayout) {
        root.addView(Ui.text(this, getString(R.string.welcome_title), 24f, R.color.baby_primary, bold = true))
        root.addView(Ui.vspace(this, 8))
        root.addView(Ui.text(this, getString(R.string.welcome_subtitle), 15f, R.color.baby_on_surface_dim))
        root.addView(Ui.vspace(this, 20))

        val v1 = Ui.card(this)
        v1.addView(Ui.text(this, getString(R.string.welcome_value1), 14f, R.color.baby_on_surface))
        v1.addView(Ui.vspace(this, 12))
        v1.addView(Ui.text(this, getString(R.string.welcome_value2), 14f, R.color.baby_on_surface))
        v1.addView(Ui.vspace(this, 12))
        v1.addView(Ui.text(this, getString(R.string.welcome_value3), 14f, R.color.baby_on_surface))
        root.addView(v1)

        val disc = Ui.card(this)
        disc.addView(Ui.text(this, getString(R.string.welcome_disclaimer), 12f, R.color.baby_on_surface_dim))
        root.addView(disc)

        root.addView(Ui.vspace(this, 8))
        val start = Ui.primaryButton(this, getString(R.string.welcome_start))
        start.setOnClickListener { showStep(2) }
        root.addView(start)
    }

    private fun stepGuardian(root: LinearLayout) {
        root.addView(Ui.text(this, getString(R.string.guardian_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 12))

        val card = Ui.card(this)
        val check = CheckBox(this)
        check.text = getString(R.string.onboarding_guardian)
        check.textSize = 15f
        check.setTextColor(Ui.color(this, R.color.baby_on_surface))
        card.addView(check)
        root.addView(card)

        val hint = Ui.notice(this, "info", getString(R.string.guardian_title), getString(R.string.guardian_hint))
        root.addView(hint)

        val next = Ui.primaryButton(this, getString(R.string.btn_next))
        next.isEnabled = false
        check.setOnCheckedChangeListener { _, checked -> next.isEnabled = checked }
        next.setOnClickListener {
            prefs.guardianConsent = true
            db.recordConsent("guardian_confirmed")
            showStep(3)
        }
        root.addView(next)
    }

    private fun stepPrivacy(root: LinearLayout) {
        root.addView(Ui.text(this, getString(R.string.privacy_title2), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 4))
        root.addView(Ui.text(this, getString(R.string.privacy_sep), 13f, R.color.baby_on_surface_dim))
        root.addView(Ui.vspace(this, 12))

        val card = Ui.card(this)
        card.addView(Ui.text(this, getString(R.string.onboarding_privacy_body), 14f, R.color.baby_on_surface))
        root.addView(card)

        val agree = Ui.primaryButton(this, getString(R.string.btn_agree))
        agree.setOnClickListener {
            prefs.privacyConsent = true
            db.recordConsent("privacy")
            showStep(4)
        }
        root.addView(agree)
        val disagree = Ui.ghostButton(this, getString(R.string.btn_disagree))
        disagree.setOnClickListener {
            Toast.makeText(this, getString(R.string.btn_disagree), Toast.LENGTH_SHORT).show()
            finish()
        }
        root.addView(disagree)
    }

    private fun stepMic(root: LinearLayout) {
        root.addView(Ui.text(this, getString(R.string.mic_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 4))
        root.addView(Ui.text(this, getString(R.string.mic_explain), 14f, R.color.baby_on_surface_dim))
        root.addView(Ui.vspace(this, 12))

        val card = Ui.card(this)
        card.addView(Ui.text(this, "• " + getString(R.string.mic_point1), 14f, R.color.baby_on_surface))
        card.addView(Ui.vspace(this, 8))
        card.addView(Ui.text(this, "• " + getString(R.string.mic_point2), 14f, R.color.baby_on_surface))
        card.addView(Ui.vspace(this, 8))
        card.addView(Ui.text(this, "• " + getString(R.string.mic_point3), 14f, R.color.baby_on_surface))
        root.addView(card)

        root.addView(Ui.notice(this, "warn", getString(R.string.mic_title), getString(R.string.mic_bg_note)))

        val allow = Ui.primaryButton(this, getString(R.string.btn_allow_mic))
        allow.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED) {
                prefs.micGranted = true; prefs.manualMode = false
                db.recordConsent("mic")
                showStep(5)
            } else {
                micPerm.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        root.addView(allow)
        val refuse = Ui.ghostButton(this, getString(R.string.btn_refuse_mic))
        refuse.setOnClickListener {
            prefs.micGranted = false; prefs.manualMode = true
            showStep(5)
        }
        root.addView(refuse)
    }

    private fun stepProfile(root: LinearLayout) {
        root.addView(Ui.text(this, getString(R.string.profile_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 12))

        val nick = EditText(this)
        nick.hint = getString(R.string.profile_nickname)
        nick.setText(prefs.nickname.takeIf { it != "宝宝" } ?: "")
        nick.setTextColor(Ui.color(this, R.color.baby_on_surface))
        root.addView(nick)
        root.addView(Ui.vspace(this, 8))

        val birth = EditText(this)
        birth.hint = getString(R.string.profile_birth)
        birth.inputType = android.text.InputType.TYPE_CLASS_TEXT
        birth.setText(prefs.birthDate)
        birth.setTextColor(Ui.color(this, R.color.baby_on_surface))
        root.addView(birth)
        root.addView(Ui.vspace(this, 12))

        root.addView(Ui.text(this, getString(R.string.profile_sex), 14f, R.color.baby_on_surface, bold = true))
        val sexGroup = RadioGroup(this)
        sexGroup.orientation = RadioGroup.HORIZONTAL
        val sexes = listOf(getString(R.string.sex_unspecified), getString(R.string.sex_male), getString(R.string.sex_female))
        val sexVals = listOf("unspecified", "male", "female")
        sexes.forEachIndexed { i, s ->
            val rb = RadioButton(this)
            rb.text = s
            rb.setTextColor(Ui.color(this, R.color.baby_on_surface))
            rb.id = i
            sexGroup.addView(rb)
            if (sexVals[i] == prefs.sex) rb.isChecked = true
        }
        if (sexGroup.checkedRadioButtonId == -1) sexGroup.check(0)
        root.addView(sexGroup)

        root.addView(Ui.vspace(this, 8))
        val done = Ui.primaryButton(this, getString(R.string.btn_done))
        done.setOnClickListener {
            val nickname = nick.text.toString().ifBlank { "宝宝" }
            val birthDate = birth.text.toString().ifBlank { null }
            val sex = sexVals[sexGroup.checkedRadioButtonId]
            prefs.nickname = nickname
            prefs.birthDate = birthDate ?: ""
            prefs.sex = sex
            db.updateBaby(nickname, birthDate, sex)
            prefs.onboarded = true
            launchMain()
        }
        root.addView(done)
    }

    private fun launchMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
