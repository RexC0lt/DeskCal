package com.deskcal.ical

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object IcsWriter {

    private const val MAX_LINE_OCTETS = 75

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
        extraLines: List<String> = emptyList(),
    ): String {
        val lines = mutableListOf<String>()
        lines += "BEGIN:VCALENDAR"
        lines += "VERSION:2.0"
        lines += "PRODID:-//RadiDroid//Android//EN"
        lines += "BEGIN:VEVENT"
        lines += "UID:$uid"
        lines += "DTSTAMP:${formatUtcDateTime(nowMillis)}"
        if (allDay) {
            lines += "DTSTART;VALUE=DATE:${formatLocalDate(startMillis, tz)}"
            // DTEND for all-day events is exclusive; our endMillis already is next-day midnight.
            lines += "DTEND;VALUE=DATE:${formatLocalDate(endMillis, tz)}"
        } else {
            lines += "DTSTART:${formatUtcDateTime(startMillis)}"
            lines += "DTEND:${formatUtcDateTime(endMillis)}"
        }
        lines += "SUMMARY:${escapeText(title.ifBlank { "(No title)" })}"
        if (description.isNotBlank()) lines += "DESCRIPTION:${escapeText(description)}"
        if (location.isNotBlank()) lines += "LOCATION:${escapeText(location)}"
        // Preserved properties such as RRULE / EXDATE when updating a recurring event.
        lines += extraLines
        lines += "END:VEVENT"
        lines += "END:VCALENDAR"
        return lines.joinToString("\r\n") { foldLine(it) } + "\r\n"
    }

    /**
     * RFC 5545 §3.1: content lines longer than 75 octets must be folded onto
     * continuation lines starting with a single space. Folding counts UTF-8 octets,
     * not characters, and never splits a surrogate pair.
     */
    internal fun foldLine(line: String): String {
        if (line.toByteArray(Charsets.UTF_8).size <= MAX_LINE_OCTETS) return line
        val sb = StringBuilder()
        var used = 0
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val n = Character.charCount(cp)
            val piece = if (n == 1) line[i].toString() else line.substring(i, i + n)
            val size = piece.toByteArray(Charsets.UTF_8).size
            if (used + size > MAX_LINE_OCTETS) {
                sb.append("\r\n ")
                used = 1
            }
            sb.append(piece)
            used += size
            i += n
        }
        return sb.toString()
    }
}
