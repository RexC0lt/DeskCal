package com.deskcal.week

import java.util.TimeZone

data class OccurrenceLike(
    val uid: String,
    val title: String,
    val location: String,
    val description: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val calendarColor: String?,
    val calendarPath: String = "",
)

data class EventUi(
    val uid: String,
    val title: String,
    val location: String,
    val description: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val isPast: Boolean,
    val calendarColor: String?,
    val calendarPath: String = "",
)

data class DayUi(
    val startMillis: Long,
    val isToday: Boolean,
    val events: List<EventUi>,
)

fun buildDays(
    weekStart: Long,
    occurrences: List<OccurrenceLike>,
    now: Long,
    tz: TimeZone = TimeZone.getDefault(),
): List<DayUi> {
    val days = WeekLogic.weekDays(weekStart, tz)
    return days.map { dayStart ->
        val dayEnd = WeekLogic.addDays(dayStart, 1, tz)
        val events = occurrences
            .filter { it.startMillis < dayEnd && it.endMillis > dayStart }
            .sortedWith(compareBy({ !it.allDay }, { it.startMillis }))
            .map { o ->
                EventUi(
                    uid = o.uid,
                    title = o.title,
                    location = o.location,
                    description = o.description,
                    startMillis = o.startMillis,
                    endMillis = o.endMillis,
                    allDay = o.allDay,
                    isPast = o.endMillis <= now,
                    calendarColor = o.calendarColor,
                    calendarPath = o.calendarPath,
                )
            }
        DayUi(
            startMillis = dayStart,
            isToday = WeekLogic.isSameDay(dayStart, now, tz),
            events = events,
        )
    }
}

fun searchOccurrences(occurrences: List<OccurrenceLike>, query: String): List<OccurrenceLike> {
    val q = query.trim()
    if (q.isEmpty()) return occurrences
    return occurrences.filter {
        it.title.contains(q, ignoreCase = true) ||
            it.location.contains(q, ignoreCase = true) ||
            it.description.contains(q, ignoreCase = true)
    }
}

data class NowNext(
    val current: OccurrenceLike?,
    val next: OccurrenceLike?,
)

fun nowNext(occurrences: List<OccurrenceLike>, now: Long): NowNext {
    val current = occurrences
        .filter { it.startMillis <= now && it.endMillis > now }
        .minByOrNull { it.startMillis }
    val next = occurrences
        .filter { it.startMillis > now }
        .minByOrNull { it.startMillis }
    return NowNext(current = current, next = next)
}

data class AgendaEntry(
    val dayStartMillis: Long,
    val event: EventUi,
)

fun buildAgenda(days: List<DayUi>): List<AgendaEntry> =
    days.flatMap { day -> day.events.map { AgendaEntry(dayStartMillis = day.startMillis, event = it) } }
        .sortedWith(compareBy({ it.event.startMillis }, { if (it.event.allDay) 0 else 1 }))

fun filterVisibleDays(
    days: List<DayUi>,
    now: Long,
    hideEmptyDays: Boolean,
    onlyCurrentAndNextDay: Boolean,
    hidePastEvents: Boolean = false,
    tz: TimeZone = TimeZone.getDefault(),
): List<DayUi> {
    var result = days
    if (onlyCurrentAndNextDay) {
        val todayStart = WeekLogic.dayStart(now, tz)
        val tomorrowStart = WeekLogic.addDays(todayStart, 1, tz)
        result = result.filter { it.startMillis == todayStart || it.startMillis == tomorrowStart }
    }
    if (hidePastEvents) {
        result = result.map { day -> day.copy(events = day.events.filter { !it.isPast }) }
    }
    if (hideEmptyDays) {
        result = result.filter { it.events.isNotEmpty() || it.isToday }
    }
    return result
}
