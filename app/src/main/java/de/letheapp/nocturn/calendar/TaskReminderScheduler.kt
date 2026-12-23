package de.letheapp.nocturn.calendar

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import de.letheapp.nocturn.data.db.TaskEntity
import de.letheapp.nocturn.data.db.TaskReminderEntity
import javax.inject.Inject
import javax.inject.Singleton

const val EXTRA_TASK_REMINDER_ID = "extra_task_reminder_id"

/** Request-Code-Offset gegen Kollision mit Termin-Erinnerungen/Widget-PendingIntents bei kleinen IDs. */
private const val REQUEST_CODE_OFFSET = 2_000_000

/**
 * Plant/storniert die Erinnerungen einer Aufgabe ([TaskReminderEntity.minutesBefore] Minuten vor
 * [TaskEntity.dueEpochMillis]) — 1:1 dasselbe Muster wie [AppointmentReminderScheduler]. Nur
 * sinnvoll, solange die Aufgabe eine konkrete Frist-Uhrzeit hat; ist [TaskEntity.dueEpochMillis]
 * null (ganztägig), wird nichts geplant.
 */
@Singleton
class TaskReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun schedule(task: TaskEntity, reminder: TaskReminderEntity) {
        cancel(reminder.id)
        val dueMillis = task.dueEpochMillis ?: return
        val triggerAtMillis = dueMillis - reminder.minutesBefore * 60_000L
        if (triggerAtMillis <= System.currentTimeMillis()) return

        val pendingIntent = pendingIntentFor(reminder.id)
        if (alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    fun cancel(reminderId: Long) {
        alarmManager.cancel(pendingIntentFor(reminderId))
    }

    private fun pendingIntentFor(reminderId: Long): PendingIntent {
        val intent = Intent(context, TaskReminderReceiver::class.java).apply {
            putExtra(EXTRA_TASK_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_OFFSET + reminderId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
