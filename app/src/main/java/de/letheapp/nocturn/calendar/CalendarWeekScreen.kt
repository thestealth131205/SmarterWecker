package de.letheapp.nocturn.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarViewMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import de.letheapp.nocturn.ui.NocturnBottomBar
import de.letheapp.nocturn.ui.NocturnTab
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Wochenansicht: eine Zeile pro Tag (Montag bis Sonntag) mit Datum, Wochentag und den
 * Einträgen als farbige Pillen wie in der Monatsansicht — übersichtlicher als eine Monatsübersicht,
 * wenn man nur die aktuelle Woche im Blick haben will (siehe PLAN_KALENDER_AUSBAU.md Teil A).
 * Antippen einer Tageszeile öffnet die bereits bestehende Tagesansicht mit vollem Funktionsumfang.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarWeekScreen(
    onBack: () -> Unit,
    onOpenMonth: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onSelectTab: (NocturnTab) -> Unit,
    viewModel: CalendarWeekViewModel = hiltViewModel()
) {
    val weekStart by viewModel.weekStart.collectAsState()
    val entriesByDay by viewModel.entriesByDay.collectAsState()
    val days = (0..6).map { weekStart.plusDays(it.toLong()) }
    val today = LocalDate.now()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(weekRangeLabel(weekStart)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::previousWeek) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "Vorherige Woche")
                    }
                    IconButton(onClick = viewModel::nextWeek) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "Nächste Woche")
                    }
                    IconButton(onClick = onOpenMonth) {
                        Icon(Icons.Filled.CalendarViewMonth, contentDescription = "Monatsansicht")
                    }
                }
            )
        },
        bottomBar = { NocturnBottomBar(selected = NocturnTab.KALENDER, onSelect = onSelectTab) }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            items(days) { date ->
                WeekDayRow(
                    date = date,
                    isToday = date == today,
                    entries = entriesByDay[date].orEmpty(),
                    onClick = { onOpenDay(date) }
                )
            }
        }
    }
}

@Composable
private fun WeekDayRow(date: LocalDate, isToday: Boolean, entries: List<CalendarDayEntry>, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent,
                    CircleShape
                )
                .then(if (isToday) Modifier else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                fontWeight = FontWeight.Bold,
                color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            Text(
                text = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.GERMAN)
                    .replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (entries.isEmpty()) {
                Text(
                    text = "Keine Einträge",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            } else {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    entries.forEach { entry ->
                        val pillColor = Color(entry.colorArgb)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(pillColor, RoundedCornerShape(6.dp))
                        ) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = readableLabelColor(pillColor),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun weekRangeLabel(weekStart: LocalDate): String {
    val weekEnd = weekStart.plusDays(6)
    val formatter = { date: LocalDate ->
        "${date.dayOfMonth}. ${date.month.getDisplayName(TextStyle.SHORT, Locale.GERMAN)}"
    }
    return if (weekStart.year == weekEnd.year) {
        "${formatter(weekStart)} – ${formatter(weekEnd)} ${weekEnd.year}"
    } else {
        "${formatter(weekStart)} ${weekStart.year} – ${formatter(weekEnd)} ${weekEnd.year}"
    }
}
