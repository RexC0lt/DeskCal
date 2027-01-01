package com.deskcal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcal.caldav.CalDavException
import com.deskcal.data.Settings
import com.deskcal.data.db.CalendarEntity
import com.deskcal.di.AppContainer
import com.deskcal.ui.theme.DeskCalBackground
import com.deskcal.ui.theme.DeskCalError
import com.deskcal.ui.theme.DeskCalHairlineStrong
import com.deskcal.ui.theme.DeskCalInk
import com.deskcal.ui.theme.DeskCalInkInverse
import com.deskcal.ui.theme.DeskCalInkMuted
import com.deskcal.ui.theme.DeskCalNavGlassDark
import com.deskcal.ui.theme.DeskCalOk
import com.deskcal.ui.theme.DeskCalWarn
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, viewModel: WeekViewModel, onClose: () -> Unit) {
    val settings by container.settings.settingsFlow.collectAsStateWithLifecycle()
    var calendars by remember { mutableStateOf<List<CalendarEntity>>(emptyList()) }
    LaunchedEffect(Unit) {
        container.repository.observeCalendars().collect { calendars = it }
    }
    var serverUrl by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var username by remember(settings.username) { mutableStateOf(settings.username) }
    var password by remember(settings.password) { mutableStateOf(settings.password) }
    var trustSelfSigned by remember(settings.trustSelfSigned) { mutableStateOf(settings.trustSelfSigned) }
    // Local text state for numeric fields: derive-and-ignore-invalid input (as the
    // fields did before) makes them impossible to clear or type a decimal point.
    var lookAheadText by remember { mutableStateOf(settings.lookAheadWeeks.toString()) }
    var latitudeText by remember { mutableStateOf(settings.weatherLatitude.toString()) }
    var longitudeText by remember { mutableStateOf(settings.weatherLongitude.toString()) }
    var nightStartText by remember { mutableStateOf(settings.nightModeStartHour.toString()) }
    var nightEndText by remember { mutableStateOf(settings.nightModeEndHour.toString()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageOk by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun save(block: Settings.() -> Settings) = container.settings.update(block)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(8.dp)),
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)),
                    ) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DeskCalNavGlassDark,
                    navigationIconContentColor = DeskCalInkInverse,
                    titleContentColor = DeskCalInkInverse,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionTitle("Server") }
            item {
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it; save { copy(serverUrl = it.trim()) } },
                    label = { Text("Server URL") },
                    placeholder = { Text("https://calendar.example.lan") },
                    singleLine = true,
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; save { copy(username = it.trim()) } },
                    label = { Text("Username") },
                    singleLine = true,
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; save { copy(password = it) } },
                    label = { Text("Password") },
                    singleLine = true,
                    shape = RoundedCornerShape(0.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                SwitchRow(
                    title = "Trust self-signed certificates",
                    checked = trustSelfSigned,
                    onCheckedChange = { checked ->
                        trustSelfSigned = checked
                        save { copy(trustSelfSigned = checked) }
                    },
                )
            }
            if (trustSelfSigned) {
                item {
                    Text(
                        text = "Warning: this disables certificate validation for the server " +
                            "connection. Only enable this on a network you trust.",
                        color = DeskCalWarn,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !busy && serverUrl.isNotBlank() && username.isNotBlank(),
                        shape = RoundedCornerShape(3.dp),
                        onClick = {
                            scope.launch {
                                busy = true
                                message = null
                                val result = container.repository.testConnection(
                                    serverUrl.trim(), username.trim(), password, trustSelfSigned,
                                )
                                message = result.fold(
                                    onSuccess = { "Connection OK — found ${it.size} calendar(s)." },
                                    onFailure = { CalDavException.describe(it) },
                                )
                                messageOk = result.isSuccess
                                busy = false
                            }
                        },
                    ) {
                        Text(if (busy) "Testing…" else "Test connection")
                    }
                    OutlinedButton(
                        enabled = !busy && serverUrl.isNotBlank() && username.isNotBlank(),
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(1.dp, DeskCalHairlineStrong),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        onClick = {
                            scope.launch {
                                busy = true
                                message = null
                                try {
                                    val found = container.repository.discoverCalendars(
                                        serverUrl.trim(), username.trim(), password, trustSelfSigned,
                                    )
                                    message = "Discovered ${found.size} calendar(s)."
                                    messageOk = true
                                } catch (e: Throwable) {
                                    message = CalDavException.describe(e)
                                    messageOk = false
                                } finally {
                                    busy = false
                                }
                            }
                        },
                    ) {
                        Text("Discover calendars")
                    }
                }
            }
            if (message != null) {
                item {
                    Text(
                        text = message!!,
                        color = if (messageOk) DeskCalOk else DeskCalError,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            item { SectionTitle("Calendars") }
            if (calendars.isEmpty()) {
                item {
                    Text(
                        text = "No calendars discovered yet. Use \"Discover calendars\" above.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(calendars, key = { it.path }) { cal ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Checkbox(
                        checked = settings.selectedCalendars.contains(cal.path),
                        onCheckedChange = { checked ->
                            save {
                                copy(
                                    selectedCalendars = if (checked) {
                                        selectedCalendars + cal.path
                                    } else {
                                        selectedCalendars - cal.path
                                    }
                                )
                            }
                            if (!checked) {
                                // Drop the cached events of the deselected calendar now
                                // instead of leaving them visible until the next sync.
                                scope.launch { container.repository.deleteCalendarEvents(cal.path) }
                            }
                        },
                    )
                    Column {
                        Text(cal.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            cal.path,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { SectionTitle("Display") }
            item {
                SwitchRow(
                    title = "24-hour time",
                    checked = settings.timeFormat24h,
                    onCheckedChange = { save { copy(timeFormat24h = it) } },
                )
            }
            item {
                SwitchRow(
                    title = "Hide days without events",
                    checked = settings.hideEmptyDays,
                    onCheckedChange = { save { copy(hideEmptyDays = it) } },
                )
            }
            item {
                SwitchRow(
                    title = "Only show current and next day",
                    checked = settings.onlyCurrentAndNextDay,
                    onCheckedChange = { save { copy(onlyCurrentAndNextDay = it) } },
                )
            }
            item {
                Column {
                    listOf(0.85f to "Small", 1.0f to "Medium", 1.25f to "Large").forEach { (scale, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = settings.textScale == scale,
                                onClick = { save { copy(textScale = scale) } },
                            )
                            Text("Text size: $label")
                        }
                    }
                }
            }
            item {
                SwitchRow(
                    title = "Hide past events of today",
                    checked = settings.hidePastEvents,
                    onCheckedChange = { save { copy(hidePastEvents = it) } },
                )
            }
            item {
                SwitchRow(
                    title = "Dark theme",
                    checked = settings.darkTheme,
                    onCheckedChange = { save { copy(darkTheme = it) } },
                )
            }
            item {
                SwitchRow(
                    title = "Week starts on Monday",
                    checked = settings.weekStartMonday,
                    onCheckedChange = { save { copy(weekStartMonday = it) } },
                )
            }
            item {
                Column {
                    listOf("days" to "Day cards", "agenda" to "Agenda list", "month" to "Month grid").forEach { (mode, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = settings.viewMode == mode,
                                onClick = { viewModel.setViewMode(mode) },
                            )
                            Text("View: $label")
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = lookAheadText,
                    onValueChange = { v ->
                        lookAheadText = v
                        v.toIntOrNull()?.takeIf { it in 1..52 }?.let { save { copy(lookAheadWeeks = it) } }
                    },
                    label = { Text("Look-ahead (weeks)") },
                    singleLine = true,
                    shape = RoundedCornerShape(0.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item { SectionTitle("Weather") }
            item {
                SwitchRow(
                    title = "Show weather in the status line",
                    checked = settings.showWeather,
                    onCheckedChange = { save { copy(showWeather = it) } },
                )
            }
            if (settings.showWeather) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = latitudeText,
                            onValueChange = { v ->
                                latitudeText = v
                                v.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                                    ?.let { save { copy(weatherLatitude = it) } }
                            },
                            label = { Text("Latitude") },
                            singleLine = true,
                            shape = RoundedCornerShape(0.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = longitudeText,
                            onValueChange = { v ->
                                longitudeText = v
                                v.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                                    ?.let { save { copy(weatherLongitude = it) } }
                            },
                            label = { Text("Longitude") },
                            singleLine = true,
                            shape = RoundedCornerShape(0.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            item { SectionTitle("Reminders") }
            item {
                Column {
                    listOf(0 to "Off", 5 to "5 min before", 15 to "15 min before", 30 to "30 min before", 60 to "60 min before")
                        .forEach { (min, label) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = settings.reminderMinutesBefore == min,
                                    onClick = {
                                        save { copy(reminderMinutesBefore = min) }
                                        // Reschedule the pending reminder with the new lead time.
                                        container.reminderScheduler.scheduleNext()
                                    },
                                )
                                Text(label)
                            }
                        }
                }
            }

            item { SectionTitle("Refresh") }
            item {
                Column {
                    listOf(5, 15, 30, 60).forEach { minutes ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = settings.refreshIntervalMinutes == minutes,
                                onClick = { save { copy(refreshIntervalMinutes = minutes) } },
                            )
                            Text("Every $minutes minutes")
                        }
                    }
                }
            }

            item { SectionTitle("Desk behaviour") }
            item {
                SwitchRow(
                    title = "Night mode (dim screen)",
                    checked = settings.nightModeEnabled,
                    onCheckedChange = { save { copy(nightModeEnabled = it) } },
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nightStartText,
                        onValueChange = { v ->
                            nightStartText = v
                            v.toIntOrNull()?.takeIf { it in 0..23 }?.let { save { copy(nightModeStartHour = it) } }
                        },
                        label = { Text("From hour") },
                        singleLine = true,
                        shape = RoundedCornerShape(0.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = nightEndText,
                        onValueChange = { v ->
                            nightEndText = v
                            v.toIntOrNull()?.takeIf { it in 0..23 }?.let { save { copy(nightModeEndHour = it) } }
                        },
                        label = { Text("To hour") },
                        singleLine = true,
                        shape = RoundedCornerShape(0.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                SwitchRow(
                    title = "Launch on boot",
                    checked = settings.launchOnBoot,
                    onCheckedChange = { save { copy(launchOnBoot = it) } },
                )
            }
            item {
                SwitchRow(
                    title = "Burn-in protection (slow pixel shift)",
                    checked = settings.burnInProtection,
                    onCheckedChange = { save { copy(burnInProtection = it) } },
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 24.dp),
    )
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Switch(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(12.dp))
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
    }
}
