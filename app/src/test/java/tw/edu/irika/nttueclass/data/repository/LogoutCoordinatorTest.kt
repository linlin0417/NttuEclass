package tw.edu.irika.nttueclass.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.db.dao.NotifiedEventDao
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.repository.IDataSyncCoordinator
import tw.edu.irika.nttueclass.domain.repository.SyncSummary
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.testutil.FakeAuthManager
import tw.edu.irika.nttueclass.testutil.FakeContext
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import tw.edu.irika.nttueclass.worker.SyncWorkScheduler
import java.io.File
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.nio.file.Files

class LogoutCoordinatorTest {

    private fun buildCoordinator(
        recordedSteps: MutableList<String>,
        failingSteps: Set<String> = emptySet()
    ): LogoutCoordinator {
        fun recordAndMaybeThrow(step: String) {
            recordedSteps.add(step)
            if (step in failingSteps) {
                throw RuntimeException("Simulated failure at $step")
            }
        }

        val dispatchers = TestDispatcherProvider()
        val authSessionManager = object : IAuthSessionManager {
            private val _state = MutableStateFlow<SessionState>(SessionState.Authenticated("11411188"))
            override val sessionState: StateFlow<SessionState> = _state
            override fun isAuthenticated(): Boolean = _state.value is SessionState.Authenticated
            override fun currentStudentId(): String? = (_state.value as? SessionState.Authenticated)?.studentId
            override fun isAutoReloginCircuitBroken(): Boolean = false
            override fun tripAutoReloginCircuitBreaker() {}
            override fun resetAutoReloginCircuitBreaker() {}
            override fun onLoginSuccess(studentId: String) {
                _state.value = SessionState.Authenticated(studentId)
            }
            override fun onAuthenticating() {
                _state.value = SessionState.Authenticating
            }
            override fun onRefreshing(studentId: String) {
                _state.value = SessionState.Refreshing(studentId)
            }
            override fun onRefreshSucceeded(studentId: String) {
                _state.value = SessionState.Authenticated(studentId)
            }
            override fun onReauthRequired(studentId: String, reason: ReauthReason) {
                _state.value = SessionState.ReauthRequired(studentId, reason)
            }
            override fun onLockedOut(studentId: String?, unlockAtMillis: Long) {
                _state.value = SessionState.LockedOut(studentId, unlockAtMillis)
            }
            override fun onLoggedOut() {
                recordAndMaybeThrow("onLoggedOut")
                _state.value = SessionState.LoggedOut
            }
        }

        val dataSyncCoordinator = object : IDataSyncCoordinator {
            override fun cancelActiveSync() {
                recordAndMaybeThrow("cancelActiveSync")
            }

            override suspend fun syncAllData(): Result<SyncSummary> = Result.success(SyncSummary())

            override suspend fun clearAllData(clearManualData: Boolean) {
                recordAndMaybeThrow("clearAllData")
            }
        }

        val syncWorkScheduler = object : SyncWorkScheduler(
            context = sharedContext,
            prefsRepository = sharedPrefsRepo,
            authSessionManager = authSessionManager
        ) {
            override fun cancelPeriodicSync() {
                recordAndMaybeThrow("cancelPeriodicSync")
            }
        }

        val fakeTimetableDao = Proxy.newProxyInstance(
            TimetableDao::class.java.classLoader,
            arrayOf(TimetableDao::class.java),
            InvocationHandler { _, _, _ -> null }
        ) as TimetableDao

        val classReminderScheduler = object : ClassReminderScheduler(
            context = sharedContext,
            timetableDao = fakeTimetableDao,
            authSessionManager = authSessionManager,
            prefsRepository = sharedPrefsRepo,
            dispatchers = dispatchers
        ) {
            override fun cancelAllReminders() {
                recordAndMaybeThrow("cancelAllReminders")
            }
        }

        val notificationHelper = object : NotificationHelper(sharedContext) {
            override fun cancelAllNotifications() {
                recordAndMaybeThrow("cancelAllNotifications")
            }
        }

        val authManager = object : FakeAuthManager() {
            override fun logout() {
                recordAndMaybeThrow("authLogout")
            }
        }

        val notifiedEventDao = Proxy.newProxyInstance(
            NotifiedEventDao::class.java.classLoader,
            arrayOf(NotifiedEventDao::class.java),
            InvocationHandler { _, method, _ ->
                if (method.name == "deleteAll") {
                    recordAndMaybeThrow("deleteNotifiedEvents")
                }
                null
            }
        ) as NotifiedEventDao

        return LogoutCoordinator(
            dataSyncCoordinator = dataSyncCoordinator,
            syncWorkScheduler = syncWorkScheduler,
            classReminderScheduler = classReminderScheduler,
            notificationHelper = notificationHelper,
            authManager = authManager,
            notifiedEventDao = notifiedEventDao,
            authSessionManager = authSessionManager,
            dispatchers = dispatchers
        )
    }

    @Test
    fun logoutExecutesAllEightStepsInOrder() = runTest {
        val steps = mutableListOf<String>()
        val coordinator = buildCoordinator(steps)

        coordinator.logout()

        assertEquals(EXPECTED_ORDER, steps)
    }

    @Test
    fun logoutCompletesAllRemainingStepsWhenIntermediateStepsThrow() = runTest {
        val steps = mutableListOf<String>()
        val coordinator = buildCoordinator(
            recordedSteps = steps,
            failingSteps = setOf(
                "cancelActiveSync",
                "cancelPeriodicSync",
                "cancelAllReminders",
                "cancelAllNotifications",
                "authLogout",
                "clearAllData",
                "deleteNotifiedEvents"
            )
        )

        coordinator.logout()

        assertEquals(EXPECTED_ORDER, steps)
        assertTrue(steps.last() == "onLoggedOut")
    }

    companion object {
        private val EXPECTED_ORDER = listOf(
            "cancelActiveSync",
            "cancelPeriodicSync",
            "cancelAllReminders",
            "cancelAllNotifications",
            "authLogout",
            "clearAllData",
            "deleteNotifiedEvents",
            "onLoggedOut"
        )

        private val tempDir: File by lazy {
            Files.createTempDirectory("nttu-logout-test").toFile().apply { deleteOnExit() }
        }

        private val sharedContext = object : FakeContext() {
            override fun getFilesDir(): File = tempDir
            override fun getCacheDir(): File = tempDir
            override fun getExternalFilesDir(type: String?): File = tempDir
        }

        private val sharedPrefsRepo: AppPreferencesRepository by lazy {
            AppPreferencesRepository(
                context = sharedContext,
                dispatchers = object : DispatcherProvider {
                    override val io = Dispatchers.IO
                    override val default = Dispatchers.Default
                    override val main = Dispatchers.Main
                }
            )
        }
    }
}
