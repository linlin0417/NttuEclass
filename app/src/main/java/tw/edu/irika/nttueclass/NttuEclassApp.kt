package tw.edu.irika.nttueclass

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.local.db.AppDatabase
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.repository.IDataSyncCoordinator
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import tw.edu.irika.nttueclass.notification.ExamReminderScheduler
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.worker.SyncWorkScheduler
import javax.inject.Inject

@HiltAndroidApp
class NttuEclassApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: Lazy<HiltWorkerFactory>
    @Inject lateinit var notificationHelper: Lazy<NotificationHelper>
    @Inject lateinit var authSessionManager: Lazy<IAuthSessionManager>
    @Inject lateinit var secureCredentialStorage: Lazy<SecureCredentialStorage>
    @Inject lateinit var syncWorkScheduler: Lazy<SyncWorkScheduler>
    @Inject lateinit var classReminderScheduler: Lazy<ClassReminderScheduler>
    @Inject lateinit var examReminderScheduler: Lazy<ExamReminderScheduler>
    @Inject lateinit var dataSyncCoordinator: Lazy<IDataSyncCoordinator>
    @Inject lateinit var appPreferencesRepository: Lazy<AppPreferencesRepository>
    @Inject lateinit var appDatabase: Lazy<AppDatabase>
    @Inject lateinit var dispatchers: DispatcherProvider

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory.get())
            .build()

    override fun onCreate() {
        super.onCreate()

        // Run all heavy initialization & warmup tasks in parallel off the Main Thread
        CoroutineScope(SupervisorJob() + dispatchers.io).launch {
            launch(dispatchers.io) {
                safeRun { notificationHelper.get().createNotificationChannels() }
            }
            launch(dispatchers.io) {
                safeRun { NttuHttpClient.cookieJar.initPersistence(this@NttuEclassApp) }
            }
            launch(dispatchers.io) {
                safeRun { appPreferencesRepository.get().getPreferences() }
            }
            launch(dispatchers.io) {
                safeRun { appDatabase.get().openHelper.readableDatabase }
            }

            val credsWarmup = launch(dispatchers.io) {
                safeRun { secureCredentialStorage.get().warmUp(dispatchers.io) }
            }
            credsWarmup.join()

            val sessionManager = authSessionManager.get()
            when (sessionManager.sessionState.value) {
                is SessionState.Authenticated -> {
                    safeRun {
                        val notifPrefs = appPreferencesRepository.get().getPreferences().notifications
                        syncWorkScheduler.get().schedulePeriodicSync(
                            intervalHours = notifPrefs.syncIntervalHours,
                            wifiOnly = notifPrefs.syncWifiOnly
                        )
                    }
                    safeRun { classReminderScheduler.get().syncScheduleFromDb() }
                }
                SessionState.LoggedOut -> {
                    safeRun { syncWorkScheduler.get().cancelPeriodicSync() }
                    safeRun { classReminderScheduler.get().cancelAllReminders() }
                    safeRun { notificationHelper.get().cancelAllNotifications() }
                    // Re-check logout state before clearing database to avoid racing an immediate login
                    if (sessionManager.sessionState.value === SessionState.LoggedOut) {
                        safeRun { dataSyncCoordinator.get().clearAllData(clearManualData = false) }
                    }
                }
                is SessionState.ReauthRequired, is SessionState.LockedOut -> {
                    // Retain offline cache and re-auth notification; pause periodic polling and alarms
                    safeRun { syncWorkScheduler.get().cancelPeriodicSync() }
                    safeRun { classReminderScheduler.get().cancelAllReminders() }
                }
                SessionState.Authenticating, is SessionState.Refreshing -> {
                    // Active login or refresh in progress
                }
            }
            // Local manual exam reminders remain active regardless of login status
            safeRun { examReminderScheduler.get().syncScheduleFromDb() }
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
