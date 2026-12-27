package com.deskcal.week

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimeFormat {

    fun time(millis: Long, hour24: Boolean, tz: TimeZone = TimeZone.getDefault()): String {
        val pattern = if (hour24) "HH:mm" else "h:mm a"
        return SimpleDateFormat(pattern, Locale.getDefault()).apply { timeZone = tz }
            .format(Date(millis))
    }

    fun timeRange(
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
        hour24: Boolean,
        tz: TimeZone = TimeZone.getDefault(),
    ): String {
        if (allDay) return "All day"
        val start = time(startMillis, hour24, tz)
        return if (endMillis <= startMillis) start else "$start – ${time(endMillis, hour24, tz)}"
    }

    fun dayHeader(dayMillis: Long, tz: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("EEE d MMM", Locale.getDefault()).apply { timeZone = tz }
            .format(Date(dayMillis))

    fun weekdayNarrow(
        dayMillis: Long,
        tz: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
    ): String =
        SimpleDateFormat("EEEEEE", locale).apply { timeZone = tz }.format(Date(dayMillis))

    fun weekLabel(weekStart: Long, tz: TimeZone = TimeZone.getDefault(), mondayFirst: Boolean = true): String {
        val end = WeekLogic.addDays(weekStart, 6, tz)
        val dayFmt = SimpleDateFormat("d MMM", Locale.getDefault()).apply { timeZone = tz }
        val fullFmt = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).apply { timeZone = tz }
        val startStr = if (sameYear(weekStart, end, tz)) {
            dayFmt.format(Date(weekStart))
        } else {
            fullFmt.format(Date(weekStart))
        }
        val weekNo = Calendar.getInstance(tz).apply {
            timeInMillis = weekStart
            firstDayOfWeek = if (mondayFirst) Calendar.MONDAY else Calendar.SUNDAY
            minimalDaysInFirstWeek = 4
        }.get(Calendar.WEEK_OF_YEAR)
        return "$startStr – ${fullFmt.format(Date(end))} · W$weekNo"
    }

    fun formatDate(millis: Long, tz: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.format(Date(millis))

    fun parseDate(text: String, tz: TimeZone = TimeZone.getDefault()): Long? {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = tz
            isLenient = false
        }
        return try {
            val d = fmt.parse(text.trim())
            if (d != null) WeekLogic.dayStart(d.time, tz) else null
        } catch (_: Exception) {
            null
        }
    }

    fun parseHourMinute(text: String): Int? {
        val parts = text.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return if (h in 0..23 && m in 0..59) h * 60 + m else null
    }

    fun statusDate(millis: Long, tz: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("EEE d MMM yyyy, HH:mm", Locale.getDefault()).apply { timeZone = tz }
            .format(Date(millis))

    private fun sameYear(a: Long, b: Long, tz: TimeZone): Boolean {
        val ca = Calendar.getInstance(tz).apply { timeInMillis = a }
        val cb = Calendar.getInstance(tz).apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR)
    }
}
