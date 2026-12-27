package com.deskcal.sync

import com.deskcal.week.OccurrenceLike
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RemindersTest {

    private val tz = TimeZone.getTimeZone("Europe/Berlin")

    private fun millis(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long {
        val cal = Calendar.getInstance(tz)
        cal.clear()
        cal.set(y, m - 1, d, h, min, 0)
        return cal.timeInMillis
    }

    private fun occ(uid: String, start: Long, end: Long, allDay: Boolean = false) =
        OccurrenceLike(uid, "t-$uid", "", "", start, end, allDay, null)

    @Test
    fun picksEarliestUpcomingEventAndFiresLeadTimeBeforeStart() {
        val now = millis(2024, 6, 12, 12, 0)
        val soon = occ("soon", millis(2024, 6, 12, 12, 30), millis(2024, 6, 12, 13, 0))
        val later = occ("later", millis(2024, 6, 12, 18, 0), millis(2024, 6, 12, 19, 0))
        val plan = nextReminder(listOf(later, soon), now, 15)!!
        assertEquals("soon", plan.eventUid)
        assertEquals(millis(2024, 6, 12, 12, 15), plan.fireAtMillis)
    }

    @Test
    fun clampsToNowWhenLeadTimeAlreadyPassed() {
        val now = millis(2024, 6, 12, 12, 0)
        val soon = occ("soon", millis(2024, 6, 12, 12, 10), millis(2024, 6, 12, 13, 0))
        val plan = nextReminder(listOf(soon), now, 15)!!
        assertEquals(now + 1_000L, plan.fireAtMillis)
    }

    @Test
    fun skipsAllDayAndAlreadyStartedAndReturnsNullWhenDisabled() {
        val now = millis(2024, 6, 12, 12, 0)
        val allDay = occ("allday", millis(2024, 6, 12), millis(2024, 6, 13), allDay = true)
        val started = occ("started", millis(2024, 6, 12, 9, 0), millis(2024, 6, 12, 10, 0))
        assertNull(nextReminder(listOf(allDay, started), now, 15))
        val future = occ("future", millis(2024, 6, 13, 9, 0), millis(2024, 6, 13, 10, 0))
        assertNull(nextReminder(listOf(future), now, 0))
    }
}
