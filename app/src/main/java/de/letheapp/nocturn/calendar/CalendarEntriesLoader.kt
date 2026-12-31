package de.letheapp.nocturn.calendar

import de.letheapp.nocturn.contacts.ContactBirthdayRepository
import de.letheapp.nocturn.data.db.HolidaySettingsEntity
import de.letheapp.nocturn.data.db.HolidayType
import de.letheapp.nocturn.data.repository.CalendarRepository
import de.letheapp.nocturn.holidays.HolidayRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Baut die kombinierte Eintrags-Flow (Schichten, Termine, Feiertage/Ferien, Geburtstage, Aufgaben,
 * importierte ICS-Events) für einen beliebigen Tagesbereich — von [CalendarMonthViewModel] für den
 * Monatsraster-Bereich und von [CalendarWeekViewModel] für eine einzelne Woche genutzt, damit beide
 * Ansichten exakt dieselben Datenquellen/Regeln verwenden, ohne die Logik zu duplizieren.
 */
object CalendarEntriesLoader {

    fun entriesFlowFor(
        calendarRepository: CalendarRepository,
        holidayRepository: HolidayRepository,
        contactBirthdayRepository: ContactBirthdayRepository,
        icsImportRepository: IcsImportRepository,
        fromEpochDay: Long,
        toEpochDay: Long,
        settings: HolidaySettingsEntity?
    ): Flow<Map<LocalDate, List<CalendarDayEntry>>> {
        val shiftAndAppointmentFlow = combine(
            calendarRepository.observeCalendarEntries(fromEpochDay, toEpochDay),
            calendarRepository.observeAllShifts(),
            calendarRepository.observeJobs(),
            calendarRepository.observeAppointments(fromEpochDay, toEpochDay)
        ) { entries, shifts, jobs, appointments ->
            val shiftsById = shifts.associateBy { it.id }
            val jobsById = jobs.associateBy { it.id }

            val shiftEntries = entries.mapNotNull { entry ->
                val shiftId = entry.shiftId ?: return@mapNotNull null
                val shift = shiftsById[shiftId] ?: return@mapNotNull null
                val jobName = jobsById[entry.jobId]?.name.orEmpty()
                LocalDate.ofEpochDay(entry.dateEpochDay) to
                    (ShiftDayEntry(jobName = jobName, shiftName = shift.name, colorArgb = shift.colorArgb) as CalendarDayEntry)
            }

            val appointmentEntries = appointments.flatMap { appointment ->
                (appointment.startEpochDay..appointment.endEpochDay)
                    .filter { it in fromEpochDay..toEpochDay }
                    .map { epochDay ->
                        LocalDate.ofEpochDay(epochDay) to
                            (AppointmentDayEntry(
                                appointmentId = appointment.id,
                                title = appointment.title,
                                priority = appointment.priority,
                                colorArgb = appointment.colorArgb
                            ) as CalendarDayEntry)
                    }
            }

            shiftEntries + appointmentEntries
        }

        val manualShiftFlow = combine(
            calendarRepository.observeManualShifts(fromEpochDay, toEpochDay),
            calendarRepository.observeAllShifts(),
            calendarRepository.observeJobs()
        ) { manualEntries, shifts, jobs ->
            val shiftsById = shifts.associateBy { it.id }
            val jobsById = jobs.associateBy { it.id }
            manualEntries.mapNotNull { entry ->
                val shift = shiftsById[entry.shiftId] ?: return@mapNotNull null
                val jobName = jobsById[entry.jobId]?.name.orEmpty()
                LocalDate.ofEpochDay(entry.dateEpochDay) to
                    (ShiftDayEntry(jobName = jobName, shiftName = shift.name, colorArgb = shift.colorArgb) as CalendarDayEntry)
            }
        }

        val holidayFlow = if (settings != null && (settings.showPublicHolidays || settings.showSchoolHolidays)) {
            holidayRepository.observeHolidays(settings.subdivisionCode, fromEpochDay, toEpochDay).map { holidays ->
                holidays
                    .filter {
                        (it.type == HolidayType.PUBLIC.name && settings.showPublicHolidays) ||
                            (it.type == HolidayType.SCHOOL.name && settings.showSchoolHolidays)
                    }
                    .flatMap { holiday ->
                        (maxOf(holiday.startEpochDay, fromEpochDay)..minOf(holiday.endEpochDay, toEpochDay))
                            .map { epochDay ->
                                val isSchool = holiday.type == HolidayType.SCHOOL.name
                                LocalDate.ofEpochDay(epochDay) to
                                    (HolidayDayEntry(
                                        name = holiday.name,
                                        isSchoolHoliday = isSchool,
                                        colorArgb = if (isSchool) SCHOOL_HOLIDAY_COLOR_ARGB else PUBLIC_HOLIDAY_COLOR_ARGB
                                    ) as CalendarDayEntry)
                            }
                    }
            }
        } else {
            flowOf(emptyList())
        }

        val birthdayFlow = flow {
            emit(contactBirthdayRepository.birthdaysInRange(fromEpochDay, toEpochDay))
        }.flowOn(Dispatchers.IO).map { birthdays ->
            birthdays.map { (date, birthday) ->
                date to (BirthdayDayEntry(
                    contactName = birthday.displayName,
                    photoUri = birthday.photoUri,
                    age = birthday.year?.let { date.year - it }?.takeIf { it > 0 },
                    colorArgb = BIRTHDAY_COLOR_ARGB
                ) as CalendarDayEntry)
            }
        }

        val taskFlow = calendarRepository.observeTasks(fromEpochDay, toEpochDay).map { tasks ->
            tasks.map { task ->
                LocalDate.ofEpochDay(task.dueEpochDay) to
                    (TaskDayEntry(
                        taskId = task.id,
                        title = task.title,
                        completed = task.completed,
                        colorArgb = task.colorArgb
                    ) as CalendarDayEntry)
            }
        }

        val fromMillis = LocalDate.ofEpochDay(fromEpochDay).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val toMillis = LocalDate.ofEpochDay(toEpochDay).plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val importedFlow = icsImportRepository.observeVisibleEvents(fromMillis, toMillis).map { events ->
            events.flatMap { event ->
                val startDay = maxOf(
                    Instant.ofEpochMilli(event.startEpochMillis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay(),
                    fromEpochDay
                )
                val endDay = minOf(
                    Instant.ofEpochMilli(event.endEpochMillis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay(),
                    toEpochDay
                )
                (startDay..endDay).map { epochDay ->
                    LocalDate.ofEpochDay(epochDay) to
                        (ImportedCalendarDayEntry(
                            title = event.title,
                            location = event.location,
                            colorArgb = event.colorArgb
                        ) as CalendarDayEntry)
                }
            }
        }

        return combine(shiftAndAppointmentFlow, manualShiftFlow, holidayFlow, birthdayFlow, taskFlow) { a, b, c, d, e ->
            a + b + c + d + e
        }.combine(importedFlow) { rest, imported ->
            (rest + imported).groupBy({ it.first }, { it.second })
        }
    }
}
