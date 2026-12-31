package de.letheapp.nocturn.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.letheapp.nocturn.contacts.ContactBirthdayRepository
import de.letheapp.nocturn.data.repository.CalendarRepository
import de.letheapp.nocturn.holidays.HolidayRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/**
 * Wochenansicht als Ergänzung zur Monats-/Tagesansicht (siehe CLAUDE.md Kernfunktion 6,
 * PLAN_KALENDER_AUSBAU.md Teil A). Nutzt dieselbe Eintrags-Logik wie [CalendarMonthViewModel]
 * (über [CalendarEntriesLoader]), nur auf einen 7-Tage-Bereich (Montag bis Sonntag) statt des
 * kompletten Monatsrasters beschränkt.
 */
@HiltViewModel
class CalendarWeekViewModel @Inject constructor(
    private val calendarRepository: CalendarRepository,
    private val holidayRepository: HolidayRepository,
    private val contactBirthdayRepository: ContactBirthdayRepository,
    private val icsImportRepository: IcsImportRepository
) : ViewModel() {

    private val _weekStart = MutableStateFlow(
        LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    )
    val weekStart: StateFlow<LocalDate> = _weekStart

    private val holidaySettings = holidayRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val entriesByDay: StateFlow<Map<LocalDate, List<CalendarDayEntry>>> =
        combine(_weekStart, holidaySettings) { weekStart, settings -> weekStart to settings }
            .flatMapLatest { (weekStart, settings) ->
                val fromEpochDay = weekStart.toEpochDay()
                val toEpochDay = fromEpochDay + 6
                CalendarEntriesLoader.entriesFlowFor(
                    calendarRepository, holidayRepository, contactBirthdayRepository, icsImportRepository,
                    fromEpochDay, toEpochDay, settings
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun previousWeek() {
        _weekStart.value = _weekStart.value.minusWeeks(1)
    }

    fun nextWeek() {
        _weekStart.value = _weekStart.value.plusWeeks(1)
    }

    fun goToCurrentWeek() {
        _weekStart.value = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}
