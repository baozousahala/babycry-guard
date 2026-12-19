package com.babycry.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Home shell with a 4-tab bottom navigation (首页 / 时间线 / 回顾 / 设置).
 * The home tab hosts the three-state status card and polls [MonitorState].
 */
class MainActivity : AppCompatActivity() {

    private lateinit var db: AppDb
    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private var currentTab = 0
    private var reviewDays = 7
    private var timelineFilter = "all"
    private lateinit var contentHost: FrameLayout
    private lateinit var navItems: MutableList<TextView>

    // Home status-card dynamic views.
    private var statusCard: LinearLayout? = null
    private var statusTitle: TextView? = null
    private var statusSub: TextView? = null
    private var metricRow: LinearLayout? = null
    private var confText: TextView? = null
    private var volText: TextView? = null
    private var cryTimerText: TextView? = null
    private var cryHintText: TextView? = null
    private var primaryBtn: com.google.android.material.button.MaterialButton? = null
    private var secondaryBtn: com.google.android.material.button.MaterialButton? = null
    private var recentContainer: LinearLayout? = null

    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        prefs.micGranted = it; prefs.manualMode = !it
        if (currentTab == 0) showTab(0)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AppDb(this); db.ensureBaby()
        prefs = Prefs(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Ui.color(this, R.color.baby_bg))
        contentHost = FrameLayout(this)
        root.addView(contentHost, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(buildNavBar())
        setContentView(root)

        showTab(if (intent.getBooleanExtra("go_settings", false)) 3 else 0)
    }

    override fun onResume() {
        super.onResume()
        if (currentTab == 0) {
            renderRecentEvents()
            handler.post(ticker)
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    // ---- bottom navigation ----

    private fun buildNavBar(): LinearLayout {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER
        bar.setBackgroundColor(Ui.color(this, R.color.baby_surface))
        bar.elevation = Ui.dp(this, 8).toFloat()

        val labels = listOf(
            getString(R.string.nav_home), getString(R.string.nav_timeline),
            getString(R.string.nav_review), getString(R.string.nav_settings))
        val emojis = listOf("🌙", "🕒", "📊", "⚙")
        navItems = ArrayList()
        labels.forEachIndexed { i, label ->
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            item.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8))
            item.isClickable = true
            val em = TextView(this)
            em.text = emojis[i]
            em.textSize = 20f
            em.gravity = Gravity.CENTER
            val tx = TextView(this)
            tx.text = label
            tx.textSize = 12f
            tx.gravity = Gravity.CENTER
            item.addView(em)
            item.addView(tx)
            item.setOnClickListener { showTab(i) }
            bar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            navItems.add(tx)
        }
        return bar
    }

    private fun updateNavSelection(index: Int) {
        navItems.forEachIndexed { i, t ->
            val selected = i == index
            t.setTextColor(Ui.color(this, if (selected) R.color.baby_primary else R.color.baby_on_surface_faint))
            t.typeface = if (selected) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
        }
    }

    private fun showTab(index: Int) {
        currentTab = index
        handler.removeCallbacks(ticker)
        updateNavSelection(index)
        statusCard = null; statusTitle = null; statusSub = null
        metricRow = null; confText = null; volText = null; cryTimerText = null
        cryHintText = null
        primaryBtn = null; secondaryBtn = null; recentContainer = null
        contentHost.removeAllViews()
        when (index) {
            0 -> contentHost.addView(buildHome())
            1 -> contentHost.addView(buildTimeline())
            2 -> contentHost.addView(buildReview(reviewDays))
            3 -> contentHost.addView(buildSettings())
        }
        if (index == 0) handler.post(ticker)
    }

    private val ticker = object : Runnable {
        override fun run() {
            updateHomeStatus()
            handler.postDelayed(this, 500)
        }
    }

    // ---- home ----

    private fun buildHome(): View {
        val scroll = android.widget.ScrollView(this)
        scroll.setBackgroundColor(Ui.color(this, R.color.baby_bg))
        scroll.isFillViewport = true
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val pad = Ui.dp(this, 16)
        root.setPadding(pad, Ui.dp(this, 20), pad, Ui.dp(this, 32))
        scroll.addView(root)

        // status card (three states share one structure)
        statusCard = Ui.card(this, paddingDp = 20, cornerDp = 20)
        statusTitle = Ui.text(this, getString(R.string.home_ready_title), 22f, R.color.baby_on_surface, bold = true)
        statusSub = Ui.text(this, getString(R.string.home_ready_sub), 13f, R.color.baby_on_surface_dim)
        statusCard!!.addView(statusTitle)
        statusCard!!.addView(statusSub)
        statusCard!!.addView(Ui.vspace(this, 12))

        metricRow = LinearLayout(this)
        metricRow!!.orientation = LinearLayout.VERTICAL
        confText = Ui.text(this, "", 14f, R.color.baby_on_surface_dim)
        volText = Ui.text(this, "", 14f, R.color.baby_on_surface_dim)
        metricRow!!.addView(confText)
        metricRow!!.addView(volText)
        statusCard!!.addView(metricRow)

        cryTimerText = Ui.text(this, "", 30f, R.color.baby_attention, bold = true)
        statusCard!!.addView(cryTimerText)
        statusCard!!.addView(Ui.vspace(this, 8))
        cryHintText = Ui.text(this, getString(R.string.home_crying_hint), 13f, R.color.baby_on_surface_dim)
        statusCard!!.addView(cryHintText)

        statusCard!!.addView(Ui.vspace(this, 16))
        primaryBtn = Ui.primaryButton(this, getString(R.string.home_start))
        secondaryBtn = Ui.ghostButton(this, getString(R.string.home_manual))
        statusCard!!.addView(primaryBtn)
        statusCard!!.addView(Ui.vspace(this, 12))
        statusCard!!.addView(secondaryBtn)
        root.addView(statusCard)

        // system-boundary notices (permission / battery / offline)
        if (prefs.manualMode) {
            root.addView(Ui.notice(this, "danger", getString(R.string.monitor_manual_mode),
                getString(R.string.perm_revoked)))
        }
        root.addView(Ui.notice(this, "warn", getString(R.string.battery_opt), ""))
        root.addView(Ui.notice(this, "ok", getString(R.string.offline_ok), ""))

        // recent events
        root.addView(Ui.sectionTitle(this, getString(R.string.recent_events)))
        recentContainer = LinearLayout(this)
        recentContainer!!.orientation = LinearLayout.VERTICAL
        root.addView(recentContainer)
        renderRecentEvents()

        updateHomeStatus()
        return scroll
    }

    private fun updateHomeStatus() {
        val card = statusCard ?: return
        val title = statusTitle ?: return
        val sub = statusSub ?: return
        val metric = metricRow ?: return
        val conf = confText ?: return
        val vol = volText ?: return
        val timer = cryTimerText ?: return
        val pBtn = primaryBtn ?: return
        val sBtn = secondaryBtn ?: return

        val running = MonitorState.running
        val crying = MonitorState.crying

        pBtn.setOnClickListener { toggleMonitoring() }
        sBtn.setOnClickListener { startActivity(Intent(this, ManualRecordActivity::class.java)) }

        when {
            running && crying -> {
                card.background = Ui.rounded(this, R.color.baby_attention_soft, 20, R.color.baby_attention, 2)
                title.setTextColor(Ui.color(this, R.color.baby_attention))
                title.text = getString(R.string.home_crying_title)
                val secs = ((System.currentTimeMillis() - MonitorState.cryStartedAtMs) / 1000).toInt().coerceAtLeast(0)
                sub.text = getString(R.string.home_crying_sub, secs)
                timer.text = "${secs}s"
                timer.visibility = View.VISIBLE
                metric.visibility = View.GONE
                pBtn.text = getString(R.string.home_ack)
                pBtn.visibility = View.VISIBLE
                sBtn.text = getString(R.string.home_not_cry)
                sBtn.setOnClickListener { markCurrentCryFalsePositive() }
                sBtn.visibility = View.VISIBLE
            }
            running -> {
                card.background = Ui.rounded(this, R.color.baby_surface, 20)
                title.setTextColor(Ui.color(this, R.color.baby_success))
                title.text = getString(R.string.home_monitoring_title)
                sub.text = getString(R.string.home_monitoring_sub)
                timer.visibility = View.GONE
                metric.visibility = View.VISIBLE
                conf.text = getString(R.string.home_conf) + ": " + String.format(Locale.US, "%.3f", MonitorState.lastScore)
                vol.text = getString(R.string.home_volume) + ": " + String.format(Locale.US, "%.1f dB", MonitorState.lastDb)
                pBtn.text = getString(R.string.monitor_stop)
                pBtn.visibility = View.VISIBLE
                sBtn.text = getString(R.string.home_manual)
                sBtn.setOnClickListener { startActivity(Intent(this, ManualRecordActivity::class.java)) }
                sBtn.visibility = View.VISIBLE
            }
            else -> {
                card.background = Ui.rounded(this, R.color.baby_surface, 20)
                title.setTextColor(Ui.color(this, R.color.baby_on_surface))
                title.text = getString(R.string.home_ready_title)
                sub.text = getString(R.string.home_ready_sub)
                timer.visibility = View.GONE
                metric.visibility = View.GONE
                pBtn.text = getString(R.string.home_start)
                pBtn.visibility = View.VISIBLE
                sBtn.text = getString(R.string.home_manual)
                sBtn.setOnClickListener { startActivity(Intent(this, ManualRecordActivity::class.java)) }
                sBtn.visibility = View.VISIBLE
            }
        }
        cryHintText?.visibility = if (crying) View.VISIBLE else View.GONE
    }

    private fun toggleMonitoring() {
        if (MonitorState.running) {
            MonitorService.stop(this)
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED) {
                prefs.manualMode = true
                micPerm.launch(Manifest.permission.RECORD_AUDIO)
                return
            }
            if (prefs.manualMode) {
                prefs.manualMode = false
            }
            MonitorService.start(this)
        }
    }

    private fun markCurrentCryFalsePositive() {
        MonitorState.dismissCurrent = true
        Toast.makeText(this, getString(R.string.btn_dismiss), Toast.LENGTH_SHORT).show()
    }

    private fun renderRecentEvents() {
        val container = recentContainer ?: return
        container.removeAllViews()
        val events = db.listEvents(6)
        if (events.isEmpty()) {
            val tv = Ui.text(this, getString(R.string.no_events), 14f, R.color.baby_on_surface_dim)
            tv.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
            container.addView(tv)
            return
        }
        for (e in events) {
            val card = Ui.card(this, paddingDp = 14)
            val src = if (e.source == "auto") getString(R.string.event_source_auto) else getString(R.string.event_source_manual)
            val status = statusLabel(e.status)
            val t1 = Ui.text(this, TimeUtils.fmtClockMs(AppDb.parseMs(e.startedAt)) + " · " + src + " · " + status,
                12f, R.color.baby_on_surface_dim)
            val t2 = Ui.text(this, getString(R.string.event_duration) + " " + (e.durationMs / 1000.0) + "s",
                16f, R.color.baby_on_surface, bold = true)
            card.addView(t1)
            card.addView(t2)
            card.setOnClickListener {
                startActivity(Intent(this, EventDetailActivity::class.java)
                    .putExtra(EventDetailActivity.EXTRA_EVENT_ID, e.id))
            }
            container.addView(card)
        }
    }

    private fun statusLabel(status: String): String = when (status) {
        "confirmed" -> getString(R.string.event_status_confirmed)
        "dismissed" -> getString(R.string.event_status_dismissed)
        else -> getString(R.string.event_status_candidate)
    }

    // ---- timeline ----

    /** Build a themed scrollable content view for a tab (does NOT call setContentView). */
    private fun tabContent(bottomPaddingDp: Int = 32): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Ui.color(this, R.color.baby_bg))
        scroll.isFillViewport = true
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val pad = Ui.dp(this, 16)
        root.setPadding(pad, Ui.dp(this, 20), pad, Ui.dp(this, bottomPaddingDp))
        scroll.addView(root, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return scroll to root
    }

    private fun buildTimeline(): View {
        val (scroll, root) = tabContent()
        root.addView(Ui.text(this, getString(R.string.timeline_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 12))

        // filter chips
        val filterRow = LinearLayout(this)
        filterRow.orientation = LinearLayout.HORIZONTAL
        val filters = listOf(
            getString(R.string.timeline_filter_all), getString(R.string.timeline_filter_auto),
            getString(R.string.timeline_filter_manual))
        val codes = listOf("all", "auto", "manual")
        codes.forEachIndexed { i, code ->
            val chip = Ui.chip(this, filters[i], R.color.baby_primary, R.color.baby_on_primary, selected = code == timelineFilter)
            chip.setOnClickListener { timelineFilter = code; showTab(1) }
            filterRow.addView(chip)
            filterRow.addView(Ui.hspace(this, 8))
        }
        root.addView(filterRow)
        root.addView(Ui.vspace(this, 8))

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        root.addView(list)
        renderTimeline(list)
        return scroll
    }

    private fun renderTimeline(list: LinearLayout) {
        list.removeAllViews()
        val events = db.listEvents(300).filter { timelineFilter == "all" || it.source == timelineFilter }
        if (events.isEmpty()) {
            val empty = Ui.card(this)
            empty.addView(Ui.text(this, getString(R.string.empty_timeline_title), 16f, R.color.baby_on_surface, bold = true))
            empty.addView(Ui.text(this, getString(R.string.empty_timeline_body), 13f, R.color.baby_on_surface_dim))
            list.addView(empty)
            return
        }
        var lastDate = ""
        for (e in events) {
            val date = TimeUtils.fmtDate(AppDb.parseMs(e.startedAt))
            if (date != lastDate) {
                lastDate = date
                list.addView(Ui.sectionTitle(this, date))
            }
            val card = Ui.card(this, paddingDp = 14)
            val src = if (e.source == "auto") getString(R.string.event_source_auto) else getString(R.string.event_source_manual)
            val status = statusLabel(e.status)
            card.addView(Ui.text(this,
                TimeUtils.fmtClockMs(AppDb.parseMs(e.startedAt)) + " · " + src + " · " + status,
                12f, R.color.baby_on_surface_dim))
            card.addView(Ui.text(this, getString(R.string.event_duration) + " " + (e.durationMs / 1000.0) + "s",
                16f, R.color.baby_on_surface, bold = true))
            val causes = db.causesForEvent(e.id)
            if (causes.isNotEmpty()) {
                card.addView(Ui.text(this, getString(R.string.detail_cause_label) + ": " + causes.joinToString(" · "),
                    12f, R.color.baby_secondary))
            }
            card.setOnClickListener {
                startActivity(Intent(this, EventDetailActivity::class.java)
                    .putExtra(EventDetailActivity.EXTRA_EVENT_ID, e.id))
            }
            list.addView(card)
        }
    }

    // ---- review ----

    private fun buildReview(days: Int): View {
        val (scroll, root) = tabContent()
        root.addView(Ui.text(this, getString(R.string.review_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 12))

        // range switch
        val rangeRow = LinearLayout(this)
        rangeRow.orientation = LinearLayout.HORIZONTAL
        val r7 = Ui.chip(this, getString(R.string.review_range_7), R.color.baby_primary, R.color.baby_on_primary, selected = days == 7)
        val r30 = Ui.chip(this, getString(R.string.review_range_30), R.color.baby_primary, R.color.baby_on_primary, selected = days == 30)
        r7.setOnClickListener { reviewDays = 7; showTab(2) }
        r30.setOnClickListener { reviewDays = 30; showTab(2) }
        rangeRow.addView(r7); rangeRow.addView(Ui.hspace(this, 8)); rangeRow.addView(r30)
        root.addView(rangeRow)
        root.addView(Ui.vspace(this, 16))

        val stats = db.reviewStats(days)

        // 2x2 stat tiles
        val tiles = LinearLayout(this)
        tiles.orientation = LinearLayout.VERTICAL
        val row1 = LinearLayout(this); row1.orientation = LinearLayout.HORIZONTAL
        val row2 = LinearLayout(this); row2.orientation = LinearLayout.HORIZONTAL
        row1.addView(statTile(getString(R.string.review_count), stats.cryCount.toString()), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row1.addView(Ui.hspace(this, 12))
        row1.addView(statTile(getString(R.string.review_duration), fmtMin(stats.totalDurationMs)), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(statTile(getString(R.string.review_night), stats.nightCryCount.toString()), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(Ui.hspace(this, 12))
        row2.addView(statTile(getString(R.string.review_avg_calm), stats.avgCalmAfterMin?.let { String.format(Locale.US, "%.0f 分", it) } ?: "—"),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tiles.addView(row1)
        tiles.addView(Ui.vspace(this, 12))
        tiles.addView(row2)
        root.addView(tiles)

        root.addView(Ui.sectionTitle(this, getString(R.string.review_by_hour)))
        root.addView(buildHourChart(stats.byHour))

        root.addView(Ui.sectionTitle(this, getString(R.string.review_patterns)))
        val patternCard = Ui.card(this)
        if (!stats.patternsAllowed) {
            patternCard.addView(Ui.text(this, getString(R.string.review_patterns_degraded), 13f, R.color.baby_on_surface_dim))
        } else {
            patternCard.addView(Ui.text(this, getString(R.string.review_patterns_decl), 13f, R.color.baby_on_surface_dim))
            // P1: full pattern hints not implemented; descriptive by-hour distribution is shown above.
            patternCard.addView(Ui.text(this, getString(R.string.review_patterns_decl), 13f, R.color.baby_on_surface_dim))
        }
        root.addView(patternCard)
        return scroll
    }

    private fun statTile(label: String, value: String): LinearLayout {
        val t = Ui.card(this, paddingDp = 16)
        t.addView(Ui.text(this, label, 12f, R.color.baby_on_surface_dim))
        t.addView(Ui.text(this, value, 28f, R.color.baby_on_surface, bold = true))
        return t
    }

    private fun fmtMin(ms: Long): String {
        val min = ms / 60000.0
        return if (min >= 60) String.format(Locale.US, "%.1f 时", min / 60.0) else String.format(Locale.US, "%.0f 分", min)
    }

    private fun buildHourChart(byHour: Map<Int, Int>): LinearLayout {
        val chart = Ui.card(this, paddingDp = 12)
        val max = (byHour.values.maxOrNull() ?: 0).coerceAtLeast(1)
        val maxH = Ui.dp(this, 72)
        val barRow = LinearLayout(this)
        barRow.orientation = LinearLayout.HORIZONTAL
        barRow.gravity = Gravity.BOTTOM
        barRow.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxH)
        for (h in 0..23) {
            val count = byHour[h] ?: 0
            val hpx = if (count > 0) Ui.dp(this, 6) + (count.toFloat() / max * (maxH - Ui.dp(this, 6))).toInt() else Ui.dp(this, 2)
            val bar = View(this)
            bar.background = Ui.rounded(this, if (count > 0) R.color.baby_primary else R.color.baby_surface_3, 2)
            val lp = LinearLayout.LayoutParams(Ui.dp(this, 10), hpx)
            lp.gravity = Gravity.BOTTOM
            lp.rightMargin = Ui.dp(this, 1)
            barRow.addView(bar, lp)
        }
        chart.addView(barRow)
        chart.addView(Ui.text(this, "0        6       12       18       23 时", 10f, R.color.baby_on_surface_faint))
        return chart
    }

    // ---- settings ----

    private fun buildSettings(): View {
        val (scroll, root) = tabContent()
        root.addView(Ui.text(this, getString(R.string.settings_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 12))

        val s = db.getSettings()

        // monitoring threshold
        root.addView(Ui.sectionTitle(this, getString(R.string.settings_threshold)))
        val thrRow = LinearLayout(this); thrRow.orientation = LinearLayout.HORIZONTAL
        listOf(0.80, 0.70, 0.50).forEach { v ->
            val chip = Ui.chip(this, String.format(Locale.US, "%.2f", v), R.color.baby_primary, R.color.baby_on_primary, selected = Math.abs(s.threshold - v) < 0.001)
            chip.setOnClickListener {
                s.threshold = v; db.saveSettings(s); showTab(3)
            }
            thrRow.addView(chip); thrRow.addView(Ui.hspace(this, 8))
        }
        root.addView(thrRow)
        root.addView(Ui.text(this, getString(R.string.settings_threshold_ref), 12f, R.color.baby_on_surface_faint))

        // notifications
        root.addView(Ui.sectionTitle(this, getString(R.string.settings_notify)))
        root.addView(switchRow(getString(R.string.settings_notify), getString(R.string.settings_notify_sub), s.notifyEnabled) { v ->
            s.notifyEnabled = v; db.saveSettings(s)
        })
        val quietCard = Ui.card(this)
        quietCard.addView(Ui.text(this, getString(R.string.settings_quiet), 15f, R.color.baby_on_surface, bold = true))
        quietCard.addView(Ui.text(this, getString(R.string.settings_quiet_sub) + " · " + s.quietHoursStart + "–" + s.quietHoursEnd, 13f, R.color.baby_on_surface_dim))
        root.addView(quietCard)

        // context hints
        root.addView(Ui.sectionTitle(this, getString(R.string.settings_context_hints)))
        root.addView(switchRow(getString(R.string.settings_context_hints), getString(R.string.settings_context_hints_desc), s.contextHintsEnabled) { v ->
            s.contextHintsEnabled = v; db.saveSettings(s)
        })

        // data
        root.addView(Ui.sectionTitle(this, getString(R.string.settings_retention)))
        val retCard = Ui.card(this)
        retCard.addView(Ui.text(this, getString(R.string.settings_retention_sub), 13f, R.color.baby_on_surface_dim))
        root.addView(retCard)

        root.addView(switchRow(getString(R.string.settings_save_clips), getString(R.string.settings_save_clips_p1), s.storeClips) { v ->
            s.storeClips = v; db.saveSettings(s)
        })
        root.addView(switchRow(getString(R.string.settings_personalize), getString(R.string.settings_personalize_desc), s.personalizeThreshold) { v ->
            s.personalizeThreshold = v; db.saveSettings(s)
        })

        // appearance
        root.addView(Ui.sectionTitle(this, getString(R.string.settings_theme)))
        val themeRow = LinearLayout(this); themeRow.orientation = LinearLayout.HORIZONTAL
        val themes = listOf(
            getString(R.string.settings_theme_dark) to 0,
            getString(R.string.settings_theme_light) to 1,
            getString(R.string.settings_theme_system) to 2)
        themes.forEach { (label, mode) ->
            val chip = Ui.chip(this, label, R.color.baby_primary, R.color.baby_on_primary, selected = prefs.themeMode == mode)
            chip.setOnClickListener {
                prefs.themeMode = mode
                App.applyTheme(this)
            }
            themeRow.addView(chip); themeRow.addView(Ui.hspace(this, 8))
        }
        root.addView(themeRow)

        // data & privacy / about entries
        root.addView(Ui.vspace(this, 16))
        val privacy = Ui.primaryButton(this, getString(R.string.privacy_data_title))
        privacy.setOnClickListener { startActivity(Intent(this, DataPrivacyActivity::class.java)) }
        root.addView(privacy)
        val about = Ui.ghostButton(this, getString(R.string.about_title))
        about.setOnClickListener { startActivity(Intent(this, AboutActivity::class.java)) }
        root.addView(about)

        root.addView(Ui.notice(this, "info", getString(R.string.settings_advanced_note), ""))
        root.addView(Ui.text(this, getString(R.string.settings_export_note), 12f, R.color.baby_on_surface_faint))
        return scroll
    }

    private fun switchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val card = Ui.card(this, paddingDp = 14)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        col.addView(Ui.text(this, title, 15f, R.color.baby_on_surface, bold = true))
        col.addView(Ui.text(this, sub, 12f, R.color.baby_on_surface_dim))
        val sw = SwitchCompat(this)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
        card.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(sw)
        return card
    }
}
