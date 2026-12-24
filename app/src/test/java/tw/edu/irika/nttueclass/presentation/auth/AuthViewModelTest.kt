package tw.edu.irika.nttueclass.presentation.auth

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.data.remote.auth.AuthResult
import tw.edu.irika.nttueclass.domain.auth.ILogoutCoordinator
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.repository.SyncSummary
import tw.edu.irika.nttueclass.testutil.FakeAuthManager
import tw.edu.irika.nttueclass.testutil.FakeAuthSessionManager
import tw.edu.irika.nttueclass.testutil.FakeDataSyncCoordinator
import tw.edu.irika.nttueclass.testutil.FakeSecureCredentialStorage
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeStorage = FakeSecureCredentialStorage()
    private val fakeAuthManager = FakeAuthManager(fakeStorage = fakeStorage)
    private val fakeSessionManager = FakeAuthSessionManager()
    private val fakeSyncCoordinator = FakeDataSyncCoordinator()
    private var logoutCoordinatorCalls = 0
    private var syncScheduleCalls = 0

    private val fakeLogoutCoordinator = object : ILogoutCoordinator {
        override suspend fun logout(clearManualData: Boolean) {
            logoutCoordinatorCalls++
            fakeAuthManager.logout()
            fakeSyncCoordinator.clearAllData(clearManualData = clearManualData)
            fakeSessionManager.onLoggedOut()
        }
    }

    private fun createViewModel(): AuthViewModel {
        val dispatchers = TestDispatcherProvider(
            io = mainDispatcherRule.testDispatcher,
            default = mainDispatcherRule.testDispatcher,
            main = mainDispatcherRule.testDispatcher
        )
        return AuthViewModel(
            authManager = fakeAuthManager,
            authSessionManager = fakeSessionManager,
            logoutCoordinator = fakeLogoutCoordinator,
            dataSyncCoordinator = fakeSyncCoordinator,
            dispatchers = dispatchers,
            onSyncScheduleFromPrefs = { syncScheduleCalls++ }
        )
    }

    @Test
    fun testInitialUiStateNotLoggedIn() = runTest {
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertTrue(viewModel.uiState.value is AuthUiState.Success)
        val state = viewModel.uiState.value as AuthUiState.Success
        assertFalse(state.isLoggedIn)
        assertNull(state.studentId)
        assertFalse(state.isLockedOut)
        assertFalse(state.isLoggingIn)
        assertNull(state.loginErrorMessage)
        assertEquals(SessionState.LoggedOut, state.sessionState)

        job.cancel()
    }

    @Test
    fun testEmptyCredentialsSetsErrorImmediately() = runTest {
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.login("", "")
        var state = viewModel.uiState.value as AuthUiState.Success
        assertEquals("學號與密碼不能為空", state.loginErrorMessage)

        viewModel.clearErrorMessage()
        state = viewModel.uiState.value as AuthUiState.Success
        assertNull(state.loginErrorMessage)

        job.cancel()
    }

    @Test
    fun testSuccessfulLoginResetsBreakerSchedulesPeriodicSyncAndSyncsNow() = runTest {
        fakeAuthManager.loginResult = AuthResult.Success("11411188")
        fakeSessionManager.tripAutoReloginCircuitBreaker()
        assertTrue(fakeSessionManager.isAutoReloginCircuitBroken())

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        val events = mutableListOf<SyncUiEvent>()
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.syncEvents.collect { events.add(it) }
        }

        var successCallbackId: String? = null
        viewModel.login("11411188", "correct_pwd") { sId ->
            successCallbackId = sId
        }

        assertEquals("11411188", successCallbackId)
        assertFalse(fakeSessionManager.isAutoReloginCircuitBroken())
        assertEquals(1, syncScheduleCalls)
        assertEquals(1, fakeSyncCoordinator.syncCalls)
        assertTrue(events.any { it is SyncUiEvent.Success })

        val state = viewModel.uiState.value as AuthUiState.Success
        assertTrue(state.isLoggedIn)
        assertEquals("11411188", state.studentId)
        assertNull(state.loginErrorMessage)

        eventJob.cancel()
        job.cancel()
    }

    @Test
    fun testPartialSyncFailureEmitsPartialFailureEvent() = runTest {
        fakeSessionManager.onLoginSuccess("11411188")
        fakeSyncCoordinator.syncResult = Result.success(
            SyncSummary(
                succeeded = listOf("課表"),
                failed = mapOf("作業" to "timeout")
            )
        )
        val viewModel = createViewModel()
        val events = mutableListOf<SyncUiEvent>()
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.syncEvents.collect { events.add(it) }
        }

        viewModel.triggerSync(emitEvents = true)

        assertTrue(events.single() is SyncUiEvent.PartialFailure)
        assertTrue((events.single() as SyncUiEvent.PartialFailure).message.contains("作業"))

        eventJob.cancel()
    }

    @Test
    fun testInvalidCredentialsSetsErrorMessage() = runTest {
        fakeAuthManager.loginResult = AuthResult.InvalidCredentials(remainingAttempts = 3, message = "學號或密碼錯誤")
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.login("11411188", "wrong_pwd")

        val state = viewModel.uiState.value as AuthUiState.Success
        assertFalse(state.isLoggedIn)
        assertEquals("學號或密碼錯誤", state.loginErrorMessage)

        job.cancel()
    }

    @Test
    fun testLockedOutResultSetsLockedErrorMessage() = runTest {
        fakeAuthManager.loginResult = AuthResult.LockedOut(remainingSeconds = 1800, message = "帳號保護鎖定中")
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.login("11411188", "wrong_pwd")

        val state = viewModel.uiState.value as AuthUiState.Success
        assertFalse(state.isLoggedIn)
        assertEquals("帳號保護鎖定中", state.loginErrorMessage)

        job.cancel()
    }

    @Test
    fun testLogoutDelegatesToLogoutCoordinator() = runTest {
        fakeStorage.saveCredentials("11411188", "pass")
        fakeSessionManager.onLoginSuccess("11411188")
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        var logoutCompleted = false
        viewModel.logout {
            logoutCompleted = true
        }

        assertTrue(logoutCompleted)
        assertEquals(1, logoutCoordinatorCalls)
        assertEquals(1, fakeAuthManager.logoutCalls)
        assertEquals(1, fakeSyncCoordinator.clearCalls)

        val state = viewModel.uiState.value as AuthUiState.Success
        assertFalse(state.isLoggedIn)
        assertEquals(SessionState.LoggedOut, state.sessionState)

        job.cancel()
    }

    @Test
    fun testSilentRefreshSession() = runTest {
        fakeStorage.saveCredentials("11411188", "pass")
        val viewModel = createViewModel()
        fakeAuthManager.silentRefreshResult = true

        var refreshSuccess = false
        viewModel.silentRefresh { result ->
            refreshSuccess = result
        }

        assertTrue(refreshSuccess)
        assertTrue(fakeSessionManager.isAuthenticated())
        assertEquals(1, fakeSyncCoordinator.syncCalls)
    }

    @Test
    fun testTriggerSyncAutoRecoversFromSessionExpiredWhenCredentialsSaved() = runTest {
        fakeStorage.saveCredentials("11411188", "pass")
        fakeSessionManager.onReauthRequired("11411188", ReauthReason.SESSION_EXPIRED)
        fakeAuthManager.silentRefreshResult = true

        val viewModel = createViewModel()
        viewModel.triggerSync(emitEvents = true)

        assertEquals(1, fakeAuthManager.silentRefreshCalls)
        assertEquals(1, fakeSyncCoordinator.syncCalls)
        assertTrue(fakeSessionManager.isAuthenticated())
    }

    @Test
    fun testTriggerSyncDoesNotAutoReloginAfterInvalidCredentials() = runTest {
        fakeStorage.saveCredentials("11411188", "old_pass")
        fakeSessionManager.tripAutoReloginCircuitBreaker()
        fakeSessionManager.onReauthRequired("11411188", ReauthReason.INVALID_CREDENTIALS)

        val viewModel = createViewModel()
        viewModel.triggerSync(emitEvents = true)

        assertEquals(0, fakeAuthManager.silentRefreshCalls)
        assertEquals(0, fakeSyncCoordinator.syncCalls)
    }

    @Test
    fun testCheckSmartSyncTriggersDataSyncOnVersionUpgrade() = runTest {
        fakeStorage.saveCredentials("11411188", "pass")
        fakeStorage.saveLastAppVersionCode(100L)
        fakeSessionManager.onLoginSuccess("11411188")

        val viewModel = createViewModel()
        viewModel.checkSmartSync(displayVersionCode = 101L)

        assertEquals(1, fakeSyncCoordinator.syncCalls)
        assertEquals(101L, fakeStorage.getLastAppVersionCode())
    }
}
