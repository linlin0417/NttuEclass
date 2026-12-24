package tw.edu.irika.nttueclass.data.repository

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.data.local.db.dao.NotifiedEventDao
import tw.edu.irika.nttueclass.data.remote.auth.AuthManager
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ILogoutCoordinator
import tw.edu.irika.nttueclass.domain.repository.IDataSyncCoordinator
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.worker.SyncWorkScheduler
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LogoutCoordinator @Inject constructor(
    private val dataSyncCoordinator: IDataSyncCoordinator,
    private val syncWorkScheduler: SyncWorkScheduler,
    private val classReminderScheduler: ClassReminderScheduler,
    private val notificationHelper: NotificationHelper,
    private val authManager: AuthManager,
    private val notifiedEventDao: NotifiedEventDao,
    private val authSessionManager: IAuthSessionManager,
    private val dispatchers: DispatcherProvider
) : ILogoutCoordinator {

    override suspend fun logout(clearManualData: Boolean) {
        withContext(NonCancellable + dispatchers.io) {
            runCatching { dataSyncCoordinator.cancelActiveSync() }
            runCatching { syncWorkScheduler.cancelPeriodicSync() }
            runCatching { classReminderScheduler.cancelAllReminders() }
            runCatching { notificationHelper.cancelAllNotifications() }
            runCatching { authManager.logout() }
            runCatching { dataSyncCoordinator.clearAllData(clearManualData = clearManualData) }
            runCatching { notifiedEventDao.deleteAll() }
            authSessionManager.onLoggedOut()
        }
    }
}
