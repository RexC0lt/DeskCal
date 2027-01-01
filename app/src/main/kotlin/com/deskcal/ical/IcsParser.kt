package com.deskcal.ical

import com.deskcal.week.WeekLogic
import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.Component
import net.fortuna.ical4j.model.Parameter
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.VEvent
import java.io.StringReader
import java.util.TimeZone

object IcsParser {

    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    fun parseCalendar(ics: String, defaultTz: TimeZone = TimeZone.getDefault()): List<ParsedEvent> {
        val calendar = try {
            CalendarBuilder().build(StringReader(ics))
        } catch (_: Exception) {
            // ical4j rejects the whole file when a single VEVENT is malformed;
            // retry event by event so healthy events from the same calendar
            // (e.g. a shared calendar with one broken entry) are not lost.
            return parseIndividually(ics, defaultTz)
        }
        val result = mutableListOf<ParsedEvent>()
        for (component in calendar.components) {
            if (component.name != Component.VEVENT) continue
            val event = component as? VEvent ?: continue
            try {
                parseEvent(event, defaultTz)?.let { result.add(it) }
            } catch (_: Exception) {
            }
        }
        return result
    }

    /** Parses each VEVENT block on its own, silently skipping broken ones. */
    private fun parseIndividually(ics: String, defaultTz: TimeZone): List<ParsedEvent> {
        val unfolded = ics.replace("\r\n", "\n").replace('\r', '\n')
            .replace(Regex("\n[ \t]"), "")
        val result = mutableListOf<ParsedEvent>()
        var inEvent = false
        val block = StringBuilder()
        for (line in unfolded.split('\n')) {
            val trimmed = line.trim()
            if (!inEvent) {
                if (trimmed.equals("BEGIN:VEVENT", ignoreCase = true)) {
                    inEvent = true
                    block.setLength(0)
                    block.append("BEGIN:VEVENT\n")
                }
                continue
            }
            block.append(line).append('\n')
            if (trimmed.equals("END:VEVENT", ignoreCase = true)) {
                inEvent = false
                val single = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//RadiDroid//EN\r\n" +
                    block.toString().replace("\n", "\r\n") + "END:VCALENDAR\r\n"
                try {
                    val calendar = CalendarBuilder().build(StringReader(single))
                    for (component in calendar.components) {
                        if (component.name != Component.VEVENT) continue
                        val event = component as? VEvent ?: continue
                        try {
                            parseEvent(event, defaultTz)?.let { result.add(it) }
                        } catch (_: Exception) {
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
        return result
    }

    private fun parseEvent(event: VEvent, defaultTz: TimeZone): ParsedEvent? {
        val dtStart = event.getProperty<Property>(Property.DTSTART) ?: return null
        val startTzid = dtStart.getParameter<Parameter>(Parameter.TZID)?.value
        val start = IcsDateTime.parse(dtStart.value, startTzid, defaultTz) ?: return null
        val allDay = start.isDate
        val endMillis: Long = run {
            val dtEnd = event.getProperty<Property>(Property.DTEND)
            if (dtEnd != null) {
                val endTzid = dtEnd.getParameter<Parameter>(Parameter.TZID)?.value
                IcsDateTime.parse(dtEnd.value, endTzid, defaultTz)?.millis
                    ?: if (allDay) WeekLogic.addDays(start.millis, 1, defaultTz) else start.millis
            } else {
                val duration = event.getProperty<Property>(Property.DURATION)?.value
                    ?.let { IcsDateTime.parseDurationMillis(it) }
                when {
                    // All-day DURATIONs are calendar days (23/25 h on DST changes).
                    duration != null && allDay -> {
                        val days = (duration / DAY_MILLIS).toInt()
                        WeekLogic.addDays(start.millis, days, defaultTz) + (duration % DAY_MILLIS)
                    }
                    duration != null -> start.millis + duration
                    allDay -> WeekLogic.addDays(start.millis, 1, defaultTz)
                    else -> start.millis
                }
            }
        }
        val uid = event.getProperty<Property>(Property.UID)?.value?.trim()?.takeIf { it.isNotBlank() }
            ?: "${dtStart.value}@local"
        val title = event.getProperty<Property>(Property.SUMMARY)?.value?.trim().orEmpty()
            .ifBlank { "(No title)" }
        val location = event.getProperty<Property>(Property.LOCATION)?.value?.trim().orEmpty()
        val description = event.getProperty<Property>(Property.DESCRIPTION)?.value?.trim().orEmpty()
        val rule = event.getProperty<Property>(Property.RRULE)?.value?.let { RecurrenceRule.parse(it, defaultTz) }
        val exceptions = mutableSetOf<Long>()
        for (exdate in event.getProperties<Property>(Property.EXDATE)) {
            val tzid = exdate.getParameter<Parameter>(Parameter.TZID)?.value
            for (v in exdate.value.split(',')) {
                IcsDateTime.parse(v.trim(), tzid, defaultTz)?.let { exceptions.add(it.millis) }
            }
        }
        return ParsedEvent(
            uid = uid,
            title = title,
            location = location,
            description = description,
            startMillis = start.millis,
            endMillis = endMillis.coerceAtLeast(start.millis),
            allDay = allDay,
            rule = rule,
            exceptions = exceptions,
        )
    }

    /**
     * RRULE/EXDATE property lines of an existing resource (unfolded), so rewriting
     * an event from the editor keeps its recurrence instead of flattening the series.
     */
    fun recurrenceLines(ics: String): List<String> =
        ics.replace("\r\n", "\n").replace('\r', '\n')
            .replace(Regex("\n[ \t]"), "")
            .split('\n')
            .map { it.trim() }
            .filter { line ->
                val upper = line.uppercase()
                upper.startsWith("RRULE:") || upper.startsWith("RRULE;") ||
                    upper.startsWith("EXDATE:") || upper.startsWith("EXDATE;")
            }
}
