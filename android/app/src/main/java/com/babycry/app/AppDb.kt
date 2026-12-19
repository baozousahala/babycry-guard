package com.babycry.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Event record stored locally. Source is 'auto' (detector) or 'manual' (parent). */
data class EventRecord(
    val id: String,
    val startedAt: String,
    val endedAt: String,
    val durationMs: Int,
    val source: String,
    val status: String,
    val confidence: Double?,
    val peakIntensity: Double?,
    val meanIntensity: Double?,
    val modelVersion: String,
    val babyState: String?
)

data class ActionRecord(val actionType: String, val outcome: String, val createdAt: String)

data class EventDetail(
    val event: EventRecord,
    val causes: List<String>,
    val actions: List<ActionRecord>,
    val correctionKinds: List<String>
)

data class ConsentRecord(
    val id: String, val consentVersion: String, val scope: String,
    val grantedAt: String, val withdrawnAt: String?
)

/** Local SQLite store (no raw audio). Cause/action rows are always parent-entered. */
class AppDb(ctx: Context) : SQLiteOpenHelper(ctx, "babycry.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE baby_profile(
                id TEXT PRIMARY KEY, nickname TEXT NOT NULL,
                birth_date TEXT, sex TEXT, gestational_age_weeks INTEGER,
                created_at TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE cry_event(
                id TEXT PRIMARY KEY,
                baby_id TEXT NOT NULL,
                started_at TEXT NOT NULL, ended_at TEXT NOT NULL,
                duration_ms INTEGER NOT NULL, source TEXT NOT NULL,
                status TEXT NOT NULL, detection_confidence REAL,
                peak_intensity REAL, mean_intensity REAL,
                baby_state TEXT, model_version TEXT NOT NULL, created_at TEXT NOT NULL)"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_event_start ON cry_event(started_at)")
        db.execSQL(
            """CREATE TABLE cause_hypothesis(
                id TEXT PRIMARY KEY, event_id TEXT NOT NULL,
                label TEXT NOT NULL, source TEXT NOT NULL,
                recorded_at TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE caregiver_action(
                id TEXT PRIMARY KEY, event_id TEXT NOT NULL,
                action_type TEXT NOT NULL, outcome TEXT NOT NULL,
                calmed_after_ms INTEGER, created_at TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE event_correction(
                id TEXT PRIMARY KEY, event_id TEXT NOT NULL,
                kind TEXT NOT NULL, created_at TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE consent_record(
                id TEXT PRIMARY KEY, consent_version TEXT NOT NULL,
                scope TEXT NOT NULL, granted_at TEXT NOT NULL, withdrawn_at TEXT)"""
        )
        db.execSQL(settingsCreateSql())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {
        if (oldV < 2) {
            // Add tables introduced in v2 (keep existing data).
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS event_correction(
                    id TEXT PRIMARY KEY, event_id TEXT NOT NULL,
                    kind TEXT NOT NULL, created_at TEXT NOT NULL)"""
            )
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS consent_record(
                    id TEXT PRIMARY KEY, consent_version TEXT NOT NULL,
                    scope TEXT NOT NULL, granted_at TEXT NOT NULL, withdrawn_at TEXT)"""
            )
            // Add columns missing from the v1 settings table.
            val have = HashSet<String>()
            db.rawQuery("PRAGMA table_info(settings)", null).use { c ->
                while (c.moveToNext()) have.add(c.getString(1))
            }
            val cols = linkedMapOf(
                "monitoring_enabled" to "INTEGER NOT NULL DEFAULT 0",
                "notify_threshold" to "REAL NOT NULL DEFAULT 0.80",
                "notify_enabled" to "INTEGER NOT NULL DEFAULT 1",
                "quiet_hours_start" to "TEXT NOT NULL DEFAULT '22:00'",
                "quiet_hours_end" to "TEXT NOT NULL DEFAULT '07:00'",
                "retention_days" to "INTEGER NOT NULL DEFAULT 90",
                "store_clips" to "INTEGER NOT NULL DEFAULT 0",
                "personalize_threshold" to "INTEGER NOT NULL DEFAULT 1",
                "crash_report_opt_in" to "INTEGER NOT NULL DEFAULT 0",
                "analytics_opt_in" to "INTEGER NOT NULL DEFAULT 0",
                "context_hints_enabled" to "INTEGER NOT NULL DEFAULT 1",
                "ref_feed_min" to "INTEGER",
                "ref_diaper_min" to "INTEGER",
                "ref_wake_min" to "INTEGER"
            )
            for ((k, ddl) in cols) {
                if (k !in have) db.execSQL("ALTER TABLE settings ADD COLUMN $k $ddl")
            }
            // Optional columns on event/action tables (nullable, safe to add).
            addColumnIfMissing(db, "cry_event", "baby_state", "TEXT")
            addColumnIfMissing(db, "caregiver_action", "calmed_after_ms", "INTEGER")
        }
    }

    private fun addColumnIfMissing(db: SQLiteDatabase, table: String, col: String, ddl: String) {
        val have = HashSet<String>()
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            while (c.moveToNext()) have.add(c.getString(1))
        }
        if (col !in have) db.execSQL("ALTER TABLE $table ADD COLUMN $col $ddl")
    }

    private fun settingsCreateSql(): String = """CREATE TABLE settings(
        id INTEGER PRIMARY KEY CHECK(id=1),
        monitoring_enabled INTEGER NOT NULL DEFAULT 0,
        detection_threshold REAL NOT NULL DEFAULT 0.80,
        notify_threshold REAL NOT NULL DEFAULT 0.80,
        min_duration_s REAL NOT NULL DEFAULT 3.0,
        cooldown_s REAL NOT NULL DEFAULT 5.0,
        notify_enabled INTEGER NOT NULL DEFAULT 1,
        quiet_hours_start TEXT NOT NULL DEFAULT '22:00',
        quiet_hours_end TEXT NOT NULL DEFAULT '07:00',
        retention_days INTEGER NOT NULL DEFAULT 90,
        store_clips INTEGER NOT NULL DEFAULT 0,
        personalize_threshold INTEGER NOT NULL DEFAULT 1,
        crash_report_opt_in INTEGER NOT NULL DEFAULT 0,
        analytics_opt_in INTEGER NOT NULL DEFAULT 0,
        context_hints_enabled INTEGER NOT NULL DEFAULT 1,
        ref_feed_min INTEGER,
        ref_diaper_min INTEGER,
        ref_wake_min INTEGER)"""

    companion object {
        const val MODEL_VERSION = "babycry-cnn-v1"
        const val APP_VERSION = "0.2.0-v2"

        // Caregiver action types (Chinese, kept for compatibility with existing rows).
        const val ACTION_FEED = "喂奶"
        const val ACTION_DIAPER = "换尿布"
        const val ACTION_SLEEP = "入睡"
        const val ACTION_WAKE = "醒来"
        const val ACTION_BURP = "拍嗝"
        const val ACTION_ROCK = "抱哄"
        const val ACTION_CHECK_TEMP = "检查冷热/体温"
        const val ACTION_OTHER = "其他"

        // Parent-entered cause labels (Chinese) -> rule Cause enum.
        fun causeFromLabel(label: String): Cause? = when (label) {
            "饿了" -> Cause.HUNGRY
            "换尿布" -> Cause.DIAPER
            "困了" -> Cause.SLEEPY
            "胀气" -> Cause.GAS
            "不舒服" -> Cause.DISCOMFORT
            "要抱抱" -> Cause.WANT_HOLD
            "其他" -> Cause.OTHER
            "不清楚" -> Cause.UNSURE
            else -> null
        }

        fun causeLabel(cause: Cause): String = when (cause) {
            Cause.HUNGRY -> "饿了"
            Cause.DIAPER -> "换尿布"
            Cause.SLEEPY -> "困了"
            Cause.GAS -> "胀气"
            Cause.DISCOMFORT -> "不舒服"
            Cause.WANT_HOLD -> "要抱抱"
            Cause.OTHER -> "其他"
            Cause.UNSURE -> "不清楚"
        }

        fun now(): String = SimpleDateFormat(ISO_PATTERN, Locale.US).format(Date())
        fun ts(epochMs: Long): String = SimpleDateFormat(ISO_PATTERN, Locale.US).format(Date(epochMs))
        fun parseMs(iso: String?): Long {
            if (iso.isNullOrBlank()) return 0L
            return try { SimpleDateFormat(ISO_PATTERN, Locale.US).parse(iso)?.time ?: 0L }
            catch (e: Exception) { 0L }
        }

        private const val ISO_PATTERN = "yyyy-MM-dd'T'HH:mm:ss.SSSZ"
    }

    // ---- baby profile ----

    fun ensureBaby(id: String = "baby-1", nickname: String = "宝宝") {
        val db = writableDatabase
        val c = db.rawQuery("SELECT COUNT(*) FROM baby_profile", null)
        c.moveToFirst(); val n = c.getInt(0); c.close()
        if (n == 0) {
            val v = ContentValues().apply {
                put("id", id); put("nickname", nickname); put("created_at", now())
            }
            db.insert("baby_profile", null, v)
        }
    }

    fun updateBaby(nickname: String, birthDate: String?, sex: String?) {
        val db = writableDatabase
        val c = db.rawQuery("SELECT id FROM baby_profile LIMIT 1", null)
        val id = if (c.moveToFirst()) c.getString(0) else null
        c.close()
        if (id == null) {
            ensureBaby("baby-1", nickname)
        } else {
            val v = ContentValues().apply {
                put("nickname", nickname)
                if (birthDate != null) put("birth_date", birthDate)
                if (sex != null) put("sex", sex)
            }
            db.update("baby_profile", v, "id=?", arrayOf(id))
        }
    }

    fun babyNickname(): String {
        val c = readableDatabase.rawQuery("SELECT nickname FROM baby_profile LIMIT 1", null)
        val n = if (c.moveToFirst()) c.getString(0) else "宝宝"
        c.close()
        return n
    }

    // ---- consent ----

    fun recordConsent(scope: String, version: String = "2.0") {
        val v = ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("consent_version", version)
            put("scope", scope); put("granted_at", now())
        }
        writableDatabase.insert("consent_record", null, v)
    }

    fun withdrawConsent(scope: String) {
        val v = ContentValues().apply { put("withdrawn_at", now()) }
        writableDatabase.update("consent_record", v, "scope=? AND withdrawn_at IS NULL", arrayOf(scope))
    }

    fun listConsents(): List<ConsentRecord> {
        val out = ArrayList<ConsentRecord>()
        val c = readableDatabase.rawQuery(
            "SELECT id,consent_version,scope,granted_at,withdrawn_at FROM consent_record ORDER BY granted_at DESC", null)
        while (c.moveToNext()) {
            out.add(ConsentRecord(c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                if (c.isNull(4)) null else c.getString(4)))
        }
        c.close()
        return out
    }

    // ---- events ----

    fun insertAutoEvent(startMs: Long, endMs: Long, durationMs: Int, conf: Double,
                        peakDb: Double?, meanDb: Double?): String {
        return insertEvent(startMs, endMs, durationMs, "auto", "candidate", conf, peakDb, meanDb, null)
    }

    fun insertManualEvent(startMs: Long, endMs: Long, durationMs: Int, babyState: String?): String {
        return insertEvent(startMs, endMs, durationMs, "manual", "confirmed", null, null, null, babyState)
    }

    private fun insertEvent(startMs: Long, endMs: Long, durationMs: Int,
                            source: String, status: String, conf: Double?,
                            peakDb: Double?, meanDb: Double?, babyState: String?): String {
        val id = UUID.randomUUID().toString()
        val v = ContentValues().apply {
            put("id", id)
            put("baby_id", "baby-1")
            put("started_at", ts(startMs)); put("ended_at", ts(endMs))
            put("duration_ms", durationMs)
            put("source", source); put("status", status)
            put("detection_confidence", conf)
            put("peak_intensity", peakDb); put("mean_intensity", meanDb)
            put("baby_state", babyState)
            put("model_version", MODEL_VERSION)
            put("created_at", now())
        }
        writableDatabase.insert("cry_event", null, v)
        return id
    }

    fun setEventStatus(id: String, status: String) {
        writableDatabase.update("cry_event", ContentValues().apply { put("status", status) }, "id=?", arrayOf(id))
    }

    fun getEvent(id: String): EventDetail? {
        val db = readableDatabase
        val ec = db.rawQuery(
            "SELECT id,started_at,ended_at,duration_ms,source,status,detection_confidence,peak_intensity,mean_intensity,model_version,baby_state FROM cry_event WHERE id=?",
            arrayOf(id))
        if (!ec.moveToFirst()) { ec.close(); return null }
        val event = EventRecord(
            ec.getString(0), ec.getString(1), ec.getString(2), ec.getInt(3), ec.getString(4),
            ec.getString(5), if (ec.isNull(6)) null else ec.getDouble(6),
            if (ec.isNull(7)) null else ec.getDouble(7),
            if (ec.isNull(8)) null else ec.getDouble(8), ec.getString(9),
            if (ec.isNull(10)) null else ec.getString(10))
        ec.close()

        val causes = ArrayList<String>()
        db.rawQuery("SELECT label FROM cause_hypothesis WHERE event_id=? ORDER BY recorded_at", arrayOf(id)).use { c ->
            while (c.moveToNext()) causes.add(c.getString(0))
        }
        val actions = ArrayList<ActionRecord>()
        db.rawQuery("SELECT action_type,outcome,created_at FROM caregiver_action WHERE event_id=? ORDER BY created_at", arrayOf(id)).use { c ->
            while (c.moveToNext()) actions.add(ActionRecord(c.getString(0), c.getString(1), c.getString(2)))
        }
        val corrections = ArrayList<String>()
        db.rawQuery("SELECT kind FROM event_correction WHERE event_id=?", arrayOf(id)).use { c ->
            while (c.moveToNext()) corrections.add(c.getString(0))
        }
        return EventDetail(event, causes, actions, corrections)
    }

    fun listEvents(limit: Int = 200): List<EventRecord> {
        val out = ArrayList<EventRecord>()
        val c = readableDatabase.rawQuery(
            "SELECT id,started_at,ended_at,duration_ms,source,status,detection_confidence,peak_intensity,mean_intensity,model_version,baby_state FROM cry_event ORDER BY started_at DESC LIMIT ?",
            arrayOf(limit.toString()))
        while (c.moveToNext()) {
            out.add(EventRecord(
                c.getString(0), c.getString(1), c.getString(2), c.getInt(3), c.getString(4),
                c.getString(5), if (c.isNull(6)) null else c.getDouble(6),
                if (c.isNull(7)) null else c.getDouble(7),
                if (c.isNull(8)) null else c.getDouble(8), c.getString(9),
                if (c.isNull(10)) null else c.getString(10)))
        }
        c.close()
        return out
    }

    fun causesForEvent(eventId: String): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery("SELECT label FROM cause_hypothesis WHERE event_id=?", arrayOf(eventId)).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    // ---- cause / action / correction (parent-entered only) ----

    fun insertCause(eventId: String, label: String) {
        val v = ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("event_id", eventId)
            put("label", label); put("source", "parent_backfill"); put("recorded_at", now())
        }
        writableDatabase.insert("cause_hypothesis", null, v)
    }

    fun insertAction(eventId: String, actionType: String, outcome: String, calmedAfterMs: Int? = null) {
        val v = ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("event_id", eventId)
            put("action_type", actionType); put("outcome", outcome)
            if (calmedAfterMs != null) put("calmed_after_ms", calmedAfterMs)
            put("created_at", now())
        }
        writableDatabase.insert("caregiver_action", null, v)
    }

    /** One-tap checklist record: write a caregiver_action with timestamp = now. */
    fun recordChecklistAction(actionType: String) {
        val v = ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("event_id", "")
            put("action_type", actionType); put("outcome", "unknown"); put("created_at", now())
        }
        writableDatabase.insert("caregiver_action", null, v)
    }

    /** Mark a false positive: record correction + set event status to dismissed. */
    fun recordCorrection(eventId: String, kind: String) {
        val v = ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("event_id", eventId)
            put("kind", kind); put("created_at", now())
        }
        writableDatabase.insert("event_correction", null, v)
        if (kind == "false_positive") setEventStatus(eventId, "dismissed")
    }

    // ---- checklist derivation (all local, recomputed on every read) ----

    private fun lastActionMs(actionType: String): Long? {
        val c = readableDatabase.rawQuery(
            "SELECT created_at FROM caregiver_action WHERE action_type=? ORDER BY created_at DESC LIMIT 1",
            arrayOf(actionType))
        val v = if (c.moveToFirst()) parseMs(c.getString(0)) else null
        c.close()
        return if (v == null || v == 0L) null else v
    }

    private fun cryCountSince(sinceMs: Long): Int {
        var n = 0
        readableDatabase.rawQuery(
            "SELECT started_at FROM cry_event WHERE status!='dismissed'", null).use { c ->
            while (c.moveToNext()) {
                val t = parseMs(c.getString(0))
                if (t >= sinceMs) n++
            }
        }
        return n
    }

    fun checklistRecord(nowMs: Long): ContextRecord = ContextRecord(
        lastFeedAt = lastActionMs(ACTION_FEED),
        lastDiaperAt = lastActionMs(ACTION_DIAPER),
        lastSleepAt = lastActionMs(ACTION_SLEEP),
        lastWakeAt = lastActionMs(ACTION_WAKE),
        cryCount1h = cryCountSince(nowMs - 3_600_000L),
        cryCount24h = cryCountSince(nowMs - 86_400_000L)
    )

    fun checklistHistory(): List<CauseEvent> {
        val out = ArrayList<CauseEvent>()
        readableDatabase.rawQuery(
            """SELECT ch.label, e.started_at FROM cause_hypothesis ch
               JOIN cry_event e ON ch.event_id = e.id
               WHERE e.status!='dismissed' ORDER BY e.started_at DESC""", null).use { c ->
            while (c.moveToNext()) {
                val cause = causeFromLabel(c.getString(0)) ?: continue
                val at = parseMs(c.getString(1))
                if (at > 0) out.add(CauseEvent(cause, at))
            }
        }
        return out
    }

    fun checklistSettings(): HintSettings {
        val s = getSettings()
        return HintSettings(
            contextHintsEnabled = s.contextHintsEnabled,
            refFeedMin = s.refFeedMin, refDiaperMin = s.refDiaperMin, refWakeMin = s.refWakeMin
        )
    }

    // ---- settings ----

    data class Settings(
        var threshold: Double = 0.80,
        var notifyThreshold: Double = 0.80,
        var minDurationS: Double = 3.0,
        var cooldownS: Double = 5.0,
        var notifyEnabled: Boolean = true,
        var quietHoursStart: String = "22:00",
        var quietHoursEnd: String = "07:00",
        var retentionDays: Int = 90,
        var storeClips: Boolean = false,
        var personalizeThreshold: Boolean = true,
        var contextHintsEnabled: Boolean = true,
        var refFeedMin: Int? = null,
        var refDiaperMin: Int? = null,
        var refWakeMin: Int? = null
    )

    fun getSettings(): Settings {
        val c = readableDatabase.rawQuery(
            """SELECT detection_threshold,notify_threshold,min_duration_s,cooldown_s,
                      notify_enabled,quiet_hours_start,quiet_hours_end,retention_days,
                      store_clips,personalize_threshold,context_hints_enabled,
                      ref_feed_min,ref_diaper_min,ref_wake_min FROM settings WHERE id=1""", null)
        val s = Settings()
        if (c.moveToFirst()) {
            s.threshold = c.getDouble(0); s.notifyThreshold = c.getDouble(1)
            s.minDurationS = c.getDouble(2); s.cooldownS = c.getDouble(3)
            s.notifyEnabled = c.getInt(4) == 1
            s.quietHoursStart = c.getString(5); s.quietHoursEnd = c.getString(6)
            s.retentionDays = c.getInt(7); s.storeClips = c.getInt(8) == 1
            s.personalizeThreshold = c.getInt(9) == 1; s.contextHintsEnabled = c.getInt(10) == 1
            s.refFeedMin = if (c.isNull(11)) null else c.getInt(11)
            s.refDiaperMin = if (c.isNull(12)) null else c.getInt(12)
            s.refWakeMin = if (c.isNull(13)) null else c.getInt(13)
        } else {
            writableDatabase.execSQL(
                "INSERT INTO settings(id,detection_threshold,notify_threshold,min_duration_s,cooldown_s,notify_enabled,quiet_hours_start,quiet_hours_end,retention_days,store_clips,personalize_threshold,context_hints_enabled) VALUES(1,0.80,0.80,3.0,5.0,1,'22:00','07:00',90,0,1,1)")
        }
        c.close()
        return s
    }

    fun saveSettings(s: Settings) {
        val v = ContentValues().apply {
            put("detection_threshold", s.threshold); put("notify_threshold", s.notifyThreshold)
            put("min_duration_s", s.minDurationS); put("cooldown_s", s.cooldownS)
            put("notify_enabled", if (s.notifyEnabled) 1 else 0)
            put("quiet_hours_start", s.quietHoursStart); put("quiet_hours_end", s.quietHoursEnd)
            put("retention_days", s.retentionDays); put("store_clips", if (s.storeClips) 1 else 0)
            put("personalize_threshold", if (s.personalizeThreshold) 1 else 0)
            put("context_hints_enabled", if (s.contextHintsEnabled) 1 else 0)
            put("ref_feed_min", s.refFeedMin); put("ref_diaper_min", s.refDiaperMin)
            put("ref_wake_min", s.refWakeMin)
        }
        val n = writableDatabase.update("settings", v, "id=1", null)
        if (n == 0) writableDatabase.insert("settings", null, v.apply { put("id", 1) })
    }

    // ---- review stats (descriptive only; ratios gated on n >= 10) ----

    data class ReviewStats(
        val windowDays: Int,
        val cryCount: Int,
        val totalDurationMs: Long,
        val nightCryCount: Int,
        val avgCalmAfterMin: Double?,
        val byHour: Map<Int, Int>,
        val byAction: Map<String, ActionStat>,
        val patternsAllowed: Boolean
    )

    data class ActionStat(val n: Int, val calm10: Int, val calm3: Int)

    fun reviewStats(days: Int = 7): ReviewStats {
        val sinceMs = System.currentTimeMillis() - days * 86_400_000L
        val events = listEvents(10_000).filter { e -> parseMs(e.startedAt) >= sinceMs && e.status != "dismissed" }
        var totalDur = 0L
        var night = 0
        val byHour = HashMap<Int, Int>()
        for (e in events) {
            totalDur += e.durationMs
            val ms = parseMs(e.startedAt)
            val hour = hourOfDay(ms)
            if (hour >= 22 || hour < 6) night++
            byHour[hour] = (byHour[hour] ?: 0) + 1
        }
        val ids = events.map { it.id }
        val byAction = HashMap<String, ActionStat>()
        var calmAfterSum = 0L
        var calmAfterN = 0
        if (ids.isNotEmpty()) {
            val q = "SELECT action_type,outcome,calmed_after_ms FROM caregiver_action WHERE event_id IN (" +
                ids.joinToString(",") { "'$it'" } + ")"
            readableDatabase.rawQuery(q, null).use { c ->
                while (c.moveToNext()) {
                    val at = c.getString(0)
                    val oc = c.getString(1)
                    val calmed = if (c.isNull(2)) null else c.getLong(2)
                    val s = byAction.getOrPut(at) { ActionStat(0, 0, 0) }
                    byAction[at] = s.copy(n = s.n + 1,
                        calm10 = s.calm10 + if (oc == "calm_3min" || oc == "calm_10min") 1 else 0,
                        calm3 = s.calm3 + if (oc == "calm_3min") 1 else 0)
                    if (calmed != null) { calmAfterSum += calmed; calmAfterN++ }
                }
            }
        }
        return ReviewStats(days, events.size, totalDur, night,
            if (calmAfterN > 0) calmAfterSum.toDouble() / calmAfterN / 60000.0 else null,
            byHour, byAction, events.size >= 10)
    }

    private fun hourOfDay(epochMs: Long): Int {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = epochMs
        return cal.get(java.util.Calendar.HOUR_OF_DAY)
    }

    // ---- export / delete ----

    fun exportJson(): String {
        val sb = StringBuilder()
        sb.append("{\n")
        val tables = listOf("baby_profile", "cry_event", "cause_hypothesis", "caregiver_action",
            "event_correction", "consent_record", "settings")
        tables.forEachIndexed { i, t ->
            sb.append("  \"").append(t).append("\": [")
            val c = readableDatabase.rawQuery("SELECT * FROM $t", null)
            var first = true
            val cols = c.columnNames
            while (c.moveToNext()) {
                if (!first) sb.append(",")
                first = false
                sb.append("\n    {")
                for (ci in cols.indices) {
                    if (ci > 0) sb.append(",")
                    sb.append("\"").append(cols[ci]).append("\":")
                    appendJsonValue(sb, c, ci)
                }
                sb.append("}")
            }
            c.close()
            sb.append("\n  ]")
            if (i < tables.size - 1) sb.append(",")
            sb.append("\n")
        }
        sb.append("}\n")
        return sb.toString()
    }

    private fun appendJsonValue(sb: StringBuilder, c: android.database.Cursor, idx: Int) {
        when {
            c.isNull(idx) -> sb.append("null")
            c.getType(idx) == android.database.Cursor.FIELD_TYPE_INTEGER -> sb.append(c.getLong(idx))
            c.getType(idx) == android.database.Cursor.FIELD_TYPE_FLOAT -> sb.append(c.getDouble(idx))
            else -> {
                val s = c.getString(idx).replace("\\", "\\\\").replace("\"", "\\\"")
                sb.append("\"").append(s).append("\"")
            }
        }
    }

    fun clearEvents() {
        writableDatabase.apply {
            execSQL("DELETE FROM event_correction")
            execSQL("DELETE FROM caregiver_action")
            execSQL("DELETE FROM cause_hypothesis")
            execSQL("DELETE FROM cry_event")
        }
    }

    fun deleteAll() {
        writableDatabase.apply {
            execSQL("DELETE FROM event_correction")
            execSQL("DELETE FROM caregiver_action")
            execSQL("DELETE FROM cause_hypothesis")
            execSQL("DELETE FROM cry_event")
            execSQL("DELETE FROM consent_record")
            execSQL("DELETE FROM baby_profile")
        }
    }
}
