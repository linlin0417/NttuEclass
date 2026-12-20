package tw.edu.irika.nttueclass.data.local.preferences

import androidx.compose.runtime.Immutable

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Immutable
data class NotificationPreferences(
    val classReminderEnabled: Boolean = true,
    val classReminderLeadMinutes: Int = 15, // options: 5, 10, 15, 30, 60
    val consecutiveClassesFirstOnly: Boolean = true,
    val taskAlertEnabled: Boolean = true,
    val taskAlertMilestonesHours: Set<Int> = setOf(72, 24, 3), // options: 72, 24, 3, 1
    val announcementAlertEnabled: Boolean = true,
    val bundleAnnouncements: Boolean = true,
    val authAlertEnabled: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietStartMinute: Int = 0,
    val quietEndHour: Int = 7,
    val quietEndMinute: Int = 0,
    val syncIntervalHours: Int = 4, // options: 0=off, 1, 2, 4, 6, 12
    val syncWifiOnly: Boolean = false
)

@Immutable
data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val reducedMotion: Boolean = false,
    val autoReloginEnabled: Boolean = true,
    val notifications: NotificationPreferences = NotificationPreferences()
)
