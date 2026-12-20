package tw.edu.irika.nttueclass.presentation.pass

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.pass.crypto.DonationData
import tw.edu.irika.nttueclass.pass.crypto.DonationIntegerHelper
import tw.edu.irika.nttueclass.testutil.FakeAuthSessionManager
import tw.edu.irika.nttueclass.testutil.FakeSecureCredentialStorage
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider

@OptIn(ExperimentalCoroutinesApi::class)
class PassViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeStorage = FakeSecureCredentialStorage()
    private val fakeSessionManager = FakeAuthSessionManager()

    private fun createViewModel(): PassViewModel {
        val dispatchers = TestDispatcherProvider(
            io = mainDispatcherRule.testDispatcher,
            default = mainDispatcherRule.testDispatcher,
            main = mainDispatcherRule.testDispatcher
        )
        return PassViewModel(
            storage = fakeStorage,
            authSessionManager = fakeSessionManager,
            dispatchers = dispatchers
        )
    }

    @Test
    fun testInitialUiStateLoadsAuthenticatedSessionAndStorageData() = runTest {
        val testData = DonationData(coffeeCount = 2, dinnerCount = 1, isFounder = true)
        val testDonationInt = DonationIntegerHelper.encode(testData)

        fakeStorage.saveDonationInteger(testDonationInt)
        fakeStorage.saveSpecialToken("vip_token_123")
        fakeSessionManager.onLoginSuccess("11411188")

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is PassUiState.Success)
        val state = viewModel.uiState.value as PassUiState.Success
        assertTrue(state.isAuthenticated)
        assertEquals("11411188", state.studentId)
        assertEquals("vip_token_123", state.specialToken)
        assertEquals(testDonationInt, state.donationInt)
        assertEquals(2, state.donationData.coffeeCount)
        assertTrue(state.donationData.isFounder)
        assertTrue(state.isMaxBrightness)

        job.cancel()
    }

    @Test
    fun testSessionTransitionUpdatesPassStateReactively() = runTest {
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        advanceUntilIdle()

        var state = viewModel.uiState.value as PassUiState.Success
        assertFalse(state.isAuthenticated)
        assertNull(state.studentId)

        fakeSessionManager.onLoginSuccess("11411222")
        advanceUntilIdle()

        state = viewModel.uiState.value as PassUiState.Success
        assertTrue(state.isAuthenticated)
        assertEquals("11411222", state.studentId)
        assertEquals("1141122200", state.barcode1DContent)

        fakeSessionManager.onLoggedOut()
        advanceUntilIdle()

        state = viewModel.uiState.value as PassUiState.Success
        assertFalse(state.isAuthenticated)
        assertEquals(SessionState.LoggedOut, state.sessionState)
        assertNull(state.studentId)
        assertEquals("", state.barcode1DContent)

        job.cancel()
    }

    @Test
    fun testTabAndBrightnessControls() = runTest {
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        advanceUntilIdle()

        viewModel.onTabSelect(1)
        var state = viewModel.uiState.value as PassUiState.Success
        assertEquals(1, state.selectedTab)

        viewModel.toggleMaxBrightness()
        state = viewModel.uiState.value as PassUiState.Success
        assertFalse(state.isMaxBrightness)

        viewModel.setMaxBrightness(true)
        state = viewModel.uiState.value as PassUiState.Success
        assertTrue(state.isMaxBrightness)

        job.cancel()
    }

    @Test
    fun testRefreshQrCodeReloadsDonationAndTokenFromStorage() = runTest {
        fakeSessionManager.onLoginSuccess("11411999")
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        advanceUntilIdle()

        val updatedDonation = DonationIntegerHelper.encode(DonationData(tier = 2))
        fakeStorage.saveDonationInteger(updatedDonation)
        fakeStorage.saveSpecialToken("updated_token")

        viewModel.refreshQrCode()
        advanceUntilIdle()

        val state = viewModel.uiState.value as PassUiState.Success
        assertEquals("11411999", state.studentId)
        assertEquals(2, state.donationData.tier)
        assertEquals("updated_token", state.specialToken)

        job.cancel()
    }
}
