package com.babycry.app

import java.util.Locale

/**
 * Deterministic, purely-local "供你核对" checklist rule engine.
 *
 * Direct Kotlin port of the pseudocode in
 * `05_规则上下文辅助提示_设计规范.md §3.3`. No I/O, no network, no model, no
 * UI: same input -> same output, so it is unit-testable on the JVM.
 *
 * It only states time facts derived from the parent's own records; it never
 * reads audio, never infers a cause, and never shows probability/confidence or
 * any medical judgement.
 */
enum class Kind { FEED, DIAPER, SLEEP }

enum class Cause { HUNGRY, DIAPER, SLEEPY, GAS, DISCOMFORT, WANT_HOLD, UNSURE, OTHER }

enum class HintStatus { READY, INSUFFICIENT, DISABLED }

/** Last-known care timestamps (epoch ms, UTC) + rolling cry counts. All nullable timestamps are "unknown". */
data class ContextRecord(
    val lastFeedAt: Long? = null,
    val lastDiaperAt: Long? = null,
    val lastSleepAt: Long? = null,
    val lastWakeAt: Long? = null,
    val cryCount1h: Int = 0,
    val cryCount24h: Int = 0
)

/** One parent-entered cause with the (epoch ms) time of the cry event it belongs to. */
data class CauseEvent(val cause: Cause, val at: Long)

/** Hint settings. Reference intervals are optional; null -> use the neutral defaults. */
data class HintSettings(
    val contextHintsEnabled: Boolean = true,
    val refFeedMin: Int? = null,
    val refDiaperMin: Int? = null,
    val refWakeMin: Int? = null
)

data class ChecklistItem(
    val kind: Kind,
    val title: String,
    val basis: String,
    val historyNote: String?,
    val elapsedMs: Long
)

data class CryingFacts(val cry1h: Int?, val cry24h: Int?) {
    val isEmpty: Boolean get() = cry1h == null && cry24h == null
}

data class ChecklistResult(
    val status: HintStatus,
    val items: List<ChecklistItem>,
    val facts: CryingFacts,
    val notes: List<String>
)

object ChecklistRules {

    // ---- Constants (05 §3.1) ----
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR

    private val REF_FEED = 180 * MIN
    private val REF_DIAPER = 180 * MIN
    private val REF_WAKE = 120 * MIN

    private val STALE_FEED = 24 * HOUR
    private val STALE_DIAPER = 24 * HOUR
    private val STALE_WAKE = 18 * HOUR

    private const val MAX_ITEMS = 3
    private const val HISTORY_REORDER_MIN = 3
    private const val HISTORY_ANNOTATE_MIN = 5
    private val LOOKBACK = 30 * DAY
    private val TIME_BUCKET = 2 * HOUR

    // ---- Literals (05 §5.1) ----
    const val NOTE_NOT_YET_DUE =
        "按你记录的时间，喂奶 / 换尿布 / 清醒都还没到参考间隔，暂无需要核对的事项。"
    const val NOTE_REORDER_ONLY =
        "清单顺序参考了你的历史记录（样本还少，仅作参考）。"

    fun causeKind(cause: Cause): Kind? = when (cause) {
        Cause.HUNGRY -> Kind.FEED
        Cause.DIAPER -> Kind.DIAPER
        Cause.SLEEPY -> Kind.SLEEP
        else -> null
    }

    private fun kindLabel(kind: Kind): String = when (kind) {
        Kind.FEED -> "饿"
        Kind.DIAPER -> "尿布"
        Kind.SLEEP -> "困"
    }

    private fun kindPriority(kind: Kind): Int = when (kind) {
        Kind.FEED -> 0
        Kind.DIAPER -> 1
        Kind.SLEEP -> 2
    }

    /**
     * The pure function. [now] and all timestamps are epoch ms (UTC).
     * [history] is the parent's own cause records over the lookback window.
     */
    fun buildChecklist(
        now: Long,
        record: ContextRecord,
        history: List<CauseEvent>,
        settings: HintSettings
    ): ChecklistResult {
        if (!settings.contextHintsEnabled) {
            return ChecklistResult(HintStatus.DISABLED, emptyList(), cryFacts(record), emptyList())
        }

        // 1) Normalize timestamps (future / too-old -> invalid for that item).
        val feed = validElapsed(now, record.lastFeedAt, STALE_FEED)
        val diaper = validElapsed(now, record.lastDiaperAt, STALE_DIAPER)
        val wake = wakeElapsed(now, record.lastWakeAt, record.lastSleepAt, STALE_WAKE)

        // 2) No usable timestamps at all -> insufficient (do not guess).
        if (feed == null && diaper == null && wake == null) {
            return ChecklistResult(HintStatus.INSUFFICIENT, emptyList(), cryFacts(record), emptyList())
        }

        // 3) Candidate items (time facts only, no cause judgement).
        val cand = ArrayList<ChecklistItem>(3)
        if (feed != null && feed >= resolveRef(Kind.FEED, settings)) {
            cand.add(ChecklistItem(Kind.FEED, "看看是否需要喂奶", "距上次喂奶 " + fmt(feed), null, feed))
        }
        if (diaper != null && diaper >= resolveRef(Kind.DIAPER, settings)) {
            cand.add(ChecklistItem(Kind.DIAPER, "检查尿布", "距上次换尿布 " + fmt(diaper), null, diaper))
        }
        if (wake != null && wake >= resolveRef(Kind.SLEEP, settings)) {
            cand.add(ChecklistItem(Kind.SLEEP, "安抚一下 / 看看是否困了", "距上次醒来 " + fmt(wake), null, wake))
        }

        if (cand.isEmpty()) {
            return ChecklistResult(HintStatus.READY, emptyList(), cryFacts(record),
                listOf(NOTE_NOT_YET_DUE))
        }

        // 4) History statistics (ordering hint + annotation only; not inference).
        val h = history.filter { (now - it.at) <= LOOKBACK }
        val sample = h.size
        val causeCount = HashMap<Kind, Int>()
        for (x in h) {
            val k = causeKind(x.cause) ?: continue
            if (sameTimeBucket(x.at, now)) causeCount[k] = (causeCount[k] ?: 0) + 1
        }
        val reorderByHistory = sample >= HISTORY_REORDER_MIN
        val annotateHistory = sample >= HISTORY_ANNOTATE_MIN

        // 5) Strong deterministic ordering: history frequency -> overdue ratio -> kind priority.
        val sorted = cand.sortedWith { a, b ->
            val ca = if (reorderByHistory) causeCount[a.kind] ?: 0 else 0
            val cb = if (reorderByHistory) causeCount[b.kind] ?: 0 else 0
            if (ca != cb) return@sortedWith cb - ca
            val ra = a.elapsedMs.toDouble() / resolveRef(a.kind, settings).toDouble()
            val rb = b.elapsedMs.toDouble() / resolveRef(b.kind, settings).toDouble()
            if (ra != rb) return@sortedWith rb.compareTo(ra)
            kindPriority(a.kind) - kindPriority(b.kind)
        }

        // 6) Truncate + attach history annotation.
        val items = ArrayList<ChecklistItem>(MAX_ITEMS)
        for (item in sorted.take(MAX_ITEMS)) {
            var note: String? = null
            if (annotateHistory) {
                val c = causeCount[item.kind] ?: 0
                if (c >= 1) {
                    note = "来自你的历史记录：近 30 天这个时间段，你 " + c + " 次记为「" +
                        kindLabel(item.kind) + "」"
                }
            }
            items.add(item.copy(historyNote = note))
        }

        val notes = ArrayList<String>(1)
        if (reorderByHistory && !annotateHistory) notes.add(NOTE_REORDER_ONLY)

        return ChecklistResult(HintStatus.READY, items, cryFacts(record), notes)
    }

    // ---- Pure helpers ----

    private fun validElapsed(now: Long, ts: Long?, staleMs: Long): Long? {
        if (ts == null) return null
        val e = now - ts
        if (e < 0) return null   // future / clock rollback -> invalid
        if (e > staleMs) return null // too old -> invalid
        return e
    }

    private fun wakeElapsed(now: Long, lastWake: Long?, lastSleep: Long?, staleMs: Long): Long? {
        var ref: Long? = lastWake
        if (lastSleep != null && (ref == null || lastSleep > ref)) ref = lastSleep
        if (ref == null) return null
        val e = now - ref
        if (e < 0 || e > staleMs) return null
        return e
    }

    private fun resolveRef(kind: Kind, s: HintSettings): Long {
        val custom = when (kind) {
            Kind.FEED -> s.refFeedMin
            Kind.DIAPER -> s.refDiaperMin
            Kind.SLEEP -> s.refWakeMin
        }
        if (custom != null && custom > 0) return custom * MIN
        return when (kind) {
            Kind.FEED -> REF_FEED
            Kind.DIAPER -> REF_DIAPER
            Kind.SLEEP -> REF_WAKE
        }
    }

    /** Compare by time-of-day only (ignoring date); wraps across midnight. Returns ms in [-12h, +12h]. */
    private fun sameTimeBucket(at: Long, now: Long): Boolean {
        val a = Math.floorMod(at, DAY)
        val b = Math.floorMod(now, DAY)
        var d = Math.floorMod(a - b + DAY, DAY)
        if (d > 12 * HOUR) d -= DAY
        return Math.abs(d) <= TIME_BUCKET
    }

    /** Deterministic human-readable duration, e.g. "2 小时 40 分", "5 分钟", "刚刚". */
    fun fmt(ms: Long): String {
        val totalMin = Math.round(ms / 60000.0).toInt()
        if (totalMin < 1) return "刚刚"
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h == 0) "$m 分钟"
        else String.format(Locale.US, "%d 小时 %02d 分", h, m)
    }

    private fun cryFacts(record: ContextRecord): CryingFacts = CryingFacts(
        cry1h = if (record.cryCount1h > 0) record.cryCount1h else null,
        cry24h = if (record.cryCount24h > 0) record.cryCount24h else null
    )
}
