package com.deskcal.week

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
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
        if (allDay) return allDayRange(startMillis, endMillis, tz)
        val start = time(startMillis, hour24, tz)
        return if (endMillis <= startMillis) start else "$start – ${time(endMillis, hour24, tz)}"
    }

    /**
     * Label for an all-day event. [endMillis] is exclusive (next-day midnight), so a
     * single-day event ends at the midnight after its start day. Multi-day events get
     * their day span appended, e.g. "All day, 24 Dec – 26 Dec 2026".
     */
    fun allDayRange(startMillis: Long, endMillis: Long, tz: TimeZone = TimeZone.getDefault()): String {
        val startDay = WeekLogic.dayStart(startMillis, tz)
        val lastDay = WeekLogic.addDays(WeekLogic.dayStart(endMillis, tz), -1, tz)
        if (lastDay <= startDay) return "All day"
        val dayFmt = SimpleDateFormat("d MMM", Locale.getDefault()).apply { timeZone = tz }
        val fullFmt = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).apply { timeZone = tz }
        val startStr = if (sameYear(startDay, lastDay, tz)) {
            dayFmt.format(Date(startDay))
        } else {
            fullFmt.format(Date(startDay))
        }
        return "All day, $startStr – ${fullFmt.format(Date(lastDay))}"
    }

    fun dayHeader(dayMillis: Long, tz: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("EEE d MMM", Locale.getDefault()).apply { timeZone = tz }
            .format(Date(dayMillis))

    fun weekdayNarrow(
        dayMillis: Long,
        tz: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        // SimpleDateFormat("EEEEEE") falls back to the FULL weekday name; java.time's
        // five-letter pattern is the actual narrow form (single letter / 1-2 chars).
        val zone = try {
            ZoneId.of(tz.id)
        } catch (_: Exception) {
            ZoneOffset.ofTotalSeconds(tz.getOffset(dayMillis) / 1000)
        }
        val date = Instant.ofEpochMilli(dayMillis).atZone(zone).toLocalDate()
        return DateTimeFormatter.ofPattern("EEEEE", locale).format(date)
    }

    /**
     * Combines a local day start with a minute-of-day, resolving the wall-clock time
     * in [tz]. Adding minutes to midnight would be off by an hour on DST change days.
     */
    fun combineDayMinutes(
        dayStartMillis: Long,
        minutesOfDay: Int,
        tz: TimeZone = TimeZone.getDefault(),
    ): Long {
        val cal = Calendar.getInstance(tz)
        cal.timeInMillis = dayStartMillis
        cal.set(Calendar.HOUR_OF_DAY, minutesOfDay / 60)
        cal.set(Calendar.MINUTE, minutesOfDay % 60)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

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

    /** Formats a minute-of-day as HH:mm (wraps past midnight). */
    fun formatHourMinute(minutesOfDay: Int): String {
        val m = ((minutesOfDay % (24 * 60)) + 24 * 60) % (24 * 60)
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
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
