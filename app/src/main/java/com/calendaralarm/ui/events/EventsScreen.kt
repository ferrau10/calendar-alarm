package com.calendaralarm.ui.events

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.calendaralarm.domain.DEFAULT_LEAD_MINUTES
import com.calendaralarm.domain.LEAD_TIME_CHOICES
import com.calendaralarm.ui.leadtime.CustomMinutesField
import com.calendaralarm.ui.leadtime.LeadMinutesInput
import com.calendaralarm.ui.leadtime.parseLeadMinutes
import com.calendaralarm.ui.permissions.AppPermissions
import com.calendaralarm.ui.theme.CalendarAlarmTheme
import java.time.Instant
import java.time.LocalDate

@Composable
fun EventsRoute(
    viewModel: EventsViewModel,
    onConnect: () -> Unit,
    onOpenSettings: () -> Unit,
    permissions: AppPermissions? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var warning by remember { mutableStateOf<AlarmWarning?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshIfStale()
        warning = permissions?.let(::alarmWarning)
    }
    EventsScreen(
        alarmWarning = warning?.text,
        onFixAlarmWarning = { warning?.fix?.let { runCatching { context.startActivity(it) } } },
        state = state,
        onRefresh = viewModel::refresh,
        onToggle = viewModel::toggle,
        onSetLead = viewModel::setLeadMinutes,
        onConnect = onConnect,
        onOpenSettings = onOpenSettings,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(
    state: EventsUiState,
    onRefresh: () -> Unit,
    onToggle: (EventRow) -> Unit,
    onSetLead: (EventRow, List<Int>?) -> Unit,
    onConnect: () -> Unit,
    onOpenSettings: () -> Unit,
    alarmWarning: String? = null,
    onFixAlarmWarning: () -> Unit = {},
) {
    var editing by remember { mutableStateOf<EventRow?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Upcoming events") },
                actions = {
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
        alarmWarning?.let { text ->
            Card(
                onClick = onFixAlarmWarning,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        Box(Modifier.fillMaxSize()) {
            when (state) {
                EventsUiState.Loading -> Message("Loading your calendar…")
                EventsUiState.NotConnected -> Message("Connect your Google Calendar to pick meetings.", "Connect", onConnect)
                is EventsUiState.Error -> Message(state.message, "Try again", onRefresh)
                is EventsUiState.Content -> PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (state.isEmpty) {
                        Message("No events in the next 7 days.")
                    } else {
                        EventList(state.sections, onToggle, onLongPress = { editing = it })
                    }
                }
            }
        }
        }
    }
    editing?.let { row ->
        LeadTimeDialog(
            row = row,
            defaultLeadMinutes = (state as? EventsUiState.Content)?.defaultLeadMinutes ?: DEFAULT_LEAD_MINUTES,
            onPick = { minutes -> onSetLead(row, minutes); editing = null },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun EventList(sections: List<DaySection>, onToggle: (EventRow) -> Unit, onLongPress: (EventRow) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        sections.forEach { section ->
            item(key = "header-${section.date}") {
                Text(
                    section.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
                )
            }
            items(section.rows, key = { it.eventId }) { row ->
                EventRowItem(row, onToggle, onLongPress)
                HorizontalDivider()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EventRowItem(row: EventRow, onToggle: (EventRow) -> Unit, onLongPress: (EventRow) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = !row.allDay,
                onClick = { onToggle(row) },
                onLongClick = { onLongPress(row) },
                onLongClickLabel = "Change alarm time",
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(10.dp).clip(CircleShape).background(row.colorHex.toColor() ?: MaterialTheme.colorScheme.outline),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.bodyLarge)
            Text(row.timeText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            row.alarmText?.let {
                Text(
                    "$it · Change",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clickable(onClickLabel = "Change alarm time") { onLongPress(row) },
                )
            }
        }
        Switch(checked = row.selected, onCheckedChange = { onToggle(row) }, enabled = !row.allDay)
    }
}

@Composable
private fun LeadTimeDialog(row: EventRow, defaultLeadMinutes: Int, onPick: (List<Int>?) -> Unit, onDismiss: () -> Unit) {
    var useDefault by remember { mutableStateOf(row.customLeadMinutes == null) }
    val chosen = remember { mutableStateListOf<Int>().apply { addAll(row.customLeadMinutes.orEmpty()) } }
    var customText by remember { mutableStateOf("") }
    val parsedCustom = parseLeadMinutes(customText)
    val offered = (LEAD_TIME_CHOICES + chosen).distinct().sortedDescending()

    fun toggle(minutes: Int) {
        useDefault = false
        if (minutes in chosen) chosen.remove(minutes) else chosen.add(minutes)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("When should “${row.title}” ring?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = useDefault, onClick = { useDefault = true }, role = Role.RadioButton)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = useDefault, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Default (${EventsUiMapper.leadText(defaultLeadMinutes)})")
                }
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = !useDefault, onClick = { useDefault = false }, role = Role.RadioButton)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = !useDefault, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Choose times (one alarm each)")
                }
                offered.forEach { minutes ->
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(value = !useDefault && minutes in chosen, onValueChange = { toggle(minutes) }, role = Role.Checkbox)
                            .padding(start = 24.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = !useDefault && minutes in chosen, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(EventsUiMapper.leadText(minutes))
                    }
                }
                Row(Modifier.padding(start = 24.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CustomMinutesField(customText, { customText = it }, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            (parsedCustom as? LeadMinutesInput.Valid)?.let {
                                useDefault = false
                                if (it.minutes !in chosen) chosen.add(it.minutes)
                                customText = ""
                            }
                        },
                        enabled = parsedCustom is LeadMinutesInput.Valid,
                    ) { Text("Add") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onPick(if (useDefault) null else chosen.toList()) },
                enabled = useDefault || chosen.isNotEmpty(),
            ) { Text("Set alarms") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun String?.toColor(): Color? = this?.let {
    runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull()
}

private val previewSections = listOf(
    DaySection(
        LocalDate.of(2026, 11, 2), "Today",
        listOf(
            EventRow("1", "primary", "Standup", Instant.EPOCH, "09:00 – 09:15", "#4285f4", false, true, Instant.EPOCH, "Alarm at 08:55 (5 min before)", null),
            EventRow("2", "primary", "Lunch with Sam", Instant.EPOCH, "13:00 – 14:00", "#0b8043", false, false, null, null, null),
        ),
    ),
    DaySection(
        LocalDate.of(2026, 11, 3), "Tomorrow",
        listOf(EventRow("3", "work", "Company holiday", Instant.EPOCH, "All day", "#f6bf26", true, false, null, null, null)),
    ),
)

@Preview(showBackground = true)
@Composable
private fun EventsListPreview() = CalendarAlarmTheme {
    EventsScreen(EventsUiState.Content(previewSections), {}, {}, { _, _ -> }, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun EventsEmptyPreview() = CalendarAlarmTheme {
    EventsScreen(EventsUiState.Content(emptyList()), {}, {}, { _, _ -> }, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun EventsErrorPreview() = CalendarAlarmTheme {
    EventsScreen(EventsUiState.Error("Couldn't reach Google Calendar"), {}, {}, { _, _ -> }, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun EventsNotConnectedPreview() = CalendarAlarmTheme {
    EventsScreen(EventsUiState.NotConnected, {}, {}, { _, _ -> }, {}, {})
}

private data class AlarmWarning(val text: String, val fix: Intent?)

/** The most important missing permission that keeps a ringing alarm from being visible, if any. */
private fun alarmWarning(permissions: AppPermissions): AlarmWarning? = when {
    !permissions.notificationsGranted() -> AlarmWarning(
        "Notifications for Calendar Alarm are off, so alarms can ring without showing anything to stop them. Tap to allow.",
        permissions.notificationSettingsIntent(),
    )
    !permissions.fullScreenGranted() -> AlarmWarning(
        "Full-screen alarms are off, so alarms only show as a notification. Tap to allow them over the lock screen.",
        permissions.fullScreenSettingsIntent(),
    )
    !permissions.exactAlarmsGranted() -> AlarmWarning(
        "Alarms aren't allowed, so they may ring late. Tap to allow.",
        permissions.exactAlarmSettingsIntent(),
    )
    else -> null
}

