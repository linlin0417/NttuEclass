package tw.edu.irika.nttueclass.presentation.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.BuildConfig
import tw.edu.irika.nttueclass.data.local.preferences.ThemeMode
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.presentation.common.AboutDialog
import tw.edu.irika.nttueclass.presentation.common.safeOpenSettingsIntent
import tw.edu.irika.nttueclass.presentation.common.safeOpenUrl
import tw.edu.irika.nttueclass.ui.motion.MotionExpandable
import tw.edu.irika.nttueclass.ui.theme.StatusSuccess
import tw.edu.irika.nttueclass.ui.theme.StatusUrgent
import tw.edu.irika.nttueclass.ui.theme.StatusWarning
import java.util.Locale

private val LEAD_MINUTE_OPTIONS = listOf(5, 10, 15, 30, 60)
private val TASK_MILESTONE_OPTIONS = listOf(
    72 to "3 天",
    24 to "24 小時",
    3 to "3 小時",
    1 to "1 小時"
)
private val SYNC_INTERVAL_OPTIONS = listOf(
    0 to "關閉",
    1 to "1 小時",
    2 to "2 小時",
    4 to "4 小時",
    6 to "6 小時",
    12 to "12 小時"
)
private val THEME_OPTIONS = listOf(
    ThemeMode.SYSTEM to "跟隨系統",
    ThemeMode.LIGHT to "淺色",
    ThemeMode.DARK to "深色"
)
private val SettingsCardShape = RoundedCornerShape(16.dp)
private val SettingsBannerShape = RoundedCornerShape(12.dp)
private val SettingsButtonShape = RoundedCornerShape(8.dp)
private val SettingsBadgeShape = RoundedCornerShape(6.dp)
private const val PRIVACY_POLICY_URL = "https://github.com/linin017/NttuEclass/blob/main/privacy.md"
private const val PREFS_UI_FLAGS = "nttu_ui_prefs"
private const val KEY_NOTIF_PERMISSION_PROMPTED = "notif_permission_prompted"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToDonation: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenLogout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val uiPrefs = remember(context) {
        context.getSharedPreferences(PREFS_UI_FLAGS, Context.MODE_PRIVATE)
    }
    var permanentlyDeniedNotif by remember {
        mutableStateOf(
            uiPrefs.getBoolean(KEY_NOTIF_PERMISSION_PROMPTED, false) &&
                activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS
                )
        )
    }

    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    fun showErrorSnackbar(message: String) {
        coroutineScope.launch {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshNotificationPermission()
        if (!granted) {
            val shouldShowRationale = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            permanentlyDeniedNotif = !shouldShowRationale
            if (!shouldShowRationale) {
                showErrorSnackbar("通知權限已被系統封鎖，請點擊「前往系統設定」手動開啟")
            }
        } else {
            permanentlyDeniedNotif = false
        }
    }

    val (displayVersionName, displayVersionCode) = remember(context) {
        try {
            val pInfo = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
            (pInfo.versionName ?: BuildConfig.VERSION_NAME) to pInfo.longVersionCode
        } catch (_: Exception) {
            BuildConfig.VERSION_NAME to BuildConfig.VERSION_CODE.toLong()
        }
    }

    // Refresh notification & exact alarm permission status when returning from system settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                val prompted = uiPrefs.getBoolean(KEY_NOTIF_PERMISSION_PROMPTED, false)
                val shouldShowRationale = activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(
                        activity,
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                permanentlyDeniedNotif = prompted && !shouldShowRationale
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    fun openAppNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        safeOpenSettingsIntent(context, intent, "無法開啟應用程式通知設定")?.let(::showErrorSnackbar)
    }

    fun requestOrOpenNotificationSettings() {
        val prompted = uiPrefs.getBoolean(KEY_NOTIF_PERMISSION_PROMPTED, false)
        val shouldShowRationale = activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            )
        if (permanentlyDeniedNotif || (prompted && !shouldShowRationale)) {
            openAppNotificationSettings()
        } else {
            uiPrefs.edit().putBoolean(KEY_NOTIF_PERMISSION_PROMPTED, true).apply()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun openNotificationChannelSettings(channelId: String) {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        }
        safeOpenSettingsIntent(context, intent, "無法開啟通知頻道設定")?.let(::showErrorSnackbar)
    }

    fun openExactAlarmSettings() {
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        safeOpenSettingsIntent(context, intent, "無法開啟準時鬧鐘權限設定")?.let(::showErrorSnackbar)
    }

    fun openUrl(url: String) {
        safeOpenUrl(context, url)?.let(::showErrorSnackbar)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "設定",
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. 帳號與認證
            item(key = "section_account", contentType = "card") {
                SettingsSectionCard(
                    title = "帳號與認證",
                    icon = Icons.Default.AccountCircle
                ) {
                    val (badgeText, badgeColor) = when (uiState.sessionState) {
                        is SessionState.Authenticated -> "已驗證" to StatusSuccess
                        is SessionState.Refreshing -> "驗證中" to MaterialTheme.colorScheme.primary
                        is SessionState.Authenticating -> "登入中" to MaterialTheme.colorScheme.primary
                        is SessionState.ReauthRequired -> "需重新登入" to StatusWarning
                        is SessionState.LockedOut -> "已鎖定" to StatusUrgent
                        SessionState.LoggedOut -> "未登入" to MaterialTheme.colorScheme.outline
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = uiState.studentId?.takeIf { it.isNotBlank() }?.let { "學號：$it" }
                                    ?: "尚未登入學生帳號",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                color = badgeColor.copy(alpha = 0.14f),
                                shape = SettingsBadgeShape
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        if (uiState.isAuthenticated) {
                            OutlinedButton(onClick = onOpenLogout) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("登出")
                            }
                        } else {
                            Button(onClick = onOpenLogin) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (uiState.sessionState is SessionState.ReauthRequired) "重新登入" else "登入"
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    SettingsSwitchRow(
                        title = "自動重新登入",
                        subtitle = "Session 過期時自動透過本機加密憑證靜默續期",
                        checked = uiState.autoReloginEnabled,
                        onCheckedChange = viewModel::setAutoReloginEnabled
                    )
                }
            }

            // 2. 通知與背景同步
            item(key = "section_notifications", contentType = "card") {
                SettingsSectionCard(
                    title = "通知與背景同步",
                    icon = Icons.Default.Notifications
                ) {
                    MotionExpandable(visible = !uiState.hasNotificationPermission) {
                        Surface(
                            color = StatusWarning.copy(alpha = 0.14f),
                            shape = SettingsBannerShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsOff,
                                        contentDescription = null,
                                        tint = StatusWarning,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .padding(top = 2.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "尚未開啟系統通知權限",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "課前提醒、作業截止預警與課程公告將無法推送，請授權以接收重要提醒。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Button(
                                        onClick = ::requestOrOpenNotificationSettings,
                                        shape = SettingsButtonShape
                                    ) {
                                        Text(
                                            text = if (permanentlyDeniedNotif) "前往系統設定" else "開啟通知權限"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    NotificationChannelSwitchRow(
                        title = "課前提醒通知",
                        subtitle = "上課前依設定時間提醒教室與教師",
                        checked = uiState.classReminderEnabled,
                        onCheckedChange = viewModel::setClassReminderEnabled,
                        onOpenChannelSettings = {
                            openNotificationChannelSettings(NotificationHelper.CHANNEL_CLASS_REMINDER)
                        }
                    )

                    MotionExpandable(visible = uiState.classReminderEnabled) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "課前提前時間",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                LEAD_MINUTE_OPTIONS.forEach { minutes ->
                                    FilterChip(
                                        selected = uiState.classReminderLeadMinutes == minutes,
                                        onClick = { viewModel.setClassReminderLeadMinutes(minutes) },
                                        label = { Text("${minutes} 分鐘") }
                                    )
                                }
                            }
                            SettingsSwitchRow(
                                title = "連堂課僅提醒第一節",
                                subtitle = "同一課程連續節次僅在第一節開始前響鈴",
                                checked = uiState.consecutiveClassesFirstOnly,
                                onCheckedChange = viewModel::setConsecutiveClassesFirstOnly
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Exact alarm permission status
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Alarm,
                                contentDescription = null,
                                tint = if (uiState.canScheduleExactAlarms) StatusSuccess else StatusWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "準時鬧鐘權限",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (uiState.canScheduleExactAlarms) {
                                        "已授權（可準時觸發課前提醒）"
                                    } else {
                                        "未授權（目前僅使用系統彈性排程）"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (uiState.canScheduleExactAlarms) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        StatusWarning
                                    }
                                )
                            }
                        }
                        if (!uiState.canScheduleExactAlarms) {
                            TextButton(onClick = ::openExactAlarmSettings) {
                                Text("前往授權")
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                    NotificationChannelSwitchRow(
                        title = "作業與測驗截止預警",
                        subtitle = "截止前自動推送倒數提醒",
                        checked = uiState.taskAlertEnabled,
                        onCheckedChange = viewModel::setTaskAlertEnabled,
                        onOpenChannelSettings = {
                            openNotificationChannelSettings(NotificationHelper.CHANNEL_TASK_ALERT)
                        }
                    )

                    MotionExpandable(visible = uiState.taskAlertEnabled) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "作業預警門檻（可複選）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TASK_MILESTONE_OPTIONS.forEach { (hours, label) ->
                                    FilterChip(
                                        selected = uiState.taskAlertMilestonesHours.contains(hours),
                                        onClick = { viewModel.toggleTaskAlertMilestone(hours) },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                    NotificationChannelSwitchRow(
                        title = "課程公告更新通知",
                        subtitle = "背景同步發現新公告時推送提醒",
                        checked = uiState.announcementAlertEnabled,
                        onCheckedChange = viewModel::setAnnouncementAlertEnabled,
                        onOpenChannelSettings = {
                            openNotificationChannelSettings(NotificationHelper.CHANNEL_ANNOUNCEMENT)
                        }
                    )

                    MotionExpandable(visible = uiState.announcementAlertEnabled) {
                        Column(modifier = Modifier.padding(top = 4.dp)) {
                            SettingsSwitchRow(
                                title = "多則公告合併摘要",
                                subtitle = "一次有多則新公告時合併為單一摘要通知",
                                checked = uiState.bundleAnnouncements,
                                onCheckedChange = viewModel::setBundleAnnouncements
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                    NotificationChannelSwitchRow(
                        title = "登入失效提醒",
                        subtitle = "學園 Session 無法自動續期時通知您",
                        checked = uiState.authAlertEnabled,
                        onCheckedChange = viewModel::setAuthAlertEnabled,
                        onOpenChannelSettings = {
                            openNotificationChannelSettings(NotificationHelper.CHANNEL_AUTH_ALERT)
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                    // Quiet hours
                    SettingsSwitchRow(
                        title = "勿擾時段",
                        subtitle = "在指定時段內暫停推送一般提醒通知",
                        checked = uiState.quietHoursEnabled,
                        onCheckedChange = viewModel::setQuietHoursEnabled
                    )

                    MotionExpandable(visible = uiState.quietHoursEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showStartTimePicker = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "開始 ${formatTime(uiState.quietStartHour, uiState.quietStartMinute)}",
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            OutlinedButton(
                                onClick = { showEndTimePicker = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "結束 ${formatTime(uiState.quietEndHour, uiState.quietEndMinute)}",
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                    // Background sync interval
                    Text(
                        text = "背景同步頻率",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SYNC_INTERVAL_OPTIONS.forEach { (hours, label) ->
                            FilterChip(
                                selected = uiState.syncIntervalHours == hours,
                                onClick = { viewModel.setSyncIntervalHours(hours) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsSwitchRow(
                        title = "僅在 Wi-Fi 下同步",
                        subtitle = "避免在行動數據下執行背景資料更新",
                        checked = uiState.syncWifiOnly,
                        onCheckedChange = viewModel::setSyncWifiOnly
                    )
                }
            }

            // 3. 外觀與動態
            item(key = "section_appearance", contentType = "card") {
                SettingsSectionCard(
                    title = "外觀與動態",
                    icon = Icons.Default.Palette
                ) {
                    Text(
                        text = "主題模式",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        THEME_OPTIONS.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = uiState.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = THEME_OPTIONS.size
                                )
                            ) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    SettingsSwitchRow(
                        title = "減少動態效果",
                        subtitle = "降低頁面轉場、骨架屏閃光與圖示旋轉動畫",
                        checked = uiState.reducedMotion,
                        onCheckedChange = viewModel::setReducedMotion
                    )
                }
            }

            // 4. NttuEPass 數位證件
            item(key = "section_pass_token", contentType = "card") {
                SettingsSectionCard(
                    title = "NttuEPass 數位證件",
                    icon = Icons.Default.Key
                ) {
                    Text(
                        text = "目前狀態：${uiState.tokenStatusText}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "未填寫時系統會自動使用 128 個 '0' 作為佔位符。不足 128 位將自動補 '0'，超出則自動截斷。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = uiState.tokenInput,
                        onValueChange = viewModel::onTokenInputChange,
                        label = { Text("128-bit 專屬 Token") },
                        placeholder = { Text("留空使用預設佔位符") },
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = {
                            Text(
                                text = "長度：${uiState.tokenInput.trim().length} / 128",
                                fontFamily = FontFamily.Monospace
                            )
                        },
                        maxLines = 3
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(onClick = viewModel::clearToken) {
                            Text("清除並還原")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = viewModel::saveToken) {
                            Text("儲存 Token")
                        }
                    }
                }
            }

            // 5. 支持與關於
            item(key = "section_about", contentType = "card") {
                SettingsSectionCard(
                    title = "支持與關於",
                    icon = Icons.Default.Info
                ) {
                    SettingsNavigationRow(
                        icon = Icons.Default.Favorite,
                        title = "贊助支持 NttuEclass",
                        subtitle = "查看贊助成就徽章或請作者喝杯咖啡",
                        onClick = onNavigateToDonation
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    SettingsNavigationRow(
                        icon = Icons.Default.PrivacyTip,
                        title = "隱私權政策",
                        subtitle = "完全本地化、無廣告追蹤與 Keystore 加密保護",
                        onClick = { showPrivacyDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    SettingsNavigationRow(
                        icon = Icons.Default.Info,
                        title = "關於與版本資訊",
                        subtitle = "版本 $displayVersionName (Build $displayVersionCode)",
                        onClick = { showAboutDialog = true }
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showStartTimePicker) {
        QuietTimePickerDialog(
            title = "設定勿擾開始時間",
            initialHour = uiState.quietStartHour,
            initialMinute = uiState.quietStartMinute,
            onConfirm = { h, m ->
                viewModel.setQuietStartTime(h, m)
                showStartTimePicker = false
            },
            onDismiss = { showStartTimePicker = false }
        )
    }

    if (showEndTimePicker) {
        QuietTimePickerDialog(
            title = "設定勿擾結束時間",
            initialHour = uiState.quietEndHour,
            initialMinute = uiState.quietEndMinute,
            onConfirm = { h, m ->
                viewModel.setQuietEndTime(h, m)
                showEndTimePicker = false
            },
            onDismiss = { showEndTimePicker = false }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("隱私權政策") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "NttuEclass 恪守資料最小化與完全本地化原則：",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "• 直接連線至臺東大學官方網路學園，無任何第三方中繼伺服器。\n" +
                            "• 不含廣告、行為追蹤或第三方分析 SDK。\n" +
                            "• 帳號密碼以 Android Keystore AES-256-GCM 加密儲存於本機。\n" +
                            "• 登出時立即清除本機憑證、資料庫快取與提醒鬧鐘。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPrivacyDialog = false
                        openUrl(PRIVACY_POLICY_URL)
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("查看完整政策")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text("關閉")
                }
            }
        )
    }

    if (showAboutDialog) {
        AboutDialog(
            displayVersionName = displayVersionName,
            displayVersionCode = displayVersionCode,
            onDismiss = { showAboutDialog = false }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = SettingsCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun NotificationChannelSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenChannelSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable { onCheckedChange(!checked) }
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onOpenChannelSettings) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = "開啟「$title」系統通知頻道設定",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuietTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            TimePicker(state = state)
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour, state.minute) }) {
                Text("確認")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

private fun formatTime(hour: Int, minute: Int): String =
    String.format(Locale.US, "%02d:%02d", hour, minute)
