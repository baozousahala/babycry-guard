package com.babycry.app

import java.util.Calendar

/** Small time helpers for quiet-hours and duration formatting. */
object TimeUtils {

    fun parseHm(s: String): Int {
        val parts = s.split(":")
        if (parts.size != 2) return 0
        val h = parts[0].toIntOrNull() ?: 0
        val m = parts[1].toIntOrNull() ?: 0
        return (h.coerceIn(0, 23) * 60) + m.coerceIn(0, 59)
    }

    /** Whether [hour]:[minute] falls inside the quiet window (supports overnight windows). */
    fun inQuietHours(hour: Int, minute: Int, start: String, end: String): Boolean {
        val s = parseHm(start)
        val e = parseHm(end)
        val now = hour * 60 + minute
        return if (s <= e) now in s..e else (now >= s || now < e)
    }

    fun inQuietHoursNow(start: String, end: String): Boolean {
        val cal = Calendar.getInstance()
        return inQuietHours(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), start, end)
    }

    /** Format elapsed ms as "X 小时 Y 分" / "Y 分钟" / "刚刚". */
    fun fmtDuration(ms: Long): String = ChecklistRules.fmt(ms)

    fun fmtClockMs(epochMs: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = epochMs
        return String.format(java.util.Locale.US, "%02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    fun fmtDate(epochMs: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = epochMs
        val today = Calendar.getInstance()
        val isToday = cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
        val md = String.format(java.util.Locale.US, "%d月%d日",
            cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
        return if (isToday) "今天" else md
    }
}
