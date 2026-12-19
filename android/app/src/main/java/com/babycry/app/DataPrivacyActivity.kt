package com.babycry.app

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Data & privacy: export JSON, clear events, delete everything, withdraw
 * consent, and list consent records. A double-tap is required for destructive
 * actions (visual confirmation, no sound).
 */
class DataPrivacyActivity : AppCompatActivity() {

    private lateinit var db: AppDb
    private var clearArmed = false
    private var deleteArmed = false
    private var withdrawArmed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AppDb(this)
        render()
    }

    private fun render() {
        val root = Ui.content(this)
        root.addView(Ui.text(this, getString(R.string.privacy_data_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 12))

        root.addView(Ui.notice(this, "ok", getString(R.string.privacy_data_title), getString(R.string.privacy_banner)))

        // context hints privacy card (05 §5.5)
        val ctxCard = Ui.card(this)
        ctxCard.addView(Ui.text(this, getString(R.string.privacy_context_card_title), 15f, R.color.baby_on_surface, bold = true))
        ctxCard.addView(Ui.text(this, getString(R.string.privacy_context_card_body), 13f, R.color.baby_on_surface_dim))
        root.addView(ctxCard)

        // export
        val export = Ui.primaryButton(this, getString(R.string.privacy_export))
        export.setOnClickListener { doExport() }
        root.addView(export)

        // clear events
        val clear = Ui.ghostButton(this, if (clearArmed) getString(R.string.privacy_double_confirm) else getString(R.string.privacy_clear))
        clear.setOnClickListener {
            if (!clearArmed) { clearArmed = true; render() }
            else { db.clearEvents(); clearArmed = false; Toast.makeText(this, getString(R.string.privacy_clear), Toast.LENGTH_SHORT).show(); render() }
        }
        root.addView(clear)

        // delete all
        val del = Ui.dangerButton(this, if (deleteArmed) getString(R.string.privacy_double_confirm) else getString(R.string.privacy_delete))
        del.setOnClickListener {
            if (!deleteArmed) { deleteArmed = true; render() }
            else { db.deleteAll(); deleteArmed = false; Toast.makeText(this, getString(R.string.privacy_delete), Toast.LENGTH_SHORT).show(); render() }
        }
        root.addView(del)

        // withdraw consent
        val withdraw = Ui.dangerButton(this, if (withdrawArmed) getString(R.string.privacy_double_confirm) else getString(R.string.privacy_withdraw))
        withdraw.setOnClickListener {
            if (!withdrawArmed) { withdrawArmed = true; render() }
            else {
                db.withdrawConsent("guardian_confirmed")
                db.withdrawConsent("privacy")
                db.deleteAll()
                withdrawArmed = false
                Toast.makeText(this, getString(R.string.privacy_withdraw), Toast.LENGTH_SHORT).show()
                render()
            }
        }
        root.addView(withdraw)

        // consent records
        root.addView(Ui.sectionTitle(this, getString(R.string.privacy_consent_records)))
        val consents = db.listConsents()
        if (consents.isEmpty()) {
            root.addView(Ui.text(this, "—", 13f, R.color.baby_on_surface_dim))
        } else {
            val card = Ui.card(this)
            for (c in consents) {
                val line = c.scope + " · v" + c.consentVersion + " · " + c.grantedAt +
                    (c.withdrawnAt?.let { " · 已撤回 $it" } ?: "")
                card.addView(Ui.text(this, line, 12f, R.color.baby_on_surface_dim))
            }
            root.addView(card)
        }
    }

    private fun doExport() {
        try {
            val dir = File(filesDir, "exports").apply { mkdirs() }
            val name = "babycry_export_" +
                SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".json"
            val f = File(dir, name)
            f.writeText(db.exportJson())
            Toast.makeText(this, f.absolutePath, Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.error_title) + ": " + (e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }
}
