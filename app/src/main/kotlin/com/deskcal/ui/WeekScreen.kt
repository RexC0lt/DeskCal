package com.deskcal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcal.data.SyncStatus
import com.deskcal.data.db.CalendarEntity
import com.deskcal.ui.theme.DeskCalBackground
import com.deskcal.ui.theme.DeskCalErrorInverse
import com.deskcal.ui.theme.DeskCalHairline
import com.deskcal.ui.theme.DeskCalHairlineDarkControl
import com.deskcal.ui.theme.DeskCalInk
import com.deskcal.ui.theme.DeskCalInkBody
import com.deskcal.ui.theme.DeskCalInkInverse
import com.deskcal.ui.theme.DeskCalInkInverseMuted
import com.deskcal.ui.theme.DeskCalInkMuted
import com.deskcal.ui.theme.DeskCalNavGlassDark
import com.deskcal.ui.theme.DeskCalPrimary
import com.deskcal.ui.theme.DeskCalPrimaryLight
import com.deskcal.ui.theme.DeskCalPrimaryWash
import com.deskcal.ui.theme.DeskCalSurfaceDarkRaised
import com.deskcal.ui.theme.DeskCalSurfaceVariant
import com.deskcal.week.AgendaEntry
import com.deskcal.week.DayUi
import com.deskcal.week.EventUi
import com.deskcal.week.MonthCell
import com.deskcal.week.buildAgenda
import com.deskcal.week.buildMonth
import com.deskcal.week.monthLabel
import com.deskcal.week.TimeFormat
import com.deskcal.week.WeekLogic
import com.deskcal.weather.WeatherInfo
import com.deskcal.week.buildDays
import com.deskcal.week.filterVisibleDays
import com.deskcal.week.nowNext
import com.deskcal.week.OccurrenceLike
import com.deskcal.week.searchOccurrences
import kotlinx.coroutines.delay
import java.util.Calendar

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun WeekScreen(viewModel: WeekViewModel, onOpenSettings: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val weather by viewModel.weather.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val calendars by viewModel.calendars.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(initialPage = WeekViewModel.CENTER_PAGE) { WeekViewModel.PAGE_COUNT }

    // Report only the settled page: intermediate pages during an animated jump must
    // not overwrite the displayed week.
    val currentWeekStart by rememberUpdatedState(state.currentWeekStart)
    LaunchedEffect(Unit) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            viewModel.onPageSelected(page, currentWeekStart)
        }
    }

    // Keep the pager on the week the ViewModel says is displayed (month tap, view
    // switch, auto-advance to the new current week). Swiping to a new page updates
    // displayedWeekStart to that same page, so this is a no-op then.
    LaunchedEffect(state.currentWeekStart, state.displayedWeekStart) {
        val target = (WeekViewModel.CENTER_PAGE +
            WeekLogic.weeksBetween(state.currentWeekStart, state.displayedWeekStart))
            .coerceIn(0, WeekViewModel.PAGE_COUNT - 1)
        if (pagerState.currentPage != target) pagerState.scrollToPage(target)
    }

    var selectedEvent by remember { mutableStateOf<EventUi?>(null) }
    var newEventDay by remember { mutableStateOf<Long?>(null) }
    var editingEvent by remember { mutableStateOf<EventUi?>(null) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var shift by remember { mutableStateOf(IntOffset(0, 0)) }
    LaunchedEffect(state.settings.burnInProtection) {
        if (state.settings.burnInProtection) {
            while (true) {
                delay(BURN_IN_INTERVAL_MS)
                shift = if (shift == IntOffset(0, 0)) IntOffset(2, 1) else IntOffset(0, 0)
            }
        } else {
            shift = IntOffset(0, 0)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .border(1.dp, DeskCalHairlineDarkControl, RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp)),
                title = {
                    Text(
                        text = if (state.settings.viewMode == "month") {
                            monthLabel(state.displayedMonthStart)
                        } else {
                            TimeFormat.weekLabel(
                                state.displayedWeekStart,
                                mondayFirst = state.settings.weekStartMonday,
                            )
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                actions = {
                    val mode = state.settings.viewMode
                    IconButton(
                        onClick = { viewModel.setViewMode("days") },
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                    ) {
                        Icon(
                            Icons.Filled.CalendarViewWeek,
                            contentDescription = "Week view",
                            tint = if (mode == "days") DeskCalPrimaryLight else DeskCalInkInverseMuted,
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setViewMode("agenda") },
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                    ) {
                        Icon(
                            Icons.Filled.ViewAgenda,
                            contentDescription = "Agenda view",
                            tint = if (mode == "agenda") DeskCalPrimaryLight else DeskCalInkInverseMuted,
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setViewMode("month") },
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                    ) {
                        Icon(
                            Icons.Filled.CalendarMonth,
                            contentDescription = "Month view",
                            tint = if (mode == "month") DeskCalPrimaryLight else DeskCalInkInverseMuted,
                        )
                    }
                    IconButton(
                        onClick = { newEventDay = WeekLogic.dayStart(state.now) },
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "New event")
                    }
                    IconButton(
                        onClick = { searchVisible = !searchVisible },
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                    IconButton(
                        onClick = { viewModel.refresh() },
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DeskCalNavGlassDark,
                    titleContentColor = DeskCalInkInverse,
                    actionIconContentColor = DeskCalInkInverse,
                ),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .offset { shift },
        ) {
            Column(Modifier.fillMaxSize()) {
                if (searchVisible) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search events") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                }
                NowNextBar(state = state)
                Box(Modifier.weight(1f)) {
                    val pullRefreshState = rememberPullRefreshState(
                        refreshing = state.syncStatus is SyncStatus.Syncing,
                        onRefresh = { viewModel.refresh() },
                    )
                    Box(Modifier.fillMaxSize().pullRefresh(pullRefreshState)) {
                        if (state.loading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = DeskCalPrimary)
                            }
                        } else {
                            val monthMode = state.settings.viewMode == "month"
                            if (monthMode) {
                                MonthPage(
                                    monthStart = state.displayedMonthStart,
                                    state = state,
                                    onPrevMonth = { viewModel.onMonthNav(-1) },
                                    onNextMonth = { viewModel.onMonthNav(1) },
                                    onToday = { viewModel.onTodayMonth() },
                                    onDayClick = { dayStart ->
                                        viewModel.showDayInWeekView(dayStart)
                                    },
                                    searchQuery = searchQuery,
                                )
                            }
                            // Keep the pager composed (zero-sized in month mode) so that
                            // jumping from a month cell to the week view can scroll it.
                            HorizontalPager(
                                state = pagerState,
                                modifier = if (monthMode) Modifier.size(0.dp) else Modifier.fillMaxSize(),
                            ) { page ->
                                val weekStart = WeekLogic.addWeeks(
                                    state.currentWeekStart,
                                    page - WeekViewModel.CENTER_PAGE,
                                )
                                WeekPage(
                                    weekStart = weekStart,
                                    state = state,
                                    onEventClick = { selectedEvent = it },
                                    onDayClick = { newEventDay = it },
                                    searchQuery = searchQuery,
                                )
                            }
                        }
                        PullRefreshIndicator(
                            refreshing = state.syncStatus is SyncStatus.Syncing,
                            state = pullRefreshState,
                            modifier = Modifier.align(Alignment.TopCenter),
                            contentColor = DeskCalPrimary,
                        )
                    }
                }
                StatusLine(
                    modifier = Modifier.fillMaxWidth(),
                    state = state,
                    weather = weather,
                    actionError = actionError,
                )
            }
        }
    }

    selectedEvent?.let { ev ->
        EventDetailsDialog(
            event = ev,
            hour24 = state.settings.timeFormat24h,
            onDismiss = { selectedEvent = null },
            onEdit = {
                selectedEvent = null
                editingEvent = ev
            },
            onDelete = {
                selectedEvent = null
                viewModel.deleteExistingEvent(ev.uid, ev.calendarPath)
            },
        )
    }
    newEventDay?.let { day ->
        EventFormDialog(
            title = "New event",
            initial = null,
            initialDay = day,
            calendars = calendars,
            defaultCalendarPath = state.settings.selectedCalendars.firstOrNull().orEmpty(),
            now = state.now,
            hour24 = state.settings.timeFormat24h,
            error = actionError,
            onDismiss = { newEventDay = null },
            onSave = { calendarPath, title, description, location, start, end, allDay ->
                newEventDay = null
                viewModel.saveNewEvent(calendarPath, title, description, location, start, end, allDay)
            },
        )
    }
    editingEvent?.let { ev ->
        EventFormDialog(
            title = "Edit event",
            initial = ev,
            initialDay = WeekLogic.dayStart(ev.startMillis),
            calendars = calendars,
            defaultCalendarPath = ev.calendarPath,
            now = state.now,
            hour24 = state.settings.timeFormat24h,
            error = actionError,
            onDismiss = { editingEvent = null },
            onSave = { calendarPath, title, description, location, start, end, allDay ->
                editingEvent = null
                viewModel.updateExistingEvent(
                    ev.uid, ev.calendarPath, calendarPath, title, description, location, start, end, allDay,
                )
            },
        )
    }
    // The form is already closed when the async action fails, so show the full error
    // (incl. the failing URL) in a dialog instead of only the truncated status line.
    if (actionError != null) {
        AlertDialog(
            onDismissRequest = { viewModel.clearActionError() },
            title = { Text("Action failed") },
            text = { Text(actionError!!, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearActionError() }) { Text("OK") }
            },
        )
    }
}

@Composable
private fun NowNextBar(state: WeekUiState) {
    val nn = remember(state.occurrences, state.now) { nowNext(state.occurrences, state.now) }
    if (nn.current == null && nn.next == null) return
    val hour24 = state.settings.timeFormat24h
    Surface(color = DeskCalSurfaceDarkRaised) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            nn.current?.let { ev ->
                NowNextItem(
                    label = "NOW",
                    event = ev,
                    detail = if (ev.allDay) "all day" else "until ${TimeFormat.time(ev.endMillis, hour24)}",
                    color = DeskCalPrimaryLight,
                )
            }
            nn.next?.let { ev ->
                NowNextItem(
                    label = "NEXT",
                    event = ev,
                    detail = if (ev.allDay) "all day" else TimeFormat.time(ev.startMillis, hour24),
                    color = DeskCalInkInverseMuted,
                )
            }
        }
    }
}

@Composable
private fun NowNextItem(label: String, event: OccurrenceLike, detail: String, color: Color) {
    Text(
        text = "$label  ${event.title}  ·  $detail",
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun EventDetailsDialog(
    event: EventUi,
    hour24: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = event.title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = TimeFormat.timeRange(event.startMillis, event.endMillis, event.allDay, hour24),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (event.location.isNotBlank()) {
                    Text(text = "Location: ${event.location}")
                }
                if (event.description.isNotBlank()) {
                    Text(
                        text = event.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onEdit) { Text("Edit") }
        },
        dismissButton = {
            TextButton(onClick = onDelete) { Text("Delete") }
        },
    )
}

@Composable
private fun EventFormDialog(
    title: String,
    initial: EventUi?,
    initialDay: Long,
    calendars: List<CalendarEntity>,
    defaultCalendarPath: String,
    now: Long,
    hour24: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (calendarPath: String, title: String, description: String, location: String, start: Long, end: Long, allDay: Boolean) -> Unit,
) {
    var titleText by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var selectedCalendar by remember(defaultCalendarPath) {
        mutableStateOf(defaultCalendarPath.ifBlank { calendars.firstOrNull()?.path.orEmpty() })
    }
    var dateText by remember(initialDay) {
        mutableStateOf(TimeFormat.formatDate(if (initial != null) initial.startMillis else initialDay))
    }
    var endDateText by remember(initial, initialDay) {
        mutableStateOf(
            when {
                initial != null && initial.allDay -> {
                    // DTEND of an all-day event is exclusive (next-day midnight).
                    TimeFormat.formatDate(WeekLogic.addDays(WeekLogic.dayStart(initial.endMillis), -1))
                }
                initial != null -> TimeFormat.formatDate(initial.endMillis)
                else -> {
                    // New event: default end is one hour from now; if that crosses
                    // midnight the end date is the next day (initialDay + 1).
                    val cal = Calendar.getInstance().apply { timeInMillis = now }
                    val endMinutes =
                        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE) + 60
                    val endDay = if (endMinutes >= 24 * 60) WeekLogic.addDays(initialDay, 1) else initialDay
                    TimeFormat.formatDate(endDay)
                }
            },
        )
    }
    var locationText by remember(initial) { mutableStateOf(initial?.location.orEmpty()) }
    var descriptionText by remember(initial) { mutableStateOf(initial?.description.orEmpty()) }
    var allDay by remember(initial) { mutableStateOf(initial?.allDay ?: false) }
    val defaultStart = remember(now, hour24) {
        TimeFormat.time(if (initial != null) initial.startMillis else now, hour24)
    }
    val defaultEnd = remember(now, hour24) {
        TimeFormat.time(if (initial != null) initial.endMillis else now + 3_600_000L, hour24)
    }
    var startText by remember(initial) { mutableStateOf(defaultStart) }
    var endText by remember(initial) { mutableStateOf(defaultEnd) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = locationText,
                    onValueChange = { locationText = it },
                    label = { Text("Location") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = descriptionText,
                    onValueChange = { descriptionText = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it },
                    label = { Text("Start date (yyyy-MM-dd)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = endDateText,
                    onValueChange = { endDateText = it },
                    label = { Text("End date (yyyy-MM-dd) \u2014 same day for a single-day event") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (calendars.isNotEmpty()) {
                    Text(
                        text = "CALENDAR",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    calendars.forEach { cal ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = selectedCalendar == cal.path,
                                onClick = { selectedCalendar = cal.path },
                            )
                            Text(cal.displayName, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                } else {
                    Text(
                        text = "No calendars selected — pick calendars in Settings first.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = allDay,
                        onCheckedChange = { checked ->
                            allDay = checked
                            if (!checked && startText.trim() == endText.trim()) {
                                // Switching an all-day event back to timed: give the end
                                // a sensible default instead of 00:00–00:00.
                                val s = TimeFormat.parseHourMinute(startText)
                                if (s == null) {
                                    startText = "09:00"
                                    endText = "10:00"
                                } else {
                                    endText = TimeFormat.formatHourMinute(s + 60)
                                }
                            }
                        },
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("All day", style = MaterialTheme.typography.bodyLarge)
                }
                if (!allDay) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { startText = it },
                            label = { Text("Start (HH:mm)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { endText = it },
                            label = { Text("End (HH:mm)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val err = localError ?: error
                if (err != null) {
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (calendars.isNotEmpty() && selectedCalendar.isBlank()) {
                    localError = "Choose a calendar"
                    return@TextButton
                }
                val baseDay = TimeFormat.parseDate(dateText)
                if (baseDay == null) {
                    localError = "Enter a valid start date (yyyy-MM-dd)"
                    return@TextButton
                }
                val endDay = TimeFormat.parseDate(endDateText)
                if (endDay == null) {
                    localError = "Enter a valid end date (yyyy-MM-dd)"
                    return@TextButton
                }
                if (endDay < baseDay) {
                    localError = "End date is before the start date"
                    return@TextButton
                }
                val start: Long
                val end: Long
                if (allDay) {
                    // Multi-day all-day event: DTEND is exclusive, so it is the day
                    // after the last day the user picked.
                    start = baseDay
                    end = WeekLogic.addDays(endDay, 1)
                } else {
                    val s = TimeFormat.parseHourMinute(startText)
                    val e = TimeFormat.parseHourMinute(endText)
                    if (s == null || e == null) {
                        localError = "Enter valid times (HH:mm)"
                        return@TextButton
                    }
                    // Resolve local wall-clock times in the current timezone; adding
                    // minutes to midnight is wrong on DST change days.
                    start = TimeFormat.combineDayMinutes(baseDay, s)
                    end = TimeFormat.combineDayMinutes(endDay, e)
                    if (end <= start) {
                        localError = "End must be after the start"
                        return@TextButton
                    }
                }
                onSave(selectedCalendar, titleText.trim(), descriptionText.trim(), locationText.trim(), start, end, allDay)
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun WeekPage(
    weekStart: Long,
    state: WeekUiState,
    onEventClick: (EventUi) -> Unit,
    onDayClick: (Long) -> Unit,
    searchQuery: String = "",
) {
    val filtered = remember(state.occurrences, searchQuery) {
        searchOccurrences(state.occurrences, searchQuery)
    }
    val days = remember(weekStart, filtered, state.now) {
        buildDays(weekStart, filtered, state.now)
    }
    val visibleDays = filterVisibleDays(
        days = days,
        now = state.now,
        hideEmptyDays = state.settings.hideEmptyDays,
        onlyCurrentAndNextDay = state.settings.onlyCurrentAndNextDay,
        hidePastEvents = state.settings.hidePastEvents,
    )
    if (state.settings.viewMode == "agenda") {
        val agenda = remember(visibleDays) { buildAgenda(visibleDays) }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            items(agenda, key = { "${it.dayStartMillis}-${it.event.uid}-${it.event.startMillis}" }) { entry ->
                AgendaRow(entry = entry, hour24 = state.settings.timeFormat24h, onClick = { onEventClick(entry.event) })
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 300.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            items(visibleDays, key = { it.startMillis }) { day ->
                DaySection(
                    day = day,
                    hour24 = state.settings.timeFormat24h,
                    onEventClick = onEventClick,
                    onDayClick = onDayClick,
                )
            }
        }
    }
}

@Composable
private fun MonthPage(
    monthStart: Long,
    state: WeekUiState,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToday: () -> Unit,
    onDayClick: (Long) -> Unit,
    searchQuery: String = "",
) {
    val filtered = remember(state.occurrences, searchQuery) {
        searchOccurrences(state.occurrences, searchQuery)
    }
    val weeks = remember(monthStart, filtered, state.now, state.settings.weekStartMonday) {
        buildMonth(monthStart, filtered, state.now, mondayFirst = state.settings.weekStartMonday)
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPrevMonth,
                    modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                ) {
                    Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous month")
                }
                Text(
                    text = monthLabel(monthStart),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                IconButton(
                    onClick = onNextMonth,
                    modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                ) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = "Next month")
                }
            }
            TextButton(onClick = onToday) { Text("Today") }
        }
        val headerDay = weeks.firstOrNull()?.firstOrNull()?.day?.startMillis ?: monthStart
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            for (i in 0..6) {
                Text(
                    text = TimeFormat.weekdayNarrow(WeekLogic.addDays(headerDay, i)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            items(weeks, key = { week -> week.first().day.startMillis }) { week ->
                Row(Modifier.fillMaxWidth().height(76.dp)) {
                    week.forEach { cell ->
                        MonthDayCell(
                            cell = cell,
                            onClick = { onDayClick(cell.day.startMillis) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthDayCell(cell: MonthCell, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val today = cell.day.isToday
    Box(
        modifier = modifier
            .fillMaxHeight()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Text(
            text = cell.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = when {
                today -> MaterialTheme.colorScheme.primary
                cell.inMonth -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            },
        )
        val events = cell.day.events
        if (events.isNotEmpty()) {
            Column(Modifier.align(Alignment.BottomStart)) {
                events.take(3).forEach { ev ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .padding(top = 2.dp)
                            .background(eventColor(ev), RoundedCornerShape(1.dp)),
                    )
                }
                if (events.size > 3) {
                    Text(
                        text = "+${events.size - 3}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun eventColor(event: EventUi): Color {
    val parsed = event.calendarColor?.let {
        try {
            Color(android.graphics.Color.parseColor(it))
        } catch (_: Exception) {
            null
        }
    }
    return parsed ?: MaterialTheme.colorScheme.primary
}

@Composable
private fun AgendaRow(entry: AgendaEntry, hour24: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .alpha(if (entry.event.isPast) 0.45f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = TimeFormat.dayHeader(entry.dayStartMillis),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp),
        )
        Text(
            text = TimeFormat.timeRange(entry.event.startMillis, entry.event.endMillis, entry.event.allDay, hour24),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(110.dp),
        )
        Text(
            text = entry.event.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DaySection(
    day: DayUi,
    hour24: Boolean,
    onEventClick: (EventUi) -> Unit,
    onDayClick: (Long) -> Unit,
) {
    val today = day.isToday
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (day.events.isEmpty()) {
                    Modifier.clickable { onDayClick(day.startMillis) }
                } else {
                    Modifier
                },
            ),
        shape = RoundedCornerShape(3.dp),
        border = BorderStroke(
            1.dp,
            if (today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (today) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(24.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDayClick(day.startMillis) },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = TimeFormat.dayHeader(day.startMillis) + if (today) "  •  TODAY" else "",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add event on this day",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            if (day.events.isEmpty()) {
                Text(
                    text = "No events",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alpha(0.6f),
                )
            }
            day.events.forEach { event ->
                EventRow(event = event, hour24 = hour24, onClick = { onEventClick(event) })
            }
        }
    }
}

@Composable
private fun EventRow(event: EventUi, hour24: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(top = 12.dp)
            .clickable(onClick = onClick)
            .alpha(if (event.isPast) 0.45f else 1f),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = TimeFormat.timeRange(event.startMillis, event.endMillis, event.allDay, hour24),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(110.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (event.location.isNotBlank()) {
                Text(
                    text = event.location,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatusLine(
    modifier: Modifier = Modifier,
    state: WeekUiState,
    weather: WeatherInfo? = null,
    actionError: String? = null,
) {
    val s = state.settings
    val nextSync = if (s.lastSyncAt > 0) {
        s.lastSyncAt + s.refreshIntervalMinutes * 60_000L
    } else {
        0L
    }
    val (statusText, statusColor) = when {
        // Create/edit/delete errors must be visible even though the form dialog
        // is already dismissed when the async action fails.
        actionError != null -> "Save failed: $actionError" to DeskCalErrorInverse
        !state.online -> "Offline — showing cached data" to DeskCalInkInverseMuted
        state.syncStatus is SyncStatus.Syncing -> "Syncing…" to DeskCalPrimaryLight
        state.syncStatus is SyncStatus.Error -> "Sync error: ${state.syncStatus.message}" to DeskCalErrorInverse
        else -> "OK" to DeskCalPrimaryLight
    }
    Surface(
        modifier = modifier,
        color = DeskCalSurfaceDarkRaised,
        shape = RoundedCornerShape(topStart = 48.dp, topEnd = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            weather?.let {
                Text(
                    text = it.summary(),
                    style = MaterialTheme.typography.labelSmall,
                    color = DeskCalPrimaryLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "  ·  ",
                    style = MaterialTheme.typography.labelSmall,
                    color = DeskCalInkInverseMuted,
                )
            }
            Text(
                text = TimeFormat.statusDate(state.now),
                style = MaterialTheme.typography.labelSmall,
                color = DeskCalInkInverseMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "  ·  " + if (nextSync > 0) {
                    "next sync ${TimeFormat.time(nextSync, s.timeFormat24h)}"
                } else {
                    "next sync —"
                },
                style = MaterialTheme.typography.labelSmall,
                color = DeskCalInkInverseMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val BURN_IN_INTERVAL_MS = 60_000L
