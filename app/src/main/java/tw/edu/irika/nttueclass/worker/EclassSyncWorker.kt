package tw.edu.irika.nttueclass.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import tw.edu.irika.nttueclass.data.local.db.dao.AnnouncementDao
import tw.edu.irika.nttueclass.data.local.db.dao.NotifiedEventDao
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.db.entity.NotifiedEventEntity
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.repository.SessionExpiredException
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.repository.IDataSyncCoordinator
import tw.edu.irika.nttueclass.notification.ClassReminderPlanner
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.notification.QuietHoursEvaluator

@HiltWorker
class EclassSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val authSessionManager: IAuthSessionManager,
    private val dataSyncCoordinator: IDataSyncCoordinator,
    private val prefsRepository: AppPreferencesRepository,
    private val notifiedEventDao: NotifiedEventDao,
    private val announcementDao: AnnouncementDao,
    private val taskDao: TaskDao,
    private val notificationHelper: NotificationHelper,
    private val syncWorkScheduler: SyncWorkScheduler,
    private val classReminderScheduler: ClassReminderScheduler
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // 1. 前置判斷：未登入時立即取消定期同步並結束，避免背景耗電與錯誤通知
        if (!authSessionManager.isAuthenticated()) {
            syncWorkScheduler.cancelPeriodicSync()
            return Result.success()
        }

        val prefs = prefsRepository.getPreferences()
        val notifPrefs = prefs.notifications
        val nowMillis = System.currentTimeMillis()

        // 2. 執行背景資料同步
        val syncResult = dataSyncCoordinator.syncAllData()

        // 3. 失敗處置：區分認證失效與暫時性網路錯誤
        val failure = syncResult.exceptionOrNull()
        val summary = syncResult.getOrNull()
        val currentState = authSessionManager.sessionState.value
        val isAuthFailure = failure is SessionExpiredException ||
            summary?.authError != null ||
            currentState is SessionState.ReauthRequired ||
            currentState is SessionState.LockedOut ||
            !authSessionManager.isAuthenticated()

        if (isAuthFailure) {
            if (notifPrefs.authAlertEnabled &&
                !notifiedEventDao.exists(ClassReminderPlanner.AUTH_REAUTH_KEY)
            ) {
                notificationHelper.showAuthReauthNotification()
                notifiedEventDao.insert(
                    NotifiedEventEntity(
                        eventKey = ClassReminderPlanner.AUTH_REAUTH_KEY,
                        eventType = EVENT_TYPE_AUTH,
                        notifiedAtMillis = nowMillis
                    )
                )
            }
            // 認證失效時停止週期性背景輪詢，防止無止盡重試與鎖帳風險
            syncWorkScheduler.cancelPeriodicSync()
            classReminderScheduler.cancelAllReminders()
            return Result.success()
        }

        if (syncResult.isFailure) {
            // 暫時性網路錯誤：不發布任何舊快取通知，交由 WorkManager 退避重試
            return Result.retry()
        }

        // 4. 同步成功：清除舊登入失效標記並清理 30 天以上已通知紀錄
        notifiedEventDao.deleteByPrefix(ClassReminderPlanner.AUTH_REAUTH_KEY)
        notifiedEventDao.deleteOlderThan(nowMillis - THIRTY_DAYS_MILLIS)

        // 勿擾時段：資料庫已同步完成，僅抑制通知推播
        if (QuietHoursEvaluator.isQuietNow(notifPrefs)) {
            return Result.success()
        }

        // 5. 公告通知（去重 + 群組彙整）
        if (notifPrefs.announcementAlertEnabled) {
            val unreadAnnouncements = announcementDao.getAllAnnouncementsList()
                .map { it.toDomain() }
                .filter { it.isUnread && !it.isRead }

            val unnotified = unreadAnnouncements.filter { ann ->
                !notifiedEventDao.exists(ClassReminderPlanner.announcementKey(ann.id))
            }

            if (unnotified.isNotEmpty()) {
                if (notifPrefs.bundleAnnouncements && unnotified.size > 1) {
                    notificationHelper.showAnnouncementSummaryNotification(
                        count = unnotified.size,
                        latestTitle = unnotified.first().title
                    )
                } else {
                    unnotified.forEach { ann ->
                        notificationHelper.showAnnouncementNotification(ann)
                    }
                }

                notifiedEventDao.insertAll(
                    unnotified.map { ann ->
                        NotifiedEventEntity(
                            eventKey = ClassReminderPlanner.announcementKey(ann.id),
                            eventType = EVENT_TYPE_ANNOUNCEMENT,
                            notifiedAtMillis = nowMillis
                        )
                    }
                )
            }
        }

        // 6. 作業/測驗截止預警（依使用者啟用里程碑去重，涵蓋最後 1 小時並排除已逾期與已繳交）
        if (notifPrefs.taskAlertEnabled && notifPrefs.taskAlertMilestonesHours.isNotEmpty()) {
            val tasks = taskDao.getAllTasksList()
                .map { it.toDomain() }
                .filter { !it.isSubmitted }

            for (task in tasks) {
                val (remainingHours, status) = if (task.dueDateTime.isNotBlank()) {
                    TaskItem.calculateRemainingHoursAndStatus(task.dueDateTime, task.isSubmitted, nowMillis)
                } else {
                    Pair(task.remainingHours, task.status)
                }

                if (status == TaskStatus.OVERDUE || remainingHours < 0L) continue

                val milestone = ClassReminderPlanner.findTriggeredTaskMilestone(
                    remainingHours = remainingHours,
                    isSubmitted = task.isSubmitted,
                    enabledMilestones = notifPrefs.taskAlertMilestonesHours
                ) ?: continue

                val eventKey = ClassReminderPlanner.taskKey(task.id, milestone)
                if (!notifiedEventDao.exists(eventKey)) {
                    notificationHelper.showTaskAlertNotification(
                        task = task.copy(remainingHours = remainingHours, status = status),
                        milestoneHours = milestone
                    )
                    notifiedEventDao.insert(
                        NotifiedEventEntity(
                            eventKey = eventKey,
                            eventType = EVENT_TYPE_TASK,
                            notifiedAtMillis = nowMillis
                        )
                    )
                }
            }
        }

        return Result.success()
    }

    companion object {
        private const val EVENT_TYPE_AUTH = "AUTH"
        private const val EVENT_TYPE_ANNOUNCEMENT = "ANNOUNCEMENT"
        private const val EVENT_TYPE_TASK = "TASK"
        private const val THIRTY_DAYS_MILLIS = 30L * 24L * 60L * 60L * 1000L
    }
}
