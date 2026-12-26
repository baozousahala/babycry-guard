package com.babycry.app.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.ColorUtils
import com.babycry.app.AppDb
import com.babycry.app.MainActivity
import com.babycry.app.R
import com.babycry.app.Ui
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Quick-note bottom sheet. Causes are always selected by the caregiver and shown
 * with the purple "来自你的记录" provenance pill. No cause classification happens here.
 */
class QuickNoteSheet : BottomSheetDialogFragment() {

    companion object {
        private val CRY_REASON_RES = listOf(
            R.string.reason_hunger,
            R.string.reason_diaper,
            R.string.reason_sleepy,
            R.string.reason_gas,
            R.string.reason_discomfort,
            R.string.reason_attention,
            R.string.reason_unknown,
            R.string.reason_other
        )
        private val NON_CRY_REASON_RES = listOf(
            R.string.quick_reason_noise,
            R.string.quick_reason_babble,
            R.string.quick_reason_other
        )

        fun newInstance(): QuickNoteSheet = QuickNoteSheet()
    }

    private var selectedType = "cry"
    private var selectedReason: String? = null
    private var segRow: LinearLayout? = null
    private var reasonList: LinearLayout? = null
    private var contentRoot: LinearLayout? = null
    private var scrollRoot: ScrollView? = null

    private fun dp(v: Int): Int = Ui.dp(requireContext(), v)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            background = sheetBackground(ctx)
        }
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(24))
        }
        scroll.addView(
            content,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        contentRoot = content
        scrollRoot = scroll

        // Grab bar
        val grab = View(ctx)
        grab.background = Ui.rounded(ctx, R.color.baby_hairline, 999)
        grab.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val grabLp = LinearLayout.LayoutParams(dp(40), dp(4))
        grabLp.gravity = Gravity.CENTER_HORIZONTAL
        grabLp.bottomMargin = dp(12)
        content.addView(grab, grabLp)

        content.addView(
            Ui.text(ctx, getString(R.string.quick_note_title), 17f, R.color.baby_on_surface, bold = true)
        )
        val sub = Ui.text(ctx, getString(R.string.quick_note_sub), 12f, R.color.baby_on_surface_dim)
        sub.setLineSpacing(0f, 1.3f)
        val subLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        subLp.topMargin = dp(4)
        subLp.bottomMargin = dp(12)
        content.addView(sub, subLp)

        val seg = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        segRow = seg
        val segLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        segLp.bottomMargin = dp(12)
        content.addView(seg, segLp)

        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        reasonList = list
        content.addView(
            list,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // Disclaimer with a purple left accent
        val discRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(ctx, R.color.baby_secondary_soft, 8)
        }
        val accent = View(ctx)
        accent.setBackgroundColor(Ui.color(ctx, R.color.baby_secondary))
        discRow.addView(accent, LinearLayout.LayoutParams(dp(3), LinearLayout.LayoutParams.MATCH_PARENT))
        val disc = Ui.text(ctx, getString(R.string.quick_note_disclaimer), 11f, R.color.baby_on_surface_dim)
        disc.setLineSpacing(0f, 1.35f)
        disc.setPadding(dp(10), dp(10), dp(10), dp(10))
        discRow.addView(
            disc,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val discLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        discLp.bottomMargin = dp(14)
        content.addView(discRow, discLp)

        val save = Ui.primaryPillButton(ctx, getString(R.string.quick_note_save))
        save.setOnClickListener { saveRecord() }
        val saveLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(44)
        )
        content.addView(save, saveLp)

        renderSeg()
        renderReasons()
        return scroll
    }

    private fun sheetBackground(ctx: Context): GradientDrawable {
        val r = Ui.dp(ctx, 20).toFloat()
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Ui.color(ctx, R.color.baby_glass_strong))
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setStroke(Ui.dp(ctx, 1), Ui.color(ctx, R.color.baby_cyan_line))
        }
    }

    override fun onStart() {
        super.onStart()
        val d = dialog as? BottomSheetDialog ?: return
        val sheet = d.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return
        sheet.setBackgroundColor(Color.TRANSPARENT)
        d.window?.setDimAmount(0.60f)
        val ctx = requireContext()
        if (Motion.isReduced(ctx)) d.window?.setWindowAnimations(0)
        resizeSheet()
    }

    /** Fit the sheet to the current reason list so switching to "非哭声" does not leave blank space. */
    private fun resizeSheet() {
        val d = dialog as? BottomSheetDialog ?: return
        val sheet = d.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return
        val content = contentRoot ?: return
        val behavior = BottomSheetBehavior.from(sheet)
        behavior.isFitToContents = true
        behavior.skipCollapsed = true

        val dm = resources.displayMetrics
        val maxH = (dm.heightPixels * 0.86f).toInt()
        val wSpec = View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.AT_MOST)
        val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        content.measure(wSpec, hSpec)
        val targetH = minOf(content.measuredHeight.coerceAtLeast(dp(140)), maxH)
        sheet.layoutParams?.let {
            it.height = targetH
            sheet.layoutParams = it
        }
        scrollRoot?.let { sv ->
            val lp = sv.layoutParams
            if (lp != null) {
                lp.height = targetH
                sv.layoutParams = lp
            } else {
                sv.layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, targetH
                )
            }
        }
        behavior.peekHeight = targetH
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun renderSeg() {
        val row = segRow ?: return
        row.removeAllViews()
        val ctx = requireContext()
        val entries = listOf(
            "cry" to getString(R.string.quick_note_cry),
            "non" to getString(R.string.quick_note_non)
        )
        entries.forEachIndexed { i, (type, label) ->
            val chip = Ui.chip(
                ctx, label, R.color.baby_primary, R.color.baby_on_primary,
                selected = selectedType == type
            )
            chip.textSize = 14f
            chip.minimumHeight = dp(44)
            chip.setOnClickListener {
                if (selectedType != type) {
                    selectedType = type
                    selectedReason = null
                    renderSeg()
                    renderReasons()
                    scrollRoot?.scrollTo(0, 0)
                    scrollRoot?.post { resizeSheet() }
                }
            }
            row.addView(chip, LinearLayout.LayoutParams(0, dp(44), 1f))
            if (i == 0) row.addView(Ui.hspace(ctx, 10))
        }
    }

    private fun renderReasons() {
        val list = reasonList ?: return
        list.removeAllViews()
        val ctx = requireContext()
        val reasons = if (selectedType == "cry") CRY_REASON_RES else NON_CRY_REASON_RES
        val pillLabel = getString(R.string.checklist_src_pill)
        for (res in reasons) {
            val label = getString(res)
            val selected = selectedReason == label
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.minimumHeight = dp(52)
            row.setPadding(dp(12), dp(10), dp(12), dp(10))
            row.background = if (selected) {
                Ui.rounded(ctx, R.color.baby_primary_soft, 12, R.color.baby_cyan_line, 1)
            } else {
                Ui.rounded(ctx, R.color.baby_glass, 12, R.color.baby_hairline, 1)
            }
            row.isClickable = true
            row.isFocusable = true
            row.isSelected = selected
            row.contentDescription = "$label，$pillLabel"

            val dot = View(ctx)
            val dotSize = dp(14)
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (selected) {
                    setColor(Ui.color(ctx, R.color.baby_primary))
                    setStroke(dp(1), Ui.color(ctx, R.color.baby_primary))
                } else {
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), Ui.color(ctx, R.color.baby_hairline))
                }
            }
            val dotLp = LinearLayout.LayoutParams(dotSize, dotSize)
            dotLp.marginEnd = dp(10)
            row.addView(dot, dotLp)

            val name = Ui.text(ctx, label, 14f, R.color.baby_on_surface, bold = selected)
            name.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            row.addView(
                name,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )

            val pill = Ui.sourcePill(ctx, pillLabel)
            pill.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val pillLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            pillLp.marginStart = dp(4)
            row.addView(pill, pillLp)

            row.setOnClickListener {
                selectedReason = if (selectedReason == label) null else label
                renderReasons()
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = dp(8)
            list.addView(row, lp)
        }
    }

    private fun saveRecord() {
        val ctx = requireContext()
        val reason = selectedReason
        if (reason.isNullOrBlank()) {
            Toast.makeText(ctx, getString(R.string.quick_note_need_reason), Toast.LENGTH_SHORT).show()
            return
        }
        val db = AppDb(ctx)
        db.ensureBaby()
        val now = System.currentTimeMillis()
        val id = db.insertManualEvent(now - 60_000L, now, 60_000, null)
        if (selectedType == "non") {
            db.recordCorrection(id, "false_positive")
        } else {
            db.setEventStatus(id, "confirmed")
        }
        // Persist what the caregiver chose; it remains explicitly parent-entered.
        db.insertCause(id, reason)
        val host = activity as? MainActivity
        dismiss()
        host?.refreshAfterQuickNote()
    }
}
