package de.letheapp.nocturn.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import de.letheapp.nocturn.alarm.NocturnTimePickerDialog
import de.letheapp.nocturn.data.db.AlarmEntity
import de.letheapp.nocturn.data.db.ReminderChannel
import de.letheapp.nocturn.data.repository.CalendarRepository.Companion.DEFAULT_TASK_COLOR_ARGB
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Aufgaben-Formular (CLAUDE.md Kalender-Kernfunktion): anders als ein Termin kein fester
 * Zeitraum, sondern ein abhakbarer To-Do-Eintrag mit Fälligkeitstag und optionaler Frist-Uhrzeit,
 * angelehnt an das vom Nutzer gezeigte Google-Tasks-Referenzbild.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddTaskScreen(
    initialEpochDay: Long,
    /** Ungleich null: Bearbeiten-Modus statt Neuanlage. */
    taskId: Long? = null,
    onSaved: () -> Unit,
    onCancelled: () -> Unit,
    viewModel: AddTaskViewModel = hiltViewModel()
) {
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var allDay by remember { mutableStateOf(true) }
    var date by remember { mutableStateOf(LocalDate.ofEpochDay(initialEpochDay)) }
    var dueTimeMillis by remember { mutableStateOf<Long?>(null) }
    var priority by remember { mutableStateOf(0) }
    var listId by remember { mutableStateOf<Long?>(null) }
    var recurrenceIntervalDays by remember { mutableStateOf<Int?>(null) }
    var recurrenceAfterCompletion by remember { mutableStateOf(false) }
    val subtasks = remember { mutableStateListOf<PendingSubtask>() }
    var newSubtaskTitle by remember { mutableStateOf("") }
    val reminders = remember { mutableStateListOf<PendingReminder>() }
    var showAddReminderDialog by remember { mutableStateOf(false) }
    var editingDate by remember { mutableStateOf(false) }
    var editingTime by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var listMenuExpanded by remember { mutableStateOf(false) }
    var showAddListDialog by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }
    var linkedAlarmId by remember { mutableStateOf<Long?>(null) }
    var showLinkAlarmDialog by remember { mutableStateOf(false) }
    var showNewAlarmTimePicker by remember { mutableStateOf(false) }

    val taskLists by viewModel.taskLists.collectAsState(initial = emptyList())
    val alarms by viewModel.alarms.collectAsState(initial = emptyList())
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(taskId) {
        val id = taskId ?: return@LaunchedEffect
        val data = viewModel.loadForEdit(id) ?: return@LaunchedEffect
        val task = data.task
        title = task.title
        notes = task.notes
        allDay = task.allDay
        date = LocalDate.ofEpochDay(task.dueEpochDay)
        dueTimeMillis = task.dueEpochMillis
        priority = task.priority
        listId = task.listId
        recurrenceIntervalDays = task.recurrenceIntervalDays
        recurrenceAfterCompletion = task.recurrenceAfterCompletion
        linkedAlarmId = task.linkedAlarmId
        subtasks.clear()
        subtasks.addAll(data.subtasks)
        reminders.clear()
        reminders.addAll(data.reminders)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (taskId != null) "Aufgabe bearbeiten" else "Aufgabe speichern") },
                actions = {
                    if (taskId != null) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Aufgabe löschen")
                        }
                    }
                }
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onCancelled) { Text("Abbrechen") }
                TextButton(onClick = {
                    if (taskId != null) {
                        viewModel.update(
                            taskId = taskId,
                            title = title,
                            notes = notes,
                            dueEpochDay = date.toEpochDay(),
                            dueEpochMillis = dueTimeMillis,
                            allDay = allDay,
                            priority = priority,
                            listId = listId,
                            recurrenceIntervalDays = recurrenceIntervalDays,
                            recurrenceAfterCompletion = recurrenceAfterCompletion,
                            linkedAlarmId = linkedAlarmId,
                            subtasks = subtasks.toList(),
                            reminders = reminders.toList(),
                            onSaved = onSaved
                        )
                    } else {
                        viewModel.save(
                            title = title,
                            notes = notes,
                            dueEpochDay = date.toEpochDay(),
                            dueEpochMillis = dueTimeMillis,
                            allDay = allDay,
                            priority = priority,
                            listId = listId,
                            recurrenceIntervalDays = recurrenceIntervalDays,
                            recurrenceAfterCompletion = recurrenceAfterCompletion,
                            linkedAlarmId = linkedAlarmId,
                            subtasks = subtasks.toList(),
                            reminders = reminders.toList(),
                            onSaved = onSaved
                        )
                    }
                }) { Text("Speichern") }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Titel") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Details") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth().clickable { editingDate = true },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Fällig am", modifier = Modifier.weight(1f))
                Text(date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")), style = MaterialTheme.typography.bodyMedium)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Ganztägig", modifier = Modifier.weight(1f))
                Switch(checked = allDay, onCheckedChange = { allDay = it })
            }

            if (!allDay) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { editingTime = true },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Frist", modifier = Modifier.weight(1f))
                    val current = dueTimeMillis
                    Text(
                        if (current != null) formatTime(current) else "Uhrzeit wählen",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Text("Priorität", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Keine", 1 to "Niedrig", 2 to "Mittel", 3 to "Hoch").forEach { (value, label) ->
                    FilterChip(
                        selected = priority == value,
                        onClick = { priority = value },
                        label = { Text(label) }
                    )
                }
            }

            Text("Wiederholung", style = MaterialTheme.typography.labelMedium)
            // Bewusst ein einfaches Intervall statt eines vollen RRULE-Parsers, siehe
            // PLAN_KALENDER_AUSBAU.md Teil B / TaskEntity.recurrenceIntervalDays.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf<Pair<Int?, String>>(
                    null to "Keine",
                    1 to "Täglich",
                    7 to "Wöchentlich",
                    30 to "Monatlich"
                ).forEach { (value, label) ->
                    FilterChip(
                        selected = recurrenceIntervalDays == value,
                        onClick = { recurrenceIntervalDays = value },
                        label = { Text(label) }
                    )
                }
            }
            if (recurrenceIntervalDays != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Erst X Tage nach Erledigung wieder fällig",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = recurrenceAfterCompletion, onCheckedChange = { recurrenceAfterCompletion = it })
                }
            }

            Text("Liste", style = MaterialTheme.typography.labelMedium)
            ExposedDropdownMenuBox(expanded = listMenuExpanded, onExpandedChange = { listMenuExpanded = it }) {
                OutlinedTextField(
                    readOnly = true,
                    value = taskLists.firstOrNull { it.id == listId }?.name ?: "Keine Liste",
                    onValueChange = {},
                    leadingIcon = {
                        val color = taskLists.firstOrNull { it.id == listId }?.colorArgb ?: DEFAULT_TASK_COLOR_ARGB
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(Color(color), CircleShape)
                        )
                    },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = listMenuExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = listMenuExpanded, onDismissRequest = { listMenuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Keine Liste") },
                        onClick = { listId = null; listMenuExpanded = false }
                    )
                    taskLists.forEach { list ->
                        DropdownMenuItem(
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .background(Color(list.colorArgb), CircleShape)
                                )
                            },
                            text = { Text(list.name) },
                            onClick = { listId = list.id; listMenuExpanded = false }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("+ Neue Liste anlegen") },
                        onClick = {
                            listMenuExpanded = false
                            showAddListDialog = true
                        }
                    )
                }
            }

            // Phase C des Aufgaben-Ausbaus (siehe PLAN_KALENDER_AUSBAU.md): wird dieser Wecker
            // regulär beendet (Stop mit bestätigter Bewegung, gelöstes Notfall-Puzzle oder danach
            // erkannte Bewegung), hakt TaskEntity.linkedAlarmId die Aufgabe automatisch ab — z. B.
            // für eine Medikamenten-Erinnerung, die erst als erledigt gilt, wenn man aufgestanden ist.
            Row(
                modifier = Modifier.fillMaxWidth().clickable { showLinkAlarmDialog = true },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Alarm, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mit Wecker verknüpfen", style = MaterialTheme.typography.bodyLarge)
                    val linkedAlarm = alarms.firstOrNull { it.id == linkedAlarmId }
                    Text(
                        if (linkedAlarm != null) {
                            "Wecker %02d:%02d%s".format(
                                linkedAlarm.hour, linkedAlarm.minute,
                                if (linkedAlarm.label.isNotBlank()) " „${linkedAlarm.label}“" else ""
                            )
                        } else "Keine Verknüpfung",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text("Unteraufgaben", style = MaterialTheme.typography.labelMedium)
            subtasks.forEach { subtask ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = subtask.completed,
                        onCheckedChange = { checked ->
                            val index = subtasks.indexOf(subtask)
                            if (index >= 0) subtasks[index] = subtask.copy(completed = checked)
                        }
                    )
                    Text(
                        subtask.title,
                        textDecoration = if (subtask.completed) TextDecoration.LineThrough else null,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { subtasks.remove(subtask) }) {
                        Icon(Icons.Filled.Close, contentDescription = "Unteraufgabe entfernen")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newSubtaskTitle,
                    onValueChange = { newSubtaskTitle = it },
                    label = { Text("Neue Unteraufgabe") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    if (newSubtaskTitle.isNotBlank()) {
                        subtasks.add(PendingSubtask(title = newSubtaskTitle.trim()))
                        newSubtaskTitle = ""
                    }
                }) {
                    Icon(Icons.Filled.Add, contentDescription = "Unteraufgabe hinzufügen")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (reminders.isEmpty()) "Keine Erinnerung" else "Erinnerungen",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    enabled = !allDay,
                    onClick = { showAddReminderDialog = true }
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Hinzufügen")
                }
            }
            if (allDay) {
                Text(
                    "Schalte „Ganztägig“ aus, um Erinnerungen hinzuzufügen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (reminders.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(reminders) { reminder ->
                        AssistChip(
                            onClick = { reminders.remove(reminder) },
                            label = { Text(describeReminder(reminder)) },
                            leadingIcon = {
                                Icon(
                                    if (reminder.channel == ReminderChannel.EMAIL) Icons.Filled.Email else Icons.Filled.Notifications,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Entfernen", modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }
    }

    if (editingDate) {
        NocturnDatePickerDialog(
            initialDate = date,
            onConfirm = { newDate ->
                date = newDate
                editingDate = false
            },
            onDismiss = { editingDate = false }
        )
    }

    if (editingTime) {
        val base = dueTimeMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }
            ?: date.atTime(9, 0).atZone(ZoneId.systemDefault())
        NocturnTimePickerDialog(
            initialHour = base.hour,
            initialMinute = base.minute,
            onConfirm = { hour, minute ->
                dueTimeMillis = date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                editingTime = false
            },
            onDismiss = { editingTime = false }
        )
    }

    if (showAddReminderDialog) {
        AddReminderDialog(
            onSearchEmail = { query -> viewModel.searchContactEmails(query) },
            onConfirm = { reminder ->
                reminders.add(reminder)
                showAddReminderDialog = false
            },
            onDismiss = { showAddReminderDialog = false }
        )
    }

    if (showDeleteConfirm && taskId != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Aufgabe löschen?") },
            text = { Text("„$title“ wird endgültig gelöscht.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.delete(taskId, onDeleted = onCancelled)
                }) { Text("Löschen") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Abbrechen") }
            }
        )
    }

    if (showLinkAlarmDialog) {
        AlertDialog(
            onDismissRequest = { showLinkAlarmDialog = false },
            title = { Text("Mit Wecker verknüpfen") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            linkedAlarmId = null
                            showLinkAlarmDialog = false
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = linkedAlarmId == null, onClick = {
                            linkedAlarmId = null
                            showLinkAlarmDialog = false
                        })
                        Text("Keine Verknüpfung")
                    }
                    alarms.forEach { alarm ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                linkedAlarmId = alarm.id
                                showLinkAlarmDialog = false
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = linkedAlarmId == alarm.id, onClick = {
                                linkedAlarmId = alarm.id
                                showLinkAlarmDialog = false
                            })
                            Text(
                                "%02d:%02d%s".format(
                                    alarm.hour, alarm.minute,
                                    if (alarm.label.isNotBlank()) " „${alarm.label}“" else ""
                                )
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            showLinkAlarmDialog = false
                            showNewAlarmTimePicker = true
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(start = 12.dp, end = 8.dp))
                        Text("Neuen Wecker anlegen")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLinkAlarmDialog = false }) { Text("Fertig") }
            }
        )
    }

    if (showNewAlarmTimePicker) {
        NocturnTimePickerDialog(
            initialHour = date.atTime(8, 0).hour,
            initialMinute = 0,
            onConfirm = { hour, minute ->
                showNewAlarmTimePicker = false
                coroutineScope.launch {
                    linkedAlarmId = viewModel.createQuickAlarm(hour, minute, label = title)
                }
            },
            onDismiss = { showNewAlarmTimePicker = false }
        )
    }

    if (showAddListDialog) {
        AlertDialog(
            onDismissRequest = { showAddListDialog = false },
            title = { Text("Neue Liste") },
            text = {
                OutlinedTextField(
                    value = newListName,
                    onValueChange = { newListName = it },
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addTaskList(newListName, DEFAULT_TASK_COLOR_ARGB)
                    newListName = ""
                    showAddListDialog = false
                }) { Text("Anlegen") }
            },
            dismissButton = {
                TextButton(onClick = {
                    newListName = ""
                    showAddListDialog = false
                }) { Text("Abbrechen") }
            }
        )
    }
}

private fun formatTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
