package tw.edu.irika.nttueclass.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.TaskType
import javax.inject.Inject

@AndroidEntryPoint
class ExamReminderReceiver : BroadcastReceiver() {

    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var prefsRepository: AppPreferencesRepository
    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var dispatchers: DispatcherProvider

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = try { goAsync() } catch (_: Exception) { null }
        CoroutineScope(SupervisorJob() + dispatchers.io).launch {
            try {
                handleReminder(intent)
            } catch (_: Exception) {
                // Defensive catch so pendingResult always finishes cleanly
            } finally {
                try {
                    pendingResult?.finish()
                } catch (_: Exception) {
                }
            }
        }
    }

    internal suspend fun handleReminder(intent: Intent) {
        val examId = intent.getStringExtra(EXTRA_EXAM_ID).orEmpty()
        val offsetMinutes = intent.getIntExtra(EXTRA_OFFSET_MINUTES, -1)
        if (examId.isBlank() || offsetMinutes <= 0) return

        val entity = taskDao.getById(examId) ?: return
        val exam = entity.toDomain()
        if (!exam.isManual || exam.type != TaskType.EXAM || exam.isIgnored) return
        if (offsetMinutes !in exam.reminderOffsetsMinutes) return

        val notifPrefs = prefsRepository.getPreferences().notifications
        if (QuietHoursEvaluator.isQuietNow(notifPrefs)) return

        notificationHelper.showExamReminderNotification(exam = exam, offsetMinutes = offsetMinutes)
    }

    companion object {
        const val EXTRA_EXAM_ID = "extra_exam_id"
        const val EXTRA_OFFSET_MINUTES = "extra_offset_minutes"
    }
}
