package com.deskcal.week

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class MonthCell(
    val day: DayUi,
    val dayOfMonth: Int,
    val inMonth: Boolean,
)

/** Day-start millis of the 1st of the month containing [millis]. */
fun monthStart(millis: Long, tz: TimeZone = TimeZone.getDefault()): Long {
    val cal = Calendar.getInstance(tz)
    cal.timeInMillis = WeekLogic.dayStart(millis, tz)
    cal.set(Calendar.DAY_OF_MONTH, 1)
    return cal.timeInMillis
}

/** Shifts a month-start by [months] months, normalized to the 1st at day start. */
fun addMonths(monthStartMillis: Long, months: Int, tz: TimeZone = TimeZone.getDefault()): Long {
    val cal = Calendar.getInstance(tz)
    cal.timeInMillis = monthStartMillis
    cal.add(Calendar.MONTH, months)
    cal.set(Calendar.DAY_OF_MONTH, 1)
    return WeekLogic.dayStart(cal.timeInMillis, tz)
}

fun monthLabel(
    monthStartMillis: Long,
    tz: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
): String =
    SimpleDateFormat("MMMM yyyy", locale).apply { timeZone = tz }.format(Date(monthStartMillis))

/**
 * Builds the 6-row (variable) month grid: whole weeks from the week containing the
 * 1st to the week containing the last day of the month. Each cell carries the full
 * [DayUi] (events included) plus day-of-month and whether it belongs to the month.
 */
fun buildMonth(
    monthStartMillis: Long,
    occurrences: List<OccurrenceLike>,
    now: Long,
    tz: TimeZone = TimeZone.getDefault(),
    mondayFirst: Boolean = true,
): List<List<MonthCell>> {
    val first = monthStart(monthStartMillis, tz)
    val header = Calendar.getInstance(tz).apply { timeInMillis = first }
    val year = header.get(Calendar.YEAR)
    val month = header.get(Calendar.MONTH)
    header.set(Calendar.DAY_OF_MONTH, header.getActualMaximum(Calendar.DAY_OF_MONTH))
    val last = header.timeInMillis
    val gridStart = WeekLogic.weekStart(first, tz, mondayFirst)
    val gridEnd = WeekLogic.weekStart(last, tz, mondayFirst)
    val weeks = mutableListOf<List<MonthCell>>()
    var w = gridStart
    while (w <= gridEnd) {
        weeks.add(
            buildDays(w, occurrences, now, tz).map { day ->
                val dc = Calendar.getInstance(tz).apply { timeInMillis = day.startMillis }
                MonthCell(
                    day = day,
                    dayOfMonth = dc.get(Calendar.DAY_OF_MONTH),
                    inMonth = dc.get(Calendar.YEAR) == year && dc.get(Calendar.MONTH) == month,
                )
            },
        )
        w = WeekLogic.addDays(w, 7, tz)
    }
    return weeks
}
