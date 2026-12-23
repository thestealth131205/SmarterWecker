package de.letheapp.nocturn.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY hour, minute")
    fun observeAll(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun getById(id: Long): AlarmEntity?

    /** Der automatisch verwaltete "Nächste Schicht"-Alarm, siehe [de.letheapp.nocturn.calendar.ShiftWakeupAlarmSyncer]. */
    @Query("SELECT * FROM alarms WHERE autoShiftWakeupEpochDay IS NOT NULL LIMIT 1")
    suspend fun getAutoShiftWakeupAlarm(): AlarmEntity?

    @Insert
    suspend fun insert(alarm: AlarmEntity): Long

    @Update
    suspend fun update(alarm: AlarmEntity)

    @Delete
    suspend fun delete(alarm: AlarmEntity)
}

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs ORDER BY name")
    fun observeAll(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs ORDER BY name")
    suspend fun getAllOnce(): List<JobEntity>

    @Query("SELECT * FROM jobs WHERE id = :id")
    fun observeById(id: Long): Flow<JobEntity?>

    @Query("SELECT * FROM jobs WHERE id = :id")
    suspend fun getById(id: Long): JobEntity?

    @Insert
    suspend fun insert(job: JobEntity): Long

    @Update
    suspend fun update(job: JobEntity)

    @Delete
    suspend fun delete(job: JobEntity)
}

@Dao
interface LessonDao {
    @Query("SELECT * FROM lessons WHERE jobId = :jobId ORDER BY weekday, startHour, startMinute")
    fun observeForJob(jobId: Long): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons WHERE jobId = :jobId ORDER BY weekday, startHour, startMinute")
    suspend fun getAllForJob(jobId: Long): List<LessonEntity>

    /** Für den Nextcloud-Schedule-Sync: alle Stunden über alle Jobs hinweg, siehe [JobDao.getAllOnce]. */
    @Query("SELECT * FROM lessons")
    suspend fun getAllOnce(): List<LessonEntity>

    @Query("SELECT * FROM lessons WHERE id = :id")
    suspend fun getById(id: Long): LessonEntity?

    @Query("SELECT * FROM lessons WHERE jobId = :jobId AND weekday = :weekday ORDER BY startHour, startMinute")
    suspend fun getForJobAndWeekday(jobId: Long, weekday: Int): List<LessonEntity>

    @Query(
        "SELECT * FROM lessons WHERE jobId = :jobId AND weekday = :weekday ORDER BY startHour, startMinute LIMIT 1"
    )
    suspend fun getFirstForJobAndWeekday(jobId: Long, weekday: Int): LessonEntity?

    @Insert
    suspend fun insert(lesson: LessonEntity): Long

    @Update
    suspend fun update(lesson: LessonEntity)

    @Delete
    suspend fun delete(lesson: LessonEntity)
}

@Dao
interface ShiftDao {
    @Query("SELECT * FROM shifts WHERE jobId = :jobId ORDER BY startHour, startMinute")
    fun observeForJob(jobId: Long): Flow<List<ShiftEntity>>

    @Query("SELECT * FROM shifts")
    fun observeAll(): Flow<List<ShiftEntity>>

    @Query("SELECT * FROM shifts")
    suspend fun getAllOnce(): List<ShiftEntity>

    @Query("SELECT * FROM shifts WHERE id = :id")
    suspend fun getById(id: Long): ShiftEntity?

    /** Schichten mit gesetzter automatischer Weck-Uhrzeit, siehe [ShiftEntity.latestWakeupHour]. */
    @Query("SELECT * FROM shifts WHERE latestWakeupHour IS NOT NULL")
    suspend fun getAllWithWakeupConfigured(): List<ShiftEntity>

    @Insert
    suspend fun insert(shift: ShiftEntity): Long

    @Update
    suspend fun update(shift: ShiftEntity)

    @Delete
    suspend fun delete(shift: ShiftEntity)
}

@Dao
interface RotationDao {
    @Query("SELECT * FROM rotations WHERE jobId = :jobId ORDER BY name")
    fun observeForJob(jobId: Long): Flow<List<RotationEntity>>

    @Query("SELECT * FROM rotations ORDER BY name")
    fun observeAll(): Flow<List<RotationEntity>>

    @Query("SELECT * FROM rotations ORDER BY name")
    suspend fun getAllOnce(): List<RotationEntity>

    @Query("SELECT * FROM rotations WHERE id = :id")
    suspend fun getById(id: Long): RotationEntity?

    @Insert
    suspend fun insert(rotation: RotationEntity): Long

    @Update
    suspend fun update(rotation: RotationEntity)

    @Delete
    suspend fun delete(rotation: RotationEntity)

    @Query("SELECT * FROM rotation_days WHERE rotationId = :rotationId ORDER BY dayIndex")
    fun observeDays(rotationId: Long): Flow<List<RotationDayEntity>>

    @Query("SELECT * FROM rotation_days WHERE rotationId = :rotationId ORDER BY dayIndex")
    suspend fun getDaysOnce(rotationId: Long): List<RotationDayEntity>

    @Query("DELETE FROM rotation_days WHERE rotationId = :rotationId")
    suspend fun deleteDays(rotationId: Long)

    @Insert
    suspend fun insertDays(days: List<RotationDayEntity>)
}

@Dao
interface CalendarEntryDao {
    @Query("SELECT * FROM calendar_entries WHERE id = :id")
    suspend fun getById(id: Long): CalendarEntryEntity?

    @Insert
    suspend fun insert(entry: CalendarEntryEntity): Long

    @Update
    suspend fun update(entry: CalendarEntryEntity)

    @Delete
    suspend fun delete(entry: CalendarEntryEntity)

    @Query("DELETE FROM calendar_entries WHERE rotationId = :rotationId")
    suspend fun deleteForRotation(rotationId: Long)

    /** Für den Bearbeiten-Modus der Monatsansicht (Tag(e) lang gedrückt halten → löschen). */
    @Query("DELETE FROM calendar_entries WHERE dateEpochDay = :epochDay")
    suspend fun deleteForDate(epochDay: Long)

    @Query(
        "DELETE FROM calendar_entries WHERE rotationId = :rotationId " +
            "AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay"
    )
    suspend fun deleteForRotationInRange(rotationId: Long, fromEpochDay: Long, toEpochDay: Long)

    @Insert
    suspend fun insertAll(entries: List<CalendarEntryEntity>)

    /**
     * Alle Einträge einer Rotation an einem Tag — an einem Tag können mehrere Zeilen
     * existieren, wenn an diesem Tag laut Muster mehrere Schichten gleichzeitig gelten
     * (siehe [de.letheapp.nocturn.calendar.RotationEditorViewModel]).
     */
    @Query("SELECT * FROM calendar_entries WHERE dateEpochDay = :epochDay AND rotationId = :rotationId")
    suspend fun getForDate(epochDay: Long, rotationId: Long): List<CalendarEntryEntity>

    @Query("SELECT * FROM calendar_entries WHERE dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay")
    fun observeRange(fromEpochDay: Long, toEpochDay: Long): Flow<List<CalendarEntryEntity>>

    /**
     * Nächste Einträge mit tatsächlicher Schicht ab [fromEpochDay] (chronologisch), begrenzt auf
     * eine großzügige Obergrenze statt eines einzelnen Treffers — an einem Tag können mehrere
     * Zeilen (mehrere gleichzeitige Schichten) existieren, der Aufrufer wählt daraus die mit dem
     * frühesten Schichtbeginn (siehe [de.letheapp.nocturn.data.repository.CalendarRepository.getNextCalendarEntryWithShift]).
     */
    @Query(
        "SELECT * FROM calendar_entries WHERE rotationId = :rotationId AND dateEpochDay >= :fromEpochDay " +
            "AND shiftId IS NOT NULL ORDER BY dateEpochDay LIMIT 60"
    )
    suspend fun getNextWithShift(rotationId: Long, fromEpochDay: Long): List<CalendarEntryEntity>

    /** Alle tatsächlich besetzten Schicht-Tage (keine freien Tage) im Sync-Fenster, für den Nextcloud-Export. */
    @Query(
        "SELECT * FROM calendar_entries WHERE dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay " +
            "AND shiftId IS NOT NULL"
    )
    suspend fun getRangeWithShiftOnce(fromEpochDay: Long, toEpochDay: Long): List<CalendarEntryEntity>

    /** Nächste Vorkommen einer der [shiftIds] ab [fromEpochDay], für [de.letheapp.nocturn.calendar.ShiftWakeupAlarmSyncer]. */
    @Query(
        "SELECT * FROM calendar_entries WHERE shiftId IN (:shiftIds) AND dateEpochDay >= :fromEpochDay " +
            "ORDER BY dateEpochDay LIMIT 50"
    )
    suspend fun getUpcomingForShiftIds(shiftIds: List<Long>, fromEpochDay: Long): List<CalendarEntryEntity>
}

@Dao
interface AppointmentDao {
    @Query(
        "SELECT * FROM appointments WHERE startEpochDay <= :toEpochDay AND endEpochDay >= :fromEpochDay " +
            "ORDER BY startEpochMillis"
    )
    fun observeRange(fromEpochDay: Long, toEpochDay: Long): Flow<List<AppointmentEntity>>

    @Query("SELECT * FROM appointments WHERE id = :id")
    suspend fun getById(id: Long): AppointmentEntity?

    @Query("SELECT * FROM appointments WHERE dirty = 1")
    suspend fun getDirty(): List<AppointmentEntity>

    /** Alle Termine, die einen Tag überdecken — für den Bearbeiten-Modus der Monatsansicht. */
    @Query("SELECT * FROM appointments WHERE startEpochDay <= :epochDay AND endEpochDay >= :epochDay")
    suspend fun getForDate(epochDay: Long): List<AppointmentEntity>

    @Insert
    suspend fun insert(appointment: AppointmentEntity): Long

    @Update
    suspend fun update(appointment: AppointmentEntity)

    @Query("SELECT * FROM appointment_attachments WHERE appointmentId = :appointmentId")
    fun observeAttachments(appointmentId: Long): Flow<List<AppointmentAttachmentEntity>>

    /** Für die Tagesansicht: Anhänge aller Termine auf einmal statt einer Einzelabfrage pro Termin. */
    @Query("SELECT * FROM appointment_attachments")
    fun observeAllAttachments(): Flow<List<AppointmentAttachmentEntity>>

    /** Einmalig statt reaktiv, zum Zurücksetzen/Neuanlegen der Anhänge beim Termin-Bearbeiten. */
    @Query("SELECT * FROM appointment_attachments WHERE appointmentId = :appointmentId")
    suspend fun getAttachmentsOnce(appointmentId: Long): List<AppointmentAttachmentEntity>

    @Insert
    suspend fun insertAttachment(attachment: AppointmentAttachmentEntity): Long

    @Delete
    suspend fun deleteAttachment(attachment: AppointmentAttachmentEntity)

    /** Für den Nextcloud-Pull: Anhänge aus einer neu gelesenen ICS-ATTACH-Liste ersetzen statt anzuhäufen. */
    @Query("DELETE FROM appointment_attachments WHERE appointmentId = :appointmentId")
    suspend fun deleteAllAttachmentsForAppointment(appointmentId: Long)

    @Query("SELECT * FROM appointment_reminders WHERE appointmentId = :appointmentId")
    fun observeReminders(appointmentId: Long): Flow<List<AppointmentReminderEntity>>

    @Query("SELECT * FROM appointment_reminders WHERE appointmentId = :appointmentId")
    suspend fun getRemindersForAppointment(appointmentId: Long): List<AppointmentReminderEntity>

    @Query("SELECT * FROM appointment_reminders")
    suspend fun getAllReminders(): List<AppointmentReminderEntity>

    @Query("SELECT * FROM appointment_reminders WHERE id = :id")
    suspend fun getReminderById(id: Long): AppointmentReminderEntity?

    @Insert
    suspend fun insertReminder(reminder: AppointmentReminderEntity): Long

    @Delete
    suspend fun deleteReminder(reminder: AppointmentReminderEntity)

    /** Für den Nextcloud-Pull: Erinnerungen aus gelesenen ICS-VALARM-Blöcken ersetzen statt anzuhäufen. */
    @Query("DELETE FROM appointment_reminders WHERE appointmentId = :appointmentId")
    suspend fun deleteAllRemindersForAppointment(appointmentId: Long)

    @Delete
    suspend fun delete(appointment: AppointmentEntity)

    /**
     * Für die "Erinnerungen"-Sektion der Tagesansicht: alle Erinnerungen, deren Auslöse-
     * Zeitpunkt (Termin-Beginn minus Vorlaufzeit) in den gegebenen Tag fällt — unabhängig
     * davon, an welchem Tag der zugehörige Termin selbst liegt.
     */
    @Query(
        """
        SELECT r.id as reminderId, r.appointmentId as appointmentId, a.title as appointmentTitle,
               a.colorArgb as appointmentColorArgb, r.minutesBefore as minutesBefore, r.channel as channel,
               (a.startEpochMillis - r.minutesBefore * 60000) as triggerEpochMillis
        FROM appointment_reminders r
        JOIN appointments a ON a.id = r.appointmentId
        WHERE (a.startEpochMillis - r.minutesBefore * 60000) >= :dayStartMillis
            AND (a.startEpochMillis - r.minutesBefore * 60000) < :dayEndMillis
        ORDER BY triggerEpochMillis
        """
    )
    fun observeRemindersTriggeringInRange(dayStartMillis: Long, dayEndMillis: Long): Flow<List<ReminderAgendaRow>>
}

/** Projektion für [AppointmentDao.observeRemindersTriggeringInRange]. */
data class ReminderAgendaRow(
    val reminderId: Long,
    val appointmentId: Long,
    val appointmentTitle: String,
    val appointmentColorArgb: Int,
    val minutesBefore: Int,
    val channel: String,
    val triggerEpochMillis: Long
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE dueEpochDay BETWEEN :fromEpochDay AND :toEpochDay ORDER BY completed, dueEpochMillis")
    fun observeRange(fromEpochDay: Long, toEpochDay: Long): Flow<List<TaskEntity>>

    /** Für den eigenständigen Aufgaben-Tab: alle Aufgaben, unabhängig vom Fälligkeitstag. */
    @Query("SELECT * FROM tasks ORDER BY completed, priority DESC, dueEpochDay, dueEpochMillis")
    fun observeAll(): Flow<List<TaskEntity>>

    /** Für den Nextcloud-Schedule-Sync: alle Aufgaben, unabhängig vom Fälligkeitstag. */
    @Query("SELECT * FROM tasks")
    suspend fun getAllOnce(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): TaskEntity?

    /** Für den Bearbeiten-Modus der Monatsansicht (Tag(e) lang gedrückt halten → löschen). */
    @Query("DELETE FROM tasks WHERE dueEpochDay = :epochDay")
    suspend fun deleteForDate(epochDay: Long)

    /** Für die automatische Erledigung beim regulären Beenden eines Weckers, siehe [TaskEntity.linkedAlarmId]. */
    @Query("SELECT * FROM tasks WHERE linkedAlarmId = :alarmId")
    suspend fun getByLinkedAlarmId(alarmId: Long): List<TaskEntity>

    /** Entfernt die Verknüpfung (nicht die Aufgabe selbst), wenn der verknüpfte Wecker gelöscht wird. */
    @Query("UPDATE tasks SET linkedAlarmId = NULL WHERE linkedAlarmId = :alarmId")
    suspend fun clearLinkedAlarmId(alarmId: Long)

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Delete
    suspend fun delete(task: TaskEntity)

    // Unteraufgaben (Subtasks) — siehe PLAN_KALENDER_AUSBAU.md Teil B

    @Query("SELECT * FROM subtasks WHERE taskId = :taskId ORDER BY sortOrder")
    fun observeSubtasks(taskId: Long): Flow<List<SubtaskEntity>>

    @Query("SELECT * FROM subtasks WHERE taskId = :taskId ORDER BY sortOrder")
    suspend fun getSubtasksOnce(taskId: Long): List<SubtaskEntity>

    /** Für den Nextcloud-Schedule-Sync: alle Unteraufgaben, unabhängig von der übergeordneten Aufgabe. */
    @Query("SELECT * FROM subtasks")
    suspend fun getAllSubtasksOnce(): List<SubtaskEntity>

    /** Fortschritts-Badge ("2/5") in der Aufgaben-Tab-Übersicht, ohne pro Zeile einen eigenen Flow zu öffnen. */
    @Query(
        """
        SELECT taskId, COUNT(*) as total, SUM(CASE WHEN completed THEN 1 ELSE 0 END) as completedCount
        FROM subtasks
        GROUP BY taskId
        """
    )
    fun observeSubtaskCounts(): Flow<List<SubtaskCountRow>>

    @Insert
    suspend fun insertSubtask(subtask: SubtaskEntity): Long

    @Update
    suspend fun updateSubtask(subtask: SubtaskEntity)

    @Delete
    suspend fun deleteSubtask(subtask: SubtaskEntity)

    // Mehrfach-Erinnerungen — 1:1 das Muster von AppointmentDaos Erinnerungs-Methoden

    @Query("SELECT * FROM task_reminders WHERE taskId = :taskId")
    fun observeTaskReminders(taskId: Long): Flow<List<TaskReminderEntity>>

    @Query("SELECT * FROM task_reminders WHERE taskId = :taskId")
    suspend fun getTaskRemindersOnce(taskId: Long): List<TaskReminderEntity>

    /** Für den `BootReceiver`: alle Erinnerungen, um ihre `AlarmManager`-Alarme nach einem Neustart neu zu planen. */
    @Query("SELECT * FROM task_reminders")
    suspend fun getAllTaskReminders(): List<TaskReminderEntity>

    @Query("SELECT * FROM task_reminders WHERE id = :id")
    suspend fun getTaskReminderById(id: Long): TaskReminderEntity?

    @Insert
    suspend fun insertTaskReminder(reminder: TaskReminderEntity): Long

    @Delete
    suspend fun deleteTaskReminder(reminder: TaskReminderEntity)
}

/** Projektion für [TaskDao.observeSubtaskCounts]. */
data class SubtaskCountRow(
    val taskId: Long,
    val total: Int,
    val completedCount: Int
)

@Dao
interface TaskListDao {
    @Query("SELECT * FROM task_lists ORDER BY sortOrder, name")
    fun observeAll(): Flow<List<TaskListEntity>>

    @Query("SELECT * FROM task_lists WHERE id = :id")
    suspend fun getById(id: Long): TaskListEntity?

    @Insert
    suspend fun insert(list: TaskListEntity): Long

    @Update
    suspend fun update(list: TaskListEntity)

    @Delete
    suspend fun delete(list: TaskListEntity)
}

@Dao
interface ManualShiftEntryDao {
    @Query("SELECT * FROM manual_shift_entries WHERE dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay")
    fun observeRange(fromEpochDay: Long, toEpochDay: Long): Flow<List<ManualShiftEntryEntity>>

    /** Für den Nextcloud-Sync (siehe [de.letheapp.nocturn.sync.NocturnScheduleSyncRepository]), einmalig statt reaktiv. */
    @Query("SELECT * FROM manual_shift_entries WHERE dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay")
    suspend fun getRangeOnce(fromEpochDay: Long, toEpochDay: Long): List<ManualShiftEntryEntity>

    @Query("SELECT * FROM manual_shift_entries WHERE id = :id")
    suspend fun getById(id: Long): ManualShiftEntryEntity?

    /** Nächste Vorkommen einer der [shiftIds] ab [fromEpochDay], für [de.letheapp.nocturn.calendar.ShiftWakeupAlarmSyncer]. */
    @Query(
        "SELECT * FROM manual_shift_entries WHERE shiftId IN (:shiftIds) AND dateEpochDay >= :fromEpochDay " +
            "ORDER BY dateEpochDay LIMIT 50"
    )
    suspend fun getUpcomingForShiftIds(shiftIds: List<Long>, fromEpochDay: Long): List<ManualShiftEntryEntity>

    @Insert
    suspend fun insert(entry: ManualShiftEntryEntity): Long

    @Update
    suspend fun update(entry: ManualShiftEntryEntity)

    @Delete
    suspend fun delete(entry: ManualShiftEntryEntity)

    /** Für den Bearbeiten-Modus der Monatsansicht (Tag(e) lang gedrückt halten → löschen). */
    @Query("DELETE FROM manual_shift_entries WHERE dateEpochDay = :epochDay")
    suspend fun deleteForDate(epochDay: Long)
}

@Dao
interface HolidaySettingsDao {
    @Query("SELECT * FROM holiday_settings LIMIT 1")
    fun observe(): Flow<HolidaySettingsEntity?>

    @Query("SELECT * FROM holiday_settings LIMIT 1")
    suspend fun getOnce(): HolidaySettingsEntity?

    @Insert
    suspend fun insert(entity: HolidaySettingsEntity): Long

    @Update
    suspend fun update(entity: HolidaySettingsEntity)
}

@Dao
interface HolidayDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(holidays: List<HolidayEntity>)

    @Query(
        "SELECT * FROM holidays WHERE subdivisionCode = :subdivisionCode " +
            "AND startEpochDay <= :toEpochDay AND endEpochDay >= :fromEpochDay"
    )
    fun observeRange(subdivisionCode: String, fromEpochDay: Long, toEpochDay: Long): Flow<List<HolidayEntity>>

    @Query(
        "SELECT COUNT(*) FROM holidays WHERE subdivisionCode = :subdivisionCode AND type = :type " +
            "AND startEpochDay <= :yearEndEpochDay AND endEpochDay >= :yearStartEpochDay"
    )
    suspend fun countForYear(subdivisionCode: String, type: String, yearStartEpochDay: Long, yearEndEpochDay: Long): Int
}

@Dao
interface CalDavAccountDao {
    @Query("SELECT * FROM caldav_accounts LIMIT 1")
    fun observeAccount(): Flow<CalDavAccountEntity?>

    @Query("SELECT * FROM caldav_accounts LIMIT 1")
    suspend fun getAccountOnce(): CalDavAccountEntity?

    @Query("SELECT * FROM caldav_accounts WHERE id = :id")
    suspend fun getById(id: Long): CalDavAccountEntity?

    @Insert
    suspend fun insert(account: CalDavAccountEntity): Long

    @Update
    suspend fun update(account: CalDavAccountEntity)

    @Delete
    suspend fun delete(account: CalDavAccountEntity)
}

@Dao
interface SyncedEventDao {
    @Query("SELECT * FROM synced_events WHERE accountId = :accountId AND localType = :localType")
    suspend fun getForAccountAndType(accountId: Long, localType: String): List<SyncedEventEntity>

    @Query("SELECT * FROM synced_events WHERE accountId = :accountId AND localType = :localType AND localKey = :localKey LIMIT 1")
    suspend fun getByLocalKey(accountId: Long, localType: String, localKey: String): SyncedEventEntity?

    @Insert
    suspend fun insert(entry: SyncedEventEntity): Long

    @Update
    suspend fun update(entry: SyncedEventEntity)

    @Delete
    suspend fun delete(entry: SyncedEventEntity)

    @Query("DELETE FROM synced_events WHERE accountId = :accountId")
    suspend fun deleteAllForAccount(accountId: Long)
}

@Dao
interface NocturnSyncMappingDao {
    @Query("SELECT * FROM nocturn_sync_mappings WHERE localType = :type")
    suspend fun getAllForType(type: String): List<NocturnSyncMappingEntity>

    @Query("SELECT * FROM nocturn_sync_mappings WHERE localType = :type AND localId = :localId LIMIT 1")
    suspend fun getByLocal(type: String, localId: Long): NocturnSyncMappingEntity?

    @Query("SELECT * FROM nocturn_sync_mappings WHERE remoteUid = :uid LIMIT 1")
    suspend fun getByRemoteUid(uid: String): NocturnSyncMappingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mapping: NocturnSyncMappingEntity)

    @Delete
    suspend fun delete(mapping: NocturnSyncMappingEntity)
}

@Dao
interface IoBrokerAccountDao {
    @Query("SELECT * FROM iobroker_accounts LIMIT 1")
    fun observeAccount(): Flow<IoBrokerAccountEntity?>

    @Query("SELECT * FROM iobroker_accounts LIMIT 1")
    suspend fun getAccountOnce(): IoBrokerAccountEntity?

    @Insert
    suspend fun insert(account: IoBrokerAccountEntity): Long

    @Update
    suspend fun update(account: IoBrokerAccountEntity)

    @Delete
    suspend fun delete(account: IoBrokerAccountEntity)
}

@Dao
interface WearVisibleSourceDao {
    @Query("SELECT * FROM wear_visible_sources")
    fun observeAll(): Flow<List<WearVisibleSourceEntity>>

    @Query("SELECT * FROM wear_visible_sources")
    suspend fun getAllOnce(): List<WearVisibleSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WearVisibleSourceEntity)

    @Query("DELETE FROM wear_visible_sources WHERE sourceType = :type AND sourceKey = :key")
    suspend fun delete(type: String, key: Long)
}

/** Projektion für [ImportedCalendarDao.observeVisibleEvents] — Event + Farbe seines Kalenders. */
data class ImportedEventRow(
    val title: String,
    val location: String,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val allDay: Boolean,
    val colorArgb: Int
)

@Dao
interface ImportedCalendarDao {
    @Query("SELECT * FROM imported_calendars ORDER BY importedAtEpochMillis")
    fun observeCalendars(): Flow<List<ImportedCalendarEntity>>

    @Insert
    suspend fun insertCalendar(calendar: ImportedCalendarEntity): Long

    @Insert
    suspend fun insertEvents(events: List<ImportedCalendarEventEntity>)

    @Query("UPDATE imported_calendars SET visible = :visible WHERE id = :id")
    suspend fun setVisible(id: Long, visible: Boolean)

    @Query("DELETE FROM imported_calendars WHERE id = :id")
    suspend fun deleteCalendar(id: Long)

    @Query(
        """
        SELECT e.title as title, e.location as location, e.startEpochMillis as startEpochMillis,
               e.endEpochMillis as endEpochMillis, e.allDay as allDay, c.colorArgb as colorArgb
        FROM imported_calendar_events e
        JOIN imported_calendars c ON c.id = e.calendarId
        WHERE c.visible = 1 AND e.startEpochMillis <= :toMillis AND e.endEpochMillis >= :fromMillis
        """
    )
    fun observeVisibleEvents(fromMillis: Long, toMillis: Long): Flow<List<ImportedEventRow>>
}
