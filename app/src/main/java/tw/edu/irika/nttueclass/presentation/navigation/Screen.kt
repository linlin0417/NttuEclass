package tw.edu.irika.nttueclass.presentation.navigation

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(
    val route: String,
    val title: String,
    val icon: ImageVector
) {
    // 5 top-level tabs (TaskCalendar placed in the center)
    data object Dashboard : Screen("dashboard", "首頁", Icons.Default.Home)
    data object Timetable : Screen("timetable", "課表", Icons.Default.CalendarMonth)
    data object TaskCalendar : Screen("task_calendar", "日曆", Icons.AutoMirrored.Filled.EventNote)
    data object Courses : Screen("courses", "課程", Icons.AutoMirrored.Filled.MenuBook)
    data object Tasks : Screen("tasks", "作業", Icons.Default.CheckCircle)

    // Secondary routes (top & bottom bars hidden)
    data object CourseDetail : Screen(COURSE_DETAIL_ROUTE, "課程詳情", Icons.AutoMirrored.Filled.MenuBook)
    data object Pass : Screen("pass", "通行證", Icons.Default.QrCode)
    data object Settings : Screen("settings", "設定", Icons.Default.Settings)
    data object Donation : Screen("donation", "贊助支持", Icons.Default.Favorite)

    companion object {
        val bottomNavScreens: List<Screen> by lazy {
            listOf(Dashboard, Timetable, TaskCalendar, Courses, Tasks)
        }

        const val ARG_COURSE_ID = "courseId"
        const val ARG_TAB = "tab"

        const val COURSES_ROUTE = "courses?tab={tab}"
        fun coursesRoute(tab: Int = 0): String = "courses?tab=$tab"

        const val COURSE_DETAIL_ROUTE = "course_detail/{courseId}?tab={tab}"
        fun courseDetailRoute(courseId: String, tab: Int = 0): String =
            "course_detail/${Uri.encode(courseId)}?tab=$tab"

        fun isTopLevelRoute(route: String?): Boolean {
            if (route == null) return false
            return route == Dashboard.route ||
                route == Timetable.route ||
                route == TaskCalendar.route ||
                route.startsWith(Courses.route) ||
                route == Tasks.route
        }
    }
}
