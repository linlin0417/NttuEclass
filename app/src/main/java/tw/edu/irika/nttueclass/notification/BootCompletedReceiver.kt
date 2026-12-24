package tw.edu.irika.nttueclass.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import javax.inject.Inject

@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject lateinit var authSessionManager: IAuthSessionManager
    @Inject lateinit var classReminderScheduler: ClassReminderScheduler
    @Inject lateinit var examReminderScheduler: ExamReminderScheduler
    @Inject lateinit var dispatchers: DispatcherProvider

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in SUPPORTED_ACTIONS) return

        val pendingResult = try { goAsync() } catch (_: Exception) { null }
        CoroutineScope(SupervisorJob() + dispatchers.io).launch {
            try {
                handleAction(action)
            } catch (_: Exception) {
                // 防禦性捕捉異常以確保 pendingResult 正常釋放
            } finally {
                try {
                    pendingResult?.finish()
                } catch (_: Exception) {
                }
            }
        }
    }

    internal suspend fun handleAction(action: String?) {
        if (action !in SUPPORTED_ACTIONS) return
        try {
            if (authSessionManager.isAuthenticated()) {
                classReminderScheduler.syncScheduleFromDb()
            } else {
                classReminderScheduler.cancelAllReminders()
            }
            if (::examReminderScheduler.isInitialized) {
                examReminderScheduler.syncScheduleFromDb()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 防禦性捕捉異常，避免 BroadcastReceiver 崩潰
        }
    }

    companion object {
        val SUPPORTED_ACTIONS: Set<String> = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
    }
}
