package tw.edu.irika.nttueclass

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.SessionState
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
    @Inject lateinit var secureCredentialStorage: SecureCredentialStorage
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

        // 2. 背景協程執行憑證快取預熱、Cookie 持久化初始化與登入狀態一致性對帳（不阻塞主執行緒）
        CoroutineScope(SupervisorJob() + dispatchers.io).launch {
            safeRun { secureCredentialStorage.warmUp(dispatchers.io) }
            safeRun { NttuHttpClient.cookieJar.initPersistence(this@NttuEclassApp) }

            when (authSessionManager.sessionState.value) {
                is SessionState.Authenticated -> {
                    safeRun {
                        val notifPrefs = appPreferencesRepository.getPreferences().notifications
                        syncWorkScheduler.schedulePeriodicSync(
                            intervalHours = notifPrefs.syncIntervalHours,
                            wifiOnly = notifPrefs.syncWifiOnly
                        )
                    }
                    safeRun { classReminderScheduler.syncScheduleFromDb() }
                }
                SessionState.LoggedOut -> {
                    safeRun { syncWorkScheduler.cancelPeriodicSync() }
                    safeRun { classReminderScheduler.cancelAllReminders() }
                    safeRun { notificationHelper.cancelAllNotifications() }
                    // 清除資料庫前再次確認仍為明確登出狀態，避免與啟動後立即觸發的登入競態
                    if (authSessionManager.sessionState.value === SessionState.LoggedOut) {
                        safeRun { dataSyncCoordinator.clearAllData() }
                    }
                }
                is SessionState.ReauthRequired, is SessionState.LockedOut -> {
                    // 保留離線資料快取與重新登入提醒通知，僅暫停週期性背景輪詢與課前鬧鐘
                    safeRun { syncWorkScheduler.cancelPeriodicSync() }
                    safeRun { classReminderScheduler.cancelAllReminders() }
                }
                SessionState.Authenticating, is SessionState.Refreshing -> {
                    // 正在登入或刷新 Session，避免干擾進行中的認證流程
                }
            }
        }
    }

    private inline fun safeRun(block: () -> Unit) {
        try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
        }
    }
}
