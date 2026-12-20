package tw.edu.irika.nttueclass.presentation.donation

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.LocalActivity
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.remote.billing.BillingProducts
import tw.edu.irika.nttueclass.pass.crypto.DonationData
import tw.edu.irika.nttueclass.ui.motion.MotionStateContent

private val DonationCardLargeShape = RoundedCornerShape(16.dp)
private val DonationCardMediumShape = RoundedCornerShape(14.dp)
private val DonationSubButtonShape = RoundedCornerShape(10.dp)
private val DonationActionButtonShape = RoundedCornerShape(8.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DonationScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: DonationViewModel = hiltViewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "贊助支持",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        modifier = modifier
    ) { innerPadding ->
        MotionStateContent(
            targetState = uiState,
            contentKey = { it::class },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { state ->
            when (state) {
                is DonationUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                is DonationUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = state.message,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                            if (state.canRetry) {
                                Button(onClick = viewModel::retryConnection) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("重試連線")
                                }
                            }
                        }
                    }
                }

                is DonationUiState.Success -> {
                    val donationData = state.donationData
                    val prices = state.productPrices

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item(key = "header", contentType = "header") {
                            DonationHeader(isConnected = state.isConnected)
                        }

                        item(key = "status_card", contentType = "status") {
                            LiveDonationStatusCard(
                                donationData = donationData,
                                badges = state.badges,
                                donationInteger = state.donationInteger,
                                statusMessage = state.statusMessage
                            )
                        }

                        item(key = "section_sub", contentType = "section_title") {
                            Text(
                                text = "月度守護者訂閱 (Monthly Supporter)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        item(key = "sub_basic", contentType = "subscription") {
                            val formatted = prices[BillingProducts.SUB_MONTHLY_BASIC]
                            MonthlySubscriptionCard(
                                title = "初階校園守護者",
                                desc = "點亮校園 Pass 初階金色徽章，贊助伺服器運算",
                                priceLabel = formatted?.let { "$it / 月" } ?: "目前無法載入價格",
                                isPriceLoaded = formatted != null && state.isConnected,
                                isCurrentTier = donationData.tier == 1,
                                onSubscribe = {
                                    activity?.let {
                                        viewModel.launchPurchase(
                                            it,
                                            BillingProducts.SUB_MONTHLY_BASIC,
                                            isSubscription = true
                                        )
                                    }
                                }
                            )
                        }

                        item(key = "sub_pro", contentType = "subscription") {
                            val formatted = prices[BillingProducts.SUB_MONTHLY_PRO]
                            MonthlySubscriptionCard(
                                title = "核心領航者月贊助",
                                desc = "點亮頂級動態榮譽徽章，全方位支持開源開發",
                                priceLabel = formatted?.let { "$it / 月" } ?: "目前無法載入價格",
                                isPriceLoaded = formatted != null && state.isConnected,
                                isCurrentTier = donationData.tier == 2,
                                onSubscribe = {
                                    activity?.let {
                                        viewModel.launchPurchase(
                                            it,
                                            BillingProducts.SUB_MONTHLY_PRO,
                                            isSubscription = true
                                        )
                                    }
                                }
                            )
                        }

                        item(key = "section_tip", contentType = "section_title") {
                            Text(
                                text = "單次自由贊助 (Tip Jar)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        item(key = "tip_small", contentType = "tip") {
                            val formatted = prices[BillingProducts.COFFEE_SMALL]
                            TipOptionCard(
                                icon = Icons.Default.LocalActivity,
                                title = "請作者打一道 maimai / 冰美式",
                                desc = "累計次數寫入贊助整數 (已累計 ${donationData.coffeeCount} 次)",
                                priceLabel = formatted ?: "無法載入",
                                enabled = formatted != null && state.isConnected,
                                onPurchase = {
                                    activity?.let {
                                        viewModel.launchPurchase(it, BillingProducts.COFFEE_SMALL)
                                    }
                                }
                            )
                        }

                        item(key = "tip_medium", contentType = "tip") {
                            val formatted = prices[BillingProducts.COFFEE_MEDIUM]
                            TipOptionCard(
                                icon = Icons.Default.Coffee,
                                title = "請作者喝一杯大杯拿鐵",
                                desc = "熬夜解析學園系統改版之精神食糧",
                                priceLabel = formatted ?: "無法載入",
                                enabled = formatted != null && state.isConnected,
                                onPurchase = {
                                    activity?.let {
                                        viewModel.launchPurchase(it, BillingProducts.COFFEE_MEDIUM)
                                    }
                                }
                            )
                        }

                        item(key = "tip_large", contentType = "tip") {
                            val formatted = prices[BillingProducts.DINNER_LARGE]
                            TipOptionCard(
                                icon = Icons.Default.Restaurant,
                                title = "請作者吃一頓澎湃晚餐",
                                desc = "爆肝修復與維護之最高能量補給",
                                priceLabel = formatted ?: "無法載入",
                                enabled = formatted != null && state.isConnected,
                                onPurchase = {
                                    activity?.let {
                                        viewModel.launchPurchase(it, BillingProducts.DINNER_LARGE)
                                    }
                                }
                            )
                        }

                        item(key = "section_badge", contentType = "section_title") {
                            Text(
                                text = "永久榮譽專屬徽章",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        item(key = "gold_badge", contentType = "badge") {
                            val formatted = prices[BillingProducts.GOLD_SUPPORTER]
                            PermanentBadgeCard(
                                isUnlocked = donationData.isFounder || donationData.isLifetime,
                                priceLabel = formatted ?: "無法載入",
                                isPriceLoaded = formatted != null && state.isConnected,
                                onUnlock = {
                                    activity?.let {
                                        viewModel.launchPurchase(it, BillingProducts.GOLD_SUPPORTER)
                                    }
                                }
                            )
                        }

                        item(key = "security_card", contentType = "security") {
                            DonationSecurityCard(
                                isConnected = state.isConnected,
                                onRetryConnection = viewModel::retryConnection,
                                onRevalidate = {
                                    viewModel.revalidatePurchases { _, msg ->
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = msg,
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    }
                                }
                            )
                        }

                        item(key = "bottom_spacer", contentType = "spacer") {
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DonationHeader(isConnected: Boolean) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "支持與贊助 NttuEclass",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (!isConnected) {
                Spacer(modifier = Modifier.width(8.dp))
                AssistChip(
                    onClick = {},
                    label = { Text("離線模式", fontSize = 10.sp) }
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "本應用為開源社群維護工具。感謝每一位贊助者的支持，讓 NttuEclass 持續提供更好的功能與服務！",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LiveDonationStatusCard(
    donationData: DonationData,
    badges: ImmutableList<String>,
    donationInteger: Long,
    statusMessage: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = DonationCardLargeShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.WorkspacePremium,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "當前贊助成就狀態",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "• 當前月贊助：${donationData.tierName}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "• 累計咖啡/maimai：${donationData.coffeeCount} 次 | 晚餐/拿鐵：${donationData.dinnerCount} 次",
                style = MaterialTheme.typography.bodyMedium
            )
            if (badges.isNotEmpty()) {
                Text(
                    text = "• 榮譽徽章：${badges.joinToString("、")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            Text(
                text = "64-bit 贊助整數: $donationInteger (已同步至 NttuDataPass)",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (statusMessage.isNotBlank()) {
                Text(
                    text = "系統日誌: $statusMessage",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun MonthlySubscriptionCard(
    title: String,
    desc: String,
    priceLabel: String,
    isPriceLoaded: Boolean,
    isCurrentTier: Boolean,
    onSubscribe: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = DonationCardLargeShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = priceLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isPriceLoaded) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onSubscribe,
                modifier = Modifier.fillMaxWidth(),
                enabled = !isCurrentTier && isPriceLoaded,
                shape = DonationSubButtonShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Text(
                    text = when {
                        isCurrentTier -> "已訂閱該階層"
                        !isPriceLoaded -> "目前無法載入價格"
                        else -> "訂閱加入"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun TipOptionCard(
    icon: ImageVector,
    title: String,
    desc: String,
    priceLabel: String,
    enabled: Boolean,
    onPurchase: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = DonationCardMediumShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Button(
                onClick = onPurchase,
                enabled = enabled,
                shape = DonationActionButtonShape
            ) {
                Text(text = priceLabel, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PermanentBadgeCard(
    isUnlocked: Boolean,
    priceLabel: String,
    isPriceLoaded: Boolean,
    onUnlock: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = DonationCardMediumShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = if (isUnlocked) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "榮譽永久贊助者標記",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "終身點亮 NttuDataPass 創始支持者榮譽勳章",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Button(
                onClick = onUnlock,
                enabled = !isUnlocked && isPriceLoaded,
                shape = DonationActionButtonShape
            ) {
                Text(
                    text = if (isUnlocked) "已永久解鎖" else priceLabel,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DonationSecurityCard(
    isConnected: Boolean,
    onRetryConnection: () -> Unit,
    onRevalidate: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = DonationCardMediumShape,
        elevation = CardDefaults.outlinedCardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "防退款安全機制與查單校驗",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "所有贊助依 Google 規範動態查單。若訂單遭 Google 退款或作廢 (Voided)，系統將自動收回月贊助與勳章，杜絕退款騙取特權。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (!isConnected) {
                OutlinedButton(
                    onClick = onRetryConnection,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("重新連線 Google Play 商店", fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            OutlinedButton(
                onClick = onRevalidate,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("重新檢查訂單有效性", fontSize = 13.sp)
            }
        }
    }
}
