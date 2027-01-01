package com.deskcal.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskcal.data.DeskCalRepository
import com.deskcal.data.Settings
import com.deskcal.data.SettingsRepository
import com.deskcal.caldav.CalDavException
import com.deskcal.data.SyncStatus
import com.deskcal.data.db.CalendarEntity
import com.deskcal.util.Clock
import com.deskcal.weather.WeatherFetcher
import com.deskcal.weather.WeatherInfo
import com.deskcal.week.OccurrenceLike
import com.deskcal.week.WeekLogic
import com.deskcal.week.addMonths
import com.deskcal.week.monthStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WeekUiState(
    val displayedWeekStart: Long,
    val displayedMonthStart: Long = 0L,
    val currentWeekStart: Long,
    val now: Long,
    val occurrences: List<OccurrenceLike> = emptyList(),
    val settings: Settings = Settings(),
    val syncStatus: SyncStatus = SyncStatus.Idle,
    val online: Boolean = true,
    val loading: Boolean = true,
)

class WeekViewModel(
    private val repository: DeskCalRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _displayedWeek = MutableStateFlow(
        WeekLogic.weekStart(clock.now(), mondayFirst = settingsRepo.settingsFlow.value.weekStartMonday)
    )
    private val _displayedMonth = MutableStateFlow(monthStart(clock.now()))
    private val _currentWeek = MutableStateFlow(
        WeekLogic.weekStart(clock.now(), mondayFirst = settingsRepo.settingsFlow.value.weekStartMonday)
    )
    private val _now = MutableStateFlow(clock.now())
    private val _weather = MutableStateFlow<WeatherInfo?>(null)
    private val weatherFetcher = WeatherFetcher()

    val weather: StateFlow<WeatherInfo?> = _weather.asStateFlow()

    /** Everything that determines which slice of the DB is visible. */
    private data class ViewScheme(
        val displayed: Long,
        val month: Long,
        val current: Long,
        val rangeStart: Long,
        val rangeEnd: Long,
    )

    private val scheme: Flow<ViewScheme> =
        combine(
            _displayedWeek,
            _displayedMonth,
            _currentWeek,
            settingsRepo.settingsFlow,
        ) { displayed, month, current, s ->
            val (rangeStart, rangeEnd) = if (s.viewMode == "month") {
                // cover the whole month grid incl. the padding days of the edge weeks
                WeekLogic.addDays(month, -7) to WeekLogic.addDays(addMonths(month, 1), 7)
            } else {
                // Cover the visible week as well as the current week (NOW/NEXT bar).
                val firstWeek = minOf(displayed, current)
                val lastWeek = maxOf(displayed, current)
                WeekLogic.addWeeks(firstWeek, -8) to WeekLogic.addWeeks(lastWeek, s.lookAheadWeeks + 4)
            }
            ViewScheme(displayed, month, current, rangeStart, rangeEnd)
        }.distinctUntilChanged()

    val uiState: StateFlow<WeekUiState> =
        combine(
            // Re-query Room only when the visible range actually changes, not on every
            // 15 s clock tick.
            scheme.flatMapLatest { sc ->
                repository.observeRange(sc.rangeStart, sc.rangeEnd).map { occurrences -> sc to occurrences }
            },
            _now,
            repository.syncStatus,
            repository.online,
            settingsRepo.settingsFlow,
        ) { (sc, occurrences), now, sync, online, settings ->
            WeekUiState(
                displayedWeekStart = sc.displayed,
                displayedMonthStart = sc.month,
                currentWeekStart = sc.current,
                now = now,
                occurrences = occurrences,
                settings = settings,
                syncStatus = sync,
                online = online,
                loading = false,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = WeekUiState(
                displayedWeekStart = _displayedWeek.value,
                displayedMonthStart = _displayedMonth.value,
                currentWeekStart = _currentWeek.value,
                now = _now.value,
                settings = settingsRepo.settingsFlow.value,
            ),
        )

    init {
        viewModelScope.launch {
            while (true) {
                val now = clock.now()
                _now.value = now
                val current = WeekLogic.weekStart(
                    now,
                    mondayFirst = settingsRepo.settingsFlow.value.weekStartMonday,
                )
                if (current != _currentWeek.value) {
                    _currentWeek.value = current
                    // The week rolled over: follow the new current week (the pager
                    // scrolls back to its center page from the screen).
                    _displayedWeek.value = current
                }
                delay(TICK_MS)
            }
        }
        viewModelScope.launch {
            settingsRepo.settingsFlow
                .map { WeatherKey(it.showWeather, it.weatherLatitude, it.weatherLongitude, it.lastSyncAt) }
                .distinctUntilChanged()
                .collectLatest { key ->
                    _weather.value = if (key.enabled) {
                        weatherFetcher.fetch(key.latitude, key.longitude)
                    } else {
                        null
                    }
                }
        }
        viewModelScope.launch {
            var lastMondayFirst = settingsRepo.settingsFlow.value.weekStartMonday
            settingsRepo.settingsFlow.collectLatest { s ->
                if (s.weekStartMonday != lastMondayFirst) {
                    lastMondayFirst = s.weekStartMonday
                    _currentWeek.value = WeekLogic.weekStart(clock.now(), mondayFirst = s.weekStartMonday)
                    _displayedWeek.value =
                        WeekLogic.weekStart(_displayedWeek.value, mondayFirst = s.weekStartMonday)
                    _displayedMonth.value = monthStart(_displayedMonth.value)
                }
            }
        }
    }

    fun onPageSelected(page: Int, currentWeek: Long) {
        val week = WeekLogic.addWeeks(currentWeek, page - CENTER_PAGE)
        _displayedWeek.value = week
        val weekEnd = WeekLogic.addWeeks(week, 1)
        if (!repository.isRangeSynced(week, weekEnd)) {
            // Swiped to a week that is not covered by the last sync yet.
            viewModelScope.launch {
                delay(300)
                repository.syncNow(anchorWeek = week)
            }
        }
    }

    fun setViewMode(mode: String) {
        val s = settingsRepo.settingsFlow.value
        if (s.viewMode == mode) return
        if (mode == "month") {
            _displayedMonth.value = monthStart(_displayedWeek.value)
        } else if (s.viewMode == "month") {
            _displayedWeek.value = WeekLogic.weekStart(_displayedMonth.value, mondayFirst = s.weekStartMonday)
        }
        settingsRepo.update { copy(viewMode = mode) }
        refresh()
    }

    fun onMonthNav(deltaMonths: Int) {
        _displayedMonth.value = addMonths(_displayedMonth.value, deltaMonths)
        refresh()
    }

    fun onTodayMonth() {
        _displayedMonth.value = monthStart(clock.now())
        refresh()
    }

    /** Month cell tap: jump into the day-cards view at that day's week. */
    fun showDayInWeekView(dayStart: Long) {
        val mondayFirst = settingsRepo.settingsFlow.value.weekStartMonday
        _displayedWeek.value = WeekLogic.weekStart(dayStart, mondayFirst = mondayFirst)
        settingsRepo.update { copy(viewMode = "days") }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val s = settingsRepo.settingsFlow.value
            val anchor = if (s.viewMode == "month") {
                // anchor a week before the month so the sync range covers the whole grid
                WeekLogic.addDays(_displayedMonth.value, -7)
            } else {
                _displayedWeek.value
            }
            repository.syncNow(anchor)
        }
    }

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    fun clearActionError() {
        _actionError.value = null
    }

    val calendars: StateFlow<List<CalendarEntity>> =
        repository.observeCalendars().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    fun saveNewEvent(
        calendarPath: String,
        title: String,
        description: String,
        location: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
    ) {
        viewModelScope.launch {
            _actionError.value = null
            val r = repository.createEvent(calendarPath, title, description, location, startMillis, endMillis, allDay)
            _actionError.value = r.exceptionOrNull()?.let { CalDavException.describe(it) }
            if (r.isSuccess) refresh()
        }
    }

    fun updateExistingEvent(
        uid: String,
        calendarPath: String,
        targetCalendarPath: String,
        title: String,
        description: String,
        location: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
    ) {
        viewModelScope.launch {
            _actionError.value = null
            val r = repository.updateEvent(
                uid, calendarPath, targetCalendarPath, title, description, location, startMillis, endMillis, allDay,
            )
            _actionError.value = r.exceptionOrNull()?.let { CalDavException.describe(it) }
            if (r.isSuccess) refresh()
        }
    }

    fun deleteExistingEvent(uid: String, calendarPath: String) {
        viewModelScope.launch {
            _actionError.value = null
            val r = repository.deleteEvent(uid, calendarPath)
            _actionError.value = r.exceptionOrNull()?.let { CalDavException.describe(it) }
            if (r.isSuccess) refresh()
        }
    }

    private data class WeatherKey(
        val enabled: Boolean,
        val latitude: Double,
        val longitude: Double,
        val lastSyncAt: Long,
    )

    class Factory(
        private val repository: DeskCalRepository,
        private val settingsRepo: SettingsRepository,
        private val clock: Clock,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WeekViewModel(repository, settingsRepo, clock) as T
        }
    }

    companion object {
        const val CENTER_PAGE = 500
        const val PAGE_COUNT = 1001
        private const val TICK_MS = 15_000L
    }
}
