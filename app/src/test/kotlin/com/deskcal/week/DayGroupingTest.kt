package com.deskcal.week

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DayGroupingTest {

    private val tz = TimeZone.getTimeZone("Europe/Berlin")

    private fun millis(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long {
        val cal = Calendar.getInstance(tz)
        cal.clear()
        cal.set(y, m - 1, d, h, min, 0)
        return cal.timeInMillis
    }

    private fun occ(
        uid: String,
        start: Long,
        end: Long,
        allDay: Boolean = false,
    ) = OccurrenceLike(uid, "title-$uid", "loc", "", start, end, allDay, null)

    @Test
    fun multiDayEventAppearsOnEachCoveredDay() {
        val ws = WeekLogic.weekStart(millis(2024, 6, 10), tz = tz)
        val trip = occ("trip", millis(2024, 6, 12, 22, 0), millis(2024, 6, 14, 10, 0))
        val days = buildDays(ws, listOf(trip), millis(2024, 6, 13, 12, 0), tz = tz)
        assertEquals(7, days.size)
        val covered = days.filter { it.events.isNotEmpty() }
        assertEquals(3, covered.size)
        assertTrue(covered.all { it.events[0].uid == "trip" })
    }

    @Test
    fun pastEventsAreDimmedAndTodayIsFlagged() {
        val ws = WeekLogic.weekStart(millis(2024, 6, 10), tz = tz)
        val now = millis(2024, 6, 12, 12, 0)
        val past = occ("past", millis(2024, 6, 11, 9, 0), millis(2024, 6, 11, 10, 0))
        val future = occ("future", millis(2024, 6, 12, 15, 0), millis(2024, 6, 12, 16, 0))
        val days = buildDays(ws, listOf(past, future), now, tz = tz)
        val tuesday = days.first { WeekLogic.isSameDay(it.startMillis, millis(2024, 6, 11), tz = tz) }
        assertTrue(tuesday.events.single { it.uid == "past" }.isPast)
        val wednesday = days.first { WeekLogic.isSameDay(it.startMillis, millis(2024, 6, 12), tz = tz) }
        assertFalse(wednesday.events.single { it.uid == "future" }.isPast)
        assertFalse(days.first { WeekLogic.isSameDay(it.startMillis, millis(2024, 6, 10), tz = tz) }.isToday)
        assertTrue(days.first { WeekLogic.isSameDay(it.startMillis, millis(2024, 6, 12), tz = tz) }.isToday)
    }

    @Test
    fun allDayEventsSortBeforeTimedEvents() {
        val ws = WeekLogic.weekStart(millis(2024, 6, 10), tz = tz)
        val timed = occ("timed", millis(2024, 6, 11, 8, 0), millis(2024, 6, 11, 9, 0))
        val allDay = occ("allday", millis(2024, 6, 11), millis(2024, 6, 12), allDay = true)
        val days = buildDays(ws, listOf(timed, allDay), millis(2024, 6, 10, 12, 0), tz = tz)
        val tuesday = days.first { WeekLogic.isSameDay(it.startMillis, millis(2024, 6, 11), tz = tz) }
        assertEquals(listOf("allday", "timed"), tuesday.events.map { it.uid })
        assertTrue(tuesday.events[0].allDay)
    }

    @Test
    fun eventsOutsideTheWeekAreIgnored() {
        val ws = WeekLogic.weekStart(millis(2024, 6, 10), tz = tz)
        val other = occ("other", millis(2024, 6, 20, 9, 0), millis(2024, 6, 20, 10, 0))
        val days = buildDays(ws, listOf(other), millis(2024, 6, 10, 12, 0), tz = tz)
        assertTrue(days.all { it.events.isEmpty() })
    }

    @Test
    fun onlyCurrentAndNextDayKeepsJustTodayAndTomorrow() {
        val now = millis(2024, 6, 12, 12, 0) // Wednesday
        val ws = WeekLogic.weekStart(now, tz = tz)
        val days = buildDays(ws, emptyList(), now, tz = tz)
        val visible = filterVisibleDays(days, now, hideEmptyDays = false, onlyCurrentAndNextDay = true, tz = tz)
        assertEquals(listOf(millis(2024, 6, 12), millis(2024, 6, 13)), visible.map { it.startMillis })
        assertTrue(visible.first().isToday)
        assertFalse(visible.last().isToday)
    }

    @Test
    fun onlyCurrentAndNextDayDisabledKeepsWholeWeek() {
        val now = millis(2024, 6, 12, 12, 0)
        val ws = WeekLogic.weekStart(now, tz = tz)
        val days = buildDays(ws, emptyList(), now, tz = tz)
        val visible = filterVisibleDays(days, now, hideEmptyDays = false, onlyCurrentAndNextDay = false, tz = tz)
        assertEquals(7, visible.size)
    }

    @Test
    fun onlyCurrentAndNextDayAppliesWithinDisplayedWeekOnly() {
        val now = millis(2024, 6, 12, 12, 0)
        val nextWeek = WeekLogic.addWeeks(WeekLogic.weekStart(now, tz = tz), 1, tz = tz)
        val days = buildDays(nextWeek, emptyList(), now, tz = tz)
        val visible = filterVisibleDays(days, now, hideEmptyDays = false, onlyCurrentAndNextDay = true, tz = tz)
        assertTrue(visible.isEmpty())
    }

    @Test
    fun nowNextPicksCurrentAndNextOccurrence() {
        val now = millis(2024, 6, 12, 12, 0)
        val past = occ("past", millis(2024, 6, 12, 9, 0), millis(2024, 6, 12, 10, 0))
        val ongoing = occ("now", millis(2024, 6, 12, 11, 0), millis(2024, 6, 12, 13, 0))
        val later = occ("later", millis(2024, 6, 12, 15, 0), millis(2024, 6, 12, 16, 0))
        val tomorrow = occ("tmrw", millis(2024, 6, 13, 9, 0), millis(2024, 6, 13, 10, 0))
        val nn = nowNext(listOf(past, ongoing, later, tomorrow), now)
        assertEquals("now", nn.current?.uid)
        assertEquals("later", nn.next?.uid)
    }

    @Test
    fun nowNextHandlesAllDayEventAsCurrent() {
        val now = millis(2024, 6, 12, 12, 0)
        val allDay = occ("allday", millis(2024, 6, 12), millis(2024, 6, 13), allDay = true)
        val nn = nowNext(listOf(allDay), now)
        assertEquals("allday", nn.current?.uid)
        assertEquals(null, nn.next)
    }

    @Test
    fun searchOccurrencesMatchesTitleLocationAndDescriptionCaseInsensitively() {
        val now = millis(2024, 6, 12, 12, 0)
        val a = OccurrenceLike("a", "Team Standup", "Room 4", "weekly sync", now, now + 3_600_000, false, null)
        val b = OccurrenceLike("b", "Dentist", "", "", now, now + 3_600_000, false, null)
        val all = listOf(a, b)
        assertEquals(2, searchOccurrences(all, "").size)
        assertEquals(listOf("a"), searchOccurrences(all, "standup").map { it.uid })
        assertEquals(listOf("a"), searchOccurrences(all, "ROOM").map { it.uid })
        assertEquals(listOf("a"), searchOccurrences(all, "weekly").map { it.uid })
        assertEquals(0, searchOccurrences(all, "dent").size - 1)
        assertEquals(listOf("b"), searchOccurrences(all, "dent").map { it.uid })
    }

    @Test
    fun buildAgendaFlattensDaysAndSortsByStart() {
        val now = millis(2024, 6, 12, 12, 0)
        val ws = WeekLogic.weekStart(now, tz = tz)
        val a = occ("a", millis(2024, 6, 13, 9, 0), millis(2024, 6, 13, 10, 0))
        val b = occ("b", millis(2024, 6, 12, 15, 0), millis(2024, 6, 12, 16, 0))
        val days = buildDays(ws, listOf(a, b), now, tz = tz)
        val agenda = buildAgenda(days)
        assertEquals(listOf("b", "a"), agenda.map { it.event.uid })
        assertEquals(millis(2024, 6, 12), agenda[0].dayStartMillis)
        assertEquals(millis(2024, 6, 13), agenda[1].dayStartMillis)
    }

    @Test
    fun hidePastEventsDropsFinishedEventsOfToday() {
        val now = millis(2024, 6, 12, 12, 0)
        val ws = WeekLogic.weekStart(now, tz = tz)
        val past = occ("past", millis(2024, 6, 12, 9, 0), millis(2024, 6, 12, 10, 0))
        val future = occ("future", millis(2024, 6, 12, 15, 0), millis(2024, 6, 12, 16, 0))
        val days = buildDays(ws, listOf(past, future), now, tz = tz)
        val visible = filterVisibleDays(
            days, now,
            hideEmptyDays = false,
            onlyCurrentAndNextDay = false,
            hidePastEvents = true,
            tz = tz,
        )
        val today = visible.first { it.isToday }
        assertEquals(listOf("future"), today.events.map { it.uid })
        // without the flag both remain
        val all = filterVisibleDays(days, now, hideEmptyDays = false, onlyCurrentAndNextDay = false, tz = tz)
        assertEquals(2, all.first { it.isToday }.events.size)
    }

    @Test
    fun onlyCurrentAndNextDayCombinesWithHideEmptyDays() {
        val now = millis(2024, 6, 12, 12, 0) // Wednesday
        val ws = WeekLogic.weekStart(now, tz = tz)
        val tomorrowEvent = occ("ev", millis(2024, 6, 13, 9, 0), millis(2024, 6, 13, 10, 0))
        val days = buildDays(ws, listOf(tomorrowEvent), now, tz = tz)
        // today is kept even though empty; tomorrow has an event
        var visible = filterVisibleDays(days, now, hideEmptyDays = true, onlyCurrentAndNextDay = true, tz = tz)
        assertEquals(2, visible.size)
        // without the event on tomorrow, hideEmptyDays drops it
        visible = filterVisibleDays(days, now, hideEmptyDays = true, onlyCurrentAndNextDay = false, tz = tz)
        assertEquals(2, visible.size) // today + tomorrow(event)
        val daysWithoutTomorrowEvent = buildDays(ws, emptyList(), now, tz = tz)
        visible = filterVisibleDays(daysWithoutTomorrowEvent, now, hideEmptyDays = true, onlyCurrentAndNextDay = true, tz = tz)
        assertEquals(listOf(millis(2024, 6, 12)), visible.map { it.startMillis })
    }
}
