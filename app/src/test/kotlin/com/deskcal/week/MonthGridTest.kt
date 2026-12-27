package com.deskcal.week

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class MonthGridTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun at(year: Int, month: Int, day: Int): Long {
        val cal = Calendar.getInstance(utc)
        cal.clear()
        cal.set(year, month, day, 0, 0, 0)
        return cal.timeInMillis
    }

    @Test
    fun monthStartNormalizesToFirstDay() {
        val ms = monthStart(at(2026, Calendar.DECEMBER, 17), utc)
        assertEquals(at(2026, Calendar.DECEMBER, 1), ms)
    }

    @Test
    fun addMonthsCrossesYearBoundary() {
        val dec = monthStart(at(2026, Calendar.DECEMBER, 15), utc)
        assertEquals(at(2027, Calendar.JANUARY, 1), addMonths(dec, 1, utc))
        assertEquals(at(2026, Calendar.NOVEMBER, 1), addMonths(dec, -1, utc))
        // Jan 31 + 1 month must land on Feb 1, not Mar 3
        val jan = monthStart(at(2026, Calendar.JANUARY, 31), utc)
        assertEquals(at(2026, Calendar.FEBRUARY, 1), addMonths(jan, 1, utc))
    }

    @Test
    fun monthLabelUsesLocale() {
        val dec = monthStart(at(2026, Calendar.DECEMBER, 1), utc)
        assertEquals("December 2026", monthLabel(dec, utc, Locale.US))
    }

    @Test
    fun buildMonthDecember2026MondayFirst() {
        // Dec 1 2026 is a Tuesday; Dec 31 2026 is a Thursday.
        val dec = monthStart(at(2026, Calendar.DECEMBER, 10), utc)
        val weeks = buildMonth(dec, emptyList(), at(2026, Calendar.DECEMBER, 10), utc, mondayFirst = true)
        // Mon Nov 30 .. week of Mon Dec 28 -> 5 weeks
        assertEquals(5, weeks.size)
        weeks.forEach { assertEquals(7, it.size) }
        val flat = weeks.flatten()
        // first cell: Mon Nov 30, not in month
        assertEquals(30, flat.first().dayOfMonth)
        assertFalse(flat.first().inMonth)
        // Dec 1 present, in month
        val dec1 = flat.first { it.dayOfMonth == 1 && it.inMonth }
        assertEquals(at(2026, Calendar.DECEMBER, 1), dec1.day.startMillis)
        // last week contains Dec 31 and Jan 1-3 as out-of-month cells
        val lastWeek = weeks.last()
        assertEquals(31, lastWeek.first { it.inMonth && it.dayOfMonth == 31 }.dayOfMonth)
        assertTrue(lastWeek.count { !it.inMonth } == 3)
        // grid is contiguous days
        for (i in 1 until flat.size) {
            assertEquals(WeekLogic.DAY_MILLIS.toLong(), flat[i].day.startMillis - flat[i - 1].day.startMillis)
        }
    }

    @Test
    fun buildMonthSundayFirstShiftsGrid() {
        val dec = monthStart(at(2026, Calendar.DECEMBER, 10), utc)
        val weeks = buildMonth(dec, emptyList(), at(2026, Calendar.DECEMBER, 10), utc, mondayFirst = false)
        // Sunday-first: grid starts Sun Nov 29
        assertEquals(29, weeks.first().first().dayOfMonth)
        assertEquals(Calendar.NOVEMBER, Calendar.getInstance(utc).apply { timeInMillis = weeks.first().first().day.startMillis }.get(Calendar.MONTH))
    }

    @Test
    fun buildMonthAttachesEventsToCells() {
        val dec = monthStart(at(2026, Calendar.DECEMBER, 1), utc)
        val ev = OccurrenceLike(
            uid = "e1", title = "Xmas", location = "", description = "",
            startMillis = at(2026, Calendar.DECEMBER, 25) + 10 * 3_600_000L,
            endMillis = at(2026, Calendar.DECEMBER, 25) + 11 * 3_600_000L,
            allDay = false, calendarColor = null, calendarPath = "/c/",
        )
        val weeks = buildMonth(dec, listOf(ev), at(2026, Calendar.DECEMBER, 1), utc)
        val cell = weeks.flatten().first { it.dayOfMonth == 25 && it.inMonth }
        assertEquals(1, cell.day.events.size)
        assertEquals("Xmas", cell.day.events[0].title)
        assertTrue(weeks.flatten().first { it.dayOfMonth == 24 && it.inMonth }.day.events.isEmpty())
    }
}
