package com.babycry.app

import android.content.Intent
import android.view.Gravity
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity

/**
 * Shared "供你核对" context checklist card (05 §5.x), rendered inline in both
 * [EventDetailActivity] and [ManualRecordActivity]. Purely local: it states
 * time facts derived from the parent's own records and never infers a cause.
 *
 * [onChanged] is invoked after a one-tap action so the host can re-render the
 * card (and its own form, if any) with the updated records.
 */
object ChecklistCard {

    fun render(a: AppCompatActivity, db: AppDb, root: LinearLayout, onChanged: () -> Unit) {
        root.addView(Ui.sectionTitle(a, a.getString(R.string.checklist_title)))

        val now = System.currentTimeMillis()
        val result = ChecklistRules.buildChecklist(
            now, db.checklistRecord(now), db.checklistHistory(), db.checklistSettings())

        when (result.status) {
            HintStatus.DISABLED -> renderDisabled(a, root)
            HintStatus.INSUFFICIENT -> renderInsufficient(a, db, root, onChanged)
            HintStatus.READY -> renderReady(a, root, result)
        }
    }

    private fun renderDisabled(a: AppCompatActivity, root: LinearLayout) {
        val card = Ui.card(a)
        card.addView(Ui.text(a, a.getString(R.string.checklist_off_title), 15f, R.color.baby_on_surface, bold = true))
        card.addView(Ui.text(a, a.getString(R.string.checklist_off_body), 13f, R.color.baby_on_surface_dim))
        val go = Ui.ghostButton(a, a.getString(R.string.checklist_off_action))
        go.setOnClickListener {
            a.startActivity(Intent(a, MainActivity::class.java).putExtra("go_settings", true))
        }
        card.addView(go)
        root.addView(card)
    }

    private fun renderInsufficient(a: AppCompatActivity, db: AppDb, root: LinearLayout, onChanged: () -> Unit) {
        val card = Ui.card(a)
        card.addView(Ui.text(a, a.getString(R.string.checklist_empty_title), 15f, R.color.baby_on_surface, bold = true))
        card.addView(Ui.text(a, a.getString(R.string.checklist_empty_body), 13f, R.color.baby_on_surface_dim))
        card.addView(Ui.vspace(a, 8))
        val b1 = Ui.primaryButton(a, a.getString(R.string.checklist_one_feed))
        b1.setOnClickListener { db.recordChecklistAction(AppDb.ACTION_FEED); onChanged() }
        val b2 = Ui.ghostButton(a, a.getString(R.string.checklist_one_diaper))
        b2.setOnClickListener { db.recordChecklistAction(AppDb.ACTION_DIAPER); onChanged() }
        val b3 = Ui.ghostButton(a, a.getString(R.string.checklist_one_sleep))
        b3.setOnClickListener { db.recordChecklistAction(AppDb.ACTION_WAKE); onChanged() }
        card.addView(b1); card.addView(b2); card.addView(b3)
        root.addView(card)
    }

    private fun renderReady(a: AppCompatActivity, root: LinearLayout, result: ChecklistResult) {
        val card = Ui.card(a)
        // header with source pill
        val header = LinearLayout(a)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.addView(Ui.text(a, a.getString(R.string.checklist_title), 15f, R.color.baby_on_surface, bold = true))
        header.addView(android.view.View(a).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        header.addView(Ui.chip(a, a.getString(R.string.checklist_src_pill), R.color.baby_surface_2, R.color.baby_on_surface_dim))
        card.addView(header)
        card.addView(Ui.text(a, a.getString(R.string.checklist_sub), 12f, R.color.baby_on_surface_dim))
        card.addView(Ui.vspace(a, 8))

        if (result.items.isEmpty()) {
            card.addView(Ui.text(a, result.notes.firstOrNull() ?: "", 13f, R.color.baby_on_surface_dim))
        } else {
            for (item in result.items) {
                card.addView(checklistItemRow(a, item))
            }
        }
        if (!result.facts.isEmpty) {
            card.addView(Ui.text(a, a.getString(R.string.checklist_fact_fmt,
                result.facts.cry1h ?: 0, result.facts.cry24h ?: 0), 12f, R.color.baby_on_surface_dim))
        }
        for (n in result.notes) {
            card.addView(Ui.text(a, n, 12f, R.color.baby_on_surface_faint))
        }
        card.addView(Ui.vspace(a, 8))
        card.addView(Ui.text(a, a.getString(R.string.checklist_disclaimer), 11f, R.color.baby_on_surface_faint))
        root.addView(card)
    }

    private fun checklistItemRow(a: AppCompatActivity, item: ChecklistItem): LinearLayout {
        val row = LinearLayout(a)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6))

        val top = LinearLayout(a)
        top.orientation = LinearLayout.HORIZONTAL
        val emoji = Ui.text(a, when (item.kind) {
            Kind.FEED -> "🍼"
            Kind.DIAPER -> "🧷"
            Kind.SLEEP -> "💤"
        }, 18f, R.color.baby_on_surface)
        emoji.setPadding(0, 0, Ui.dp(a, 10), 0)
        top.addView(emoji)
        top.addView(Ui.text(a, item.title, 14f, R.color.baby_on_surface, bold = true))
        row.addView(top)
        row.addView(Ui.text(a, item.basis, 12f, R.color.baby_on_surface_dim))
        item.historyNote?.let {
            row.addView(Ui.text(a, it, 12f, R.color.baby_secondary))
        }
        return row
    }
}
