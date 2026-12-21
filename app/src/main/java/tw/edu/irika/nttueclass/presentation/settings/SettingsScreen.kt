package tw.edu.irika.nttueclass.presentation.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
private val SettingsBannerShape = RoundedCornerShape(12.dp)
private val SettingsButtonShape = RoundedCornerShape(8.dp)
private val SettingsBadgeShape = RoundedCornerShape(6.dp)
private const val PRIVACY_POLICY_URL = "https://github.com/linin017/NttuEclass/blob/main/privacy.md"
private const val PREFS_UI_FLAGS = "nttu_ui_prefs"
private const val KEY_NOTIF_PERMISSION_PROMPTED = "notif_permission_prompted"

private enum class CardSegmentPosition {
    SINGLE,
    TOP,
    MIDDLE,
    BOTTOM
}

@OptIn(ExperimentalMaterial3Api::class)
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

    var permanentlyDeniedNotif by remember { mutableStateOf(false) }
    val latestPermanentlyDeniedNotif by rememberUpdatedState(permanentlyDeniedNotif)

    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    val displayVersionName = BuildConfig.VERSION_NAME
    val displayVersionCode = BuildConfig.VERSION_CODE.toLong()

    val showErrorSnackbar: (String) -> Unit = remember(snackbarHostState, coroutineScope) {
        { message ->
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    message = message,
                    duration = SnackbarDuration.Short
                )
            }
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

    // Load notification permission flag asynchronously to avoid main-thread SharedPreferences disk I/O
    LaunchedEffect(context, activity) {
        val prompted = withContext(Dispatchers.IO) {
            context.getSharedPreferences(PREFS_UI_FLAGS, Context.MODE_PRIVATE)
                .getBoolean(KEY_NOTIF_PERMISSION_PROMPTED, false)
        }
        val shouldShowRationale = activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            )
        permanentlyDeniedNotif = prompted && !shouldShowRationale
    }

    // Refresh notification & exact alarm permission status when returning from system settings
    DisposableEffect(lifecycleOwner, context, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                coroutineScope.launch {
                    val prompted = withContext(Dispatchers.IO) {
                        context.getSharedPreferences(PREFS_UI_FLAGS, Context.MODE_PRIVATE)
                            .getBoolean(KEY_NOTIF_PERMISSION_PROMPTED, false)
                    }
                    val shouldShowRationale = activity != null &&
                        ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.POST_NOTIFICATIONS
                        )
                    permanentlyDeniedNotif = prompted && !shouldShowRationale
                }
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

    val openAppNotificationSettings: () -> Unit = remember(context, showErrorSnackbar) {
        {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            safeOpenSettingsIntent(context, intent, "無法開啟應用程式通知設定")?.let(showErrorSnackbar)
        }
    }

    val requestOrOpenNotificationSettings: () -> Unit = remember(
        context,
        activity,
        coroutineScope,
        notificationPermissionLauncher,
        openAppNotificationSettings
    ) {
        {
            coroutineScope.launch {
                val prompted = withContext(Dispatchers.IO) {
                    context.getSharedPreferences(PREFS_UI_FLAGS, Context.MODE_PRIVATE)
                        .getBoolean(KEY_NOTIF_PERMISSION_PROMPTED, false)
                }
                val shouldShowRationale = activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(
                        activity,
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                if (latestPermanentlyDeniedNotif || (prompted && !shouldShowRationale)) {
                    openAppNotificationSettings()
                } else {
                    withContext(Dispatchers.IO) {
                        context.getSharedPreferences(PREFS_UI_FLAGS, Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean(KEY_NOTIF_PERMISSION_PROMPTED, true)
                            .apply()
                    }
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    val openNotificationChannelSettings: (String) -> Unit = remember(context, showErrorSnackbar) {
        { channelId ->
            val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            }
            safeOpenSettingsIntent(context, intent, "無法開啟通知頻道設定")?.let(showErrorSnackbar)
        }
    }

    val openClassReminderChannel: () -> Unit = remember(openNotificationChannelSettings) {
        { openNotificationChannelSettings(NotificationHelper.CHANNEL_CLASS_REMINDER) }
    }
    val openTaskAlertChannel: () -> Unit = remember(openNotificationChannelSettings) {
        { openNotificationChannelSettings(NotificationHelper.CHANNEL_TASK_ALERT) }
    }
    val openAnnouncementChannel: () -> Unit = remember(openNotificationChannelSettings) {
        { openNotificationChannelSettings(NotificationHelper.CHANNEL_ANNOUNCEMENT) }
    }
    val openAuthAlertChannel: () -> Unit = remember(openNotificationChannelSettings) {
        { openNotificationChannelSettings(NotificationHelper.CHANNEL_AUTH_ALERT) }
    }

    val openExactAlarmSettings: () -> Unit = remember(context, showErrorSnackbar) {
        {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            safeOpenSettingsIntent(context, intent, "無法開啟準時鬧鐘權限設定")?.let(showErrorSnackbar)
        }
    }

    val openUrl: (String) -> Unit = remember(context, showErrorSnackbar) {
        { url ->
            safeOpenUrl(context, url)?.let(showErrorSnackbar)
        }
    }

    val onShowStartTimePicker: () -> Unit = remember { { showStartTimePicker = true } }
    val onShowEndTimePicker: () -> Unit = remember { { showEndTimePicker = true } }
    val onShowPrivacyDialog: () -> Unit = remember { { showPrivacyDialog = true } }
    val onShowAboutDialog: () -> Unit = remember { { showAboutDialog = true } }

    val onAutoReloginChanged = remember(viewModel) { viewModel::setAutoReloginEnabled }
    val onClassReminderEnabledChanged = remember(viewModel) { viewModel::setClassReminderEnabled }
    val onClassReminderLeadMinutesChanged = remember(viewModel) { viewModel::setClassReminderLeadMinutes }
    val onConsecutiveClassesChanged = remember(viewModel) { viewModel::setConsecutiveClassesFirstOnly }
    val onTaskAlertEnabledChanged = remember(viewModel) { viewModel::setTaskAlertEnabled }
    val onToggleTaskAlertMilestone = remember(viewModel) { viewModel::toggleTaskAlertMilestone }
    val onAnnouncementAlertEnabledChanged = remember(viewModel) { viewModel::setAnnouncementAlertEnabled }
    val onBundleAnnouncementsChanged = remember(viewModel) { viewModel::setBundleAnnouncements }
    val onAuthAlertEnabledChanged = remember(viewModel) { viewModel::setAuthAlertEnabled }
    val onQuietHoursEnabledChanged = remember(viewModel) { viewModel::setQuietHoursEnabled }
    val onSyncIntervalChanged = remember(viewModel) { viewModel::setSyncIntervalHours }
    val onSyncWifiOnlyChanged = remember(viewModel) { viewModel::setSyncWifiOnly }
    val onThemeModeChanged = remember(viewModel) { viewModel::setThemeMode }
    val onReducedMotionChanged = remember(viewModel) { viewModel::setReducedMotion }
    val onTokenInputChange = remember(viewModel) { viewModel::onTokenInputChange }
    val onClearToken = remember(viewModel) { viewModel::clearToken }
    val onSaveToken = remember(viewModel) { viewModel::saveToken }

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
            verticalArrangement = Arrangement.Top
        ) {
            // 1. 帳號與認證
            item(key = "section_account", contentType = "card_single") {
                AccountSectionCard(
                    sessionState = uiState.sessionState,
                    studentId = uiState.studentId,
                    isAuthenticated = uiState.isAuthenticated,
                    autoReloginEnabled = uiState.autoReloginEnabled,
                    onOpenLogin = onOpenLogin,
                    onOpenLogout = onOpenLogout,
                    onAutoReloginChange = onAutoReloginChanged
                )
            }

            item(key = "spacer_after_account", contentType = "spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }

            // 2. 通知與背景同步 (split into lightweight grouped segments to avoid monolithic frame stalls)
            item(key = "notif_header", contentType = "card_top") {
                NotificationHeaderSegment(
                    hasNotificationPermission = uiState.hasNotificationPermission,
                    permanentlyDeniedNotif = permanentlyDeniedNotif,
                    onRequestOrOpenNotificationSettings = requestOrOpenNotificationSettings
                )
            }

            item(key = "notif_class_reminder", contentType = "notif_expandable") {
                ClassReminderSegment(
                    classReminderEnabled = uiState.classReminderEnabled,
                    classReminderLeadMinutes = uiState.classReminderLeadMinutes,
                    consecutiveClassesFirstOnly = uiState.consecutiveClassesFirstOnly,
                    onEnabledChange = onClassReminderEnabledChanged,
                    onLeadMinutesChange = onClassReminderLeadMinutesChanged,
                    onConsecutiveFirstOnlyChange = onConsecutiveClassesChanged,
                    onOpenChannelSettings = openClassReminderChannel
                )
            }

            item(key = "notif_exact_alarm", contentType = "notif_status") {
                ExactAlarmSegment(
                    canScheduleExactAlarms = uiState.canScheduleExactAlarms,
                    onOpenExactAlarmSettings = openExactAlarmSettings
                )
            }

            item(key = "notif_task_alert", contentType = "notif_expandable") {
                TaskAlertSegment(
                    taskAlertEnabled = uiState.taskAlertEnabled,
                    taskAlertMilestonesHours = uiState.taskAlertMilestonesHours,
                    onEnabledChange = onTaskAlertEnabledChanged,
                    onToggleMilestone = onToggleTaskAlertMilestone,
                    onOpenChannelSettings = openTaskAlertChannel
                )
            }

            item(key = "notif_announcement", contentType = "notif_expandable") {
                AnnouncementAlertSegment(
                    announcementAlertEnabled = uiState.announcementAlertEnabled,
                    bundleAnnouncements = uiState.bundleAnnouncements,
                    onEnabledChange = onAnnouncementAlertEnabledChanged,
                    onBundleChange = onBundleAnnouncementsChanged,
                    onOpenChannelSettings = openAnnouncementChannel
                )
            }

            item(key = "notif_auth_alert", contentType = "notif_switch") {
                AuthAlertSegment(
                    authAlertEnabled = uiState.authAlertEnabled,
                    onEnabledChange = onAuthAlertEnabledChanged,
                    onOpenChannelSettings = openAuthAlertChannel
                )
            }

            item(key = "notif_quiet_hours", contentType = "notif_expandable") {
                QuietHoursSegment(
                    quietHoursEnabled = uiState.quietHoursEnabled,
                    quietStartHour = uiState.quietStartHour,
                    quietStartMinute = uiState.quietStartMinute,
                    quietEndHour = uiState.quietEndHour,
                    quietEndMinute = uiState.quietEndMinute,
                    onEnabledChange = onQuietHoursEnabledChanged,
                    onOpenStartPicker = onShowStartTimePicker,
                    onOpenEndPicker = onShowEndTimePicker
                )
            }

            item(key = "notif_sync", contentType = "card_bottom") {
                SyncSettingsSegment(
                    syncIntervalHours = uiState.syncIntervalHours,
                    syncWifiOnly = uiState.syncWifiOnly,
                    onSyncIntervalChange = onSyncIntervalChanged,
                    onSyncWifiOnlyChange = onSyncWifiOnlyChanged
                )
            }

            item(key = "spacer_after_notif", contentType = "spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }

            // 3. 外觀與動態
            item(key = "section_appearance", contentType = "card_single") {
                AppearanceSectionCard(
                    themeMode = uiState.themeMode,
                    reducedMotion = uiState.reducedMotion,
                    onThemeModeChange = onThemeModeChanged,
                    onReducedMotionChange = onReducedMotionChanged
                )
            }

            item(key = "spacer_after_appearance", contentType = "spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }

            // 4. NttuEPass 數位證件 (header and input separated so typing only recomposes the input segment)
            item(key = "pass_token_header", contentType = "card_top") {
                PassTokenHeaderSegment(tokenStatusText = uiState.tokenStatusText)
            }

            item(key = "pass_token_input", contentType = "token_input") {
                PassTokenInputSegment(
                    tokenInput = uiState.tokenInput,
                    onTokenInputChange = onTokenInputChange,
                    onClearToken = onClearToken,
                    onSaveToken = onSaveToken
                )
            }

            item(key = "spacer_after_pass", contentType = "spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }

            // 5. 支持與關於
            item(key = "section_about", contentType = "card_single") {
                AboutSectionCard(
                    displayVersionName = displayVersionName,
                    displayVersionCode = displayVersionCode,
                    onNavigateToDonation = onNavigateToDonation,
                    onShowPrivacyDialog = onShowPrivacyDialog,
                    onShowAboutDialog = onShowAboutDialog
                )
            }

            item(key = "bottom_spacer", contentType = "spacer") {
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
private fun AccountSectionCard(
    sessionState: SessionState,
    studentId: String?,
    isAuthenticated: Boolean,
    autoReloginEnabled: Boolean,
    onOpenLogin: () -> Unit,
    onOpenLogout: () -> Unit,
    onAutoReloginChange: (Boolean) -> Unit
) {
    SettingsCardSegment(position = CardSegmentPosition.SINGLE) {
        SettingsSectionHeader(
            title = "帳號與認證",
            icon = Icons.Default.AccountCircle
        )
        val (badgeText, badgeColor) = when (sessionState) {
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
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {}
            ) {
                Text(
                    text = studentId?.takeIf { it.isNotBlank() }?.let { "學號：$it" }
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

            if (isAuthenticated) {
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
                        if (sessionState is SessionState.ReauthRequired) "重新登入" else "登入"
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        SettingsSwitchRow(
            title = "自動重新登入",
            subtitle = "Session 過期時自動透過本機加密憑證靜默續期",
            checked = autoReloginEnabled,
            onCheckedChange = onAutoReloginChange
        )
    }
}

@Composable
private fun NotificationHeaderSegment(
    hasNotificationPermission: Boolean,
    permanentlyDeniedNotif: Boolean,
    onRequestOrOpenNotificationSettings: () -> Unit
) {
    SettingsCardSegment(position = CardSegmentPosition.TOP) {
        SettingsSectionHeader(
            title = "通知與背景同步",
            icon = Icons.Default.Notifications,
            bottomPadding = if (hasNotificationPermission) 4.dp else 12.dp
        )
        MotionExpandable(visible = !hasNotificationPermission) {
            Surface(
                color = StatusWarning.copy(alpha = 0.14f),
                shape = SettingsBannerShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.semantics(mergeDescendants = true) {}
                    ) {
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
                            onClick = onRequestOrOpenNotificationSettings,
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClassReminderSegment(
    classReminderEnabled: Boolean,
    classReminderLeadMinutes: Int,
    consecutiveClassesFirstOnly: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onLeadMinutesChange: (Int) -> Unit,
    onConsecutiveFirstOnlyChange: (Boolean) -> Unit,
    onOpenChannelSettings: () -> Unit
) {
    SettingsCardSegment(position = CardSegmentPosition.MIDDLE) {
        NotificationChannelSwitchRow(
            title = "課前提醒通知",
            subtitle = "上課前依設定時間提醒教室與教師",
            checked = classReminderEnabled,
            onCheckedChange = onEnabledChange,
            onOpenChannelSettings = onOpenChannelSettings
        )

        MotionExpandable(visible = classReminderEnabled) {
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LEAD_MINUTE_OPTIONS.forEach { minutes ->
                        SettingsOptionChip(
                            label = "$minutes 分鐘",
                            selected = classReminderLeadMinutes == minutes,
                            onClick = { onLeadMinutesChange(minutes) }
                        )
                    }
                }
                SettingsSwitchRow(
                    title = "連堂課僅提醒第一節",
                    subtitle = "同一課程連續節次僅在第一節開始前響鈴",
                    checked = consecutiveClassesFirstOnly,
                    onCheckedChange = onConsecutiveFirstOnlyChange
                )
            }
        }
    }
}

@Composable
private fun ExactAlarmSegment(
    canScheduleExactAlarms: Boolean,
    onOpenExactAlarmSettings: () -> Unit
) {
    SettingsCardSegment(position = CardSegmentPosition.MIDDLE) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {}
            ) {
                Icon(
                    imageVector = Icons.Default.Alarm,
                    contentDescription = null,
                    tint = if (canScheduleExactAlarms) StatusSuccess else StatusWarning,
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
                        text = if (canScheduleExactAlarms) {
                            "已授權（可準時觸發課前提醒）"
                        } else {
                            "未授權（目前僅使用系統彈性排程）"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (canScheduleExactAlarms) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            StatusWarning
                        }
                    )
                }
            }
            if (!canScheduleExactAlarms) {
                TextButton(onClick = onOpenExactAlarmSettings) {
                    Text("前往授權")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskAlertSegment(
    taskAlertEnabled: Boolean,
    taskAlertMilestonesHours: ImmutableSet<Int>,
    onEnabledChange: (Boolean) -> Unit,
    onToggleMilestone: (Int) -> Unit,
    onOpenChannelSettings: () -> Unit
) {
    SettingsCardSegment(
        position = CardSegmentPosition.MIDDLE,
        showTopDivider = true
    ) {
        NotificationChannelSwitchRow(
            title = "作業與測驗截止預警",
            subtitle = "截止前自動推送倒數提醒",
            checked = taskAlertEnabled,
            onCheckedChange = onEnabledChange,
            onOpenChannelSettings = onOpenChannelSettings
        )

        MotionExpandable(visible = taskAlertEnabled) {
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TASK_MILESTONE_OPTIONS.forEach { (hours, label) ->
                        SettingsOptionChip(
                            label = label,
                            selected = taskAlertMilestonesHours.contains(hours),
                            onClick = { onToggleMilestone(hours) },
                            multiSelect = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementAlertSegment(
    announcementAlertEnabled: Boolean,
    bundleAnnouncements: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onBundleChange: (Boolean) -> Unit,
    onOpenChannelSettings: () -> Unit
) {
    SettingsCardSegment(
        position = CardSegmentPosition.MIDDLE,
        showTopDivider = true
    ) {
        NotificationChannelSwitchRow(
            title = "課程公告更新通知",
            subtitle = "背景同步發現新公告時推送提醒",
            checked = announcementAlertEnabled,
            onCheckedChange = onEnabledChange,
            onOpenChannelSettings = onOpenChannelSettings
        )

        MotionExpandable(visible = announcementAlertEnabled) {
            Column(modifier = Modifier.padding(top = 4.dp)) {
                SettingsSwitchRow(
                    title = "多則公告合併摘要",
                    subtitle = "一次有多則新公告時合併為單一摘要通知",
                    checked = bundleAnnouncements,
                    onCheckedChange = onBundleChange
                )
            }
        }
    }
}

@Composable
private fun AuthAlertSegment(
    authAlertEnabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onOpenChannelSettings: () -> Unit
) {
    SettingsCardSegment(
        position = CardSegmentPosition.MIDDLE,
        showTopDivider = true
    ) {
        NotificationChannelSwitchRow(
            title = "登入失效提醒",
            subtitle = "學園 Session 無法自動續期時通知您",
            checked = authAlertEnabled,
            onCheckedChange = onEnabledChange,
            onOpenChannelSettings = onOpenChannelSettings
        )
    }
}

@Composable
private fun QuietHoursSegment(
    quietHoursEnabled: Boolean,
    quietStartHour: Int,
    quietStartMinute: Int,
    quietEndHour: Int,
    quietEndMinute: Int,
    onEnabledChange: (Boolean) -> Unit,
    onOpenStartPicker: () -> Unit,
    onOpenEndPicker: () -> Unit
) {
    SettingsCardSegment(
        position = CardSegmentPosition.MIDDLE,
        showTopDivider = true
    ) {
        SettingsSwitchRow(
            title = "勿擾時段",
            subtitle = "在指定時段內暫停推送一般提醒通知",
            checked = quietHoursEnabled,
            onCheckedChange = onEnabledChange
        )

        MotionExpandable(visible = quietHoursEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenStartPicker,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "開始 ${formatTime(quietStartHour, quietStartMinute)}",
                        fontFamily = FontFamily.Monospace
                    )
                }
                OutlinedButton(
                    onClick = onOpenEndPicker,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "結束 ${formatTime(quietEndHour, quietEndMinute)}",
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncSettingsSegment(
    syncIntervalHours: Int,
    syncWifiOnly: Boolean,
    onSyncIntervalChange: (Int) -> Unit,
    onSyncWifiOnlyChange: (Boolean) -> Unit
) {
    SettingsCardSegment(
        position = CardSegmentPosition.BOTTOM,
        showTopDivider = true
    ) {
        Text(
            text = "背景同步頻率",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SYNC_INTERVAL_OPTIONS.forEach { (hours, label) ->
                SettingsOptionChip(
                    label = label,
                    selected = syncIntervalHours == hours,
                    onClick = { onSyncIntervalChange(hours) }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        SettingsSwitchRow(
            title = "僅在 Wi-Fi 下同步",
            subtitle = "避免在行動數據下執行背景資料更新",
            checked = syncWifiOnly,
            onCheckedChange = onSyncWifiOnlyChange
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSectionCard(
    themeMode: ThemeMode,
    reducedMotion: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onReducedMotionChange: (Boolean) -> Unit
) {
    SettingsCardSegment(position = CardSegmentPosition.SINGLE) {
        SettingsSectionHeader(
            title = "外觀與動態",
            icon = Icons.Default.Palette
        )
        Text(
            text = "主題模式",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            THEME_OPTIONS.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                    selected = themeMode == mode,
                    onClick = { onThemeModeChange(mode) },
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
            checked = reducedMotion,
            onCheckedChange = onReducedMotionChange
        )
    }
}

@Composable
private fun PassTokenHeaderSegment(
    tokenStatusText: String
) {
    SettingsCardSegment(position = CardSegmentPosition.TOP) {
        SettingsSectionHeader(
            title = "NttuEPass 數位證件",
            icon = Icons.Default.Key
        )
        Text(
            text = "目前狀態：$tokenStatusText",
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
    }
}

@Composable
private fun PassTokenInputSegment(
    tokenInput: String,
    onTokenInputChange: (String) -> Unit,
    onClearToken: () -> Unit,
    onSaveToken: () -> Unit
) {
    SettingsCardSegment(position = CardSegmentPosition.BOTTOM) {
        OutlinedTextField(
            value = tokenInput,
            onValueChange = onTokenInputChange,
            label = { Text("128-bit 專屬 Token") },
            placeholder = { Text("留空使用預設佔位符") },
            modifier = Modifier.fillMaxWidth(),
            supportingText = {
                Text(
                    text = "長度：${tokenInput.trim().length} / 128",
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
            OutlinedButton(onClick = onClearToken) {
                Text("清除並還原")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = onSaveToken) {
                Text("儲存 Token")
            }
        }
    }
}

@Composable
private fun AboutSectionCard(
    displayVersionName: String,
    displayVersionCode: Long,
    onNavigateToDonation: () -> Unit,
    onShowPrivacyDialog: () -> Unit,
    onShowAboutDialog: () -> Unit
) {
    SettingsCardSegment(position = CardSegmentPosition.SINGLE) {
        SettingsSectionHeader(
            title = "支持與關於",
            icon = Icons.Default.Info
        )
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
            onClick = onShowPrivacyDialog
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        SettingsNavigationRow(
            icon = Icons.Default.Info,
            title = "關於與版本資訊",
            subtitle = "版本 $displayVersionName (Build $displayVersionCode)",
            onClick = onShowAboutDialog
        )
    }
}

@Composable
private fun SettingsCardSegment(
    position: CardSegmentPosition,
    showTopDivider: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    val topPad = when (position) {
        CardSegmentPosition.SINGLE, CardSegmentPosition.TOP -> 16.dp
        CardSegmentPosition.MIDDLE, CardSegmentPosition.BOTTOM -> 8.dp
    }
    val bottomPad = when (position) {
        CardSegmentPosition.SINGLE, CardSegmentPosition.BOTTOM -> 16.dp
        CardSegmentPosition.TOP, CardSegmentPosition.MIDDLE -> 8.dp
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val strokePx = 1.dp.toPx()
                val half = strokePx / 2f
                val cornerRadiusPx = 16.dp.toPx()
                val stroke = Stroke(width = strokePx)
                val safeRadius = minOf(
                    cornerRadiusPx,
                    (size.width - strokePx).coerceAtLeast(0f) / 2f,
                    (size.height - half).coerceAtLeast(0f)
                )

                val bgPath = when (position) {
                    CardSegmentPosition.TOP -> Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = 0f,
                                top = 0f,
                                right = size.width,
                                bottom = size.height,
                                topLeftCornerRadius = CornerRadius(cornerRadiusPx),
                                topRightCornerRadius = CornerRadius(cornerRadiusPx),
                                bottomRightCornerRadius = CornerRadius.Zero,
                                bottomLeftCornerRadius = CornerRadius.Zero
                            )
                        )
                    }
                    CardSegmentPosition.BOTTOM -> Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = 0f,
                                top = 0f,
                                right = size.width,
                                bottom = size.height,
                                topLeftCornerRadius = CornerRadius.Zero,
                                topRightCornerRadius = CornerRadius.Zero,
                                bottomRightCornerRadius = CornerRadius(cornerRadiusPx),
                                bottomLeftCornerRadius = CornerRadius(cornerRadiusPx)
                            )
                        )
                    }
                    else -> null
                }

                val borderPath = when (position) {
                    CardSegmentPosition.TOP -> Path().apply {
                        moveTo(half, size.height)
                        lineTo(half, half + safeRadius)
                        arcTo(
                            rect = Rect(half, half, half + safeRadius * 2f, half + safeRadius * 2f),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(size.width - half - safeRadius, half)
                        arcTo(
                            rect = Rect(
                                size.width - half - safeRadius * 2f,
                                half,
                                size.width - half,
                                half + safeRadius * 2f
                            ),
                            startAngleDegrees = 270f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(size.width - half, size.height)
                    }
                    CardSegmentPosition.BOTTOM -> Path().apply {
                        moveTo(half, 0f)
                        lineTo(half, size.height - half - safeRadius)
                        arcTo(
                            rect = Rect(
                                half,
                                size.height - half - safeRadius * 2f,
                                half + safeRadius * 2f,
                                size.height - half
                            ),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = -90f,
                            forceMoveTo = false
                        )
                        lineTo(size.width - half - safeRadius, size.height - half)
                        arcTo(
                            rect = Rect(
                                size.width - half - safeRadius * 2f,
                                size.height - half - safeRadius * 2f,
                                size.width - half,
                                size.height - half
                            ),
                            startAngleDegrees = 90f,
                            sweepAngleDegrees = -90f,
                            forceMoveTo = false
                        )
                        lineTo(size.width - half, 0f)
                    }
                    else -> null
                }

                onDrawBehind {
                    when (position) {
                        CardSegmentPosition.SINGLE -> {
                            drawRoundRect(
                                color = surfaceColor,
                                cornerRadius = CornerRadius(cornerRadiusPx)
                            )
                            drawRoundRect(
                                color = borderColor,
                                topLeft = Offset(half, half),
                                size = Size(
                                    width = (size.width - strokePx).coerceAtLeast(0f),
                                    height = (size.height - strokePx).coerceAtLeast(0f)
                                ),
                                cornerRadius = CornerRadius((cornerRadiusPx - half).coerceAtLeast(0f)),
                                style = stroke
                            )
                        }
                        CardSegmentPosition.MIDDLE -> {
                            drawRect(color = surfaceColor)
                            drawLine(
                                color = borderColor,
                                start = Offset(half, 0f),
                                end = Offset(half, size.height),
                                strokeWidth = strokePx
                            )
                            drawLine(
                                color = borderColor,
                                start = Offset(size.width - half, 0f),
                                end = Offset(size.width - half, size.height),
                                strokeWidth = strokePx
                            )
                        }
                        CardSegmentPosition.TOP, CardSegmentPosition.BOTTOM -> {
                            if (bgPath != null) {
                                drawPath(path = bgPath, color = surfaceColor)
                            }
                            if (borderPath != null) {
                                drawPath(path = borderPath, color = borderColor, style = stroke)
                            }
                        }
                    }
                }
            }
    ) {
        if (showTopDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = topPad, bottom = bottomPad),
            content = content
        )
    }
}

@Composable
private fun SettingsSectionHeader(
    title: String,
    icon: ImageVector,
    bottomPadding: androidx.compose.ui.unit.Dp = 12.dp
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(bottom = bottomPadding)
            .semantics(mergeDescendants = true) { heading() }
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
}

@Composable
private fun SettingsOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    multiSelect: Boolean = false
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Box(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(SettingsButtonShape)
            .background(containerColor)
            .border(width = 1.dp, color = borderColor, shape = SettingsButtonShape)
            .selectable(
                selected = selected,
                role = if (multiSelect) Role.Checkbox else Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1
        )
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
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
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
        Switch(checked = checked, onCheckedChange = null)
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
                .semantics(mergeDescendants = true) {}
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
            .clickable(role = Role.Button, onClick = onClick)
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
