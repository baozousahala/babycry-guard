package com.babycry.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.babycry.app.ui.BackdropView
import com.babycry.app.ui.GaugeCardView
import com.babycry.app.ui.GaugeTrackView
import com.babycry.app.ui.HourChartView
import com.babycry.app.ui.HudToast
import com.babycry.app.ui.Motion
import com.babycry.app.ui.NavBarView
import com.babycry.app.ui.QuickNoteSheet
import com.babycry.app.ui.SentinelCoreView
import com.babycry.app.ui.SentinelMath
import com.babycry.app.ui.SentinelState
import com.babycry.app.ui.SentinelStateLogic
import com.babycry.app.ui.ToggleView
import com.babycry.app.ui.WaveformStripView
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Home shell with a 4-tab bottom navigation (首页 / 时间线 / 回顾 / 设置).
 * The home tab hosts the v3 Sentinel Core, driven strictly by [MonitorState].
 */
class MainActivity : AppCompatActivity() {

    private lateinit var db: AppDb
    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private var currentTab = 0
    private var reviewDays = 7
    private var timelineFilter = "all"

    private lateinit var rootHost: FrameLayout
    private lateinit var contentHost: FrameLayout
    private lateinit var navBar: NavBarView
    private var backdrop: BackdropView? = null
    private var fab: View? = null

    private var reducedMotion = false
    private var motionObserver: ContentObserver? = null
    private var lastState: SentinelState? = null
    private var currentScroll: ScrollView? = null

    companion object {
        private const val KEY_TAB = "main_tab"
        private const val KEY_SCROLL_Y = "main_scroll_y"
    }

    // Home dynamic views
    private var coreCard: View? = null
    private var sentinelCore: SentinelCoreView? = null
    private var waveform: WaveformStripView? = null
    private var coreStateLabel: TextView? = null
    private var alertBanner: LinearLayout? = null
    private var cryTimerText: TextView? = null
    private var cryHintText: TextView? = null
    private var gaugeConfidence: GaugeCardView? = null
    private var gaugeVolume: GaugeCardView? = null
    private var primaryBtn: MaterialButton? = null
    private var secondaryBtn: MaterialButton? = null
    private var recentContainer: LinearLayout? = null

    // Settings dynamic view
    private var settingsListenToggle: ToggleView? = null

    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        prefs.micGranted = granted
        prefs.manualMode = !granted
        if (currentTab == 0) showTab(0) else if (currentTab == 3) showTab(3)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AppDb(this); db.ensureBaby()
        prefs = Prefs(this)
        reducedMotion = Motion.isReduced(this)

        rootHost = FrameLayout(this)
        backdrop = BackdropView(this).also {
            it.setReducedMotion(reducedMotion)
            rootHost.addView(it, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        contentHost = FrameLayout(this)
        column.addView(contentHost, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        navBar = NavBarView(this).apply {
            onSelect = { showTab(it) }
            setSelected(0)
        }
        column.addView(navBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        rootHost.addView(column, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        fab = buildFab().also { view ->
            val lp = FrameLayout.LayoutParams(
                Ui.dp(this, 58), Ui.dp(this, 58),
                Gravity.BOTTOM or Gravity.END
            )
            lp.rightMargin = Ui.dp(this, 22)
            lp.bottomMargin = Ui.dp(this, 74)
            rootHost.addView(view, lp)
        }

        setContentView(rootHost)
        val initialTab = savedInstanceState?.getInt(KEY_TAB, 0)
            ?: if (intent.getBooleanExtra("go_settings", false)) 3 else 0
        val savedScrollY = savedInstanceState?.getInt(KEY_SCROLL_Y, 0) ?: 0
        showTab(initialTab)
        if (savedScrollY > 0) {
            currentScroll?.post { currentScroll?.scrollTo(0, savedScrollY) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, currentTab)
        currentScroll?.let { outState.putInt(KEY_SCROLL_Y, it.scrollY) }
    }

    override fun onResume() {
        super.onResume()
        val reduced = Motion.isReduced(this)
        if (reduced != reducedMotion) applyReducedMotion(reduced)
        registerMotionObserver()
        if (currentTab == 0) {
            renderRecentEvents()
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        } else if (currentTab == 3) {
            syncSettingsListening()
            handler.removeCallbacks(settingsSync)
            handler.post(settingsSync)
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(settingsSync)
        unregisterMotionObserver()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        unregisterMotionObserver()
        if (::rootHost.isInitialized) HudToast.clear(rootHost)
        super.onDestroy()
    }

    private fun registerMotionObserver() {
        if (motionObserver != null) return
        motionObserver = Motion.observe(this) { reduced -> applyReducedMotion(reduced) }
    }

    private fun unregisterMotionObserver() {
        motionObserver?.let { Motion.unobserve(this, it) }
        motionObserver = null
    }

    private fun applyReducedMotion(reduced: Boolean) {
        if (reducedMotion == reduced) return
        reducedMotion = reduced
        backdrop?.setReducedMotion(reduced)
        sentinelCore?.setReducedMotion(reduced)
        waveform?.setReducedMotion(reduced)
    }

    // ---- bottom navigation / page shell ----

    private fun buildFab(): View {
        val ctx = this
        val size = Ui.dp(ctx, 58)
        val primary = Ui.color(ctx, R.color.baby_primary)
        val fab = FrameLayout(ctx)
        fab.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            setGradientRadius(size * 0.65f)
            setGradientCenter(0.35f, 0.30f)
            setColors(intArrayOf(
                ColorUtils.blendARGB(primary, Color.WHITE, 0.45f),
                primary,
                ColorUtils.blendARGB(primary, Color.BLACK, 0.25f)
            ))
        }
        fab.elevation = Ui.dp(ctx, 8).toFloat()
        fab.contentDescription = getString(R.string.fab_quick_note)
        fab.isClickable = true
        fab.isFocusable = true

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val icon = ImageView(ctx)
        icon.setImageResource(R.drawable.ic_fab_plus)
        icon.imageTintList = android.content.res.ColorStateList.valueOf(
            Ui.color(ctx, R.color.baby_on_primary)
        )
        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        col.addView(icon, LinearLayout.LayoutParams(Ui.dp(ctx, 14), Ui.dp(ctx, 14)))
        val label = TextView(ctx)
        label.text = getString(R.string.quick_note_title)
        label.textSize = 10f
        label.setTextColor(Ui.color(ctx, R.color.baby_on_primary))
        label.typeface = android.graphics.Typeface.create(
            android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD
        )
        label.includeFontPadding = false
        label.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val llp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        llp.topMargin = Ui.dp(ctx, 1)
        col.addView(label, llp)
        fab.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        fab.setOnClickListener {
            if (!supportFragmentManager.isStateSaved) {
                QuickNoteSheet.newInstance().show(supportFragmentManager, "quick_note")
            }
        }
        return fab
    }

    private fun showTab(index: Int) {
        currentTab = index
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(settingsSync)
        navBar.setSelected(index)
        clearHomeRefs()
        settingsListenToggle = null
        contentHost.removeAllViews()
        fab?.visibility = if (index == 0 || index == 1) View.VISIBLE else View.GONE

        val view = when (index) {
            0 -> buildHome()
            1 -> buildTimeline()
            2 -> buildReview(reviewDays)
            else -> buildSettings()
        }
        contentHost.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        currentScroll = view as? ScrollView
        if (!reducedMotion) {
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(260L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        } else {
            view.alpha = 1f
        }
        if (index == 0) handler.post(ticker)
        if (index == 3) handler.postDelayed(settingsSync, 300L)
    }

    private fun clearHomeRefs() {
        coreCard = null
        sentinelCore = null
        waveform = null
        coreStateLabel = null
        alertBanner = null
        cryTimerText = null
        cryHintText = null
        gaugeConfidence = null
        gaugeVolume = null
        primaryBtn = null
        secondaryBtn = null
        recentContainer = null
        lastState = null
    }

    private fun tabContent(bottomPaddingDp: Int = 32): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.TRANSPARENT)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val padH = Ui.dp(this, 20)
        root.setPadding(padH, Ui.dp(this, 16), padH, Ui.dp(this, bottomPaddingDp))
        scroll.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return scroll to root
    }

    private fun screenHead(kicker: String, title: String, sub: String? = null): LinearLayout {
        val head = LinearLayout(this)
        head.orientation = LinearLayout.VERTICAL
        head.addView(Ui.kicker(this, kicker))
        val h1 = Ui.text(this, title, 28f, R.color.baby_on_surface, bold = true)
        val h1lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        h1lp.topMargin = Ui.dp(this, 5)
        head.addView(h1, h1lp)
        if (!sub.isNullOrEmpty()) {
            val s = Ui.text(this, sub, 12f, R.color.baby_on_surface_dim)
            s.setLineSpacing(0f, 1.35f)
            val slp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            slp.topMargin = Ui.dp(this, 6)
            head.addView(s, slp)
        }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = Ui.dp(this, 16)
        head.layoutParams = lp
        return head
    }

    private fun chipScrollRow(): Pair<HorizontalScrollView, LinearLayout> {
        val hsv = HorizontalScrollView(this)
        hsv.isHorizontalScrollBarEnabled = false
        hsv.clipToPadding = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        hsv.addView(row, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return hsv to row
    }

    // ---- home ----

    private fun currentSentinelState(): SentinelState =
        SentinelStateLogic.from(MonitorState.running, MonitorState.detectorState, MonitorState.crying)

    private val ticker = object : Runnable {
        override fun run() {
            if (currentTab != 0) return
            val st = currentSentinelState()
            if (st != lastState) {
                lastState = st
                applySentinelState(st, animate = !reducedMotion, announce = true)
            }
            updateHomeStatus(st)
            handler.postDelayed(this, 500L)
        }
    }

    private fun buildHome(): View {
        val (scroll, root) = tabContent()
        root.addView(screenHead(
            getString(R.string.kicker_sentinel_core),
            getString(R.string.welcome_title),
            getString(R.string.home_subtitle)
        ))

        val card = Ui.glassCard(this, paddingDp = 16, cornerDp = 14)
        card.isClickable = true
        card.isFocusable = true
        card.setOnClickListener { toggleMonitoring() }
        coreCard = card

        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL
        val label = Ui.text(this, getString(R.string.core_label), 14f, R.color.baby_on_surface, bold = true)
        topRow.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        coreStateLabel = Ui.mono(
            this, "STANDBY", 11f, R.color.baby_on_surface_dim,
            bold = true, letterSpacingEm = 0.08f
        )
        topRow.addView(coreStateLabel)
        card.addView(topRow)

        val core = SentinelCoreView(this)
        core.setReducedMotion(reducedMotion)
        sentinelCore = core
        val coreLp = LinearLayout.LayoutParams(Ui.dp(this, 150), Ui.dp(this, 150))
        coreLp.gravity = Gravity.CENTER_HORIZONTAL
        coreLp.topMargin = Ui.dp(this, 2)
        card.addView(core, coreLp)

        val hint = Ui.text(
            this, getString(R.string.core_hint), 12f, R.color.baby_on_surface_dim,
            gravity = Gravity.CENTER
        )
        val hlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        hlp.topMargin = Ui.dp(this, 4)
        hlp.bottomMargin = Ui.dp(this, 4)
        card.addView(hint, hlp)

        val alert = LinearLayout(this)
        alert.orientation = LinearLayout.HORIZONTAL
        alert.gravity = Gravity.CENTER_VERTICAL
        alert.visibility = View.GONE
        alert.background = Ui.rounded(this, R.color.baby_attention_soft, 10, R.color.baby_attention, 1)
        alert.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8))
        alertBanner = alert
        cryTimerText = Ui.mono(this, "0s", 22f, R.color.baby_attention, bold = true, letterSpacingEm = 0f)
        val tlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        tlp.marginEnd = Ui.dp(this, 10)
        alert.addView(cryTimerText, tlp)
        cryHintText = Ui.text(this, "", 11f, R.color.baby_on_surface_dim)
        cryHintText!!.setLineSpacing(0f, 1.3f)
        alert.addView(cryHintText, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))
        val alp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        alp.bottomMargin = Ui.dp(this, 8)
        card.addView(alert, alp)

        val wave = WaveformStripView(this)
        wave.setReducedMotion(reducedMotion)
        waveform = wave
        val wlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48))
        wlp.topMargin = Ui.dp(this, 6)
        wlp.bottomMargin = Ui.dp(this, 2)
        card.addView(wave, wlp)

        root.addView(card)

        val gauges = LinearLayout(this)
        gauges.orientation = LinearLayout.HORIZONTAL
        val conf = GaugeCardView(this, getString(R.string.gauge_confidence), R.color.baby_primary)
        val vol = GaugeCardView(this, getString(R.string.gauge_volume), R.color.baby_secondary)
        gaugeConfidence = conf
        gaugeVolume = vol
        val cLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        cLp.marginEnd = Ui.dp(this, 5)
        val vLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        vLp.marginStart = Ui.dp(this, 5)
        gauges.addView(conf, cLp)
        gauges.addView(vol, vLp)
        val glp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        glp.bottomMargin = Ui.dp(this, 12)
        root.addView(gauges, glp)

        val btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        primaryBtn = Ui.primaryPillButton(this, getString(R.string.home_start))
        secondaryBtn = Ui.ghostPillButton(this, getString(R.string.home_manual))
        val pLp = LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f)
        pLp.marginEnd = Ui.dp(this, 5)
        val sLp = LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f)
        sLp.marginStart = Ui.dp(this, 5)
        btnRow.addView(primaryBtn, pLp)
        btnRow.addView(secondaryBtn, sLp)
        val blp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        blp.bottomMargin = Ui.dp(this, 10)
        root.addView(btnRow, blp)
        primaryBtn?.setOnClickListener { handlePrimaryAction() }
        secondaryBtn?.setOnClickListener { handleSecondaryAction() }

        if (prefs.manualMode) {
            root.addView(Ui.notice(
                this, "danger",
                getString(R.string.monitor_manual_mode),
                getString(R.string.perm_revoked)
            ))
        }
        root.addView(Ui.notice(this, "warn", getString(R.string.battery_opt), ""))
        root.addView(Ui.notice(this, "ok", getString(R.string.offline_ok), ""))

        root.addView(Ui.sectionHead(this, getString(R.string.recent_events)))
        recentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(recentContainer)
        renderRecentEvents()

        val st = currentSentinelState()
        lastState = st
        applySentinelState(st, animate = false, announce = false)
        updateHomeStatus(st)
        return scroll
    }

    private fun applySentinelState(st: SentinelState, animate: Boolean, announce: Boolean) {
        sentinelCore?.setState(st, animate)
        waveform?.setState(st)
        coreStateLabel?.let { tv ->
            tv.text = getString(when (st) {
                SentinelState.STANDBY -> R.string.state_standby
                SentinelState.LISTENING -> R.string.state_listening
                SentinelState.ALERT -> R.string.state_alert
            })
            tv.setTextColor(Ui.color(this, when (st) {
                SentinelState.STANDBY -> R.color.baby_standby_text
                SentinelState.LISTENING -> R.color.baby_primary
                SentinelState.ALERT -> R.color.baby_attention
            }))
        }
        if (announce) {
            val text = getString(when (st) {
                SentinelState.STANDBY -> R.string.a11y_state_standby
                SentinelState.LISTENING -> R.string.a11y_state_listening
                SentinelState.ALERT -> R.string.a11y_state_alert
            })
            coreCard?.announceForAccessibility(text)
        }
    }

    private fun updateHomeStatus(st: SentinelState) {
        val pBtn = primaryBtn ?: return
        val sBtn = secondaryBtn ?: return
        val secs = if (st == SentinelState.ALERT) {
            ((System.currentTimeMillis() - MonitorState.cryStartedAtMs) / 1000L)
                .coerceAtLeast(0L).toInt()
        } else {
            0
        }

        when (st) {
            SentinelState.STANDBY -> {
                pBtn.text = getString(R.string.home_start)
                sBtn.text = getString(R.string.home_manual)
                gaugeConfidence?.bind("--.-", "%", 0f, animate = false)
                gaugeVolume?.bind("--.-", "dB", 0f, animate = false)
            }
            SentinelState.LISTENING -> {
                pBtn.text = getString(R.string.monitor_stop)
                sBtn.text = getString(R.string.home_manual)
                bindLiveGauges()
            }
            SentinelState.ALERT -> {
                pBtn.text = getString(R.string.home_ack)
                sBtn.text = getString(R.string.home_not_cry)
                bindLiveGauges()
            }
        }

        alertBanner?.visibility = if (st == SentinelState.ALERT) View.VISIBLE else View.GONE
        if (st == SentinelState.ALERT) {
            cryTimerText?.text = "${secs}s"
            cryHintText?.text = getString(R.string.home_crying_sub, secs) + " · " +
                getString(R.string.home_crying_hint)
        } else {
            cryHintText?.text = ""
        }

        val stateDesc = getString(when (st) {
            SentinelState.STANDBY -> R.string.a11y_state_standby
            SentinelState.LISTENING -> R.string.a11y_state_listening
            SentinelState.ALERT -> R.string.a11y_state_alert
        })
        val actionDesc = getString(if (MonitorState.running) R.string.monitor_stop else R.string.home_start)
        val desc = getString(R.string.a11y_core_state, stateDesc, actionDesc)
        if (coreCard?.contentDescription != desc) coreCard?.contentDescription = desc
    }

    private fun bindLiveGauges() {
        val score = MonitorState.lastScore.takeIf { it.isFinite() } ?: 0f
        val db = MonitorState.lastDb.takeIf { it.isFinite() } ?: -80.0
        val conf = SentinelMath.gaugePercent(score)
        gaugeConfidence?.bind(
            String.format(Locale.US, "%.1f", conf), "%",
            score.coerceIn(0f, 1f),
            animate = !reducedMotion
        )
        gaugeVolume?.bind(
            String.format(Locale.US, "%.1f", db), "dB",
            SentinelMath.dbFill(db.toFloat()),
            animate = !reducedMotion
        )
    }

    private fun handlePrimaryAction() {
        if (currentSentinelState() == SentinelState.ALERT) {
            markCurrentCryFalsePositive(ack = true)
        } else {
            toggleMonitoring()
        }
    }

    private fun handleSecondaryAction() {
        if (currentSentinelState() == SentinelState.ALERT) {
            markCurrentCryFalsePositive(ack = false)
        } else {
            startActivity(Intent(this, ManualRecordActivity::class.java))
        }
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

    private fun markCurrentCryFalsePositive(ack: Boolean) {
        MonitorState.dismissCurrent = true
        HudToast.show(
            rootHost,
            getString(if (ack) R.string.toast_ack_confirmed else R.string.toast_not_cry_saved)
        )
    }

    private fun renderRecentEvents() {
        val container = recentContainer ?: return
        container.removeAllViews()
        val events = db.listEvents(6)
        if (events.isEmpty()) {
            val tv = Ui.text(this, getString(R.string.no_events), 13f, R.color.baby_on_surface_dim)
            tv.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), 0, Ui.dp(this, 8))
            container.addView(tv)
            return
        }
        events.forEachIndexed { i, e ->
            val card = buildEventCard(e)
            card.rotation = if (i % 2 == 0) -0.3f else 0.25f
            container.addView(card)
        }
    }

    private fun buildEventCard(e: EventRecord): LinearLayout {
        val causes = db.causesForEvent(e.id)
        val card = Ui.glassCard(this, paddingDp = 13, cornerDp = 14)

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val time = Ui.mono(
            this, TimeUtils.fmtClockMs(AppDb.parseMs(e.startedAt)), 13f,
            R.color.baby_on_surface
        )
        head.addView(time, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val kind = when {
            e.status == "dismissed" -> "non"
            e.source == "manual" -> "manual"
            else -> "auto"
        }
        val badgeRes = when (kind) {
            "non" -> R.string.badge_non
            "manual" -> R.string.badge_manual
            else -> R.string.badge_auto
        }
        head.addView(Ui.badge(this, getString(badgeRes), kind))
        card.addView(head)

        val title = Ui.text(this, eventTitle(e, causes), 14f, R.color.baby_on_surface, bold = true)
        val titleLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        titleLp.topMargin = Ui.dp(this, 8)
        card.addView(title, titleLp)

        val details = ArrayList<String>()
        details.add(getString(R.string.event_duration) + " " + fmtDuration(e.durationMs))
        e.confidence?.let {
            details.add(getString(R.string.event_confidence) + " " +
                String.format(Locale.US, "%.0f%%", it * 100.0))
        }
        e.babyState?.takeIf { it.isNotBlank() }?.let { details.add(it) }
        if (e.status == "candidate") details.add(statusLabel(e.status))
        val note = Ui.text(this, details.joinToString(" · "), 12f, R.color.baby_on_surface_dim)
        note.setLineSpacing(0f, 1.3f)
        val noteLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        noteLp.topMargin = Ui.dp(this, 4)
        card.addView(note, noteLp)

        if (SentinelMath.showsSourcePill(e.source, causes)) {
            val pill = Ui.sourcePill(this, getString(R.string.checklist_src_pill))
            val pillLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            pillLp.topMargin = Ui.dp(this, 8)
            card.addView(pill, pillLp)
        }
        card.setOnClickListener {
            startActivity(Intent(this, EventDetailActivity::class.java)
                .putExtra(EventDetailActivity.EXTRA_EVENT_ID, e.id))
        }
        return card
    }

    private fun eventTitle(e: EventRecord, causes: List<String>): String = when {
        causes.isNotEmpty() -> causes.joinToString(" · ")
        e.status == "dismissed" -> getString(R.string.badge_non)
        e.source == "auto" -> getString(R.string.event_reason_auto)
        else -> getString(R.string.event_source_manual)
    }

    private fun fmtDuration(ms: Int): String =
        String.format(Locale.US, "%.1fs", ms / 1000.0)

    private fun statusLabel(status: String): String = when (status) {
        "confirmed" -> getString(R.string.event_status_confirmed)
        "dismissed" -> getString(R.string.event_status_dismissed)
        else -> getString(R.string.event_status_candidate)
    }

    // ---- timeline ----

    private fun buildTimeline(): View {
        val (scroll, root) = tabContent()
        root.addView(screenHead(
            getString(R.string.kicker_timeline),
            getString(R.string.timeline_title),
            getString(R.string.timeline_sub)
        ))

        val (filterHsv, filterRow) = chipScrollRow()
        val filters = listOf(
            "all" to R.string.timeline_filter_all,
            "auto" to R.string.timeline_filter_auto,
            "manual" to R.string.timeline_filter_manual
        )
        filters.forEachIndexed { i, (code, labelRes) ->
            val chip = Ui.chip(
                this, getString(labelRes), R.color.baby_primary, R.color.baby_on_primary,
                selected = timelineFilter == code
            )
            chip.setOnClickListener { timelineFilter = code; showTab(1) }
            filterRow.addView(chip)
            if (i < filters.lastIndex) filterRow.addView(Ui.hspace(this, 8))
        }
        val fLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        fLp.bottomMargin = Ui.dp(this, 10)
        root.addView(filterHsv, fLp)

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        root.addView(list)
        renderTimeline(list)
        return scroll
    }

    private fun renderTimeline(list: LinearLayout) {
        list.removeAllViews()
        val events = db.listEvents(300).filter {
            timelineFilter == "all" || it.source == timelineFilter
        }
        if (events.isEmpty()) {
            val empty = Ui.glassCard(this, paddingDp = 14)
            empty.addView(Ui.text(
                this, getString(R.string.empty_timeline_title), 15f,
                R.color.baby_on_surface, bold = true
            ))
            val body = Ui.text(this, getString(R.string.empty_timeline_body), 12f, R.color.baby_on_surface_dim)
            body.setLineSpacing(0f, 1.35f)
            val blp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            blp.topMargin = Ui.dp(this, 4)
            empty.addView(body, blp)
            list.addView(empty)
            return
        }

        val groups = LinkedHashMap<String, MutableList<EventRecord>>()
        for (e in events) {
            val key = dayInfo(AppDb.parseMs(e.startedAt)).first
            groups.getOrPut(key) { ArrayList() }.add(e)
        }
        var idx = 0
        for ((_, groupEvents) in groups) {
            val firstMs = AppDb.parseMs(groupEvents.first().startedAt)
            list.addView(dayHeader(firstMs, groupEvents.size))
            for (e in groupEvents) {
                val card = buildEventCard(e)
                card.rotation = if (idx % 2 == 0) -0.6f else 0.5f
                list.addView(card)
                idx++
            }
        }
    }

    private fun dayHeader(firstMs: Long, count: Int): LinearLayout {
        val info = dayInfo(firstMs)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(Ui.text(this, info.first, 14f, R.color.baby_on_surface, bold = true))
        val week = Ui.mono(this, info.second, 10f, R.color.baby_primary, bold = true, letterSpacingEm = 0.06f)
        val wlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        wlp.marginStart = Ui.dp(this, 8)
        row.addView(week, wlp)
        val line = View(this)
        line.setBackgroundColor(Ui.color(this, R.color.baby_hairline))
        val llp = LinearLayout.LayoutParams(0, Ui.dp(this, 1), 1f)
        llp.marginStart = Ui.dp(this, 8)
        llp.marginEnd = Ui.dp(this, 8)
        row.addView(line, llp)
        row.addView(Ui.mono(
            this, getString(R.string.timeline_day_count, count), 10f,
            R.color.baby_on_surface_dim
        ))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = Ui.dp(this, 12)
        lp.bottomMargin = Ui.dp(this, 8)
        row.layoutParams = lp
        return row
    }

    private fun dayInfo(ms: Long): Pair<String, String> {
        val cal = Calendar.getInstance().apply { timeInMillis = ms }
        val today = Calendar.getInstance()
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        return when {
            sameDay(cal, today) -> "今天" to getString(R.string.timeline_today_upper)
            sameDay(cal, yesterday) -> "昨天" to getString(R.string.timeline_yesterday_upper)
            else -> {
                val date = String.format(
                    Locale.US, "%d月%d日",
                    cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)
                )
                val week = SimpleDateFormat("EEE", Locale.CHINA).format(Date(ms))
                date to week
            }
        }
    }

    private fun sameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    // ---- review ----

    private fun buildReview(days: Int): View {
        val (scroll, root) = tabContent()
        root.addView(screenHead(getString(R.string.kicker_review), getString(R.string.review_title)))

        val (rangeHsv, rangeRow) = chipScrollRow()
        val r7 = Ui.chip(
            this, getString(R.string.review_range_7), R.color.baby_primary,
            R.color.baby_on_primary, selected = days == 7
        )
        val r30 = Ui.chip(
            this, getString(R.string.review_range_30), R.color.baby_primary,
            R.color.baby_on_primary, selected = days == 30
        )
        r7.setOnClickListener { reviewDays = 7; showTab(2) }
        r30.setOnClickListener { reviewDays = 30; showTab(2) }
        rangeRow.addView(r7)
        rangeRow.addView(Ui.hspace(this, 8))
        rangeRow.addView(r30)
        val rlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        rlp.bottomMargin = Ui.dp(this, 12)
        root.addView(rangeHsv, rlp)

        val stats = db.reviewStats(days)
        val events = db.listEvents(1500)
        val todayStart = startOfToday()
        val dayMs = 86_400_000L
        val todayCount = countCries(events, todayStart, todayStart + dayMs)
        val yesterdayCount = countCries(events, todayStart - dayMs, todayStart)
        val delta = todayCount - yesterdayCount

        val hero = Ui.glassCard(this, paddingDp = 16, cornerDp = 14)
        hero.addView(Ui.mono(
            this, getString(R.string.review_today_cry).uppercase(Locale.ROOT),
            10f, R.color.baby_on_surface_dim, letterSpacingEm = 0.08f
        ))
        val numRow = LinearLayout(this)
        numRow.orientation = LinearLayout.HORIZONTAL
        numRow.gravity = Gravity.BOTTOM
        numRow.addView(Ui.mono(
            this, todayCount.toString(), 60f, R.color.baby_primary,
            bold = true, letterSpacingEm = 0f
        ))
        val unit = Ui.text(this, getString(R.string.review_today_unit), 15f, R.color.baby_on_surface_dim)
        val ulp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        ulp.marginStart = Ui.dp(this, 4)
        ulp.bottomMargin = Ui.dp(this, 8)
        numRow.addView(unit, ulp)
        val nlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        nlp.topMargin = Ui.dp(this, 2)
        hero.addView(numRow, nlp)
        val sign = if (delta >= 0) "+" else ""
        val deltaTv = Ui.text(
            this, getString(R.string.review_today_delta_fmt, sign, delta),
            11f, R.color.baby_on_surface_dim
        )
        deltaTv.setLineSpacing(0f, 1.3f)
        val dlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        dlp.topMargin = Ui.dp(this, 4)
        hero.addView(deltaTv, dlp)
        root.addView(hero)

        val chartCard = Ui.glassCard(this, paddingDp = 14, cornerDp = 14)
        chartCard.addView(Ui.text(
            this, getString(R.string.review_by_hour), 15f,
            R.color.baby_on_surface, bold = true
        ))
        val sub = Ui.mono(
            this, getString(R.string.review_current_hour_hint), 10f,
            R.color.baby_on_surface_faint, letterSpacingEm = 0.04f
        )
        val slp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        slp.topMargin = Ui.dp(this, 2)
        slp.bottomMargin = Ui.dp(this, 6)
        chartCard.addView(sub, slp)
        val chart = HourChartView(this)
        chart.setData(stats.byHour, Calendar.getInstance().get(Calendar.HOUR_OF_DAY), reducedMotion)
        chartCard.addView(chart, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 100)
        ))
        root.addView(chartCard)

        val rankCard = Ui.glassCard(this, paddingDp = 14, cornerDp = 14)
        rankCard.addView(Ui.text(
            this, getString(R.string.review_top_causes), 15f,
            R.color.baby_on_surface, bold = true
        ))
        val top = topCauses(days, 4)
        if (top.isEmpty()) {
            val empty = Ui.text(
                this, getString(R.string.review_top_causes_empty), 12f,
                R.color.baby_on_surface_dim
            )
            val elp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            elp.topMargin = Ui.dp(this, 8)
            rankCard.addView(empty, elp)
        } else {
            val maxN = top.first().second.coerceAtLeast(1)
            val pillLabel = getString(R.string.checklist_src_pill)
            top.forEachIndexed { i, (name, count) ->
                if (i > 0) rankCard.addView(divider())
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6))
                row.addView(Ui.text(this, name, 14f, R.color.baby_on_surface, bold = true))
                val pill = Ui.sourcePill(this, pillLabel)
                val plp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                plp.marginStart = Ui.dp(this, 6)
                row.addView(pill, plp)
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                row.addView(Ui.mono(
                    this, count.toString(), 13f, R.color.baby_primary,
                    bold = true, letterSpacingEm = 0f
                ))
                rankCard.addView(row, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
                val bar = GaugeTrackView(this, R.color.baby_primary, 6)
                bar.setFill(count.toFloat() / maxN.toFloat(), animate = false)
                val blp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 6)
                )
                blp.bottomMargin = Ui.dp(this, 6)
                rankCard.addView(bar, blp)
            }
        }
        root.addView(rankCard)

        val tiles = LinearLayout(this)
        tiles.orientation = LinearLayout.VERTICAL
        val avgCalm = stats.avgCalmAfterMin?.let {
            String.format(Locale.US, "%.0f 分", it)
        } ?: "—"
        tiles.addView(twoTileRow(
            statTile(getString(R.string.review_count), stats.cryCount.toString()),
            statTile(getString(R.string.review_duration), fmtMin(stats.totalDurationMs))
        ))
        tiles.addView(Ui.vspace(this, 10))
        tiles.addView(twoTileRow(
            statTile(getString(R.string.review_night), stats.nightCryCount.toString()),
            statTile(getString(R.string.review_avg_calm), avgCalm)
        ))
        val tlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        tlp.topMargin = Ui.dp(this, 4)
        tlp.bottomMargin = Ui.dp(this, 8)
        root.addView(tiles, tlp)

        root.addView(Ui.sectionHead(this, getString(R.string.review_patterns)))
        val patternCard = Ui.glassCard(this, paddingDp = 14)
        val patternText = if (!stats.patternsAllowed) {
            getString(R.string.review_patterns_degraded)
        } else {
            getString(R.string.review_patterns_decl)
        }
        val patternTv = Ui.text(this, patternText, 12f, R.color.baby_on_surface_dim)
        patternTv.setLineSpacing(0f, 1.35f)
        patternCard.addView(patternTv)
        root.addView(patternCard)

        return scroll
    }

    private fun statTile(label: String, value: String): LinearLayout {
        val card = Ui.glassCard(this, paddingDp = 12, cornerDp = 14)
        card.addView(Ui.mono(
            this, label.uppercase(Locale.ROOT), 10f,
            R.color.baby_on_surface_dim
        ))
        val valueTv = Ui.mono(
            this, value, 26f, R.color.baby_on_surface,
            bold = true, letterSpacingEm = 0f
        )
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = Ui.dp(this, 4)
        card.addView(valueTv, lp)
        return card
    }

    private fun twoTileRow(left: View, right: View): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val llp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        llp.marginEnd = Ui.dp(this, 5)
        val rlp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        rlp.marginStart = Ui.dp(this, 5)
        row.addView(left, llp)
        row.addView(right, rlp)
        return row
    }

    private fun fmtMin(ms: Long): String {
        val min = ms / 60_000.0
        return if (min >= 60) {
            String.format(Locale.US, "%.1f 时", min / 60.0)
        } else {
            String.format(Locale.US, "%.0f 分", min)
        }
    }

    private fun startOfToday(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun countCries(events: List<EventRecord>, startMs: Long, endMs: Long): Int =
        events.count { e ->
            val ms = AppDb.parseMs(e.startedAt)
            ms in startMs until endMs && e.status != "dismissed"
        }

    private fun topCauses(days: Int, limit: Int): List<Pair<String, Int>> {
        val sinceMs = System.currentTimeMillis() - days * 86_400_000L
        val counts = LinkedHashMap<String, Int>()
        for (e in db.listEvents(1500)) {
            val ms = AppDb.parseMs(e.startedAt)
            if (ms < sinceMs) break
            if (e.status == "dismissed") continue
            for (c in db.causesForEvent(e.id)) {
                counts[c] = (counts[c] ?: 0) + 1
            }
        }
        return counts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key }
            )
            .take(limit)
            .map { it.key to it.value }
    }

    // ---- settings ----

    private val settingsSync = object : Runnable {
        override fun run() {
            if (currentTab != 3) return
            val toggle = settingsListenToggle ?: return
            if (toggle.isChecked != MonitorState.running) {
                toggle.setChecked(MonitorState.running, animate = !reducedMotion)
            }
            handler.postDelayed(this, 500L)
        }
    }

    private fun syncSettingsListening() {
        if (currentTab == 3) {
            val toggle = settingsListenToggle ?: return
            if (toggle.isChecked != MonitorState.running) {
                toggle.setChecked(MonitorState.running, animate = false)
            }
        }
    }

    private fun buildSettings(): View {
        val (scroll, root) = tabContent()
        root.addView(screenHead(getString(R.string.kicker_settings), getString(R.string.settings_title)))
        val s = db.getSettings()

        // 1) 监测
        val monitorCard = Ui.glassCard(this, paddingDp = 14)
        monitorCard.addView(settingsGroupHeader(R.string.settings_monitor, R.string.settings_monitor_sub))
        val listenToggle = ToggleView(this).apply {
            contentDescription = getString(R.string.settings_listening) + "，" +
                getString(R.string.settings_listening_helper)
            isChecked = MonitorState.running
            onCheckedChange = { checked ->
                if (checked) startListeningFromSettings() else MonitorService.stop(this@MainActivity)
            }
        }
        settingsListenToggle = listenToggle
        monitorCard.addView(toggleRow(
            getString(R.string.settings_listening),
            getString(R.string.settings_listening_helper),
            listenToggle
        ))
        monitorCard.addView(divider())

        val thrLabel = Ui.text(
            this, getString(R.string.settings_threshold), 12f,
            R.color.baby_on_surface_dim
        )
        thrLabel.setLineSpacing(0f, 1.3f)
        val thrLabelLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        thrLabelLp.topMargin = Ui.dp(this, 10)
        monitorCard.addView(thrLabel, thrLabelLp)

        val (thrHsv, thrRow) = chipScrollRow()
        listOf(0.80, 0.70, 0.50).forEachIndexed { i, v ->
            val chip = Ui.chip(
                this, String.format(Locale.US, "%.2f", v),
                R.color.baby_primary, R.color.baby_on_primary,
                selected = Math.abs(s.threshold - v) < 0.001
            )
            chip.setOnClickListener {
                s.threshold = v
                db.saveSettings(s)
                showTab(3)
            }
            thrRow.addView(chip)
            if (i < 2) thrRow.addView(Ui.hspace(this, 8))
        }
        val thlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        thlp.topMargin = Ui.dp(this, 8)
        monitorCard.addView(thrHsv, thlp)

        val thrRef = Ui.text(
            this, getString(R.string.settings_threshold_ref), 10f,
            R.color.baby_on_surface_faint
        )
        thrRef.setLineSpacing(0f, 1.3f)
        val refLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        refLp.topMargin = Ui.dp(this, 6)
        monitorCard.addView(thrRef, refLp)
        root.addView(monitorCard)

        // 2) 提醒
        val alertCard = Ui.glassCard(this, paddingDp = 14)
        alertCard.addView(settingsGroupHeader(R.string.settings_alert_group, R.string.settings_alert_sub))
        val notifyToggle = ToggleView(this).apply {
            contentDescription = getString(R.string.settings_notify) + "，" +
                getString(R.string.settings_notify_sub)
            isChecked = s.notifyEnabled
            onCheckedChange = { v ->
                s.notifyEnabled = v
                db.saveSettings(s)
            }
        }
        alertCard.addView(toggleRow(
            getString(R.string.settings_notify),
            getString(R.string.settings_notify_sub),
            notifyToggle
        ))
        alertCard.addView(divider())
        alertCard.addView(infoRow(
            getString(R.string.settings_quiet),
            getString(R.string.settings_quiet_sub) + " · " + s.quietHoursStart + "–" + s.quietHoursEnd
        ))
        root.addView(alertCard)

        // 3) 上下文提示
        val ctxCard = Ui.glassCard(this, paddingDp = 14)
        ctxCard.addView(settingsGroupHeader(
            R.string.settings_context_group,
            R.string.settings_context_hints_sub
        ))
        val ctxToggle = ToggleView(this).apply {
            contentDescription = getString(R.string.settings_context_hints) + "，" +
                getString(R.string.settings_context_hints_desc)
            isChecked = s.contextHintsEnabled
            onCheckedChange = { v ->
                s.contextHintsEnabled = v
                db.saveSettings(s)
            }
        }
        ctxCard.addView(toggleRow(
            getString(R.string.settings_context_hints),
            getString(R.string.settings_context_hints_desc),
            ctxToggle
        ))
        root.addView(ctxCard)

        // 4) 数据
        val dataCard = Ui.glassCard(this, paddingDp = 14)
        dataCard.addView(settingsGroupHeader(R.string.settings_data_group, R.string.settings_data_sub))
        dataCard.addView(infoRow(
            getString(R.string.settings_retention),
            getString(R.string.settings_retention_sub)
        ))
        dataCard.addView(divider())
        val clipsToggle = ToggleView(this).apply {
            contentDescription = getString(R.string.settings_save_clips) + "，" +
                getString(R.string.settings_save_clips_p1)
            isChecked = s.storeClips
            onCheckedChange = { v ->
                s.storeClips = v
                db.saveSettings(s)
            }
        }
        dataCard.addView(toggleRow(
            getString(R.string.settings_save_clips),
            getString(R.string.settings_save_clips_p1),
            clipsToggle
        ))
        dataCard.addView(divider())
        val persToggle = ToggleView(this).apply {
            contentDescription = getString(R.string.settings_personalize) + "，" +
                getString(R.string.settings_personalize_desc)
            isChecked = s.personalizeThreshold
            onCheckedChange = { v ->
                s.personalizeThreshold = v
                db.saveSettings(s)
            }
        }
        dataCard.addView(toggleRow(
            getString(R.string.settings_personalize),
            getString(R.string.settings_personalize_desc),
            persToggle
        ))
        root.addView(dataCard)

        // 5) 外观
        val appearanceCard = Ui.glassCard(this, paddingDp = 14)
        appearanceCard.addView(settingsGroupHeader(
            R.string.settings_theme,
            R.string.settings_appearance_sub
        ))
        val (themeHsv, themeRow) = chipScrollRow()
        val themes = listOf(
            R.string.settings_theme_dark to 0,
            R.string.settings_theme_light to 1,
            R.string.settings_theme_system to 2
        )
        themes.forEachIndexed { i, (labelRes, mode) ->
            val chip = Ui.chip(
                this, getString(labelRes), R.color.baby_primary,
                R.color.baby_on_primary, selected = prefs.themeMode == mode
            )
            chip.setOnClickListener {
                prefs.themeMode = mode
                App.applyTheme(this)
            }
            themeRow.addView(chip)
            if (i < themes.lastIndex) themeRow.addView(Ui.hspace(this, 8))
        }
        val themeLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        themeLp.topMargin = Ui.dp(this, 10)
        themeLp.bottomMargin = Ui.dp(this, 4)
        appearanceCard.addView(themeHsv, themeLp)
        root.addView(appearanceCard)

        val privacy = Ui.primaryPillButton(this, getString(R.string.privacy_data_title))
        privacy.setOnClickListener { startActivity(Intent(this, DataPrivacyActivity::class.java)) }
        val privacyLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 44)
        )
        privacyLp.topMargin = Ui.dp(this, 4)
        privacyLp.bottomMargin = Ui.dp(this, 10)
        root.addView(privacy, privacyLp)

        val about = Ui.ghostPillButton(this, getString(R.string.about_title))
        about.setOnClickListener { startActivity(Intent(this, AboutActivity::class.java)) }
        root.addView(about, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 44)
        ))

        val redline = Ui.glassCard(this, paddingDp = 14)
        val redLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        redLp.topMargin = Ui.dp(this, 12)
        redline.addView(Ui.text(
            this, getString(R.string.settings_privacy_redline), 15f,
            R.color.baby_primary, bold = true
        ))
        val redlines = listOf(
            R.string.privacy_redline_1,
            R.string.privacy_redline_2,
            R.string.privacy_redline_3,
            R.string.privacy_redline_4,
            R.string.privacy_redline_5
        )
        redlines.forEach { res ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6))
            val bullet = View(this)
            bullet.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Color.TRANSPARENT)
                setStroke(Ui.dp(this@MainActivity, 1), Ui.color(this@MainActivity, R.color.baby_primary))
                cornerRadius = Ui.dp(this@MainActivity, 1).toFloat()
            }
            bullet.rotation = 45f
            val blp = LinearLayout.LayoutParams(Ui.dp(this, 7), Ui.dp(this, 7))
            blp.topMargin = Ui.dp(this, 4)
            blp.marginEnd = Ui.dp(this, 10)
            row.addView(bullet, blp)
            val tv = Ui.text(this, getString(res), 12f, R.color.baby_on_surface_dim)
            tv.setLineSpacing(0f, 1.35f)
            row.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            redline.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        root.addView(redline, redLp)

        val noteLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        noteLp.topMargin = Ui.dp(this, 12)
        noteLp.bottomMargin = Ui.dp(this, 6)
        root.addView(Ui.notice(
            this, "info", getString(R.string.settings_advanced_note), ""
        ), noteLp)
        val exportNote = Ui.text(
            this, getString(R.string.settings_export_note), 11f,
            R.color.baby_on_surface_faint
        )
        exportNote.setLineSpacing(0f, 1.3f)
        root.addView(exportNote)
        return scroll
    }

    private fun startListeningFromSettings() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED) {
            prefs.manualMode = true
            settingsListenToggle?.setChecked(false, animate = false)
            micPerm.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (prefs.manualMode) prefs.manualMode = false
        MonitorService.start(this)
    }

    private fun settingsGroupHeader(titleRes: Int, subRes: Int): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(Ui.text(this, getString(titleRes), 15f, R.color.baby_on_surface, bold = true))
        val sub = Ui.text(this, getString(subRes), 11f, R.color.baby_on_surface_dim)
        sub.setLineSpacing(0f, 1.25f)
        val slp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        slp.topMargin = Ui.dp(this, 2)
        col.addView(sub, slp)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = Ui.dp(this, 4)
        col.layoutParams = lp
        return col
    }

    private fun toggleRow(title: String, sub: String, toggle: ToggleView): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = Ui.dp(this, 56)
        row.isClickable = true
        row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(Ui.text(this, title, 14f, R.color.baby_on_surface, bold = true))
        val subTv = Ui.text(this, sub, 11f, R.color.baby_on_surface_dim)
        subTv.setLineSpacing(0f, 1.25f)
        val slp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        slp.topMargin = Ui.dp(this, 2)
        col.addView(subTv, slp)
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val tLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        tLp.marginStart = Ui.dp(this, 12)
        row.addView(toggle, tLp)
        row.setOnClickListener { toggle.performClick() }
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        return row
    }

    private fun infoRow(title: String, sub: String): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.minimumHeight = Ui.dp(this, 56)
        row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10))
        row.addView(Ui.text(this, title, 14f, R.color.baby_on_surface, bold = true))
        val subTv = Ui.text(this, sub, 11f, R.color.baby_on_surface_dim)
        subTv.setLineSpacing(0f, 1.25f)
        val slp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        slp.topMargin = Ui.dp(this, 2)
        row.addView(subTv, slp)
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        return row
    }

    private fun divider(): View {
        val v = View(this)
        v.setBackgroundColor(Ui.color(this, R.color.baby_hairline))
        v.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)
        )
        return v
    }

    // Called by QuickNoteSheet after a record is written.
    internal fun refreshAfterQuickNote() {
        timelineFilter = "all"
        showTab(1)
        HudToast.show(rootHost, getString(R.string.quick_note_saved))
    }
}
