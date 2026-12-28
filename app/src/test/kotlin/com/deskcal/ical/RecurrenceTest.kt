package com.deskcal.ical

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RecurrenceTest {

    private val tz = TimeZone.getTimeZone("Europe/Berlin")
    private val utc = TimeZone.getTimeZone("UTC")

    private val rangeStart = utc(2024, 6, 1, 0, 0)
    private val rangeEnd = utc(2024, 7, 1, 0, 0)

    private fun utc(y: Int, m: Int, d: Int, h: Int, mi: Int): Long {
        val c = Calendar.getInstance(utc)
        c.clear()
        c.set(y, m - 1, d, h, mi, 0)
        return c.timeInMillis
    }

    private fun event(
        start: Long,
        end: Long,
        rule: RecurrenceRule? = null,
        exceptions: Set<Long> = emptySet(),
    ) = ParsedEvent("u", "t", "", "", start, end, false, rule, exceptions)

    private fun dow(millis: Long): Int =
        Calendar.getInstance(utc).apply { timeInMillis = millis }.get(Calendar.DAY_OF_WEEK)

    private fun dom(millis: Long): Int =
        Calendar.getInstance(utc).apply { timeInMillis = millis }.get(Calendar.DAY_OF_MONTH)

    private fun month(millis: Long): Int =
        Calendar.getInstance(utc).apply { timeInMillis = millis }.get(Calendar.MONTH)

    private fun year(millis: Long): Int =
        Calendar.getInstance(utc).apply { timeInMillis = millis }.get(Calendar.YEAR)

    @Test
    fun nonRecurringInsideRangeIsReturned() {
        val e = event(utc(2024, 6, 10, 9, 0), utc(2024, 6, 10, 10, 0))
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(1, occ.size)
        assertEquals(utc(2024, 6, 10, 9, 0), occ[0].startMillis)
        assertEquals(utc(2024, 6, 10, 10, 0), occ[0].endMillis)
    }

    @Test
    fun nonRecurringOutsideRangeIsSkipped() {
        val e = event(utc(2024, 8, 10, 9, 0), utc(2024, 8, 10, 10, 0))
        assertTrue(RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz).isEmpty())
    }

    @Test
    fun eventOverlappingRangeStartIsReturned() {
        val e = event(utc(2024, 5, 31, 23, 0), utc(2024, 6, 1, 1, 0))
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(1, occ.size)
    }

    @Test
    fun dailyWithCount() {
        val rule = RecurrenceRule(RecurrenceRule.Freq.DAILY, 1, 5, null, null, null)
        val e = event(utc(2024, 6, 3, 8, 0), utc(2024, 6, 3, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(5, occ.size)
        assertEquals(utc(2024, 6, 3, 8, 0), occ[0].startMillis)
        assertEquals(utc(2024, 6, 7, 8, 0), occ[4].startMillis)
    }

    @Test
    fun dailyWithInterval() {
        val rule = RecurrenceRule(RecurrenceRule.Freq.DAILY, 2, null, null, null, null)
        val e = event(utc(2024, 6, 3, 8, 0), utc(2024, 6, 3, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(utc(2024, 6, 3, 8, 0), occ[0].startMillis)
        assertEquals(utc(2024, 6, 5, 8, 0), occ[1].startMillis)
        assertEquals(utc(2024, 6, 7, 8, 0), occ[2].startMillis)
    }

    @Test
    fun weeklyByDay() {
        val rule = RecurrenceRule.parse("FREQ=WEEKLY;BYDAY=MO,WE,FR", tz)!!
        val e = event(utc(2024, 6, 3, 8, 0), utc(2024, 6, 3, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertTrue(occ.all {
            dow(it.startMillis) == Calendar.MONDAY ||
                dow(it.startMillis) == Calendar.WEDNESDAY ||
                dow(it.startMillis) == Calendar.FRIDAY
        })
        assertEquals(utc(2024, 6, 3, 8, 0), occ[0].startMillis)
        assertEquals(utc(2024, 6, 5, 8, 0), occ[1].startMillis)
        assertEquals(utc(2024, 6, 7, 8, 0), occ[2].startMillis)
        assertEquals(utc(2024, 6, 10, 8, 0), occ[3].startMillis)
    }

    @Test
    fun weeklyWithInterval() {
        val rule = RecurrenceRule.parse("FREQ=WEEKLY;INTERVAL=2", tz)!!
        val e = event(utc(2024, 6, 3, 8, 0), utc(2024, 6, 3, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(utc(2024, 6, 3, 8, 0), occ[0].startMillis)
        assertEquals(utc(2024, 6, 17, 8, 0), occ[1].startMillis)
        assertEquals(2, occ.size)
    }

    @Test
    fun monthlySkipsMonthsWithoutTheDay() {
        val rule = RecurrenceRule.parse("FREQ=MONTHLY", tz)!!
        val e = event(utc(2024, 1, 31, 8, 0), utc(2024, 1, 31, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, utc(2024, 1, 1, 0, 0), utc(2025, 1, 1, 0, 0), tz)
        assertTrue(occ.isNotEmpty())
        assertTrue(occ.all { dom(it.startMillis) == 31 })
        assertFalse(occ.any { month(it.startMillis) == Calendar.FEBRUARY })
        assertTrue(occ.any { month(it.startMillis) == Calendar.MARCH })
    }

    @Test
    fun yearlyOnFeb29OnlyInLeapYears() {
        val rule = RecurrenceRule.parse("FREQ=YEARLY", tz)!!
        val e = event(utc(2024, 2, 29, 8, 0), utc(2024, 2, 29, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, utc(2024, 1, 1, 0, 0), utc(2029, 1, 1, 0, 0), tz)
        assertEquals(listOf(2024, 2028), occ.map { year(it.startMillis) })
    }

    @Test
    fun untilLimitsOccurrences() {
        val rule = RecurrenceRule.parse("FREQ=DAILY;UNTIL=20240605T080000Z", tz)!!
        val e = event(utc(2024, 6, 3, 8, 0), utc(2024, 6, 3, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(3, occ.size)
        assertEquals(utc(2024, 6, 5, 8, 0), occ.last().startMillis)
    }

    @Test
    fun exdateRemovesOccurrence() {
        val rule = RecurrenceRule.parse("FREQ=DAILY;COUNT=5", tz)!!
        val e = event(
            utc(2024, 6, 3, 8, 0),
            utc(2024, 6, 3, 9, 0),
            rule,
            setOf(utc(2024, 6, 4, 8, 0)),
        )
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(4, occ.size)
        assertFalse(occ.any { it.startMillis == utc(2024, 6, 4, 8, 0) })
    }

    @Test
    fun rangeClippingKeepsOnlyOverlappingOccurrences() {
        val rule = RecurrenceRule.parse("FREQ=DAILY;COUNT=30", tz)!!
        val e = event(utc(2024, 5, 20, 8, 0), utc(2024, 5, 20, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(18, occ.size)
        assertEquals(utc(2024, 6, 1, 8, 0), occ.first().startMillis)
        assertEquals(utc(2024, 6, 18, 8, 0), occ.last().startMillis)
    }

    @Test
    fun multiDayRecurringEventKeepsDuration() {
        val rule = RecurrenceRule.parse("FREQ=WEEKLY;COUNT=2", tz)!!
        val e = event(utc(2024, 6, 3, 8, 0), utc(2024, 6, 5, 8, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, tz)
        assertEquals(2, occ.size)
        assertEquals(2L * 24 * 60 * 60 * 1000, occ[0].endMillis - occ[0].startMillis)
        assertEquals(utc(2024, 6, 10, 8, 0), occ[1].startMillis)
    }

    private fun berlin(y: Int, m: Int, d: Int, h: Int = 0, mi: Int = 0): Long {
        val c = Calendar.getInstance(tz)
        c.clear()
        c.set(y, m - 1, d, h, mi, 0)
        return c.timeInMillis
    }

    @Test
    fun oldDailySeriesStillExpandsBeyondThousandIterations() {
        // Started more than 1000 days before the requested range (the old iteration
        // cap silently returned nothing for it).
        val rule = RecurrenceRule.parse("FREQ=DAILY", tz)!!
        val e = event(utc(2020, 1, 1, 8, 0), utc(2020, 1, 1, 9, 0), rule)
        val occ = RecurrenceExpander.expand(
            e,
            utc(2026, 6, 1, 0, 0),
            utc(2026, 6, 8, 0, 0),
            tz,
        )
        assertEquals(7, occ.size)
        assertEquals("2026-06-01", java.time.Instant.ofEpochMilli(occ.first().startMillis)
            .atZone(java.time.ZoneId.of("UTC")).toLocalDate().toString())
    }

    @Test
    fun dateOnlyUntilIncludesTheWholeLastDay() {
        val rule = RecurrenceRule.parse("FREQ=DAILY;UNTIL=20240605", utc)!!
        val e = event(utc(2024, 6, 3, 8, 0), utc(2024, 6, 3, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, utc)
        assertEquals(3, occ.size)
        assertEquals(utc(2024, 6, 5, 8, 0), occ.last().startMillis)
    }

    @Test
    fun monthlyByMonthDayGeneratesEveryListedDay() {
        val rule = RecurrenceRule.parse("FREQ=MONTHLY;BYMONTHDAY=1,15", utc)!!
        val e = event(utc(2024, 1, 15, 8, 0), utc(2024, 1, 15, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, utc)
        assertEquals(
            listOf(utc(2024, 6, 1, 8, 0), utc(2024, 6, 15, 8, 0)),
            occ.map { it.startMillis },
        )
    }

    @Test
    fun monthlyByDayGeneratesEveryMatchingWeekday() {
        val rule = RecurrenceRule.parse("FREQ=MONTHLY;BYDAY=MO", utc)!!
        val e = event(utc(2024, 6, 3, 8, 0), utc(2024, 6, 3, 9, 0), rule) // a Monday
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, utc)
        assertEquals(
            listOf(3, 10, 17, 24).map { utc(2024, 6, it, 8, 0) },
            occ.map { it.startMillis },
        )
    }

    @Test
    fun ordinalMonthlyByDayFallsBackToBasePattern() {
        // 2MO is unsupported: fall back to the DTSTART day-of-month instead of
        // treating it as every Monday.
        val rule = RecurrenceRule.parse("FREQ=MONTHLY;BYDAY=2MO", utc)!!
        assertTrue(rule.byDay == null)
        val e = event(utc(2024, 6, 12, 8, 0), utc(2024, 6, 12, 9, 0), rule)
        val occ = RecurrenceExpander.expand(e, rangeStart, rangeEnd, utc)
        assertEquals(1, occ.size)
        assertEquals(12, dom(occ[0].startMillis))
    }

    @Test
    fun allDayRecurrenceAcrossDstKeepsOneDayLength() {
        val rule = RecurrenceRule.parse("FREQ=WEEKLY;COUNT=2", tz)!!
        val e = ParsedEvent(
            "u", "t", "", "",
            berlin(2026, 3, 22), berlin(2026, 3, 23), true, rule, emptySet(),
        )
        val occ = RecurrenceExpander.expand(
            e,
            berlin(2026, 3, 1),
            berlin(2026, 4, 30),
            tz,
        )
        assertEquals(2, occ.size)
        assertEquals(berlin(2026, 3, 29), occ[1].startMillis) // DST spring-forward day
        assertEquals(berlin(2026, 3, 30), occ[1].endMillis)
        assertEquals(23L * 60 * 60 * 1000, occ[1].endMillis - occ[1].startMillis)
    }
}
