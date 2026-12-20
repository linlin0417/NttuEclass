package tw.edu.irika.nttueclass.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
open class SyncWorkScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val prefsRepository: AppPreferencesRepository,
    private val authSessionManager: IAuthSessionManager
) {

    /**
     * 排程 WorkManager 定期背景同步。
     * - intervalHours <= 0 時取消背景同步。
     * - 使用 ExistingPeriodicWorkPolicy.UPDATE 確保設定變更即時生效。
     */
    open fun schedulePeriodicSync(intervalHours: Int, wifiOnly: Boolean) {
        if (intervalHours <= 0) {
            cancelPeriodicSync()
            return
        }

        val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .setRequiresBatteryNotLow(true)
            .build()

        val syncRequest = PeriodicWorkRequestBuilder<EclassSyncWorker>(
            intervalHours.toLong(), TimeUnit.HOURS,
            15, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            syncRequest
        )
    }

    open suspend fun syncScheduleFromPrefs() {
        if (!authSessionManager.isAuthenticated()) {
            cancelPeriodicSync()
            return
        }
        val notifPrefs = prefsRepository.getPreferences().notifications
        schedulePeriodicSync(
            intervalHours = notifPrefs.syncIntervalHours,
            wifiOnly = notifPrefs.syncWifiOnly
        )
    }

    open fun cancelPeriodicSync() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    companion object {
        const val WORK_NAME = "nttu_eclass_periodic_sync"
    }
}
