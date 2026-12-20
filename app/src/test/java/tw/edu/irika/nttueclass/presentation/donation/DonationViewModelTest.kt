package tw.edu.irika.nttueclass.presentation.donation

import android.app.Activity
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.data.remote.billing.BillingManager
import tw.edu.irika.nttueclass.data.remote.billing.BillingProducts
import tw.edu.irika.nttueclass.pass.crypto.DonationData
import tw.edu.irika.nttueclass.testutil.FakeActivity
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule

@OptIn(ExperimentalCoroutinesApi::class)
class DonationViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class TestBillingManager : BillingManager(context = null, storage = null) {
        val isConnectedMutable = MutableStateFlow(true)
        val donationDataMutable = MutableStateFlow(DonationData())
        val statusMessageMutable = MutableStateFlow("Google Play 商店已連線")
        val pricesMutable = MutableStateFlow<Map<String, String>>(emptyMap())

        var startConnectionCalls = 0
        var endConnectionCalls = 0
        var lastPurchasedProductId: String? = null
        var revalidateResult: Pair<Boolean, String> = true to "驗證完成"

        override val isConnected: StateFlow<Boolean> get() = isConnectedMutable.asStateFlow()
        override val donationData: StateFlow<DonationData> get() = donationDataMutable.asStateFlow()
        override val statusMessage: StateFlow<String> get() = statusMessageMutable.asStateFlow()
        override val productPricesFlow: StateFlow<Map<String, String>> get() = pricesMutable.asStateFlow()

        override fun startBillingConnection(onConnected: (() -> Unit)?) {
            startConnectionCalls++
        }

        override fun launchPurchase(activity: Activity, productId: String, isSubscription: Boolean) {
            lastPurchasedProductId = productId
        }

        override fun revalidatePurchases(onResult: ((Boolean, String) -> Unit)?) {
            onResult?.invoke(revalidateResult.first, revalidateResult.second)
        }

        override fun endConnection() {
            endConnectionCalls++
        }
    }

    private val billingManager = TestBillingManager()

    private fun createViewModel(): DonationViewModel {
        return DonationViewModel(billingManager = billingManager)
    }

    @Test
    fun testInitStartsConnectionAndExposesPricesAndBadges() = runTest {
        billingManager.isConnectedMutable.value = true
        billingManager.donationDataMutable.value = DonationData(coffeeCount = 5, isFounder = true)
        billingManager.pricesMutable.value = mapOf(
            BillingProducts.COFFEE_SMALL to "NT$40",
            BillingProducts.SUB_MONTHLY_PRO to "NT$120"
        )
        billingManager.statusMessageMutable.value = "已就緒"

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertEquals(1, billingManager.startConnectionCalls)
        assertTrue(viewModel.uiState.value is DonationUiState.Success)
        val state = viewModel.uiState.value as DonationUiState.Success
        assertTrue(state.isConnected)
        assertEquals(5, state.donationData.coffeeCount)
        assertTrue(state.donationData.isFounder)
        assertEquals(listOf("創始支持者"), state.badges)
        assertEquals("NT$40", state.productPrices[BillingProducts.COFFEE_SMALL])
        assertEquals("NT$120", state.productPrices[BillingProducts.SUB_MONTHLY_PRO])
        assertEquals("已就緒", state.statusMessage)

        job.cancel()
    }

    @Test
    fun testLaunchPurchaseDelegatesToBillingManager() = runTest {
        val viewModel = createViewModel()
        val activity = FakeActivity()

        viewModel.launchPurchase(activity, BillingProducts.COFFEE_SMALL, isSubscription = false)
        assertEquals(BillingProducts.COFFEE_SMALL, billingManager.lastPurchasedProductId)

        viewModel.launchPurchase(activity, BillingProducts.SUB_MONTHLY_PRO, isSubscription = true)
        assertEquals(BillingProducts.SUB_MONTHLY_PRO, billingManager.lastPurchasedProductId)
    }

    @Test
    fun testRevalidatePurchasesCallback() = runTest {
        val viewModel = createViewModel()
        billingManager.revalidateResult = true to "所有訂單皆有效"

        var callbackSuccess = false
        var callbackMessage = ""
        viewModel.revalidatePurchases { success, msg ->
            callbackSuccess = success
            callbackMessage = msg
        }

        assertTrue(callbackSuccess)
        assertEquals("所有訂單皆有效", callbackMessage)
    }

    @Test
    fun testOnClearedDoesNotEndSingletonBillingConnection() = runTest {
        val viewModel = createViewModel()
        val clearMethod = ViewModel::class.java.getDeclaredMethod("onCleared")
        clearMethod.isAccessible = true
        clearMethod.invoke(viewModel)

        assertEquals(0, billingManager.endConnectionCalls)
    }
}
