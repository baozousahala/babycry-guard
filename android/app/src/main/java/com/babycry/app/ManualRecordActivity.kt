package com.babycry.app

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Quick record card (速记卡) / manual record. Reused for both "记录一次哭"
 * (manual record) and "补记 / 编辑" (backfill an existing event). All causes
 * and actions are parent-entered; nothing is inferred.
 */
class ManualRecordActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_EVENT_ID = "event_id"
    }

    private lateinit var db: AppDb
    private var eventId: String? = null

    // form state
    private var isCry: Boolean? = null
    private var selectedState = -1
    private var selectedCause = -1
    private var selectedActions = HashSet<Int>()
    private var selectedOutcome = -1
    private var calmMinutes = ""

    private val states = listOf("独自躺着", "抱着", "刚喂完", "刚换尿布", "刚睡醒")
    private val causeLabels = listOf("饿了", "换尿布", "困了", "胀气", "不舒服", "要抱抱", "不清楚", "其他")
    private val actionTypes = listOf(
        AppDb.ACTION_FEED, AppDb.ACTION_DIAPER, AppDb.ACTION_BURP,
        AppDb.ACTION_ROCK, AppDb.ACTION_CHECK_TEMP, AppDb.ACTION_OTHER)
    private val outcomeLabels = listOf("calm_3min", "calm_10min", "still_crying", "unknown")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AppDb(this)
        eventId = intent.getStringExtra(EXTRA_EVENT_ID)
        // prefill from existing event if backfilling
        eventId?.let { id ->
            db.getEvent(id)?.let { d ->
                d.causes.firstOrNull()?.let { c -> selectedCause = causeLabels.indexOf(c) }
                d.actions.firstOrNull()?.let { a ->
                    selectedActions.add(actionTypes.indexOf(a.actionType).coerceAtLeast(0))
                    selectedOutcome = outcomeLabels.indexOf(a.outcome).coerceAtLeast(0)
                }
                d.event.babyState?.let { s -> selectedState = states.indexOf(s) }
            }
        }
        render()
    }

    private fun render() {
        val root = Ui.content(this, bottomPaddingDp = 48)
        root.addView(Ui.text(this, if (eventId == null) getString(R.string.manual_title) else getString(R.string.detail_edit),
            20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 12))

        // context checklist card (05 §5.x): same three-state card as event detail.
        ChecklistCard.render(this, db, root) { render() }

        // Q1 is it a cry
        root.addView(Ui.text(this, getString(R.string.manual_question), 15f, R.color.baby_on_surface, bold = true))
        root.addView(chipFlow(listOf(getString(R.string.manual_yes), getString(R.string.manual_no)),
            if (isCry == null) emptySet() else setOf(if (isCry == true) 0 else 1)) { i ->
            isCry = i == 0
            render()
        })

        // baby state
        root.addView(Ui.text(this, getString(R.string.manual_state), 15f, R.color.baby_on_surface, bold = true))
        root.addView(chipFlow(states, if (selectedState < 0) emptySet() else setOf(selectedState)) { i ->
            selectedState = i; render()
        })

        // cause
        root.addView(Ui.text(this, getString(R.string.manual_reason), 15f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.text(this, getString(R.string.manual_reason_note), 12f, R.color.baby_on_surface_dim))
        root.addView(chipFlow(causeLabels, if (selectedCause < 0) emptySet() else setOf(selectedCause)) { i ->
            selectedCause = i; render()
        })

        // actions (multi)
        root.addView(Ui.text(this, getString(R.string.manual_action), 15f, R.color.baby_on_surface, bold = true))
        root.addView(chipFlow(actionTypes, selectedActions) { i ->
            if (!selectedActions.add(i)) selectedActions.remove(i)
            render()
        })

        // outcome
        root.addView(Ui.text(this, getString(R.string.manual_outcome), 15f, R.color.baby_on_surface, bold = true))
        root.addView(chipFlow(outcomeLabels.map { outcomeLabel(it) }, if (selectedOutcome < 0) emptySet() else setOf(selectedOutcome)) { i ->
            selectedOutcome = i; render()
        })

        // calm minutes
        root.addView(Ui.text(this, getString(R.string.manual_calm_min), 15f, R.color.baby_on_surface, bold = true))
        val minInput = EditText(this)
        minInput.hint = getString(R.string.manual_calm_min)
        minInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        minInput.setText(calmMinutes)
        minInput.setTextColor(Ui.color(this, R.color.baby_on_surface))
        minInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { calmMinutes = s?.toString() ?: "" }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        root.addView(minInput)

        root.addView(Ui.vspace(this, 16))
        val save = Ui.primaryButton(this, getString(R.string.btn_save))
        save.setOnClickListener { onSave() }
        root.addView(save)
    }

    private fun onSave() {
        val now = System.currentTimeMillis()
        val isNew = eventId == null
        val id = eventId ?: db.insertManualEvent(now - 60_000, now, 60_000,
            if (selectedState >= 0) states[selectedState] else null)

        // Q1: false positive correction
        if (isCry == false) {
            db.recordCorrection(id, "false_positive")
        } else if (isCry == true) {
            db.setEventStatus(id, "confirmed")
        }

        if (selectedCause >= 0) db.insertCause(id, causeLabels[selectedCause])

        val actions = selectedActions.sorted()
        val outcome = if (selectedOutcome >= 0) outcomeLabels[selectedOutcome] else "unknown"
        actions.forEach { a -> db.insertAction(id, actionTypes[a], outcome, calmedAfterMs()) }

        Toast.makeText(this, getString(R.string.btn_save), Toast.LENGTH_SHORT).show()

        // For a brand-new record (the home "记录一次" entry), land on the event
        // detail so the context checklist is immediately reachable even when the
        // timeline has no events. Backfill/edit returns to the detail that opened it.
        if (isNew) {
            startActivity(Intent(this, EventDetailActivity::class.java)
                .putExtra(EventDetailActivity.EXTRA_EVENT_ID, id))
        }
        finish()
    }

    private fun calmedAfterMs(): Int? {
        val m = calmMinutes.toIntOrNull() ?: return null
        return m * 60_000
    }

    private fun outcomeLabel(code: String): String = when (code) {
        "calm_3min" -> getString(R.string.outcome_calm_3min)
        "calm_10min" -> getString(R.string.outcome_calm_10min)
        "still_crying" -> getString(R.string.outcome_still_crying)
        else -> getString(R.string.outcome_unknown)
    }

    /** Lay chips into wrapping rows of 3. */
    private fun chipFlow(options: List<String>, selected: Set<Int>, onToggle: (Int) -> Unit): LinearLayout {
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        var row: LinearLayout? = null
        options.forEachIndexed { i, label ->
            if (i % 3 == 0) {
                row = LinearLayout(this); row!!.orientation = LinearLayout.HORIZONTAL
                container.addView(row)
                container.addView(Ui.vspace(this, 8))
            }
            val chip = Ui.chip(this, label, R.color.baby_primary, R.color.baby_on_primary, selected = i in selected)
            chip.setOnClickListener { onToggle(i) }
            row!!.addView(chip)
            row!!.addView(Ui.hspace(this, 8))
        }
        return container
    }
}
