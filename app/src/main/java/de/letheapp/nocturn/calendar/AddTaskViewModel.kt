package de.letheapp.nocturn.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.letheapp.nocturn.alarm.AlarmScheduler
import de.letheapp.nocturn.contacts.ContactEmailRepository
import de.letheapp.nocturn.contacts.ContactEmailSuggestion
import de.letheapp.nocturn.data.db.AlarmEntity
import de.letheapp.nocturn.data.db.ReminderChannel
import de.letheapp.nocturn.data.db.TaskEntity
import de.letheapp.nocturn.data.db.TaskListEntity
import de.letheapp.nocturn.data.repository.AlarmRepository
import de.letheapp.nocturn.data.repository.CalendarRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Eine im Formular hinzugefügte, aber noch nicht gespeicherte Unteraufgabe. */
data class PendingSubtask(
    val id: Long = 0,
    val title: String,
    val completed: Boolean = false
)

/** Geladene Daten einer bestehenden Aufgabe samt Unteraufgaben/Erinnerungen fürs Bearbeiten-Formular. */
data class TaskEditData(
    val task: TaskEntity,
    val subtasks: List<PendingSubtask>,
    val reminders: List<PendingReminder>
)

@HiltViewModel
class AddTaskViewModel @Inject constructor(
    private val calendarRepository: CalendarRepository,
    private val contactEmailRepository: ContactEmailRepository,
    private val alarmRepository: AlarmRepository,
    private val alarmScheduler: AlarmScheduler
) : ViewModel() {

    val taskLists: Flow<List<TaskListEntity>> = calendarRepository.observeTaskLists()

    /** Für den "Mit Wecker verknüpfen"-Auswahldialog: alle bestehenden Wecker zur Auswahl. */
    val alarms: Flow<List<AlarmEntity>> = alarmRepository.observeAll()

    suspend fun searchContactEmails(query: String): List<ContactEmailSuggestion> =
        contactEmailRepository.search(query)

    /**
     * Legt direkt aus dem Aufgaben-Formular heraus einen neuen, einmaligen Wecker an (bewusst
     * kleinster erster Schritt für Phase C, siehe PLAN_KALENDER_AUSBAU.md — kein eigener
     * Wiederholungs-Dialog nötig, da die Aufgabe selbst schon einen Fälligkeitstag hat).
     * Verhält sich wie der bestehende Sprachbefehl "wecke mich um X Uhr" (`repeatDays = 0`).
     */
    suspend fun createQuickAlarm(hour: Int, minute: Int, label: String): Long {
        val alarm = AlarmEntity(hour = hour, minute = minute, repeatDays = 0, enabled = true, label = label)
        val id = alarmRepository.save(alarm)
        alarmScheduler.schedule(alarm.copy(id = id))
        return id
    }

    suspend fun loadForEdit(taskId: Long): TaskEditData? {
        val task = calendarRepository.getTask(taskId) ?: return null
        val subtasks = calendarRepository.getSubtasksOnce(taskId).map { PendingSubtask(it.id, it.title, it.completed) }
        val reminders = calendarRepository.getTaskRemindersOnce(taskId).map {
            PendingReminder(it.minutesBefore, ReminderChannel.valueOf(it.channel), it.emailAddress)
        }
        return TaskEditData(task, subtasks, reminders)
    }

    fun addTaskList(name: String, colorArgb: Int) {
        if (name.isBlank()) return
        viewModelScope.launch { calendarRepository.addTaskList(name, colorArgb) }
    }

    fun save(
        title: String,
        notes: String,
        dueEpochDay: Long,
        dueEpochMillis: Long?,
        allDay: Boolean,
        priority: Int = 0,
        listId: Long? = null,
        recurrenceIntervalDays: Int? = null,
        recurrenceAfterCompletion: Boolean = false,
        linkedAlarmId: Long? = null,
        subtasks: List<PendingSubtask> = emptyList(),
        reminders: List<PendingReminder> = emptyList(),
        onSaved: () -> Unit
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val taskId = calendarRepository.addTask(
                title = title,
                notes = notes,
                dueEpochDay = dueEpochDay,
                dueEpochMillis = if (allDay) null else dueEpochMillis,
                allDay = allDay,
                priority = priority,
                listId = listId,
                recurrenceIntervalDays = recurrenceIntervalDays,
                recurrenceAfterCompletion = recurrenceAfterCompletion,
                linkedAlarmId = linkedAlarmId
            )
            subtasks.forEachIndexed { index, subtask ->
                calendarRepository.addSubtask(taskId = taskId, title = subtask.title, sortOrder = index)
            }
            reminders.forEach { reminder ->
                calendarRepository.addTaskReminder(
                    taskId = taskId,
                    minutesBefore = reminder.minutesBefore,
                    channel = reminder.channel,
                    emailAddress = reminder.emailAddress
                )
            }
            onSaved()
        }
    }

    /**
     * Unteraufgaben/Erinnerungen werden komplett ersetzt (alte entfernt, aktuelle Formular-Liste
     * neu angelegt) statt einzeln abgeglichen — einfacher als ein Diff, siehe
     * [AddAppointmentViewModel.update] für dasselbe Muster bei Terminen.
     */
    fun update(
        taskId: Long,
        title: String,
        notes: String,
        dueEpochDay: Long,
        dueEpochMillis: Long?,
        allDay: Boolean,
        priority: Int = 0,
        listId: Long? = null,
        recurrenceIntervalDays: Int? = null,
        recurrenceAfterCompletion: Boolean = false,
        linkedAlarmId: Long? = null,
        subtasks: List<PendingSubtask> = emptyList(),
        reminders: List<PendingReminder> = emptyList(),
        onSaved: () -> Unit
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            calendarRepository.updateTaskFull(
                id = taskId,
                title = title,
                notes = notes,
                dueEpochDay = dueEpochDay,
                dueEpochMillis = dueEpochMillis,
                allDay = allDay,
                priority = priority,
                listId = listId,
                recurrenceIntervalDays = recurrenceIntervalDays,
                recurrenceAfterCompletion = recurrenceAfterCompletion,
                linkedAlarmId = linkedAlarmId
            )

            calendarRepository.getSubtasksOnce(taskId).forEach { calendarRepository.deleteSubtask(it) }
            subtasks.forEachIndexed { index, subtask ->
                calendarRepository.addSubtask(taskId = taskId, title = subtask.title, sortOrder = index)
            }

            calendarRepository.getTaskRemindersOnce(taskId).forEach { calendarRepository.removeTaskReminder(it) }
            reminders.forEach { reminder ->
                calendarRepository.addTaskReminder(
                    taskId = taskId,
                    minutesBefore = reminder.minutesBefore,
                    channel = reminder.channel,
                    emailAddress = reminder.emailAddress
                )
            }
            onSaved()
        }
    }

    fun delete(taskId: Long, onDeleted: () -> Unit) {
        viewModelScope.launch {
            calendarRepository.getTask(taskId)?.let { calendarRepository.deleteTask(it) }
            onDeleted()
        }
    }
}
