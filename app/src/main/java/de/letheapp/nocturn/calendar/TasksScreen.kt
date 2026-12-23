package de.letheapp.nocturn.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import de.letheapp.nocturn.data.db.TaskEntity
import de.letheapp.nocturn.ui.NocturnBottomBar
import de.letheapp.nocturn.ui.NocturnTab
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val PRIORITY_COLORS = mapOf(
    1 to Color(0xFF64B5F6),
    2 to Color(0xFFFFB74D),
    3 to Color(0xFFE57373)
)

/**
 * Eigenständiger Aufgaben-Tab (viertes Icon der unteren Tab-Leiste, siehe PLAN_KALENDER_AUSBAU.md
 * Teil B) — Smart Lists + Listen-Filter als fokussierte Übersicht aller Aufgaben, unabhängig vom
 * Fälligkeitstag. Der bereits bestehende grüne Aufgaben-Punkt in Monats-/Tagesansicht bleibt
 * unverändert, dieser Tab ist eine zusätzliche Sicht, keine Ablösung.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    onSelectTab: (NocturnTab) -> Unit,
    onAddTask: () -> Unit,
    onEditTask: (Long) -> Unit,
    viewModel: TasksViewModel = hiltViewModel()
) {
    val tasks by viewModel.visibleTasks.collectAsState()
    val taskLists by viewModel.taskLists.collectAsState()
    val smartList by viewModel.smartList.collectAsState()
    val listFilter by viewModel.listFilter.collectAsState()
    val subtaskCounts by viewModel.subtaskCounts.collectAsState()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Aufgaben") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddTask) {
                Icon(Icons.Filled.Add, contentDescription = "Aufgabe anlegen")
            }
        },
        bottomBar = { NocturnBottomBar(selected = NocturnTab.AUFGABEN, onSelect = onSelectTab) }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    TaskSmartList.HEUTE to "Heute",
                    TaskSmartList.UEBERFAELLIG to "Überfällig",
                    TaskSmartList.DIESE_WOCHE to "Diese Woche",
                    TaskSmartList.ALLE to "Alle"
                ).forEach { (value, label) ->
                    FilterChip(
                        selected = smartList == value,
                        onClick = { viewModel.selectSmartList(value) },
                        label = { Text(label) }
                    )
                }
            }

            if (taskLists.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = listFilter == null,
                        onClick = { viewModel.selectListFilter(null) },
                        label = { Text("Alle Listen") }
                    )
                    taskLists.forEach { list ->
                        FilterChip(
                            selected = listFilter == list.id,
                            onClick = { viewModel.selectListFilter(list.id) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(Color(list.colorArgb), CircleShape)
                                )
                            },
                            label = { Text(list.name) }
                        )
                    }
                }
            }

            if (tasks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Keine Aufgaben in dieser Ansicht",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(tasks, key = { it.id }) { task ->
                        TaskRow(
                            task = task,
                            listName = taskLists.firstOrNull { it.id == task.listId }?.name,
                            subtaskProgress = subtaskCounts[task.id],
                            onToggleCompleted = { viewModel.setCompleted(task.id, !task.completed) },
                            onClick = { onEditTask(task.id) },
                            onDelete = { viewModel.deleteTask(task) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    task: TaskEntity,
    listName: String?,
    /** (erledigte, gesamt) Unteraufgaben; null = keine Unteraufgaben vorhanden. */
    subtaskProgress: Pair<Int, Int>?,
    onToggleCompleted: () -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 4.dp, height = 36.dp)
                .background(PRIORITY_COLORS[task.priority] ?: Color.Transparent)
        )
        Checkbox(checked = task.completed, onCheckedChange = { onToggleCompleted() })
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick)
        ) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (task.completed) TextDecoration.LineThrough else null,
                color = if (task.completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            val subtitle = buildString {
                append(LocalDate.ofEpochDay(task.dueEpochDay).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")))
                if (listName != null) append(" · $listName")
                if (task.recurrenceIntervalDays != null) append(" · 🔁")
                if (task.linkedAlarmId != null) append(" · ⏰")
                if (subtaskProgress != null) append(" · ${subtaskProgress.first}/${subtaskProgress.second}")
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "Aufgabe löschen")
        }
    }
}
