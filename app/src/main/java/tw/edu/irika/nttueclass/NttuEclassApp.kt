package tw.edu.irika.nttueclass

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.repository.IDataSyncCoordinator
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.worker.SyncWorkScheduler
import javax.inject.Inject

@HiltAndroidApp
class NttuEclassApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var authSessionManager: IAuthSessionManager
    @Inject lateinit var syncWorkScheduler: SyncWorkScheduler
    @Inject lateinit var classReminderScheduler: ClassReminderScheduler
    @Inject lateinit var dataSyncCoordinator: IDataSyncCoordinator
    @Inject lateinit var dispatchers: DispatcherProvider
    @Inject lateinit var appPreferencesRepository: AppPreferencesRepository

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        // 1. 初始化所有通知渠道（課前提醒、作業預警、課程公告、帳號狀態）
        notificationHelper.createNotificationChannels()

        // 2. 背景協程執行 Cookie 持久化初始化與登入狀態一致性對帳（不阻塞主執行緒）
        CoroutineScope(SupervisorJob() + dispatchers.io).launch {
            runCatching { NttuHttpClient.cookieJar.initPersistence(this@NttuEclassApp) }

            if (authSessionManager.isAuthenticated()) {
                runCatching {
                    val notifPrefs = appPreferencesRepository.getPreferences().notifications
                    syncWorkScheduler.schedulePeriodicSync(
                        intervalHours = notifPrefs.syncIntervalHours,
                        wifiOnly = notifPrefs.syncWifiOnly
                    )
                }
                runCatching { classReminderScheduler.syncScheduleFromDb() }
            } else {
                runCatching { syncWorkScheduler.cancelPeriodicSync() }
                runCatching { classReminderScheduler.cancelAllReminders() }
                runCatching { notificationHelper.cancelAllNotifications() }
                runCatching { dataSyncCoordinator.clearAllData() }
            }
        }
    }
}
