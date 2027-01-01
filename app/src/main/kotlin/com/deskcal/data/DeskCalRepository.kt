package com.deskcal.data

import com.deskcal.caldav.CalDavClient
import com.deskcal.caldav.CalDavException
import com.deskcal.caldav.DiscoveredCalendar
import com.deskcal.data.db.AppDatabase
import com.deskcal.data.db.CalendarEntity
import com.deskcal.data.db.OccurrenceEntity
import com.deskcal.ical.IcsParser
import com.deskcal.ical.IcsWriter
import com.deskcal.ical.RecurrenceExpander
import okhttp3.HttpUrl
import com.deskcal.util.Clock
import com.deskcal.week.OccurrenceLike
import com.deskcal.week.WeekLogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

class DeskCalRepository(
    private val settings: SettingsRepository,
    private val db: AppDatabase,
    private val clientFactory: (Settings) -> CalDavClient,
    private val clock: Clock,
    private val onSyncCompleted: () -> Unit = {},
) {

    private val syncMutex = Mutex()

    @Volatile
    private var lastSyncedRange: LongRange? = null

    /** Anchor of the last explicit sync (displayed week / month); reused by the timer. */
    @Volatile
    private var lastAnchorWeek: Long? = null

    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    fun setOnline(online: Boolean) {
        _online.value = online
    }

    /** True when the last successful sync covered the whole [rangeStart, rangeEnd) range. */
    fun isRangeSynced(rangeStart: Long, rangeEnd: Long): Boolean {
        val range = lastSyncedRange ?: return false
        return range.first <= rangeStart && range.last >= rangeEnd
    }

    fun observeRange(rangeStart: Long, rangeEnd: Long): Flow<List<OccurrenceLike>> =
        db.occurrenceDao().observeRange(rangeStart, rangeEnd).map { rows ->
            rows.map {
                OccurrenceLike(
                    uid = it.eventUid,
                    title = it.title,
                    location = it.location,
                    description = it.description,
                    startMillis = it.startMillis,
                    endMillis = it.endMillis,
                    allDay = it.allDay,
                    calendarColor = it.calendarColor,
                    calendarPath = it.calendarPath,
                )
            }
        }

    fun observeCalendars(): Flow<List<CalendarEntity>> = db.calendarDao().observeAll()

    suspend fun discoverCalendars(
        serverUrl: String,
        username: String,
        password: String,
        trustSelfSigned: Boolean,
    ): List<DiscoveredCalendar> {
        val client = CalDavClient.create(serverUrl, username, password, trustSelfSigned)
        val calendars = client.discover()
        db.calendarDao().upsertAll(
            calendars.map { CalendarEntity(path = it.path, displayName = it.displayName, color = it.color) }
        )
        return calendars
    }

    suspend fun testConnection(
        serverUrl: String,
        username: String,
        password: String,
        trustSelfSigned: Boolean,
    ): Result<List<DiscoveredCalendar>> =
        try {
            Result.success(discoverCalendars(serverUrl, username, password, trustSelfSigned))
        } catch (e: Throwable) {
            Result.failure(CalDavException.from(e))
        }

    /** Drops the cached occurrences of one calendar (used when it is deselected). */
    suspend fun deleteCalendarEvents(path: String) {
        withContext(Dispatchers.IO) { db.occurrenceDao().deleteForCalendar(path) }
    }

    suspend fun syncNow(anchorWeek: Long? = null, force: Boolean = false) {
        if (force) {
            syncMutex.lock()
        } else if (!syncMutex.tryLock()) {
            return
        }
        try {
            withContext(Dispatchers.IO) {
                syncLocked(anchorWeek)
            }
        } finally {
            syncMutex.unlock()
        }
    }

    private suspend fun syncLocked(anchorWeek: Long?) {
        val s = settings.settingsFlow.value
        if (!s.setupCompleted || s.serverUrl.isBlank()) {
            _syncStatus.value = SyncStatus.Idle
            return
        }
        _syncStatus.value = SyncStatus.Syncing
        val now = clock.now()
        // The periodic timer has no view context: keep syncing around the range the
        // user last looked at instead of snapping back to the current week (which
        // would prune the past weeks of a month/week view from the cache).
        val anchor = anchorWeek ?: lastAnchorWeek
            ?: WeekLogic.weekStart(now, mondayFirst = s.weekStartMonday)
        if (anchorWeek != null) lastAnchorWeek = anchorWeek
        val rangeStart = WeekLogic.addDays(WeekLogic.weekStart(anchor, mondayFirst = s.weekStartMonday), -1)
        // A month grid needs ~7 weeks from its anchor (previous week through the
        // padding week after the month), independent of the week-view look-ahead.
        val lookAheadWeeks = if (s.viewMode == "month") maxOf(s.lookAheadWeeks, 7) else s.lookAheadWeeks
        val rangeEnd = maxOf(now, anchor) + lookAheadWeeks * 7L * WeekLogic.DAY_MILLIS
        val client = clientFactory(s)
        // Re-discover so stored calendar paths can be matched against what the
        // server currently serves. "Test connection" only proves that discovery
        // works; resolving a stale path against the base URL alone can still
        // point at a resource that no longer exists (HTTP 404 on every REPORT).
        val discovered = try {
            client.discover()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
        val colors = db.calendarDao().getAll().associate { it.path to it.color }
        var firstError: Throwable? = null
        val stale = mutableListOf<String>()
        for (path in s.selectedCalendars) {
            try {
                val url = client.resolveCalendarUrl(path, discovered)
                val icsBodies = client.fetchEvents(url, rangeStart, rangeEnd)
                val rows = mutableListOf<OccurrenceEntity>()
                for (body in icsBodies) {
                    try {
                        for (event in IcsParser.parseCalendar(body)) {
                            for (occ in RecurrenceExpander.expand(event, rangeStart, rangeEnd)) {
                                rows.add(
                                    OccurrenceEntity(
                                        calendarPath = path,
                                        eventUid = occ.uid,
                                        startMillis = occ.startMillis,
                                        title = occ.title,
                                        location = occ.location,
                                        description = occ.description,
                                        endMillis = occ.endMillis,
                                        allDay = occ.allDay,
                                        calendarColor = colors[path],
                                    )
                                )
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
                // Replace everything inside the synced range for this calendar:
                // events deleted or moved on the server must not linger in the
                // local cache (insertAll alone only overwrites existing keys).
                // Rows beyond rangeEnd are stale future occurrences; past rows are
                // kept so a past week/month stays visible until it is re-synced.
                db.occurrenceDao().deleteFutureRange(path, rangeEnd)
                db.occurrenceDao().deleteInRange(path, rangeStart, rangeEnd)
                db.occurrenceDao().insertAll(rows)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val caldav = CalDavException.from(e)
                val goneFromServer = caldav is CalDavException.NotFound && discovered.isNotEmpty() &&
                    discovered.none { it.path == path }
                if (goneFromServer) stale += path else if (firstError == null) firstError = e
            }
        }
        if (stale.isNotEmpty()) {
            settings.update { copy(selectedCalendars = selectedCalendars - stale.toSet()) }
            db.calendarDao().deleteByPaths(stale)
        }
        // Events of deselected / removed calendars must not stay visible from the cache.
        val selected = settings.settingsFlow.value.selectedCalendars
        if (selected.isEmpty()) {
            db.occurrenceDao().deleteAll()
        } else {
            db.occurrenceDao().deleteForCalendarsNotIn(selected)
        }
        if (firstError == null) {
            lastSyncedRange = rangeStart..rangeEnd
        }
        val at = clock.now()
        val staleNote = if (stale.isNotEmpty()) {
            "Not found on the server anymore, removed from the selection: " + stale.joinToString(", ")
        } else null
        if (firstError == null && staleNote == null) {
            _syncStatus.value = SyncStatus.Ok(at)
            settings.update { copy(lastSyncAt = at, lastSyncError = null) }
        } else {
            val message = if (firstError != null) {
                CalDavException.describe(firstError) + (staleNote?.let { " Also: $it" } ?: "")
            } else {
                staleNote!!
            }
            _syncStatus.value = SyncStatus.Error(message, at)
            settings.update { copy(lastSyncError = message) }
        }
        // The cached occurrences changed: reschedule the next reminder against the
        // fresh data (otherwise a reminder would stay stale until the next app start).
        try {
            onSyncCompleted()
        } catch (_: Throwable) {
        }
    }

    private suspend fun calendarUrlFor(path: String?): HttpUrl {
        val s = settings.settingsFlow.value
        val effective = path?.takeIf { it.isNotBlank() } ?: s.selectedCalendars.firstOrNull()
        ?: throw CalDavException.HttpError(0, "No calendar selected")
        val client = clientFactory(s)
        val discovered = try {
            client.discover()
        } catch (_: Throwable) {
            emptyList()
        }
        return client.resolveCalendarUrl(effective, discovered)
    }

    /**
     * The absolute URL of an event resource. Servers may name event files anything
     * (not necessarily `<uid>.ics`); writing to a guessed new filename whose UID already
     * exists in the collection is rejected by Radicale with 409 no-uid-conflict, so the
     * href reported by the server wins and `<uid>.ics` is only the fallback for new events.
     */
    private suspend fun resolveEventUrl(
        client: CalDavClient,
        calendarUrl: HttpUrl,
        uid: String,
    ): HttpUrl = findEventUrl(client, calendarUrl, uid) ?: client.eventUrl(calendarUrl, uid)

    /**
     * Locates the real resource URL of [uid] inside [calendarUrl], or null. Fast path:
     * one calendar-query REPORT returns href + calendar-data together. Fallback: PROPFIND the
     * collection for all child hrefs, GET each and match the parsed UID (robust even if the
     * REPORT shape differs between server versions).
     */
    private suspend fun findEventUrl(
        client: CalDavClient,
        calendarUrl: HttpUrl,
        uid: String,
        skipDirect: Boolean = false,
    ): HttpUrl? {
        // Fast path: a resource named after the UID (what this app and most clients
        // create). One GET instead of downloading the whole calendar via REPORT.
        val direct = client.eventUrl(calendarUrl, uid)
        if (!skipDirect) {
            val body = try {
                client.getEvent(direct)
            } catch (_: Throwable) {
                null
            }
            if (body != null && hasUid(body, uid)) return direct
        }
        try {
            client.listEventHrefs(calendarUrl)[uid]?.let { return it }
        } catch (_: Throwable) {
        }
        val hrefs = try {
            client.listCollectionHrefs(calendarUrl)
        } catch (_: Throwable) {
            return null
        }
        for (href in hrefs) {
            val body = try {
                client.getEvent(href)
            } catch (_: Throwable) {
                null
            } ?: continue
            if (hasUid(body, uid)) return href
        }
        return null
    }

    private fun hasUid(ics: String, uid: String): Boolean = try {
        IcsParser.parseCalendar(ics).any { it.uid == uid }
    } catch (_: Exception) {
        false
    }

    /**
     * After a PUT, GET the resource back and confirm the server really stores the edited
     * event. A 2xx that does not persist (or writes somewhere else) would otherwise be
     * invisible: the form is already closed and the next sync would show the old entry.
     */
    private suspend fun verifyPersisted(
        client: CalDavClient,
        url: HttpUrl,
        uid: String,
        expectedTitle: String,
    ) {
        val back = try {
            client.getEvent(url)
        } catch (_: Throwable) {
            null
        }
        val parsed = back
            ?.let { runCatching { IcsParser.parseCalendar(it).firstOrNull { e -> e.uid == uid } }.getOrNull() }
        if (parsed == null || parsed.title != expectedTitle) {
            throw CalDavException.HttpError(
                -2,
                "Server did not persist the change (read-back mismatch for UID $uid at $url)",
            )
        }
    }

    suspend fun createEvent(
        calendarPath: String,
        title: String,
        description: String,
        location: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
    ): Result<Unit> = runCatching {
        val client = clientFactory(settings.settingsFlow.value)
        val uid = IcsWriter.newUid()
        val ics = IcsWriter.buildEvent(
            uid, title, description, location, startMillis, endMillis, allDay, clock.now(),
        )
        val calendarUrl = calendarUrlFor(calendarPath)
        val target = client.eventUrl(calendarUrl, uid)
        // Fresh random UID: PUT straight to <calendar>/<uid>.ics (If-None-Match: *).
        // Only a 409 (the UID already exists under another resource name) needs the
        // expensive calendar-wide href lookup.
        val writtenUrl = try {
            client.putEvent(target, ics, create = true)
            target
        } catch (e: CalDavException.HttpError) {
            if (e.code != 409) throw e
            val existing = findEventUrl(client, calendarUrl, uid, skipDirect = true) ?: throw e
            client.putEvent(existing, ics, create = false)
            existing
        }
        verifyPersisted(client, writtenUrl, uid, title.ifBlank { "(No title)" })
        syncNow(force = true)
    }

    suspend fun updateEvent(
        uid: String,
        calendarPath: String,
        targetCalendarPath: String,
        title: String,
        description: String,
        location: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
    ): Result<Unit> = runCatching {
        val client = clientFactory(settings.settingsFlow.value)
        val sourceCalUrl = calendarUrlFor(calendarPath)
        val sourceUrl = resolveEventUrl(client, sourceCalUrl, uid)
        // Editing an occurrence of a recurring event must not drop its recurrence:
        // rewrite the resource from the form would otherwise turn the whole series
        // into a single event. Keep the master's DTSTART/DTEND and RRULE/EXDATE and
        // apply the edited title/description/location to the series.
        var effectiveStart = startMillis
        var effectiveEnd = endMillis
        var effectiveAllDay = allDay
        var extraLines: List<String> = emptyList()
        val existing = try {
            client.getEvent(sourceUrl)
        } catch (_: Throwable) {
            null
        }
        if (existing != null) {
            val master = try {
                IcsParser.parseCalendar(existing).firstOrNull { it.rule != null }
            } catch (_: Exception) {
                null
            }
            if (master != null) {
                extraLines = IcsParser.recurrenceLines(existing)
                effectiveStart = master.startMillis
                effectiveEnd = master.endMillis
                effectiveAllDay = master.allDay
            }
        }
        val ics = IcsWriter.buildEvent(
            uid, title, description, location, effectiveStart, effectiveEnd, effectiveAllDay,
            clock.now(), extraLines = extraLines,
        )
        if (targetCalendarPath.isNotBlank() && targetCalendarPath != calendarPath) {
            // Moved to another calendar: create the copy first and only then remove the
            // old resource, so a failed PUT cannot lose the event. If the target already
            // holds a resource with this UID, overwrite it instead of 409ing.
            val targetCalUrl = calendarUrlFor(targetCalendarPath)
            val targetFound = findEventUrl(client, targetCalUrl, uid)
            val targetUrl = targetFound ?: client.eventUrl(targetCalUrl, uid)
            client.putEvent(targetUrl, ics, create = targetFound == null)
            verifyPersisted(client, targetUrl, uid, title.ifBlank { "(No title)" })
            client.deleteEvent(sourceUrl)
        } else {
            val writtenUrl = try {
                client.putEvent(sourceUrl, ics, create = false)
                sourceUrl
            } catch (e: CalDavException.HttpError) {
                // 409 no-uid-conflict: the URL we addressed is not the resource that
                // holds this UID. Find the real href and retry the overwrite once.
                if (e.code != 409) throw e
                val real = findEventUrl(client, sourceCalUrl, uid)
                if (real == null || real == sourceUrl) throw e
                client.putEvent(real, ics, create = false)
                real
            }
            verifyPersisted(client, writtenUrl, uid, title.ifBlank { "(No title)" })
        }
        syncNow(force = true)
    }

    suspend fun deleteEvent(uid: String, calendarPath: String): Result<Unit> = runCatching {
        val client = clientFactory(settings.settingsFlow.value)
        val calUrl = calendarUrlFor(calendarPath)
        val direct = client.eventUrl(calUrl, uid)
        try {
            client.deleteEvent(direct)
        } catch (e: CalDavException.NotFound) {
            // The resource is named differently on the server: resolve its real href.
            val real = findEventUrl(client, calUrl, uid, skipDirect = true) ?: throw e
            client.deleteEvent(real)
        }
        syncNow(force = true)
    }
}
