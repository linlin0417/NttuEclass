package tw.edu.irika.nttueclass.data.remote.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.pass.crypto.DonationData
import tw.edu.irika.nttueclass.pass.crypto.DonationIntegerHelper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Google Play 內購商品 ID 規範定義
 */
object BillingProducts {
    // 消耗型 (Tip Jar / maimai / 咖啡)
    const val COFFEE_SMALL = "sponsor_coffee_small"
    const val COFFEE_MEDIUM = "sponsor_coffee_medium"
    const val DINNER_LARGE = "sponsor_dinner_large"

    // 訂閱型 (月度守護者)
    const val SUB_MONTHLY_BASIC = "sponsor_sub_monthly_basic"
    const val SUB_MONTHLY_PRO = "sponsor_sub_monthly_pro"

    // 非消耗型 (永久榮譽徽章)
    const val GOLD_SUPPORTER = "sponsor_gold_supporter"
}

/**
 * Google Play Billing 8.x 內購與防退款核心管理器
 */
open class BillingManager(
    private val context: Context?,
    private val storage: SecureCredentialStorage? = context?.let { SecureCredentialStorage(it) },
    private val dispatchers: DispatcherProvider? = null
) : PurchasesUpdatedListener {

    constructor(context: Context) : this(context, SecureCredentialStorage(context), null)

    private val ioDispatcher: CoroutineDispatcher
        get() = dispatchers?.io ?: Dispatchers.IO

    private val mainDispatcher: CoroutineDispatcher
        get() = dispatchers?.main ?: Dispatchers.Main

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val isConnecting = AtomicBoolean(false)

    protected val _isConnected = MutableStateFlow(false)
    open val isConnected: StateFlow<Boolean> get() = _isConnected.asStateFlow()

    protected val _donationData = MutableStateFlow(
        storage?.getDonationInteger()?.let { DonationIntegerHelper.decode(it) } ?: DonationData()
    )
    open val donationData: StateFlow<DonationData> get() = _donationData.asStateFlow()

    protected val _statusMessage = MutableStateFlow("尚未連線至 Google Play")
    open val statusMessage: StateFlow<String> get() = _statusMessage.asStateFlow()

    protected val _productPricesFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    open val productPricesFlow: StateFlow<Map<String, String>> get() = _productPricesFlow.asStateFlow()

    private val productDetailsMap = ConcurrentHashMap<String, ProductDetails>()

    private val billingClient: BillingClient by lazy {
        val pendingParams = PendingPurchasesParams.newBuilder()
            .enableOneTimeProducts()
            .build()

        BillingClient.newBuilder(context!!)
            .setListener(this)
            .enablePendingPurchases(pendingParams)
            .build()
    }

    init {
        if (context != null) {
            startBillingConnection()
        }
    }

    open fun startBillingConnection(onConnected: (() -> Unit)? = null) {
        if (context == null) return

        if (billingClient.isReady) {
            _isConnected.value = true
            queryProducts()
            revalidatePurchases()
            if (onConnected != null) {
                scope.launch(mainDispatcher) { onConnected() }
            }
            return
        }

        if (!isConnecting.compareAndSet(false, true)) return

        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                isConnecting.set(false)
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    _isConnected.value = true
                    _statusMessage.value = "Google Play 商店已連線"
                    queryProducts()
                    revalidatePurchases()
                    if (onConnected != null) {
                        scope.launch(mainDispatcher) { onConnected() }
                    }
                } else {
                    _isConnected.value = false
                    _statusMessage.value = "Google Play 服務未就緒 (代碼: ${billingResult.responseCode})，請檢查網路連線或 Play 商店設定"
                }
            }

            override fun onBillingServiceDisconnected() {
                isConnecting.set(false)
                _isConnected.value = false
                _statusMessage.value = "與 Google Play 商店連線中斷"
            }
        })
    }

    private fun queryProducts() {
        val inAppProducts = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.COFFEE_SMALL)
                .setProductType(BillingClient.ProductType.INAPP)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.COFFEE_MEDIUM)
                .setProductType(BillingClient.ProductType.INAPP)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.DINNER_LARGE)
                .setProductType(BillingClient.ProductType.INAPP)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.GOLD_SUPPORTER)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )

        val inAppParams = QueryProductDetailsParams.newBuilder()
            .setProductList(inAppProducts)
            .build()

        billingClient.queryProductDetailsAsync(inAppParams) { result, queryProductDetailsResult ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                queryProductDetailsResult.productDetailsList.forEach { details ->
                    productDetailsMap[details.productId] = details
                }
                publishPricesSnapshot()
            }
        }

        val subProducts = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.SUB_MONTHLY_BASIC)
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BillingProducts.SUB_MONTHLY_PRO)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )

        val subParams = QueryProductDetailsParams.newBuilder()
            .setProductList(subProducts)
            .build()

        billingClient.queryProductDetailsAsync(subParams) { result, queryProductDetailsResult ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                queryProductDetailsResult.productDetailsList.forEach { details ->
                    productDetailsMap[details.productId] = details
                }
                publishPricesSnapshot()
            }
        }
    }

    private fun publishPricesSnapshot() {
        val snapshot = buildMap<String, String> {
            productDetailsMap.forEach { (productId, details) ->
                val price = details.oneTimePurchaseOfferDetails?.formattedPrice
                    ?: details.subscriptionOfferDetails
                        ?.firstOrNull()
                        ?.pricingPhases
                        ?.pricingPhaseList
                        ?.lastOrNull()
                        ?.formattedPrice
                if (!price.isNullOrBlank()) {
                    put(productId, price)
                }
            }
        }
        _productPricesFlow.value = snapshot
    }

    open fun launchPurchase(activity: Activity, productId: String, isSubscription: Boolean = false) {
        val details = productDetailsMap[productId]
        if (details == null) {
            _statusMessage.value = "Google Play 商品資訊載入中，請確認網路連線或稍候再試"
            return
        }

        val productDetailsParamsList = if (isSubscription) {
            val offerToken = details.subscriptionOfferDetails?.firstOrNull()?.offerToken ?: ""
            listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(details)
                    .setOfferToken(offerToken)
                    .build()
            )
        } else {
            listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(details)
                    .build()
            )
        }

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        billingClient.launchBillingFlow(activity, flowParams)
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (purchase in purchases) {
                handlePurchase(purchase)
            }
        } else if (billingResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
            _statusMessage.value = "使用者已取消贊助"
        } else {
            _statusMessage.value = "贊助交易異常: ${billingResult.debugMessage}"
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return

        for (productId in purchase.products) {
            when (productId) {
                BillingProducts.COFFEE_SMALL,
                BillingProducts.COFFEE_MEDIUM,
                BillingProducts.DINNER_LARGE -> {
                    val consumeParams = ConsumeParams.newBuilder()
                        .setPurchaseToken(purchase.purchaseToken)
                        .build()

                    billingClient.consumeAsync(consumeParams) { result, _ ->
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                            applyProductBenefit(productId)
                        }
                    }
                }
                BillingProducts.SUB_MONTHLY_BASIC,
                BillingProducts.SUB_MONTHLY_PRO,
                BillingProducts.GOLD_SUPPORTER -> {
                    if (!purchase.isAcknowledged) {
                        val ackParams = AcknowledgePurchaseParams.newBuilder()
                            .setPurchaseToken(purchase.purchaseToken)
                            .build()

                        billingClient.acknowledgePurchase(ackParams) { result ->
                            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                                applyProductBenefit(productId)
                            }
                        }
                    } else {
                        applyProductBenefit(productId)
                    }
                }
            }
        }
    }

    fun applyProductBenefit(productId: String) {
        val current = DonationIntegerHelper.decode(storage?.getDonationInteger() ?: 0L)
        val updated = when (productId) {
            BillingProducts.COFFEE_SMALL -> current.copy(coffeeCount = minOf(65535, current.coffeeCount + 1))
            BillingProducts.COFFEE_MEDIUM -> current.copy(dinnerCount = minOf(65535, current.dinnerCount + 1))
            BillingProducts.DINNER_LARGE -> current.copy(dinnerCount = minOf(65535, current.dinnerCount + 2))
            BillingProducts.SUB_MONTHLY_BASIC -> current.copy(tier = 1)
            BillingProducts.SUB_MONTHLY_PRO -> current.copy(tier = 2)
            BillingProducts.GOLD_SUPPORTER -> current.copy(isFounder = true)
            else -> current
        }

        saveDonationData(updated)
        _statusMessage.value = "贊助成功！已更新校園 Pass 贊助整數與榮譽徽章"
    }

    private suspend fun queryPurchasesInternal(params: QueryPurchasesParams): Pair<BillingResult, List<Purchase>> =
        suspendCancellableCoroutine { continuation ->
            billingClient.queryPurchasesAsync(params) { result, purchasesList ->
                if (continuation.isActive) {
                    continuation.resumeWith(Result.success(Pair(result, purchasesList)))
                }
            }
        }

    open fun revalidatePurchases(onResult: ((Boolean, String) -> Unit)? = null) {
        if (!_isConnected.value) {
            if (onResult != null) {
                scope.launch(mainDispatcher) {
                    onResult(false, "尚未連線至 Google Play")
                }
            }
            return
        }

        scope.launch {
            var hasActiveSub = false
            var activeSubTier = 0
            var hasGoldBadge = false

            val subsParams = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.SUBS)
                .build()

            val (subsResult, subsPurchases) = queryPurchasesInternal(subsParams)

            if (subsResult.responseCode == BillingClient.BillingResponseCode.OK) {
                for (purchase in subsPurchases) {
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        if (purchase.products.contains(BillingProducts.SUB_MONTHLY_PRO)) {
                            hasActiveSub = true
                            activeSubTier = 2
                        } else if (purchase.products.contains(BillingProducts.SUB_MONTHLY_BASIC)) {
                            hasActiveSub = true
                            activeSubTier = maxOf(activeSubTier, 1)
                        }
                    }
                }
            }

            val inAppParams = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build()

            val (inAppResult, inAppPurchases) = queryPurchasesInternal(inAppParams)

            if (inAppResult.responseCode == BillingClient.BillingResponseCode.OK) {
                for (purchase in inAppPurchases) {
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        if (purchase.products.contains(BillingProducts.GOLD_SUPPORTER)) {
                            hasGoldBadge = true
                        }
                    }
                }
            }

            val current = DonationIntegerHelper.decode(storage?.getDonationInteger() ?: 0L)
            var modified = false
            var message = "購買狀態驗證正常"

            if (current.tier > 0 && !hasActiveSub) {
                modified = true
                message = "檢測到月度贊助已失效或已退款，已自動收回月贊助階層"
            }

            if (current.isFounder && !hasGoldBadge && !current.isLifetime) {
                modified = true
                message = "檢測到贊助訂單已退款，已自動收回榮譽贊助徽章"
            }

            if (modified) {
                val corrected = current.copy(
                    tier = if (hasActiveSub) activeSubTier else 0,
                    isFounder = hasGoldBadge
                )
                saveDonationData(corrected)
            }

            _statusMessage.value = message
            if (onResult != null) {
                withContext(mainDispatcher) {
                    onResult(true, message)
                }
            }
        }
    }

    private fun saveDonationData(data: DonationData) {
        val encoded = DonationIntegerHelper.encode(data)
        storage?.saveDonationInteger(encoded)
        _donationData.value = data
    }

    open fun endConnection() {
        if (context != null) {
            isConnecting.set(false)
            _isConnected.value = false
            billingClient.endConnection()
        }
    }
}
