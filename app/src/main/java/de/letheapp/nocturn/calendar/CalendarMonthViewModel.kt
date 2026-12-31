package de.letheapp.nocturn.calendar

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.letheapp.nocturn.contacts.ContactBirthdayRepository
import de.letheapp.nocturn.data.db.ImportedCalendarEntity
import de.letheapp.nocturn.data.db.JobEntity
import de.letheapp.nocturn.data.db.JobMode
import de.letheapp.nocturn.data.db.ShiftEntity
import de.letheapp.nocturn.data.repository.CalendarRepository
import de.letheapp.nocturn.holidays.HolidayRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

/** Ein an einem Kalendertag anzuzeigender Eintrag — Schicht, freier Termin oder Feiertag/Ferien. */
sealed interface CalendarDayEntry {
    val colorArgb: Int
    val label: String
}

data class ShiftDayEntry(
    val jobName: String,
    val shiftName: String,
    override val colorArgb: Int
) : CalendarDayEntry {
    override val label: String get() = shiftName
}

data class AppointmentDayEntry(
    val appointmentId: Long,
    val title: String,
    val priority: String,
    override val colorArgb: Int
) : CalendarDayEntry {
    override val label: String get() = title
}

data class HolidayDayEntry(
    val name: String,
    val isSchoolHoliday: Boolean,
    override val colorArgb: Int
) : CalendarDayEntry {
    override val label: String get() = name
}

/** Geburtstag eines Geräte-Kontakts (CLAUDE.md Kernfunktion 6), jährlich wiederkehrend. */
data class BirthdayDayEntry(
    val contactName: String,
    val photoUri: String?,
    val age: Int?,
    override val colorArgb: Int
) : CalendarDayEntry {
    override val label: String get() = "🎂 $contactName"
}

/** Eine Aufgabe (Task) — abhakbarer To-Do-Eintrag statt eines zeitgebundenen Termins. */
data class TaskDayEntry(
    val taskId: Long,
    val title: String,
    val completed: Boolean,
    override val colorArgb: Int
) : CalendarDayEntry {
    override val label: String get() = if (completed) "✓ $title" else title
}

/** Ein Event aus einem per ICS-Datei importierten externen Kalender, siehe [IcsImportRepository]. */
data class ImportedCalendarDayEntry(
    val title: String,
    val location: String,
    override val colorArgb: Int
) : CalendarDayEntry {
    override val label: String get() = title
}

const val PUBLIC_HOLIDAY_COLOR_ARGB = 0xFFEF9A9A.toInt()
const val SCHOOL_HOLIDAY_COLOR_ARGB = 0xFFAED581.toInt()
const val BIRTHDAY_COLOR_ARGB = 0xFFCE93D8.toInt()
const val NEON_YELLOW_ARGB = 0xFFEEFF00.toInt()

/** Heller, transparenter Zell-Hintergrund für Feiertage in der Monatsansicht (siehe [PUBLIC_HOLIDAY_COLOR_ARGB] für die weiterhin separat eingefärbte Legende/Tagesansicht-Zeile). */
const val HOLIDAY_BACKGROUND_ARGB = 0xFF9FA8DA.toInt()

/** Eine Rotation zur Anzeige in der Seitenleiste, mit dem Namen ihres Jobs zur Unterscheidung. */
data class RotationOption(val id: Long, val name: String, val jobName: String)

@HiltViewModel
class CalendarMonthViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val calendarRepository: CalendarRepository,
    private val holidayRepository: HolidayRepository,
    private val contactBirthdayRepository: ContactBirthdayRepository,
    private val shiftWakeupAlarmSyncer: ShiftWakeupAlarmSyncer,
    private val icsImportRepository: IcsImportRepository
) : ViewModel() {

    private val _month = MutableStateFlow(YearMonth.now())
    val month: StateFlow<YearMonth> = _month

    private val holidaySettings = holidayRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch {
            combine(_month, holidaySettings) { month, settings -> month to settings }
                .collectLatest { (month, settings) ->
                    if (settings != null && (settings.showPublicHolidays || settings.showSchoolHolidays)) {
                        holidayRepository.ensureYearLoaded(settings.subdivisionCode, month.year)
                    }
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val entriesByDay: StateFlow<Map<LocalDate, List<CalendarDayEntry>>> =
        combine(_month, holidaySettings) { month, settings -> month to settings }
            .flatMapLatest { (month, settings) ->
                val fromEpochDay = monthGridStart(month).toEpochDay()
                val toEpochDay = fromEpochDay + 7 * monthGridWeeks(month) - 1
                CalendarEntriesLoader.entriesFlowFor(
                    calendarRepository, holidayRepository, contactBirthdayRepository, icsImportRepository,
                    fromEpochDay, toEpochDay, settings
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun previousMonth() {
        _month.value = _month.value.minusMonths(1)
    }

    fun nextMonth() {
        _month.value = _month.value.plusMonths(1)
    }

    fun goToCurrentMonth() {
        _month.value = YearMonth.now()
    }

    /** Für den "+"-Dialog: bestehende Jobs zur Auswahl, wenn eine Rotation/ein Stundenplan
     *  direkt aus dem Kalender heraus angelegt werden soll, ohne über die Kalender-Vorlagen
     *  navigieren zu müssen. */
    val jobs: StateFlow<List<JobEntity>> = calendarRepository.observeJobs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Für die Schicht-Chip-Leiste des Bearbeiten-Modus: alle gespeicherten Schichten, jobübergreifend. */
    val allShifts: StateFlow<List<ShiftEntity>> = calendarRepository.observeAllShifts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Bearbeiten-Modus: fügt die gewählte Schicht an jedem der ausgewählten Tage als manuelle
     *  Schicht-Einzeleintragung hinzu (ergänzt bereits bestehende Einträge, ersetzt sie nicht). */
    fun addShiftToDays(days: Set<LocalDate>, shift: ShiftEntity) {
        viewModelScope.launch {
            days.forEach { calendarRepository.saveManualShiftEntry(shift.jobId, shift.id, it.toEpochDay()) }
            shiftWakeupAlarmSyncer.sync()
        }
    }

    /** Bearbeiten-Modus: löscht alle Einträge (Schichten, Termine, Aufgaben) an den ausgewählten Tagen. */
    fun deleteEntriesForDays(days: Set<LocalDate>) {
        viewModelScope.launch {
            days.forEach { calendarRepository.deleteAllEntriesForDay(it.toEpochDay()) }
            shiftWakeupAlarmSyncer.sync()
        }
    }

    /** Legt einen neuen Job direkt aus dem "+"-Dialog an und liefert dessen ID an [onCreated],
     *  damit der Screen anschließend direkt zum passenden Editor (Rotation oder Stundenplan)
     *  weiternavigieren kann. */
    fun createJob(name: String, mode: JobMode, onCreated: (Long) -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = calendarRepository.addJob(name.trim(), mode)
            onCreated(id)
        }
    }

    /** Für die ausklappbare Seitenleiste: alle vorhandenen Rotationen jobübergreifend zur Auswahl. */
    val rotations: StateFlow<List<RotationOption>> = combine(
        calendarRepository.observeAllRotations(),
        calendarRepository.observeJobs()
    ) { rotations, jobs ->
        val jobsById = jobs.associateBy { it.id }
        rotations.map { rotation -> RotationOption(rotation.id, rotation.name, jobsById[rotation.jobId]?.name.orEmpty()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Wendet eine über die Seitenleiste gewählte Rotation ab [startEpochDay] für [totalDays] Tage an. */
    fun applyRotation(rotationId: Long, startEpochDay: Long, totalDays: Int, phaseStartIndex: Int = 0) {
        viewModelScope.launch {
            calendarRepository.applyRotationRange(rotationId, startEpochDay, totalDays, phaseStartIndex)
            shiftWakeupAlarmSyncer.sync()
        }
    }

    /** Entfernt alle im Kalender eingetragenen Vorkommen dieser Rotation wieder (Vorlage bleibt
     *  erhalten, siehe [CalendarRepository.removeRotationEntries]) und zieht den automatischen
     *  "Nächste Schicht"-Wecker nach, damit er nicht auf eine inzwischen entfernte Schicht zeigt. */
    fun removeRotationEntries(rotationId: Long) {
        viewModelScope.launch {
            calendarRepository.removeRotationEntries(rotationId)
            shiftWakeupAlarmSyncer.sync()
        }
    }

    /** Löscht die Rotations-**Vorlage** selbst (per Kaskade inkl. aller ihrer Kalendereinträge,
     *  egal für welchen Zeitraum sie zugewiesen war) — anders als [removeRotationEntries], das nur
     *  die Kalendereinträge entfernt und die Vorlage für eine erneute Zuweisung erhält. Ausgelöst
     *  durch langes Gedrückthalten eines Rotations-Eintrags in der Seitenleiste. */
    fun deleteRotationTemplate(rotationId: Long) {
        viewModelScope.launch {
            calendarRepository.getRotation(rotationId)?.let { calendarRepository.deleteRotation(it) }
            shiftWakeupAlarmSyncer.sync()
        }
    }

    /** Siehe [CalendarRepository.rotationPhaseCandidates]. */
    suspend fun rotationPhaseCandidates(rotationId: Long, startEpochDay: Long): List<Int> =
        calendarRepository.rotationPhaseCandidates(rotationId, startEpochDay)

    /** Siehe [CalendarRepository.getRotationShiftOptions]. */
    suspend fun getRotationShiftOptions(rotationId: Long): List<ShiftEntity?> =
        calendarRepository.getRotationShiftOptions(rotationId)

    /** Siehe [CalendarRepository.getRotationShiftUsageCounts]. */
    suspend fun getRotationShiftUsageCounts(rotationId: Long): Map<Long?, Int> =
        calendarRepository.getRotationShiftUsageCounts(rotationId)

    /** Siehe [CalendarRepository.resolveRotationPhase]. */
    suspend fun resolveRotationPhase(rotationId: Long, startEpochDay: Long, todayShiftId: Long?, nextFridayShiftId: Long?): Int =
        calendarRepository.resolveRotationPhase(rotationId, startEpochDay, todayShiftId, nextFridayShiftId)

    /** Siehe [CalendarRepository.candidatesMatchingTodayShift]. */
    suspend fun candidatesMatchingTodayShift(rotationId: Long, startEpochDay: Long, todayShiftId: Long?): List<Int> =
        calendarRepository.candidatesMatchingTodayShift(rotationId, startEpochDay, todayShiftId)

    /** Siehe [CalendarRepository.needsNextOccurrenceDateQuery]. */
    suspend fun needsNextOccurrenceDateQuery(rotationId: Long, startEpochDay: Long, todayShiftId: Long?): Boolean =
        calendarRepository.needsNextOccurrenceDateQuery(rotationId, startEpochDay, todayShiftId)

    /** Siehe [CalendarRepository.findDistinguishingShiftForOccurrenceQuery]. */
    suspend fun findDistinguishingShiftForOccurrenceQuery(rotationId: Long, startEpochDay: Long, todayShiftId: Long?): Long? =
        calendarRepository.findDistinguishingShiftForOccurrenceQuery(rotationId, startEpochDay, todayShiftId)

    /** Siehe [CalendarRepository.resolveRotationPhaseByNextOccurrence]. */
    suspend fun resolveRotationPhaseByNextOccurrence(rotationId: Long, startEpochDay: Long, todayShiftId: Long?, queryShiftId: Long?, nextOccurrenceEpochDay: Long): Int =
        calendarRepository.resolveRotationPhaseByNextOccurrence(rotationId, startEpochDay, todayShiftId, queryShiftId, nextOccurrenceEpochDay)

    private val _shareFileUri = MutableStateFlow<Uri?>(null)

    /** Einmaliger Wert für den "Teilen"-Button in der Topbar — eine erzeugte ICS-Datei, die der
     *  Screen dann über Androids Teilen-Menü an eine andere App übergibt (siehe
     *  [CalendarShareExporter] und CLAUDE.md "Kalender teilen": serverunabhängig, läuft direkt
     *  von App-Nutzer zu App-Nutzer über einen beliebigen Übertragungsweg). */
    val shareFileUri: StateFlow<Uri?> = _shareFileUri

    fun shareMonth() {
        val currentMonth = _month.value
        val currentEntries = entriesByDay.value
        viewModelScope.launch {
            val ics = CalendarShareExporter.buildIcs(currentMonth, currentEntries)
            val dir = File(context.cacheDir, "calendar_share").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "NocTurn_Kalender_$currentMonth.ics")
            file.writeText(ics)
            _shareFileUri.value = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    fun consumeShareFile() {
        _shareFileUri.value = null
    }

    /** Für die Seitenleisten-Kästchen: aktuelle Feiertage/Ferien-Einstellung (null = noch kein
     *  Bundesland gewählt). */
    val holidaySettingsState: StateFlow<de.letheapp.nocturn.data.db.HolidaySettingsEntity?> = holidaySettings

    /** Schaltet die Anzeige von Feiertagen bzw. Ferien per Kästchen in der Seitenleiste um, ohne das
     *  gewählte Bundesland zu verändern (siehe [HolidayRepository.setHolidayVisibility]). */
    fun toggleHolidayVisibility(isSchoolHolidays: Boolean) {
        viewModelScope.launch {
            val current = holidaySettings.value ?: return@launch
            if (isSchoolHolidays) {
                holidayRepository.setHolidayVisibility(showSchoolHolidays = !current.showSchoolHolidays)
            } else {
                holidayRepository.setHolidayVisibility(showPublicHolidays = !current.showPublicHolidays)
            }
        }
    }

    /** Für die Seitenleiste: alle per ICS-Datei importierten externen Kalender. */
    val importedCalendars: StateFlow<List<ImportedCalendarEntity>> = icsImportRepository.observeCalendars()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Liest die gewählte .ics-Datei ein und legt sie als neuen externen Kalender an. [onResult]
     *  erhält die Anzahl importierter Events (0, falls die Datei keine lesbaren VEVENTs enthielt). */
    fun importIcsFile(uri: Uri, name: String, colorArgb: Int, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val count = icsImportRepository.importFromUri(uri, name, colorArgb)
            onResult(count)
        }
    }

    fun setImportedCalendarVisible(calendarId: Long, visible: Boolean) {
        viewModelScope.launch { icsImportRepository.setVisible(calendarId, visible) }
    }

    fun deleteImportedCalendar(calendarId: Long) {
        viewModelScope.launch { icsImportRepository.deleteCalendar(calendarId) }
    }
}
