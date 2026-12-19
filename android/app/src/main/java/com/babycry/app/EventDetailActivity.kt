package com.babycry.app

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

/**
 * Event detail: full fields + parent-entered causes/actions + the "供你核对"
 * checklist (the deterministic local rules engine). One-tap records write a
 * caregiver_action row and immediately recompute the checklist.
 */
class EventDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_EVENT_ID = "event_id"
    }

    private lateinit var db: AppDb
    private var eventId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AppDb(this)
        eventId = intent.getStringExtra(EXTRA_EVENT_ID)
        render()
    }

    private fun render() {
        val root = Ui.content(this)
        val id = eventId
        if (id == null) {
            root.addView(Ui.notice(this, "danger", getString(R.string.error_title), getString(R.string.error_body)))
            return
        }
        val detail = db.getEvent(id)
        if (detail == null) {
            root.addView(Ui.notice(this, "danger", getString(R.string.error_title), getString(R.string.error_body)))
            return
        }
        val e = detail.event

        // header
        val src = if (e.source == "auto") getString(R.string.event_source_auto) else getString(R.string.event_source_manual)
        root.addView(Ui.text(this, getString(R.string.detail_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.text(this, statusLabel(e.status) + " · " + src, 13f, R.color.baby_on_surface_dim))
        root.addView(Ui.vspace(this, 12))

        // fields
        val card = Ui.card(this)
        card.addView(fieldRow(getString(R.string.detail_started), TimeUtils.fmtDate(AppDb.parseMs(e.startedAt)) + " " + TimeUtils.fmtClockMs(AppDb.parseMs(e.startedAt))))
        card.addView(fieldRow(getString(R.string.detail_duration), (e.durationMs / 1000.0).toString() + " 秒"))
        if (e.peakIntensity != null || e.meanIntensity != null) {
            val loud = listOfNotNull(
                e.peakIntensity?.let { "峰值 " + String.format(Locale.US, "%.1f", it) + " dB" },
                e.meanIntensity?.let { "平均 " + String.format(Locale.US, "%.1f", it) + " dB" })
            card.addView(fieldRow(getString(R.string.detail_loudness), loud.joinToString(" · ")))
        }
        root.addView(card)

        // causes (parent-entered only, always with source note)
        root.addView(Ui.sectionTitle(this, getString(R.string.detail_cause_label)))
        val causeCard = Ui.card(this)
        if (detail.causes.isEmpty()) {
            causeCard.addView(Ui.text(this, getString(R.string.detail_no_cause), 13f, R.color.baby_on_surface_dim))
        } else {
            detail.causes.forEach { cause -> causeCard.addView(Ui.text(this, "• " + cause, 15f, R.color.baby_on_surface)) }
        }
        root.addView(causeCard)

        // actions
        root.addView(Ui.sectionTitle(this, getString(R.string.detail_actions_label)))
        val actCard = Ui.card(this)
        if (detail.actions.isEmpty()) {
            actCard.addView(Ui.text(this, getString(R.string.detail_no_action), 13f, R.color.baby_on_surface_dim))
        } else {
            detail.actions.forEach { a ->
                actCard.addView(Ui.text(this, "• " + a.actionType + " → " + outcomeLabel(a.outcome), 14f, R.color.baby_on_surface))
            }
        }
        root.addView(actCard)

        // actions
        val edit = Ui.primaryButton(this, getString(R.string.detail_edit))
        edit.setOnClickListener {
            startActivity(Intent(this, ManualRecordActivity::class.java)
                .putExtra(ManualRecordActivity.EXTRA_EVENT_ID, id))
        }
        root.addView(edit)
        if (e.status == "candidate") {
            val confirm = Ui.ghostButton(this, getString(R.string.detail_mark_confirmed))
            confirm.setOnClickListener { db.setEventStatus(id, "confirmed"); render() }
            root.addView(confirm)
        }
        if (e.status != "dismissed") {
            val dismiss = Ui.ghostButton(this, getString(R.string.detail_mark_dismissed))
            dismiss.setOnClickListener {
                db.recordCorrection(id, "false_positive")
                Toast.makeText(this, getString(R.string.btn_dismiss), Toast.LENGTH_SHORT).show()
                render()
            }
            root.addView(dismiss)
        }

        root.addView(Ui.vspace(this, 8))
        ChecklistCard.render(this, db, root) { render() }
    }

    private fun fieldRow(label: String, value: String): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(Ui.text(this, label, 13f, R.color.baby_on_surface_dim))
        row.addView(Ui.hspace(this, 12))
        row.addView(Ui.text(this, value, 14f, R.color.baby_on_surface, bold = true))
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4))
        return row
    }

    private fun statusLabel(status: String): String = when (status) {
        "confirmed" -> getString(R.string.event_status_confirmed)
        "dismissed" -> getString(R.string.event_status_dismissed)
        else -> getString(R.string.event_status_candidate)
    }

    private fun outcomeLabel(o: String): String = when (o) {
        "calm_3min" -> getString(R.string.outcome_calm_3min)
        "calm_10min" -> getString(R.string.outcome_calm_10min)
        "still_crying" -> getString(R.string.outcome_still_crying)
        else -> getString(R.string.outcome_unknown)
    }
}
