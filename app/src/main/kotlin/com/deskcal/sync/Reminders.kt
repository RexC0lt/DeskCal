package com.deskcal.sync

import com.deskcal.week.OccurrenceLike

data class ReminderPlan(
    val eventUid: String,
    val title: String,
    val startMillis: Long,
    val fireAtMillis: Long,
)

/**
 * Picks the earliest upcoming (not all-day, not yet started) occurrence and
 * computes when its reminder should fire: start - minutesBefore, clamped to
 * "as soon as possible" if that moment has already passed (e.g. phone was off).
 */
fun nextReminder(occurrences: List<OccurrenceLike>, now: Long, minutesBefore: Long): ReminderPlan? {
    if (minutesBefore <= 0) return null
    val lead = minutesBefore * 60_000L
    val next = occurrences
        .filter { !it.allDay && it.startMillis > now }
        .minByOrNull { it.startMillis }
        ?: return null
    val fireAt = (next.startMillis - lead).coerceAtLeast(now + 1_000L)
    return ReminderPlan(
        eventUid = next.uid,
        title = next.title,
        startMillis = next.startMillis,
        fireAtMillis = fireAt,
    )
}
