package tw.edu.irika.nttueclass.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskType
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
open class ExamReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val taskDao: TaskDao,
    private val dispatchers: DispatcherProvider
) {

    open fun canScheduleExactAlarms(): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return false
        return try {
            alarmManager.canScheduleExactAlarms()
        } catch (_: Exception) {
            false
        }
    }

    open fun cancelExamReminders(examId: String) {
        if (examId.isBlank()) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ExamReminderReceiver::class.java)
        for (offset in TaskItem.SUPPORTED_EXAM_REMINDER_OFFSETS) {
            val requestCode = getRequestCode(examId, offset)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        }
    }

    open suspend fun cancelAllExamRemindersFromDb() {
        val manualTasks = withContext(dispatchers.io) {
            taskDao.getManualTasksList()
        }
        manualTasks.forEach { entity ->
            cancelExamReminders(entity.id)
        }
    }

    open fun scheduleExamReminders(
        exam: TaskItem,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        cancelExamReminders(exam.id)

        if (!exam.isManual || exam.type != TaskType.EXAM || exam.isIgnored) return

        val offsets = exam.reminderOffsetsMinutes
            .filter { it > 0 }
            .distinct()
        if (offsets.isEmpty()) return

        for (offset in offsets) {
            val triggerMillis = calculateTriggerMillis(exam, offset) ?: continue
            if (triggerMillis > nowMillis) {
                scheduleSingleReminder(exam.id, offset, triggerMillis)
            }
        }
    }

    open suspend fun syncScheduleFromDb(nowMillis: Long = System.currentTimeMillis()) {
        val manualExams = withContext(dispatchers.io) {
            taskDao.getManualTasksList().map { it.toDomain() }
        }
        manualExams.forEach { exam ->
            scheduleExamReminders(exam, nowMillis)
        }
    }

    private fun scheduleSingleReminder(
        examId: String,
        offsetMinutes: Int,
        triggerAtMillis: Long
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ExamReminderReceiver::class.java).apply {
            putExtra(ExamReminderReceiver.EXTRA_EXAM_ID, examId)
            putExtra(ExamReminderReceiver.EXTRA_OFFSET_MINUTES, offsetMinutes)
        }

        val requestCode = getRequestCode(examId, offsetMinutes)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            try {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } catch (_: SecurityException) {
            }
        }
    }

    companion object {
        private val DEFAULT_EXAM_START_TIME: LocalTime = LocalTime.of(9, 0)

        fun getRequestCode(examId: String, offsetMinutes: Int): Int =
            200_000 + ("${examId}_$offsetMinutes".hashCode() and 0x7FFF)

        fun calculateTriggerMillis(
            exam: TaskItem,
            offsetMinutes: Int,
            zoneId: ZoneId = ZoneId.systemDefault(),
            defaultYear: Int = LocalDate.now(zoneId).year
        ): Long? {
            if (offsetMinutes <= 0) return null
            val baseDate = TaskItem.parseDueDate(
                dueDateTimeStr = exam.dueDateTime,
                defaultYear = defaultYear,
                today = LocalDate.now(zoneId)
            ) ?: return null

            val startLocalTime = parseLocalTimeOrNull(exam.startTime) ?: run {
                val parsedDateTime = TaskItem.parseDueDateTime(exam.dueDateTime, defaultYear)
                if (parsedDateTime != null && (parsedDateTime.hour != 0 || parsedDateTime.minute != 0)) {
                    parsedDateTime.toLocalTime()
                } else {
                    DEFAULT_EXAM_START_TIME
                }
            }

            val examStartZoned = baseDate.atTime(startLocalTime).atZone(zoneId)
            return examStartZoned.minusMinutes(offsetMinutes.toLong()).toInstant().toEpochMilli()
        }

        private fun parseLocalTimeOrNull(raw: String): LocalTime? {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return null
            val parts = trimmed.split(":")
            if (parts.size < 2) return null
            val hour = parts[0].toIntOrNull() ?: return null
            val minute = parts[1].toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return null
            return LocalTime.of(hour, minute)
        }
    }
}
