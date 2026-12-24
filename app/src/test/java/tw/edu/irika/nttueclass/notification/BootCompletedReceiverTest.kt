package tw.edu.irika.nttueclass.notification

import android.content.Intent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.testutil.FakeContext
import java.io.File
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class BootCompletedReceiverTest {

    private class FakeAuthSessionManager(var authenticated: Boolean) : IAuthSessionManager {
        private val _state = MutableStateFlow<SessionState>(
            if (authenticated) SessionState.Authenticated("11411188") else SessionState.LoggedOut
        )
        override val sessionState: StateFlow<SessionState> = _state
        override fun isAuthenticated(): Boolean = authenticated
        override fun currentStudentId(): String? = if (authenticated) "11411188" else null
        override fun isAutoReloginCircuitBroken(): Boolean = false
        override fun tripAutoReloginCircuitBreaker() {}
        override fun resetAutoReloginCircuitBreaker() {}
        override fun onLoginSuccess(studentId: String) { authenticated = true }
        override fun onAuthenticating() {}
        override fun onRefreshing(studentId: String) {}
        override fun onRefreshSucceeded(studentId: String) {}
        override fun onReauthRequired(studentId: String, reason: ReauthReason) { authenticated = false }
        override fun onLockedOut(studentId: String?, unlockAtMillis: Long) { authenticated = false }
        override fun onLoggedOut() { authenticated = false }
    }

    private fun testDispatchers(dispatcher: CoroutineDispatcher) = object : DispatcherProvider {
        override val io = dispatcher
        override val default = dispatcher
        override val main = dispatcher
    }

    private class SpyScheduler(
        authSessionManager: IAuthSessionManager,
        dispatchers: DispatcherProvider,
        private val shouldThrowOnSync: Boolean = false
    ) : ClassReminderScheduler(
        context = sharedContext,
        timetableDao = Proxy.newProxyInstance(
            TimetableDao::class.java.classLoader,
            arrayOf(TimetableDao::class.java),
            InvocationHandler { _, _, _ -> null }
        ) as TimetableDao,
        authSessionManager = authSessionManager,
        prefsRepository = sharedPrefsRepo,
        dispatchers = dispatchers
    ) {
        var syncCalls = 0
        var cancelAllCalls = 0

        override suspend fun syncScheduleFromDb() {
            syncCalls++
            if (shouldThrowOnSync) throw RuntimeException("DB error")
        }

        override fun cancelAllReminders() {
            cancelAllCalls++
        }
    }

    private class SpyExamScheduler(
        dispatchers: DispatcherProvider
    ) : ExamReminderScheduler(
        context = sharedContext,
        taskDao = Proxy.newProxyInstance(
            TaskDao::class.java.classLoader,
            arrayOf(TaskDao::class.java),
            InvocationHandler { _, _, _ -> null }
        ) as TaskDao,
        dispatchers = dispatchers
    ) {
        var syncCalls = 0
        override suspend fun syncScheduleFromDb(nowMillis: Long) {
            syncCalls++
        }
    }

    private fun buildReceiver(
        authenticated: Boolean,
        dispatcher: CoroutineDispatcher,
        shouldThrowOnSync: Boolean = false
    ): Triple<BootCompletedReceiver, SpyScheduler, SpyExamScheduler> {
        val auth = FakeAuthSessionManager(authenticated)
        val dispatchers = testDispatchers(dispatcher)
        val spy = SpyScheduler(auth, dispatchers, shouldThrowOnSync)
        val examSpy = SpyExamScheduler(dispatchers)
        val receiver = BootCompletedReceiver().apply {
            authSessionManager = auth
            classReminderScheduler = spy
            examReminderScheduler = examSpy
            this.dispatchers = dispatchers
        }
        return Triple(receiver, spy, examSpy)
    }

    @Test
    fun authenticatedSupportedActionsSyncScheduleFromDb() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        for (action in listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )) {
            val (receiver, spy, examSpy) = buildReceiver(authenticated = true, dispatcher = dispatcher)
            receiver.handleAction(action)
            assertEquals("Expected sync for $action", 1, spy.syncCalls)
            assertEquals("Unexpected cancel for $action", 0, spy.cancelAllCalls)
            assertEquals("Expected exam sync for $action", 1, examSpy.syncCalls)
        }
    }

    @Test
    fun loggedOutSupportedActionCancelsClassRemindersButStillSyncsExamReminders() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val (receiver, spy, examSpy) = buildReceiver(authenticated = false, dispatcher = dispatcher)
        receiver.handleAction(Intent.ACTION_BOOT_COMPLETED)

        assertEquals(0, spy.syncCalls)
        assertEquals(1, spy.cancelAllCalls)
        assertEquals(1, examSpy.syncCalls)
    }

    @Test
    fun unsupportedActionIsIgnored() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val (receiver, spy, examSpy) = buildReceiver(authenticated = true, dispatcher = dispatcher)
        receiver.handleAction("android.intent.action.AIRPLANE_MODE")

        assertEquals(0, spy.syncCalls)
        assertEquals(0, spy.cancelAllCalls)
        assertEquals(0, examSpy.syncCalls)
    }

    @Test
    fun exceptionDuringSyncIsCaughtSafely() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val (receiver, spy, _) = buildReceiver(
            authenticated = true,
            dispatcher = dispatcher,
            shouldThrowOnSync = true
        )
        receiver.handleAction(Intent.ACTION_BOOT_COMPLETED)

        assertEquals(1, spy.syncCalls)
        assertEquals(0, spy.cancelAllCalls)
    }

    companion object {
        private val tempDir: File by lazy {
            Files.createTempDirectory("nttu-boot-receiver-test").toFile().apply { deleteOnExit() }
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
                    override val io = kotlinx.coroutines.Dispatchers.IO
                    override val default = kotlinx.coroutines.Dispatchers.Default
                    override val main = kotlinx.coroutines.Dispatchers.Main
                }
            )
        }
    }
}
