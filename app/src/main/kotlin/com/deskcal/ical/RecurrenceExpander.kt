package com.deskcal.ical

import com.deskcal.week.WeekLogic
import java.util.Calendar
import java.util.TimeZone

object RecurrenceExpander {

    // Large enough to cover old recurring series (e.g. a daily event from 2000 that is
    // expanded in 2026 is ~9500 iterations). The loops break as soon as a candidate
    // passes rangeEnd, so this cap only bounds broken / never-matching rules.
    private const val MAX_ITERATIONS = 100_000

    fun expand(
        event: ParsedEvent,
        rangeStart: Long,
        rangeEnd: Long,
        tz: TimeZone = TimeZone.getDefault(),
    ): List<Occurrence> {
        val rule = event.rule
        val starts = if (rule == null) {
            listOf(event.startMillis)
        } else {
            generateStarts(event, rule, rangeEnd, tz)
        }
        val limited = rule?.count?.let { starts.take(it) } ?: starts
        val until = rule?.untilMillis
        return limited
            .filter { start ->
                (until == null || start <= until) &&
                    start < rangeEnd &&
                    occurrenceEnd(event, start, tz) > rangeStart &&
                    !event.exceptions.contains(start)
            }
            .map { start ->
                Occurrence(
                    uid = event.uid,
                    title = event.title,
                    location = event.location,
                    description = event.description,
                    startMillis = start,
                    endMillis = occurrenceEnd(event, start, tz),
                    allDay = event.allDay,
                )
            }
    }

    /**
     * End of the occurrence starting at [start]. Timed events keep their fixed length;
     * all-day events keep their number of local calendar days so a DST change inside
     * the event does not shift the end into the previous/next day.
     */
    private fun occurrenceEnd(event: ParsedEvent, start: Long, tz: TimeZone): Long {
        if (!event.allDay) {
            return start + (event.endMillis - event.startMillis).coerceAtLeast(0L)
        }
        val days = daySpan(event.startMillis, event.endMillis, tz)
        return WeekLogic.addDays(start, days, tz)
    }

    /** Number of local calendar days a [start, end) span covers. */
    private fun daySpan(start: Long, end: Long, tz: TimeZone): Int {
        if (end <= start) return 0
        val startDay = WeekLogic.dayStart(start, tz)
        var days = 0
        var next = startDay
        while (next < end) {
            days++
            next = WeekLogic.addDays(startDay, days, tz)
        }
        return days
    }

    private fun generateStarts(
        event: ParsedEvent,
        rule: RecurrenceRule,
        rangeEnd: Long,
        tz: TimeZone,
    ): List<Long> {
        val base = Calendar.getInstance(tz).apply { timeInMillis = event.startMillis }
        val baseDayOfMonth = base.get(Calendar.DAY_OF_MONTH)
        val baseMonth = base.get(Calendar.MONTH)
        val result = mutableListOf<Long>()
        var weekCounter = 0
        var lastWeekStart = WeekLogic.weekStart(event.startMillis, tz)
        var i = 0
        while (i < MAX_ITERATIONS) {
            when (rule.freq) {
                RecurrenceRule.Freq.DAILY -> {
                    val c = base.clone() as Calendar
                    c.add(Calendar.DAY_OF_MONTH, i * rule.interval)
                    val t = c.timeInMillis
                    if (t >= rangeEnd) break
                    result.add(t)
                }
                RecurrenceRule.Freq.WEEKLY -> {
                    if (rule.byDay.isNullOrEmpty()) {
                        val c = base.clone() as Calendar
                        c.add(Calendar.DAY_OF_MONTH, i * 7 * rule.interval)
                        val t = c.timeInMillis
                        if (t >= rangeEnd) break
                        result.add(t)
                    } else {
                        val c = base.clone() as Calendar
                        c.add(Calendar.DAY_OF_MONTH, i)
                        val t = c.timeInMillis
                        if (t >= rangeEnd) break
                        val ws = WeekLogic.weekStart(t, tz)
                        if (ws != lastWeekStart) {
                            weekCounter++
                            lastWeekStart = ws
                        }
                        if (rule.byDay.contains(c.get(Calendar.DAY_OF_WEEK)) &&
                            weekCounter % rule.interval == 0
                        ) {
                            result.add(t)
                        }
                    }
                }
                RecurrenceRule.Freq.MONTHLY -> {
                    val month = Calendar.getInstance(tz).apply {
                        timeInMillis = event.startMillis
                        add(Calendar.MONTH, i * rule.interval)
                        set(Calendar.DAY_OF_MONTH, 1)
                    }
                    if (month.timeInMillis >= rangeEnd) break
                    val lastDay = month.getActualMaximum(Calendar.DAY_OF_MONTH)
                    val days = sortedSetOf<Int>()
                    when {
                        rule.byMonthDay != null -> {
                            for (md in rule.byMonthDay) {
                                val d = if (md > 0) md else lastDay + 1 + md
                                if (d in 1..lastDay) days.add(d)
                            }
                            if (rule.byDay != null) {
                                days.retainAll { d ->
                                    month.set(Calendar.DAY_OF_MONTH, d)
                                    rule.byDay.contains(month.get(Calendar.DAY_OF_WEEK))
                                }
                            }
                        }
                        rule.byDay != null -> {
                            for (d in 1..lastDay) {
                                month.set(Calendar.DAY_OF_MONTH, d)
                                if (rule.byDay.contains(month.get(Calendar.DAY_OF_WEEK))) days.add(d)
                            }
                        }
                        baseDayOfMonth in 1..lastDay -> days.add(baseDayOfMonth)
                    }
                    for (d in days) {
                        month.set(Calendar.DAY_OF_MONTH, d)
                        val t = month.timeInMillis
                        if (t < event.startMillis) continue
                        if (t >= rangeEnd) break
                        result.add(t)
                    }
                }
                RecurrenceRule.Freq.YEARLY -> {
                    val c = base.clone() as Calendar
                    c.add(Calendar.YEAR, i * rule.interval)
                    val t = c.timeInMillis
                    if (t >= rangeEnd) break
                    if (c.get(Calendar.MONTH) == baseMonth &&
                        c.get(Calendar.DAY_OF_MONTH) == baseDayOfMonth
                    ) {
                        result.add(t)
                    }
                }
            }
            i++
        }
        return result
    }
}
