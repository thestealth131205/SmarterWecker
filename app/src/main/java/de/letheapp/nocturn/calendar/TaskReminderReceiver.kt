package de.letheapp.nocturn.calendar

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import de.letheapp.nocturn.EXTRA_OPEN_TASKS
import de.letheapp.nocturn.MainActivity
import de.letheapp.nocturn.data.db.ReminderChannel
import de.letheapp.nocturn.data.db.TaskDao
import de.letheapp.nocturn.data.db.TaskEntity
import de.letheapp.nocturn.data.db.TaskReminderEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

const val CHANNEL_TASK_REMINDERS = "task_reminders"
private const val NOTIFICATION_ID_BASE = 4000
private const val ACTION_OPEN_TASKS_FROM_REMINDER = "de.letheapp.nocturn.calendar.ACTION_TASK_REMINDER_OPEN_TASKS"

/**
 * Zeigt die Erinnerung einer Aufgabe, geplant über [TaskReminderScheduler] — 1:1 das Muster von
 * [AppointmentReminderReceiver], nur ohne Maps-Aktion (Aufgaben haben keine Adresse) und mit Sprung
 * in den Aufgaben-Tab statt die Kalender-Monatsansicht.
 */
@AndroidEntryPoint
class TaskReminderReceiver : BroadcastReceiver() {

    @Inject lateinit var taskDao: TaskDao

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_TASK_REMINDER_ID, -1L)
        if (reminderId == -1L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reminder = taskDao.getTaskReminderById(reminderId) ?: return@launch
                val task = taskDao.getById(reminder.taskId) ?: return@launch
                if (task.completed) return@launch
                when (ReminderChannel.valueOf(reminder.channel)) {
                    ReminderChannel.EMAIL -> showEmailNotification(context, reminder, task)
                    ReminderChannel.NOTIFICATION -> showNotification(context, reminder, task)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showNotification(context: Context, reminder: TaskReminderEntity, task: TaskEntity) {
        val notificationManager = ensureChannel(context)
        val contentText = task.dueEpochMillis?.let { formatTime(it) } ?: "Aufgabe fällig"

        val contentIntent = PendingIntent.getActivity(
            context,
            reminder.id.toInt(),
            Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_TASKS_FROM_REMINDER
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_OPEN_TASKS, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_TASK_REMINDERS)
            .setContentTitle(task.title.ifBlank { "Aufgabe" })
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(NOTIFICATION_ID_BASE + reminder.id.toInt(), notification)
    }

    private fun showEmailNotification(context: Context, reminder: TaskReminderEntity, task: TaskEntity) {
        val recipient = reminder.emailAddress
        if (recipient.isNullOrBlank()) {
            showNotification(context, reminder, task)
            return
        }
        val notificationManager = ensureChannel(context)
        val timeText = task.dueEpochMillis?.let { formatTime(it) } ?: "Aufgabe fällig"

        val composeIntent = EmailReminderSender.buildTaskComposeIntent(context, task, recipient)
        val composePendingIntent = PendingIntent.getActivity(
            context,
            reminder.id.toInt(),
            composeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_TASK_REMINDERS)
            .setContentTitle(task.title.ifBlank { "Aufgabe" })
            .setContentText("$timeText · E-Mail an $recipient")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentIntent(composePendingIntent)
            .addAction(0, "E-Mail senden", composePendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(NOTIFICATION_ID_BASE + reminder.id.toInt(), notification)
    }

    private fun ensureChannel(context: Context): NotificationManager {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_TASK_REMINDERS, "Aufgaben-Erinnerungen", NotificationManager.IMPORTANCE_DEFAULT)
        )
        return notificationManager
    }

    private fun formatTime(epochMillis: Long): String {
        val time = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        return time.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
    }
}
