package tw.edu.irika.nttueclass.presentation.common

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import tw.edu.irika.nttueclass.BuildConfig
import tw.edu.irika.nttueclass.DeepLinkTarget
import tw.edu.irika.nttueclass.data.local.preferences.ThemeMode
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.presentation.auth.AuthUiState
import tw.edu.irika.nttueclass.presentation.auth.AuthViewModel
import tw.edu.irika.nttueclass.presentation.auth.SyncUiEvent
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
import tw.edu.irika.nttueclass.ui.motion.NavTransitions
import tw.edu.irika.nttueclass.ui.motion.ProvideReducedMotion
import tw.edu.irika.nttueclass.ui.theme.NttuEclassTheme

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
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val uiPrefs = remember(context) {
        context.getSharedPreferences(PREFS_UI_FLAGS, Context.MODE_PRIVATE)
    }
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

    val displayVersionCode = remember(context) {
        try {
            val pInfo = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
            pInfo.longVersionCode
        } catch (_: Exception) {
            BuildConfig.VERSION_CODE.toLong()
        }
    }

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

    fun requestNotificationPermissionOnce() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) return
        val alreadyPrompted = uiPrefs.getBoolean(KEY_NOTIF_PERMISSION_PROMPTED, false)
        if (!alreadyPrompted) {
            uiPrefs.edit().putBoolean(KEY_NOTIF_PERMISSION_PROMPTED, true).apply()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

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

    val navigateToTopLevelTab: (String, Boolean) -> Unit = remember(navController) {
        { route, restoreTabState ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = restoreTabState
            }
        }
    }
    val onNavigateBack: () -> Unit = remember(navController) {
        { navController.popBackStack() }
    }
    val onNavigateToTimetable: () -> Unit = remember(navigateToTopLevelTab) {
        { navigateToTopLevelTab(Screen.Timetable.route, true) }
    }
    val onNavigateToTasks: () -> Unit = remember(navigateToTopLevelTab) {
        { navigateToTopLevelTab(Screen.Tasks.route, true) }
    }
    val onNavigateToCourses: (Int) -> Unit = remember(navigateToTopLevelTab) {
        { tab -> navigateToTopLevelTab(Screen.coursesRoute(tab), false) }
    }
    val onOpenPass: () -> Unit = remember(navController) {
        {
            navController.navigate(Screen.Pass.route) {
                launchSingleTop = true
            }
        }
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
    val onLogoutConfirm: () -> Unit = remember(authViewModel) {
        {
            showLogoutDialog = false
            authViewModel.logout()
        }
    }
    val onLoginSuccess: (String) -> Unit = { _ ->
        showLoginDialog = false
        requestNotificationPermissionOnce()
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
                navigateToTopLevelTab(Screen.Timetable.route, true)
            }
            route == NotificationHelper.ROUTE_TASKS -> {
                navigateToTopLevelTab(Screen.Tasks.route, true)
            }
            route == NotificationHelper.ROUTE_COURSES -> {
                navigateToTopLevelTab(Screen.coursesRoute(tab), target.initialTab == null)
            }
            route == NotificationHelper.ROUTE_DASHBOARD -> {
                navigateToTopLevelTab(Screen.Dashboard.route, true)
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
                        onNavigateToTopLevelTab = navigateToTopLevelTab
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
                        reducedMotion = reducedMotion,
                        onNavigateBack = onNavigateBack,
                        onNavigateToTimetable = onNavigateToTimetable,
                        onNavigateToTasks = onNavigateToTasks,
                        onNavigateToCourses = onNavigateToCourses,
                        onNavigateToCourseDetail = onNavigateToCourseDetail,
                        onNavigateToCourseDetailWithTab = onNavigateToCourseDetailWithTab,
                        onOpenPass = onOpenPass,
                        onOpenSettings = onOpenSettings,
                        onNavigateToDonation = onNavigateToDonation,
                        onOpenLogin = onOpenLogin,
                        onOpenLogout = onOpenLogout,
                        triggerSync = triggerSync,
                        showSnackbar = showSnackbar,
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
    val isLoggedIn = sessionState is SessionState.Authenticated || sessionState is SessionState.Refreshing
    LaunchedEffect(isLoggedIn, displayVersionCode) {
        if (isLoggedIn) {
            authViewModel.checkSmartSync(displayVersionCode)
        }
    }
}

@Composable
private fun MainTopChrome(
    navController: NavHostController,
    authViewModel: AuthViewModel,
    onOpenPass: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit,
    triggerSync: () -> Unit
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    if (!Screen.isTopLevelRoute(currentRoute)) return

    val sessionState by authViewModel.sessionState.collectAsStateWithLifecycle()
    val isSyncing by authViewModel.isSyncing.collectAsStateWithLifecycle()
    val isLoggedIn = sessionState is SessionState.Authenticated || sessionState is SessionState.Refreshing
    val currentScreen = remember(currentRoute) {
        when {
            currentRoute == Screen.Dashboard.route -> Screen.Dashboard
            currentRoute == Screen.Timetable.route -> Screen.Timetable
            currentRoute?.startsWith(Screen.Courses.route) == true -> Screen.Courses
            currentRoute == Screen.Tasks.route -> Screen.Tasks
            currentRoute?.startsWith("course_detail") == true -> Screen.CourseDetail
            currentRoute == Screen.Pass.route -> Screen.Pass
            currentRoute == Screen.Settings.route -> Screen.Settings
            currentRoute == Screen.Donation.route -> Screen.Donation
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
            onReauthClick = onOpenLogin
        )
    }
}

@Composable
private fun MainBottomChrome(
    navController: NavHostController,
    onNavigateToTopLevelTab: (String, Boolean) -> Unit
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    if (!Screen.isTopLevelRoute(currentRoute)) return

    val onNavigate = remember(onNavigateToTopLevelTab) {
        { screen: Screen ->
            val targetRoute = if (screen == Screen.Courses) {
                Screen.coursesRoute(0)
            } else {
                screen.route
            }
            onNavigateToTopLevelTab(targetRoute, true)
        }
    }

    AppBottomBar(
        currentRoute = currentRoute,
        onNavigate = onNavigate
    )
}

@Composable
private fun MainScaffoldBody(
    navController: NavHostController,
    innerPadding: PaddingValues,
    content: @Composable (Modifier) -> Unit
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val isTopLevel = Screen.isTopLevelRoute(navBackStackEntry?.destination?.route)
    val baseModifier = remember(innerPadding) {
        Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .consumeWindowInsets(innerPadding)
    }
    val bodyModifier = if (isTopLevel) {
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
    reducedMotion: Boolean,
    onNavigateBack: () -> Unit,
    onNavigateToTimetable: () -> Unit,
    onNavigateToTasks: () -> Unit,
    onNavigateToCourses: (Int) -> Unit,
    onNavigateToCourseDetail: (String) -> Unit,
    onNavigateToCourseDetailWithTab: (String, Int) -> Unit,
    onOpenPass: () -> Unit,
    onOpenSettings: () -> Unit,
    onNavigateToDonation: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenLogout: () -> Unit,
    triggerSync: () -> Unit,
    showSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = navController,
        startDestination = Screen.Dashboard.route,
        enterTransition = { NavTransitions.topLevelEnter(reducedMotion) },
        exitTransition = { NavTransitions.topLevelExit(reducedMotion) },
        popEnterTransition = { NavTransitions.topLevelEnter(reducedMotion) },
        popExitTransition = { NavTransitions.topLevelExit(reducedMotion) },
        modifier = modifier
    ) {
        composable(
            route = Screen.Dashboard.route,
            enterTransition = { NavTransitions.topLevelEnter(reducedMotion) },
            exitTransition = { NavTransitions.topLevelExit(reducedMotion) }
        ) {
            val isSyncing by authViewModel.isSyncing.collectAsStateWithLifecycle()
            DashboardScreen(
                onNavigateToTimetable = onNavigateToTimetable,
                onNavigateToTasks = onNavigateToTasks,
                onNavigateToCourses = onNavigateToCourses,
                onNavigateToPass = onOpenPass,
                onOpenLogin = onOpenLogin,
                isSyncing = isSyncing,
                onSync = triggerSync
            )
        }
        composable(
            route = Screen.Timetable.route,
            enterTransition = { NavTransitions.topLevelEnter(reducedMotion) },
            exitTransition = { NavTransitions.topLevelExit(reducedMotion) }
        ) {
            val isSyncing by authViewModel.isSyncing.collectAsStateWithLifecycle()
            TimetableScreen(
                onNavigateToCourseDetail = onNavigateToCourseDetail,
                isSyncing = isSyncing,
                onSync = triggerSync,
                onShowMessage = showSnackbar
            )
        }
        composable(
            route = Screen.COURSES_ROUTE,
            arguments = listOf(
                navArgument(Screen.ARG_TAB) {
                    type = NavType.IntType
                    defaultValue = 0
                }
            ),
            enterTransition = { NavTransitions.topLevelEnter(reducedMotion) },
            exitTransition = { NavTransitions.topLevelExit(reducedMotion) }
        ) { backStackEntry ->
            val isSyncing by authViewModel.isSyncing.collectAsStateWithLifecycle()
            val initialTab = backStackEntry.arguments?.getInt(Screen.ARG_TAB) ?: 0
            CourseScreen(
                initialTab = initialTab,
                onNavigateToCourseDetail = onNavigateToCourseDetailWithTab,
                isSyncing = isSyncing,
                onSync = triggerSync,
                onShowMessage = showSnackbar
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
            route = Screen.Tasks.route,
            enterTransition = { NavTransitions.topLevelEnter(reducedMotion) },
            exitTransition = { NavTransitions.topLevelExit(reducedMotion) }
        ) {
            val isSyncing by authViewModel.isSyncing.collectAsStateWithLifecycle()
            TaskScreen(
                onNavigateToCourseDetail = onNavigateToCourseDetail,
                isSyncing = isSyncing,
                onSync = triggerSync,
                onShowMessage = showSnackbar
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

@Composable
private fun MainDialogLayer(
    showLoginDialog: Boolean,
    showLogoutDialog: Boolean,
    authViewModel: AuthViewModel,
    onLoginSuccess: (String) -> Unit,
    onDismissLogin: () -> Unit,
    onLogoutConfirm: () -> Unit,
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
