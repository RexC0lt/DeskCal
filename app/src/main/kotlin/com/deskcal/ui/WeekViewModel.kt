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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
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

    val uiState: StateFlow<WeekUiState> =
        combine(
            combine(repository.syncStatus, repository.online) { sync, online -> sync to online },
            _displayedWeek,
            _currentWeek,
            _now,
            combine(_displayedMonth, settingsRepo.settingsFlow) { month, settings -> month to settings },
        ) { (sync, online), displayed, current, now, monthAndSettings ->
            val (month, settings) = monthAndSettings
            Inputs(displayed, month, current, now, settings, sync, online)
        }
            .flatMapLatest { t ->
                val s = t.settings
                val (rangeStart, rangeEnd) = if (s.viewMode == "month") {
                    // cover the whole month grid incl. the padding days of the edge weeks
                    WeekLogic.addDays(t.displayedMonth, -7) to
                        WeekLogic.addDays(addMonths(t.displayedMonth, 1), 7)
                } else {
                    WeekLogic.addWeeks(t.current, -8) to WeekLogic.addWeeks(t.current, s.lookAheadWeeks + 4)
                }
                repository.observeRange(rangeStart, rangeEnd).map { occurrences ->
                    WeekUiState(
                        displayedWeekStart = t.displayed,
                        displayedMonthStart = t.displayedMonth,
                        currentWeekStart = t.current,
                        now = t.now,
                        occurrences = occurrences,
                        settings = s,
                        syncStatus = t.sync,
                        online = t.online,
                        loading = false,
                    )
                }
            }
            .stateIn(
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
                }
                delay(TICK_MS)
            }
        }
        viewModelScope.launch {
            settingsRepo.settingsFlow.collectLatest { s ->
                _weather.value = if (s.showWeather) {
                    weatherFetcher.fetch(s.weatherLatitude, s.weatherLongitude)
                } else {
                    null
                }
            }
        }
    }

    fun onPageSelected(page: Int, currentWeek: Long) {
        _displayedWeek.value = WeekLogic.addWeeks(currentWeek, page - CENTER_PAGE)
    }

    fun setViewMode(mode: String) {
        val mondayFirst = settingsRepo.settingsFlow.value.weekStartMonday
        if (mode == "month") {
            _displayedMonth.value = monthStart(_displayedWeek.value)
        } else {
            _displayedWeek.value = WeekLogic.weekStart(_displayedMonth.value, mondayFirst = mondayFirst)
        }
        settingsRepo.update { copy(viewMode = mode) }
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

    private data class Inputs(
        val displayed: Long,
        val displayedMonth: Long,
        val current: Long,
        val now: Long,
        val settings: Settings,
        val sync: SyncStatus,
        val online: Boolean,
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
