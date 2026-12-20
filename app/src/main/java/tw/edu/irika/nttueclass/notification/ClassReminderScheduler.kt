package tw.edu.irika.nttueclass.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.model.StandardPeriods
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
open class ClassReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val timetableDao: TimetableDao,
    private val authSessionManager: IAuthSessionManager,
    private val prefsRepository: AppPreferencesRepository,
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

    open fun cancelSlotReminder(dayOfWeek: Int, periodNumber: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ClassReminderReceiver::class.java)
        val requestCode = getRequestCode(dayOfWeek, periodNumber)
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

    open fun cancelSlotReminder(slot: TimetableSlot) {
        cancelSlotReminder(slot.dayOfWeek, slot.periodNumber)
    }

    open fun cancelAllReminders() {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ClassReminderReceiver::class.java)
        for (day in 1..7) {
            for (period in 1..14) {
                val requestCode = getRequestCode(day, period)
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
    }

    open suspend fun rescheduleAll(slots: List<TimetableSlot>) {
        // 一律先清除所有既有鬧鐘，避免退選或調課後仍持續響鈴
        cancelAllReminders()

        if (!authSessionManager.isAuthenticated()) return

        val notifPrefs = prefsRepository.getPreferences().notifications
        if (!notifPrefs.classReminderEnabled) return

        val leadMinutes = notifPrefs.classReminderLeadMinutes.toLong()
        val selectedSlots = ClassReminderPlanner.selectSlotsForReminder(
            slots = slots,
            consecutiveFirstOnly = notifPrefs.consecutiveClassesFirstOnly
        )

        val now = ZonedDateTime.now()
        selectedSlots.forEach { slot ->
            val triggerMillis = calculateNextTriggerMillis(
                dayOfWeek = slot.dayOfWeek,
                periodNumber = slot.periodNumber,
                advanceMinutes = leadMinutes,
                now = now
            )
            scheduleSlotReminder(slot, leadMinutes, triggerMillis)
        }
    }

    open suspend fun syncScheduleFromDb() {
        val slots = withContext(dispatchers.io) {
            timetableDao.getAllSlotsList().map { it.toDomain() }
        }
        rescheduleAll(slots)
    }

    /**
     * 排程剛響鈴完之節次的下週同一時間提醒（加 2 分鐘緩衝防止系統時鐘誤差造成重複觸發）。
     */
    open fun scheduleSlotNextWeek(slot: TimetableSlot, leadMinutes: Long) {
        if (slot.courseName.isBlank() || slot.dayOfWeek !in 1..7 || slot.periodNumber !in 1..14) {
            return
        }
        val bufferedNow = ZonedDateTime.now().plusMinutes(2)
        val triggerMillis = calculateNextTriggerMillis(
            dayOfWeek = slot.dayOfWeek,
            periodNumber = slot.periodNumber,
            advanceMinutes = leadMinutes,
            now = bufferedNow
        )
        scheduleSlotReminder(slot, leadMinutes, triggerMillis)
    }

    private fun scheduleSlotReminder(
        slot: TimetableSlot,
        leadMinutes: Long,
        triggerAtMillis: Long
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val period = StandardPeriods.getByPeriodNumber(slot.periodNumber)
        val startTime = period?.startTime ?: "08:10"

        val intent = Intent(context, ClassReminderReceiver::class.java).apply {
            putExtra(ClassReminderReceiver.EXTRA_COURSE_ID, slot.courseId)
            putExtra(ClassReminderReceiver.EXTRA_COURSE_NAME, slot.courseName)
            putExtra(ClassReminderReceiver.EXTRA_CLASSROOM, slot.classroom)
            putExtra(ClassReminderReceiver.EXTRA_START_TIME, startTime)
            putExtra(ClassReminderReceiver.EXTRA_INSTRUCTOR, slot.instructor)
            putExtra(ClassReminderReceiver.EXTRA_DAY_OF_WEEK, slot.dayOfWeek)
            putExtra(ClassReminderReceiver.EXTRA_PERIOD_NUMBER, slot.periodNumber)
            putExtra(ClassReminderReceiver.EXTRA_LEAD_MINUTES, leadMinutes.toInt())
        }

        val requestCode = getRequestCode(slot.dayOfWeek, slot.periodNumber)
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
        /**
         * 計算唯一的 Alarm requestCode，消除碰撞覆蓋風險
         * 格式：(dayOfWeek * 100) + periodNumber，例如週一第1節為 101，週日第14節為 714
         */
        fun getRequestCode(dayOfWeek: Int, periodNumber: Int): Int =
            (dayOfWeek * 100) + periodNumber

        /**
         * 計算下一次響鈴的毫秒時間戳 (課前 advanceMinutes 分鐘)
         */
        fun calculateNextTriggerMillis(
            dayOfWeek: Int,
            periodNumber: Int,
            advanceMinutes: Long = 15,
            now: ZonedDateTime = ZonedDateTime.now()
        ): Long {
            val period = StandardPeriods.getByPeriodNumber(periodNumber)
            val startTimeStr = period?.startTime ?: "08:10"
            val parts = startTimeStr.split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: 8
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: 10
            val targetDayOfWeek = DayOfWeek.of(dayOfWeek.coerceIn(1, 7))

            var targetTime = now
                .with(TemporalAdjusters.nextOrSame(targetDayOfWeek))
                .withHour(hour)
                .withMinute(minute)
                .withSecond(0)
                .withNano(0)
                .minusMinutes(advanceMinutes)

            if (!targetTime.isAfter(now)) {
                targetTime = targetTime.plusWeeks(1)
            }

            return targetTime.toInstant().toEpochMilli()
        }
    }
}
