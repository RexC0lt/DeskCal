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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex

class DeskCalRepository(
    private val settings: SettingsRepository,
    private val db: AppDatabase,
    private val clientFactory: (Settings) -> CalDavClient,
    private val clock: Clock,
) {

    private val syncMutex = Mutex()

    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    fun setOnline(online: Boolean) {
        _online.value = online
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

    suspend fun syncNow(anchorWeek: Long? = null, force: Boolean = false) {
        if (force) {
            syncMutex.lock()
        } else if (!syncMutex.tryLock()) {
            return
        }
        try {
            val s = settings.settingsFlow.value
            if (!s.setupCompleted || s.serverUrl.isBlank()) {
                _syncStatus.value = SyncStatus.Idle
                return
            }
            _syncStatus.value = SyncStatus.Syncing
            val now = clock.now()
            val anchor = anchorWeek ?: WeekLogic.weekStart(now, mondayFirst = s.weekStartMonday)
            val rangeStart = WeekLogic.addDays(WeekLogic.weekStart(anchor, mondayFirst = s.weekStartMonday), -1)
            val rangeEnd = maxOf(now, anchor) + s.lookAheadWeeks * 7L * WeekLogic.DAY_MILLIS
            val client = clientFactory(s)
            // Re-discover so stored calendar paths can be matched against what the
            // server currently serves. "Test connection" only proves that discovery
            // works; resolving a stale path against the base URL alone can still
            // point at a resource that no longer exists (HTTP 404 on every REPORT).
            val discovered = try {
                client.discover()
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
                    db.occurrenceDao().deleteOutsideRange(path, rangeStart, rangeEnd)
                    db.occurrenceDao().deleteInRange(path, rangeStart, rangeEnd)
                    db.occurrenceDao().insertAll(rows)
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
        } finally {
            syncMutex.unlock()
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

    suspend fun createEvent(
        calendarPath: String,
        title: String,
        description: String,
        location: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
    ): Result<Unit> = runCatching {
        val uid = IcsWriter.newUid()
        val ics = IcsWriter.buildEvent(
            uid, title, description, location, startMillis, endMillis, allDay, clock.now(),
        )
        clientFactory(settings.settingsFlow.value).putEvent(calendarUrlFor(calendarPath), uid, ics, create = true)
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
        val ics = IcsWriter.buildEvent(
            uid, title, description, location, startMillis, endMillis, allDay, clock.now(),
        )
        if (targetCalendarPath.isNotBlank() && targetCalendarPath != calendarPath) {
            // Moved to another calendar: remove the old resource, create in the new one.
            client.deleteEvent(calendarUrlFor(calendarPath), uid)
            client.putEvent(calendarUrlFor(targetCalendarPath), uid, ics, create = true)
        } else {
            client.putEvent(calendarUrlFor(calendarPath), uid, ics, create = false)
        }
        syncNow(force = true)
    }

    suspend fun deleteEvent(uid: String, calendarPath: String): Result<Unit> = runCatching {
        clientFactory(settings.settingsFlow.value).deleteEvent(calendarUrlFor(calendarPath), uid)
        syncNow(force = true)
    }
}
