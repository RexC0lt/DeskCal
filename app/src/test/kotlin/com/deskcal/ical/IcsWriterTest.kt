package com.deskcal.ical

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class IcsWriterTest {

    private val tz = TimeZone.getTimeZone("Europe/Berlin")

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long {
        val cal = Calendar.getInstance(tz)
        cal.clear()
        cal.set(y, m - 1, d, h, min, 0)
        return cal.timeInMillis
    }

    @Test
    fun escapesSpecialCharacters() {
        assertEquals("a\\,b\\;c\\\\d\\ne", IcsWriter.escapeText("a,b;c\\d\ne"))
    }

    @Test
    fun buildsTimedEventInUtc() {
        val start = millis(2024, 6, 12, 9, 0)
        val end = millis(2024, 6, 12, 10, 30)
        val ics = IcsWriter.buildEvent("uid-1", "Standup", "", "Room 4", start, end, allDay = false, nowMillis = 0L)
        assertTrue(ics.contains("UID:uid-1"))
        // 09:00 Berlin (CEST, UTC+2) == 07:00Z
        assertTrue(ics.contains("DTSTART:20240612T070000Z"))
        assertTrue(ics.contains("DTEND:20240612T083000Z"))
        assertTrue(ics.contains("SUMMARY:Standup"))
        assertTrue(ics.contains("LOCATION:Room 4"))
        assertTrue(ics.contains("DTSTAMP:19700101T000000Z"))
    }

    @Test
    fun buildsAllDayEventWithExclusiveEndDate() {
        val start = millis(2024, 6, 12, 0, 0)
        val end = millis(2024, 6, 13, 0, 0)
        val ics = IcsWriter.buildEvent("uid-2", "Conference", "", "", start, end, allDay = true, tz = tz)
        assertTrue(ics.contains("DTSTART;VALUE=DATE:20240612"))
        assertTrue(ics.contains("DTEND;VALUE=DATE:20240613"))
    }

    @Test
    fun writtenEventRoundTripsThroughParser() {
        val start = millis(2024, 6, 12, 9, 0)
        val end = millis(2024, 6, 12, 10, 0)
        val ics = IcsWriter.buildEvent(
            "uid-3", "Planning, Q3; review", "line1\nline2", "Room 4", start, end, allDay = false,
        )
        val parsed = IcsParser.parseCalendar(ics, tz).single()
        assertEquals("uid-3", parsed.uid)
        assertEquals("Planning, Q3; review", parsed.title)
        assertEquals("line1\nline2", parsed.description)
        assertEquals("Room 4", parsed.location)
        assertEquals(start, parsed.startMillis)
        assertEquals(end, parsed.endMillis)
    }

    @Test
    fun foldsLongLinesAt75OctetsAndStillRoundTrips() {
        val title = "Line " + "ä".repeat(80) + " end"
        val description = "x".repeat(200)
        val start = millis(2024, 6, 12, 9, 0)
        val end = millis(2024, 6, 12, 10, 0)
        val ics = IcsWriter.buildEvent(
            "uid-5", title, description, "Room", start, end, allDay = false, tz = tz,
        )
        for (line in ics.split("\r\n")) {
            assertTrue(line.toByteArray(Charsets.UTF_8).size <= 75)
        }
        val parsed = IcsParser.parseCalendar(ics, tz).single()
        assertEquals(title, parsed.title)
        assertEquals(description, parsed.description)
    }

    @Test
    fun multiDayAllDayEventRoundTrips() {
        // 24-26 June 2024, all day: DTEND is exclusive -> 27 June.
        val start = millis(2024, 6, 24, 0, 0)
        val end = millis(2024, 6, 27, 0, 0)
        val ics = IcsWriter.buildEvent("uid-7", "Offsite", "", "", start, end, allDay = true, tz = tz)
        assertTrue(ics.contains("DTSTART;VALUE=DATE:20240624"))
        assertTrue(ics.contains("DTEND;VALUE=DATE:20240627"))
        val parsed = IcsParser.parseCalendar(ics, tz).single()
        assertTrue(parsed.allDay)
        assertEquals(start, parsed.startMillis)
        assertEquals(end, parsed.endMillis)
    }

    @Test
    fun multiDayTimedEventRoundTrips() {
        // Conference: 12 June 09:00 -> 14 June 17:00 local.
        val start = millis(2024, 6, 12, 9, 0)
        val end = millis(2024, 6, 14, 17, 0)
        val ics = IcsWriter.buildEvent("uid-8", "Conference", "", "", start, end, allDay = false, tz = tz)
        val parsed = IcsParser.parseCalendar(ics, tz).single()
        assertEquals(false, parsed.allDay)
        assertEquals(start, parsed.startMillis)
        assertEquals(end, parsed.endMillis)
    }

    @Test
    fun extraLinesKeepRecurrenceOnUpdate() {
        val start = millis(2024, 6, 12, 9, 0)
        val end = millis(2024, 6, 12, 10, 0)
        val ics = IcsWriter.buildEvent(
            "uid-6", "Weekly", "", "", start, end, allDay = false, tz = tz,
            extraLines = listOf("RRULE:FREQ=WEEKLY;COUNT=3"),
        )
        val parsed = IcsParser.parseCalendar(ics, tz).single()
        assertEquals(RecurrenceRule.Freq.WEEKLY, parsed.rule!!.freq)
        assertEquals(3, parsed.rule!!.count)
        assertEquals("uid-6", parsed.uid)
    }
}
