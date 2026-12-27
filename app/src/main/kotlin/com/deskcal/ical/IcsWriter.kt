package com.deskcal.ical

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object IcsWriter {

    fun newUid(): String = UUID.randomUUID().toString()

    fun escapeText(value: String): String = value
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\r", "")
        .replace("\n", "\\n")

    fun formatUtcDateTime(millis: Long): String =
        SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(millis))

    fun formatLocalDate(millis: Long, tz: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = tz }.format(Date(millis))

    fun buildEvent(
        uid: String,
        title: String,
        description: String,
        location: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        tz: TimeZone = TimeZone.getDefault(),
    ): String {
        val sb = StringBuilder()
        sb.append("BEGIN:VCALENDAR\r\n")
        sb.append("VERSION:2.0\r\n")
        sb.append("PRODID:-//Radicale Calendar//Android//EN\r\n")
        sb.append("BEGIN:VEVENT\r\n")
        sb.append("UID:$uid\r\n")
        sb.append("DTSTAMP:${formatUtcDateTime(nowMillis)}\r\n")
        if (allDay) {
            sb.append("DTSTART;VALUE=DATE:${formatLocalDate(startMillis, tz)}\r\n")
            // DTEND for all-day events is exclusive; our endMillis already is next-day midnight.
            sb.append("DTEND;VALUE=DATE:${formatLocalDate(endMillis, tz)}\r\n")
        } else {
            sb.append("DTSTART:${formatUtcDateTime(startMillis)}\r\n")
            sb.append("DTEND:${formatUtcDateTime(endMillis)}\r\n")
        }
        sb.append("SUMMARY:${escapeText(title.ifBlank { "(No title)" })}\r\n")
        if (description.isNotBlank()) sb.append("DESCRIPTION:${escapeText(description)}\r\n")
        if (location.isNotBlank()) sb.append("LOCATION:${escapeText(location)}\r\n")
        sb.append("END:VEVENT\r\n")
        sb.append("END:VCALENDAR\r\n")
        return sb.toString()
    }
}
