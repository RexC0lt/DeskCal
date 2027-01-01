package com.deskcal.week

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class TimeFormatTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun at(year: Int, month: Int, day: Int): Long {
        val cal = Calendar.getInstance(utc)
        cal.clear()
        cal.set(year, month - 1, day, 0, 0, 0)
        return cal.timeInMillis
    }

    @Test
    fun allDayRangeSingleDayIsJustAllDay() {
        val start = at(2026, 12, 24)
        val end = at(2026, 12, 25) // exclusive
        assertEquals("All day", TimeFormat.allDayRange(start, end, utc))
    }

    @Test
    fun allDayRangeMultiDayShowsSpan() {
        Locale.setDefault(Locale.US)
        val start = at(2026, 12, 24)
        val end = at(2026, 12, 27) // exclusive -> last day is 26 Dec
        val label = TimeFormat.allDayRange(start, end, utc)
        assertTrue(label.startsWith("All day"))
        assertTrue(label.contains("24 Dec"))
        assertTrue(label.contains("26 Dec 2026"))
    }

    @Test
    fun allDayRangeAcrossYearBoundaryShowsYears() {
        Locale.setDefault(Locale.US)
        val start = at(2026, 12, 30)
        val end = at(2027, 1, 2) // exclusive -> last day 1 Jan 2027
        val label = TimeFormat.allDayRange(start, end, utc)
        assertTrue(label.contains("30 Dec 2026"))
        assertTrue(label.contains("1 Jan 2027"))
    }

    @Test
    fun timeRangeUsesAllDayRangeForAllDay() {
        val start = at(2026, 12, 24)
        val end = at(2026, 12, 27)
        assertEquals(TimeFormat.allDayRange(start, end, utc), TimeFormat.timeRange(start, end, true, true, utc))
    }

    @Test
    fun formatHourMinutePadsAndWrapsPastMidnight() {
        assertEquals("09:05", TimeFormat.formatHourMinute(9 * 60 + 5))
        assertEquals("00:00", TimeFormat.formatHourMinute(24 * 60))
        assertEquals("00:30", TimeFormat.formatHourMinute(23 * 60 + 90))
    }
}
