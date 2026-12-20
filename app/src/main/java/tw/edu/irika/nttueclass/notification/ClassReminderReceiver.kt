package tw.edu.irika.nttueclass.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.model.StandardPeriods
import javax.inject.Inject

@AndroidEntryPoint
class ClassReminderReceiver : BroadcastReceiver() {

    @Inject lateinit var timetableDao: TimetableDao
    @Inject lateinit var authSessionManager: IAuthSessionManager
    @Inject lateinit var prefsRepository: AppPreferencesRepository
    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var classReminderScheduler: ClassReminderScheduler
    @Inject lateinit var dispatchers: DispatcherProvider

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = try { goAsync() } catch (_: Exception) { null }
        CoroutineScope(SupervisorJob() + dispatchers.io).launch {
            try {
                handleReminder(intent)
            } catch (_: Exception) {
                // 防禦性捕捉以確保 pendingResult 正常結束
            } finally {
                try {
                    pendingResult?.finish()
                } catch (_: Exception) {
                }
            }
        }
    }

    internal suspend fun handleReminder(intent: Intent) {
        val dayOfWeek = intent.getIntExtra(EXTRA_DAY_OF_WEEK, -1)
        val periodNumber = intent.getIntExtra(EXTRA_PERIOD_NUMBER, -1)
        if (dayOfWeek !in 1..7 || periodNumber !in 1..14) return

        // 1. 嚴格檢查登入狀態
        if (!authSessionManager.isAuthenticated()) {
            classReminderScheduler.cancelAllReminders()
            return
        }

        // 2. 嚴格檢查課前提醒總開關
        val notifPrefs = prefsRepository.getPreferences().notifications
        if (!notifPrefs.classReminderEnabled) {
            classReminderScheduler.cancelAllReminders()
            return
        }

        // 3. 驗證課表欄位是否仍存在於資料庫（避免退選/調課後仍響鈴）
        val currentSlot = timetableDao.getAllSlotsList()
            .firstOrNull { it.dayOfWeek == dayOfWeek && it.periodNumber == periodNumber }
            ?.toDomain()
        if (currentSlot == null || currentSlot.courseName.isBlank()) {
            classReminderScheduler.cancelSlotReminder(dayOfWeek, periodNumber)
            return
        }

        // 4. 勿擾時段僅略過通知顯示，仍需繼續排程下週提醒鏈
        val leadMinutes = notifPrefs.classReminderLeadMinutes
        if (!QuietHoursEvaluator.isQuietNow(notifPrefs)) {
            val startTime = StandardPeriods.getByPeriodNumber(currentSlot.periodNumber)?.startTime ?: "08:10"
            notificationHelper.showClassReminderNotification(
                slot = currentSlot,
                startTime = startTime,
                leadMinutes = leadMinutes
            )
        }

        // 5. 維護下週同一節次的提醒鏈（採用最新資料庫課程資料與最新提前分鐘數）
        classReminderScheduler.scheduleSlotNextWeek(currentSlot, leadMinutes.toLong())
    }

    companion object {
        const val EXTRA_COURSE_ID = "extra_course_id"
        const val EXTRA_COURSE_NAME = "extra_course_name"
        const val EXTRA_CLASSROOM = "extra_classroom"
        const val EXTRA_START_TIME = "extra_start_time"
        const val EXTRA_INSTRUCTOR = "extra_instructor"
        const val EXTRA_DAY_OF_WEEK = "extra_day_of_week"
        const val EXTRA_PERIOD_NUMBER = "extra_period_number"
        const val EXTRA_LEAD_MINUTES = "extra_lead_minutes"
    }
}
