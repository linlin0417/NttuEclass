package tw.edu.irika.nttueclass.presentation.common

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.BuildConfig
import tw.edu.irika.nttueclass.DeepLinkTarget
import tw.edu.irika.nttueclass.data.local.preferences.ThemeMode
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.presentation.auth.AuthUiState
import tw.edu.irika.nttueclass.presentation.auth.AuthViewModel
import tw.edu.irika.nttueclass.presentation.auth.SyncUiEvent
import tw.edu.irika.nttueclass.presentation.calendar.TaskCalendarContent
import tw.edu.irika.nttueclass.presentation.course.CourseScreen
import tw.edu.irika.nttueclass.presentation.course.detail.CourseDetailScreen
import tw.edu.irika.nttueclass.presentation.dashboard.DashboardScreen
import tw.edu.irika.nttueclass.presentation.donation.DonationScreen
import tw.edu.irika.nttueclass.presentation.navigation.Screen
import tw.edu.irika.nttueclass.presentation.pass.NttuEPassScreen
import tw.edu.irika.nttueclass.presentation.settings.SettingsScreen
import tw.edu.irika.nttueclass.presentation.task.TaskScreen
import tw.edu.irika.nttueclass.presentation.timetable.TimetableScreen
import tw.edu.irika.nttueclass.ui.motion.LocalReducedMotion
import tw.edu.irika.nttueclass.ui.motion.MotionTokens
import tw.edu.irika.nttueclass.ui.motion.NavTransitions
import tw.edu.irika.nttueclass.ui.motion.ProvideReducedMotion
import tw.edu.irika.nttueclass.ui.theme.NttuEclassTheme

private const val MAIN_TABS_ROUTE = "main_tabs"

@Composable
fun MainScaffold(
    deepLinkTarget: DeepLinkTarget? = null,
    onDeepLinkConsumed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val authViewModel: AuthViewModel = hiltViewModel()
    val appPrefs by authViewModel.appPreferences.collectAsStateWithLifecycle()

    val systemInDark = isSystemInDarkTheme()
    val isDarkTheme = when (appPrefs.themeMode) {
        ThemeMode.SYSTEM -> systemInDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    var showLoginDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var selectedTabRoute by rememberSaveable { mutableStateOf(Screen.Dashboard.route) }
    var coursesInitialTab by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val navController = rememberNavController()

    val showSnackbar: (String) -> Unit = remember(snackbarHostState, coroutineScope) {
        { message ->
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    message = message,
                    duration = SnackbarDuration.Short
                )
            }
        }
    }
    val showSnackbarWithAction: (String, String, () -> Unit) -> Unit = remember(snackbarHostState, coroutineScope) {
        { message, actionLabel, onAction ->
            coroutineScope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = actionLabel,
                    duration = SnackbarDuration.Long
                )
                if (result == SnackbarResult.ActionPerformed) {
                    onAction()
                }
            }
        }
    }

    val displayVersionCode = BuildConfig.VERSION_CODE.toLong()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            coroutineScope.launch {
                val action = snackbarHostState.showSnackbar(
                    message = "未開啟通知權限，您隨時可於設定中啟用提醒",
                    actionLabel = "前往設定",
                    duration = SnackbarDuration.Long
                )
                if (action == SnackbarResult.ActionPerformed) {
                    navController.navigate(Screen.Settings.route) {
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    val requestNotificationPermissionOnce: () -> Unit = remember(context, notificationPermissionLauncher) {
        {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) {
                val uiPrefs = context.getSharedPreferences(PREFS_UI_FLAGS, Context.MODE_PRIVATE)
                val alreadyPrompted = uiPrefs.getBoolean(KEY_NOTIF_PERMISSION_PROMPTED, false)
                if (!alreadyPrompted) {
                    uiPrefs.edit().putBoolean(KEY_NOTIF_PERMISSION_PROMPTED, true).apply()
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
    val latestRequestNotifPermission by rememberUpdatedState(requestNotificationPermissionOnce)

    LaunchedEffect(Unit) {
        authViewModel.syncEvents.collect { event ->
            when (event) {
                is SyncUiEvent.Success -> {
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Short
                    )
                }
                is SyncUiEvent.PartialFailure -> {
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Long
                    )
                }
                is SyncUiEvent.Error -> {
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Long
                    )
                }
                is SyncUiEvent.AuthExpired -> {
                    val action = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = "重新登入",
                        duration = SnackbarDuration.Long
                    )
                    if (action == SnackbarResult.ActionPerformed) {
                        showLoginDialog = true
                    }
                }
            }
        }
    }

    val selectTopLevelTab: (String, Int?) -> Unit = remember(navController) {
        { route, coursesTab ->
            val normalizedRoute = when {
                route == Screen.Timetable.route -> Screen.Timetable.route
                route == Screen.TaskCalendar.route -> Screen.TaskCalendar.route
                route == Screen.Tasks.route -> Screen.Tasks.route
                route.startsWith(Screen.Courses.route) -> Screen.Courses.route
                else -> Screen.Dashboard.route
            }
            selectedTabRoute = normalizedRoute
            if (coursesTab != null) {
                coursesInitialTab = coursesTab
            }
            if (navController.currentDestination?.route != MAIN_TABS_ROUTE) {
                navController.popBackStack(MAIN_TABS_ROUTE, inclusive = false)
            }
        }
    }
    val onNavigateBack: () -> Unit = remember(navController) {
        { navController.popBackStack() }
    }
    val onNavigateToTimetable: () -> Unit = remember(selectTopLevelTab) {
        { selectTopLevelTab(Screen.Timetable.route, null) }
    }
    val onNavigateToTasks: () -> Unit = remember(selectTopLevelTab) {
        { selectTopLevelTab(Screen.Tasks.route, null) }
    }
    val onNavigateToCourses: (Int) -> Unit = remember(selectTopLevelTab) {
        { tab -> selectTopLevelTab(Screen.Courses.route, tab) }
    }
    val onOpenPass: () -> Unit = remember(navController) {
        {
            navController.navigate(Screen.Pass.route) {
                launchSingleTop = true
            }
        }
    }
    val onOpenTaskCalendar: () -> Unit = remember(selectTopLevelTab) {
        { selectTopLevelTab(Screen.TaskCalendar.route, null) }
    }
    val onOpenSettings: () -> Unit = remember(navController) {
        {
            navController.navigate(Screen.Settings.route) {
                launchSingleTop = true
            }
        }
    }
    val onNavigateToDonation: () -> Unit = remember(navController) {
        {
            navController.navigate(Screen.Donation.route) {
                launchSingleTop = true
            }
        }
    }
    val onNavigateToCourseDetail: (String) -> Unit = remember(navController) {
        { courseId ->
            navController.navigate(Screen.courseDetailRoute(courseId)) {
                launchSingleTop = true
            }
        }
    }
    val onNavigateToCourseDetailWithTab: (String, Int) -> Unit = remember(navController) {
        { courseId, tab ->
            navController.navigate(Screen.courseDetailRoute(courseId, tab)) {
                launchSingleTop = true
            }
        }
    }
    val onOpenLogin: () -> Unit = remember { { showLoginDialog = true } }
    val onDismissLogin: () -> Unit = remember { { showLoginDialog = false } }
    val onOpenLogout: () -> Unit = remember { { showLogoutDialog = true } }
    val onDismissLogout: () -> Unit = remember { { showLogoutDialog = false } }
    val onLogoutConfirm: (Boolean) -> Unit = remember(authViewModel) {
        { clearManualData ->
            showLogoutDialog = false
            authViewModel.logout(clearManualData = clearManualData)
        }
    }
    val onLoginSuccess: (String) -> Unit = remember {
        { _ ->
            showLoginDialog = false
            latestRequestNotifPermission()
        }
    }

    // Handle notification deep links once NavHost is composed
    LaunchedEffect(deepLinkTarget) {
        val target = deepLinkTarget ?: return@LaunchedEffect
        val route = target.route
        val courseId = target.courseId
        val tab = target.initialTab ?: 0

        when {
            route.startsWith("course_detail/") -> {
                val parsedId = route.removePrefix("course_detail/").substringBefore("?")
                    .ifBlank { courseId.orEmpty() }
                if (parsedId.isNotBlank()) {
                    navController.navigate(Screen.courseDetailRoute(parsedId, tab)) {
                        launchSingleTop = true
                    }
                }
            }
            route == NotificationHelper.ROUTE_TIMETABLE -> {
                selectTopLevelTab(Screen.Timetable.route, null)
            }
            route == NotificationHelper.ROUTE_TASK_CALENDAR -> {
                selectTopLevelTab(Screen.TaskCalendar.route, null)
            }
            route == NotificationHelper.ROUTE_TASKS -> {
                selectTopLevelTab(Screen.Tasks.route, null)
            }
            route == NotificationHelper.ROUTE_COURSES -> {
                selectTopLevelTab(Screen.Courses.route, target.initialTab)
            }
            route == NotificationHelper.ROUTE_DASHBOARD -> {
                selectTopLevelTab(Screen.Dashboard.route, null)
            }
            !courseId.isNullOrBlank() -> {
                navController.navigate(Screen.courseDetailRoute(courseId, tab)) {
                    launchSingleTop = true
                }
            }
        }
        onDeepLinkConsumed()
    }

    val triggerSync: () -> Unit = remember(authViewModel) {
        { authViewModel.triggerSync(emitEvents = true) }
    }

    NttuEclassTheme(darkTheme = isDarkTheme) {
        ProvideReducedMotion(userReducedMotion = appPrefs.reducedMotion) {
            val reducedMotion = LocalReducedMotion.current

            SmartSyncEffect(
                authViewModel = authViewModel,
                displayVersionCode = displayVersionCode
            )

            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    MainTopChrome(
                        navController = navController,
                        selectedTabRoute = selectedTabRoute,
                        authViewModel = authViewModel,
                        onOpenPass = onOpenPass,
                        onOpenSettings = onOpenSettings,
                        onOpenLogin = onOpenLogin,
                        triggerSync = triggerSync
                    )
                },
                bottomBar = {
                    MainBottomChrome(
                        navController = navController,
                        selectedTabRoute = selectedTabRoute,
                        onSelectTopLevelTab = selectTopLevelTab
                    )
                },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                modifier = modifier.fillMaxSize()
            ) { innerPadding ->
                MainScaffoldBody(
                    navController = navController,
                    innerPadding = innerPadding
                ) { bodyModifier ->
                    MainNavHost(
                        navController = navController,
                        authViewModel = authViewModel,
                        selectedTabRoute = selectedTabRoute,
                        coursesInitialTab = coursesInitialTab,
                        reducedMotion = reducedMotion,
                        onSelectTopLevelTab = selectTopLevelTab,
                        onNavigateBack = onNavigateBack,
                        onNavigateToTimetable = onNavigateToTimetable,
                        onNavigateToTasks = onNavigateToTasks,
                        onNavigateToCourses = onNavigateToCourses,
                        onNavigateToCourseDetail = onNavigateToCourseDetail,
                        onNavigateToCourseDetailWithTab = onNavigateToCourseDetailWithTab,
                        onOpenPass = onOpenPass,
                        onOpenSettings = onOpenSettings,
                        onOpenTaskCalendar = onOpenTaskCalendar,
                        onNavigateToDonation = onNavigateToDonation,
                        onOpenLogin = onOpenLogin,
                        onOpenLogout = onOpenLogout,
                        triggerSync = triggerSync,
                        showSnackbar = showSnackbar,
                        showSnackbarWithAction = showSnackbarWithAction,
                        modifier = bodyModifier
                    )
                }
            }

            MainDialogLayer(
                showLoginDialog = showLoginDialog,
                showLogoutDialog = showLogoutDialog,
                authViewModel = authViewModel,
                onLoginSuccess = onLoginSuccess,
                onDismissLogin = onDismissLogin,
                onLogoutConfirm = onLogoutConfirm,
                onDismissLogout = onDismissLogout
            )
        }
    }
}

@Composable
private fun SmartSyncEffect(
    authViewModel: AuthViewModel,
    displayVersionCode: Long
) {
    val sessionState by authViewModel.sessionState.collectAsStateWithLifecycle()
    val appPrefs by authViewModel.appPreferences.collectAsStateWithLifecycle()
    val canAutoRecover = sessionState is SessionState.ReauthRequired &&
        ((sessionState as SessionState.ReauthRequired).reason == ReauthReason.SESSION_EXPIRED ||
            (sessionState as SessionState.ReauthRequired).reason == ReauthReason.OCR_EXHAUSTED) &&
        appPrefs.autoReloginEnabled
    val isLoggedIn = sessionState is SessionState.Authenticated ||
        sessionState is SessionState.Refreshing ||
        canAutoRecover
    LaunchedEffect(isLoggedIn, displayVersionCode) {
        if (isLoggedIn) {
            authViewModel.checkSmartSync(displayVersionCode)
        }
    }
}

@Composable
private fun MainTopChrome(
    navController: NavHostController,
    selectedTabRoute: String,
    authViewModel: AuthViewModel,
    onOpenPass: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit,
    triggerSync: () -> Unit
) {
    val isOnMainTabsFlow = remember(navController) {
        navController.currentBackStackEntryFlow
            .map { it.destination.route == MAIN_TABS_ROUTE }
            .distinctUntilChanged()
    }
    val isOnMainTabs by isOnMainTabsFlow.collectAsStateWithLifecycle(initialValue = true)
    if (!isOnMainTabs) return

    val sessionState by authViewModel.sessionState.collectAsStateWithLifecycle()
    val appPrefs by authViewModel.appPreferences.collectAsStateWithLifecycle()
    val isSyncing by authViewModel.isSyncing.collectAsStateWithLifecycle()
    val canAutoRecover = sessionState is SessionState.ReauthRequired &&
        ((sessionState as SessionState.ReauthRequired).reason == ReauthReason.SESSION_EXPIRED ||
            (sessionState as SessionState.ReauthRequired).reason == ReauthReason.OCR_EXHAUSTED) &&
        appPrefs.autoReloginEnabled
    val isLoggedIn = sessionState is SessionState.Authenticated ||
        sessionState is SessionState.Refreshing ||
        canAutoRecover
    val currentScreen = remember(selectedTabRoute) {
        when (selectedTabRoute) {
            Screen.Timetable.route -> Screen.Timetable
            Screen.TaskCalendar.route -> Screen.TaskCalendar
            Screen.Courses.route -> Screen.Courses
            Screen.Tasks.route -> Screen.Tasks
            else -> Screen.Dashboard
        }
    }

    Column {
        AppTopBar(
            currentScreen = currentScreen,
            isLoggedIn = isLoggedIn,
            isSyncing = isSyncing,
            onSync = triggerSync,
            onOpenPass = onOpenPass,
            onOpenSettings = onOpenSettings
        )
        SessionBanner(
            sessionState = sessionState,
            onReauthClick = onOpenLogin,
            onAutoRetryClick = if (appPrefs.autoReloginEnabled) {
                {
                    authViewModel.silentRefresh { ok ->
                        if (!ok) onOpenLogin()
                    }
                }
            } else {
                null
            },
            onLockoutExpired = authViewModel::refreshLockoutState
        )
    }
}

@Composable
private fun MainBottomChrome(
    navController: NavHostController,
    selectedTabRoute: String,
    onSelectTopLevelTab: (String, Int?) -> Unit
) {
    val isOnMainTabsFlow = remember(navController) {
        navController.currentBackStackEntryFlow
            .map { it.destination.route == MAIN_TABS_ROUTE }
            .distinctUntilChanged()
    }
    val isOnMainTabs by isOnMainTabsFlow.collectAsStateWithLifecycle(initialValue = true)
    if (!isOnMainTabs) return

    val onNavigate = remember(onSelectTopLevelTab) {
        { screen: Screen ->
            onSelectTopLevelTab(screen.route, null)
        }
    }

    AppBottomBar(
        currentRoute = selectedTabRoute,
        onNavigate = onNavigate
    )
}

@Composable
private fun MainScaffoldBody(
    navController: NavHostController,
    innerPadding: PaddingValues,
    content: @Composable (Modifier) -> Unit
) {
    val isOnMainTabsFlow = remember(navController) {
        navController.currentBackStackEntryFlow
            .map { it.destination.route == MAIN_TABS_ROUTE }
            .distinctUntilChanged()
    }
    val isOnMainTabs by isOnMainTabsFlow.collectAsStateWithLifecycle(initialValue = true)
    val baseModifier = remember(innerPadding) {
        Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .consumeWindowInsets(innerPadding)
    }
    val bodyModifier = if (isOnMainTabs) {
        baseModifier.windowInsetsPadding(
            ScaffoldDefaultsInsets.only(WindowInsetsSides.Horizontal)
        )
    } else {
        baseModifier
    }
    content(bodyModifier)
}

@Composable
private fun MainNavHost(
    navController: NavHostController,
    authViewModel: AuthViewModel,
    selectedTabRoute: String,
    coursesInitialTab: Int,
    reducedMotion: Boolean,
    onSelectTopLevelTab: (String, Int?) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToTimetable: () -> Unit,
    onNavigateToTasks: () -> Unit,
    onNavigateToCourses: (Int) -> Unit,
    onNavigateToCourseDetail: (String) -> Unit,
    onNavigateToCourseDetailWithTab: (String, Int) -> Unit,
    onOpenPass: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTaskCalendar: () -> Unit,
    onNavigateToDonation: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenLogout: () -> Unit,
    triggerSync: () -> Unit,
    showSnackbar: (String) -> Unit,
    showSnackbarWithAction: (String, String, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = navController,
        startDestination = MAIN_TABS_ROUTE,
        enterTransition = { NavTransitions.topLevelEnter(reducedMotion) },
        exitTransition = { NavTransitions.topLevelExit(reducedMotion) },
        popEnterTransition = { NavTransitions.topLevelEnter(reducedMotion) },
        popExitTransition = { NavTransitions.topLevelExit(reducedMotion) },
        modifier = modifier
    ) {
        composable(
            route = MAIN_TABS_ROUTE,
            enterTransition = { EnterTransition.None },
            exitTransition = { NavTransitions.drillInExit(reducedMotion) },
            popEnterTransition = { NavTransitions.drillInPopEnter(reducedMotion) }
        ) {
            BackHandler(enabled = selectedTabRoute != Screen.Dashboard.route) {
                onSelectTopLevelTab(Screen.Dashboard.route, null)
            }
            TopLevelTabsHost(
                selectedTabRoute = selectedTabRoute,
                coursesInitialTab = coursesInitialTab,
                authViewModel = authViewModel,
                reducedMotion = reducedMotion,
                onNavigateToTimetable = onNavigateToTimetable,
                onNavigateToTasks = onNavigateToTasks,
                onNavigateToCourses = onNavigateToCourses,
                onNavigateToCourseDetail = onNavigateToCourseDetail,
                onNavigateToCourseDetailWithTab = onNavigateToCourseDetailWithTab,
                onOpenPass = onOpenPass,
                onOpenTaskCalendar = onOpenTaskCalendar,
                onOpenLogin = onOpenLogin,
                triggerSync = triggerSync,
                showSnackbar = showSnackbar,
                showSnackbarWithAction = showSnackbarWithAction
            )
        }
        composable(
            route = Screen.COURSE_DETAIL_ROUTE,
            arguments = listOf(
                navArgument(Screen.ARG_COURSE_ID) { type = NavType.StringType },
                navArgument(Screen.ARG_TAB) {
                    type = NavType.IntType
                    defaultValue = 0
                }
            ),
            enterTransition = { NavTransitions.drillInEnter(reducedMotion) },
            exitTransition = { NavTransitions.drillInExit(reducedMotion) },
            popEnterTransition = { NavTransitions.drillInPopEnter(reducedMotion) },
            popExitTransition = { NavTransitions.drillInPopExit(reducedMotion) }
        ) { backStackEntry ->
            val courseId = backStackEntry.arguments?.getString(Screen.ARG_COURSE_ID).orEmpty()
            val initialTab = backStackEntry.arguments?.getInt(Screen.ARG_TAB) ?: 0
            CourseDetailScreen(
                courseId = courseId,
                initialTab = initialTab,
                onNavigateBack = onNavigateBack
            )
        }
        composable(
            route = Screen.Pass.route,
            enterTransition = { NavTransitions.passEnter() },
            exitTransition = { NavTransitions.passExit(reducedMotion) },
            popEnterTransition = { NavTransitions.drillInPopEnter(reducedMotion) },
            popExitTransition = { NavTransitions.passExit(reducedMotion) }
        ) {
            NttuEPassScreen(
                onNavigateBack = onNavigateBack,
                onNavigateToSettings = onOpenSettings,
                onOpenLogin = onOpenLogin
            )
        }
        composable(
            route = Screen.Settings.route,
            enterTransition = { NavTransitions.drillInEnter(reducedMotion) },
            exitTransition = { NavTransitions.drillInExit(reducedMotion) },
            popEnterTransition = { NavTransitions.drillInPopEnter(reducedMotion) },
            popExitTransition = { NavTransitions.drillInPopExit(reducedMotion) }
        ) {
            SettingsScreen(
                onNavigateBack = onNavigateBack,
                onNavigateToDonation = onNavigateToDonation,
                onOpenLogin = onOpenLogin,
                onOpenLogout = onOpenLogout
            )
        }
        composable(
            route = Screen.Donation.route,
            enterTransition = { NavTransitions.drillInEnter(reducedMotion) },
            exitTransition = { NavTransitions.drillInExit(reducedMotion) },
            popEnterTransition = { NavTransitions.drillInPopEnter(reducedMotion) },
            popExitTransition = { NavTransitions.drillInPopExit(reducedMotion) }
        ) {
            DonationScreen(
                onNavigateBack = onNavigateBack
            )
        }
    }
}

/**
 * Retains visited top-level tabs in memory so switching tabs does zero re-composition,
 * zero layout for hidden tabs, zero GPU draw for hidden tabs, and uses a GPU-only
 * graphicsLayer alpha transition for the newly visible tab.
 */
@Composable
private fun TopLevelTabsHost(
    selectedTabRoute: String,
    coursesInitialTab: Int,
    authViewModel: AuthViewModel,
    reducedMotion: Boolean,
    onNavigateToTimetable: () -> Unit,
    onNavigateToTasks: () -> Unit,
    onNavigateToCourses: (Int) -> Unit,
    onNavigateToCourseDetail: (String) -> Unit,
    onNavigateToCourseDetailWithTab: (String, Int) -> Unit,
    onOpenPass: () -> Unit,
    onOpenTaskCalendar: () -> Unit,
    onOpenLogin: () -> Unit,
    triggerSync: () -> Unit,
    showSnackbar: (String) -> Unit,
    showSnackbarWithAction: (String, String, () -> Unit) -> Unit
) {
    val isSyncing by authViewModel.isSyncing.collectAsStateWithLifecycle()
    val mountedTabs = remember { mutableStateListOf(Screen.Dashboard.route) }
    if (selectedTabRoute !in mountedTabs) {
        mountedTabs.add(selectedTabRoute)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        mountedTabs.forEach { tabRoute ->
            key(tabRoute) {
                RetainedTabContainer(
                    visible = tabRoute == selectedTabRoute,
                    reducedMotion = reducedMotion
                ) {
                    when (tabRoute) {
                        Screen.Dashboard.route -> {
                            DashboardScreen(
                                onNavigateToTimetable = onNavigateToTimetable,
                                onNavigateToTasks = onNavigateToTasks,
                                onNavigateToCourses = onNavigateToCourses,
                                onNavigateToPass = onOpenPass,
                                onNavigateToTaskCalendar = onOpenTaskCalendar,
                                onOpenLogin = onOpenLogin,
                                isSyncing = isSyncing,
                                onSync = triggerSync
                            )
                        }
                        Screen.Timetable.route -> {
                            TimetableScreen(
                                onNavigateToCourseDetail = onNavigateToCourseDetail,
                                isSyncing = isSyncing,
                                onSync = triggerSync,
                                onShowMessage = showSnackbar
                            )
                        }
                        Screen.TaskCalendar.route -> {
                            TaskCalendarContent(
                                onNavigateToCourseDetail = onNavigateToCourseDetail,
                                isSyncing = isSyncing,
                                onSync = triggerSync,
                                onShowMessage = showSnackbar,
                                onShowActionMessage = showSnackbarWithAction
                            )
                        }
                        Screen.Courses.route -> {
                            CourseScreen(
                                initialTab = coursesInitialTab,
                                onNavigateToCourseDetail = onNavigateToCourseDetailWithTab,
                                isSyncing = isSyncing,
                                onSync = triggerSync,
                                onShowMessage = showSnackbar
                            )
                        }
                        Screen.Tasks.route -> {
                            TaskScreen(
                                onNavigateToCourseDetail = onNavigateToCourseDetail,
                                isSyncing = isSyncing,
                                onSync = triggerSync,
                                onShowMessage = showSnackbar,
                                onShowActionMessage = showSnackbarWithAction
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RetainedTabContainer(
    visible: Boolean,
    reducedMotion: Boolean,
    content: @Composable () -> Unit
) {
    val alphaAnim = remember { Animatable(if (visible) 1f else 0f) }

    LaunchedEffect(visible, reducedMotion) {
        if (visible) {
            if (reducedMotion) {
                alphaAnim.snapTo(1f)
            } else {
                alphaAnim.snapTo(0.92f)
                alphaAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MotionTokens.Fast,
                        easing = MotionTokens.EmphasizedDecelerate
                    )
                )
            }
        } else {
            alphaAnim.snapTo(0f)
        }
    }

    val slotModifier = if (visible) {
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = alphaAnim.value }
    } else {
        Modifier
            .fillMaxSize()
            .clearAndSetSemantics {}
            .layout { _, _ -> layout(0, 0) {} }
    }

    Box(modifier = slotModifier) {
        content()
    }
}

@Composable
private fun MainDialogLayer(
    showLoginDialog: Boolean,
    showLogoutDialog: Boolean,
    authViewModel: AuthViewModel,
    onLoginSuccess: (String) -> Unit,
    onDismissLogin: () -> Unit,
    onLogoutConfirm: (Boolean) -> Unit,
    onDismissLogout: () -> Unit
) {
    if (!showLoginDialog && !showLogoutDialog) return
    val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val currentStudentId = (authUiState as? AuthUiState.Success)?.studentId

    GlobalDialogHost(
        showLoginDialog = showLoginDialog,
        showLogoutDialog = showLogoutDialog,
        currentStudentId = currentStudentId,
        authViewModel = authViewModel,
        onLoginSuccess = onLoginSuccess,
        onDismissLogin = onDismissLogin,
        onLogoutConfirm = onLogoutConfirm,
        onDismissLogout = onDismissLogout
    )
}

private const val PREFS_UI_FLAGS = "nttu_ui_prefs"
private const val KEY_NOTIF_PERMISSION_PROMPTED = "notif_permission_prompted"

private val ScaffoldDefaultsInsets: WindowInsets
    @Composable get() = androidx.compose.material3.ScaffoldDefaults.contentWindowInsets
