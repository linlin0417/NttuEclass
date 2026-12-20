package tw.edu.irika.nttueclass.presentation.settings

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.local.preferences.ThemeMode
import tw.edu.irika.nttueclass.testutil.FakeAuthSessionManager
import tw.edu.irika.nttueclass.testutil.FakeContext
import tw.edu.irika.nttueclass.testutil.FakeSecureCredentialStorage
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeStorage = FakeSecureCredentialStorage()
    private val fakeSessionManager = FakeAuthSessionManager()
    private val classReminderRescheduleCalls = MutableStateFlow(0)
    private val syncRescheduleCalls = MutableStateFlow(0)
    private var exactAlarmGranted = true
    private var notificationPermissionGranted = true

    private fun createViewModel(): SettingsViewModel {
        val dispatchers = TestDispatcherProvider(
            io = mainDispatcherRule.testDispatcher,
            default = mainDispatcherRule.testDispatcher,
            main = mainDispatcherRule.testDispatcher
        )
        return SettingsViewModel(
            prefsRepository = sharedPrefsRepository,
            authSessionManager = fakeSessionManager,
            storage = fakeStorage,
            dispatchers = dispatchers,
            checkExactAlarmPermission = { exactAlarmGranted },
            checkNotificationPermission = { notificationPermissionGranted },
            onClassReminderScheduleChanged = { classReminderRescheduleCalls.value++ },
            onSyncScheduleChanged = { syncRescheduleCalls.value++ }
        )
    }

    @Test
    fun testAppearanceAndTokenPersistence() = runTest {
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        val events = mutableListOf<String>()
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events.add(it) }
        }

        viewModel.setThemeMode(ThemeMode.DARK)
        viewModel.setReducedMotion(true)
        viewModel.onTokenInputChange("  my_token_abc  ")
        viewModel.saveToken()

        val savedState = withContext(Dispatchers.Default) {
            withTimeout(5_000L) {
                viewModel.uiState.first {
                    it.themeMode == ThemeMode.DARK &&
                        it.reducedMotion &&
                        it.tokenInput == "my_token_abc"
                }
            }
        }
        assertEquals(ThemeMode.DARK, savedState.themeMode)
        assertTrue(savedState.reducedMotion)
        assertEquals("my_token_abc", fakeStorage.getSpecialToken())
        assertTrue(events.any { it.contains("儲存") })

        viewModel.clearToken()
        val clearedState = withContext(Dispatchers.Default) {
            withTimeout(5_000L) {
                viewModel.uiState.first { it.tokenInput.isEmpty() }
            }
        }
        assertEquals("", clearedState.tokenInput)
        assertEquals("", fakeStorage.getSpecialToken())
        assertTrue(events.any { it.contains("清除") })

        eventJob.cancel()
        job.cancel()
    }

    @Test
    fun testReminderAndSyncChangesTriggerSchedulers() = runTest {
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.setClassReminderLeadMinutes(30)
        viewModel.setConsecutiveClassesFirstOnly(false)
        viewModel.setSyncIntervalHours(6)
        viewModel.setSyncWifiOnly(true)

        withContext(Dispatchers.Default) {
            withTimeout(5_000L) {
                classReminderRescheduleCalls.first { it == 2 }
                syncRescheduleCalls.first { it == 2 }
            }
        }
        val state = withContext(Dispatchers.Default) {
            withTimeout(5_000L) {
                viewModel.uiState.first {
                    it.classReminderLeadMinutes == 30 &&
                        !it.consecutiveClassesFirstOnly &&
                        it.syncIntervalHours == 6 &&
                        it.syncWifiOnly
                }
            }
        }

        assertEquals(2, classReminderRescheduleCalls.value)
        assertEquals(2, syncRescheduleCalls.value)
        assertEquals(30, state.classReminderLeadMinutes)
        assertFalse(state.consecutiveClassesFirstOnly)
        assertEquals(6, state.syncIntervalHours)
        assertTrue(state.syncWifiOnly)

        exactAlarmGranted = false
        notificationPermissionGranted = false
        viewModel.refreshPermissions()
        val permState = withContext(Dispatchers.Default) {
            withTimeout(5_000L) {
                viewModel.uiState.first {
                    !it.canScheduleExactAlarms && !it.hasNotificationPermission
                }
            }
        }
        assertFalse(permState.canScheduleExactAlarms)
        assertFalse(permState.hasNotificationPermission)

        job.cancel()
    }

    companion object {
        private val tempFilesDir: File by lazy {
            Files.createTempDirectory("settings_vm_test").toFile()
        }

        private val sharedPrefsContext: Context by lazy {
            object : FakeContext() {
                override fun getApplicationContext(): Context = this
                override fun getFilesDir(): File = tempFilesDir
            }
        }

        private val sharedPrefsRepository: AppPreferencesRepository by lazy {
            AppPreferencesRepository(
                context = sharedPrefsContext,
                dispatchers = TestDispatcherProvider()
            )
        }
    }
}
