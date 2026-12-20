package tw.edu.irika.nttueclass.presentation.settings

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import tw.edu.irika.nttueclass.data.local.preferences.ThemeMode
import tw.edu.irika.nttueclass.domain.auth.SessionState

@Immutable
data class SettingsUiState(
    val sessionState: SessionState = SessionState.LoggedOut,
    val studentId: String? = null,
    val autoReloginEnabled: Boolean = true,

    // Notifications
    val hasNotificationPermission: Boolean = true,
    val classReminderEnabled: Boolean = true,
    val classReminderLeadMinutes: Int = 15,
    val consecutiveClassesFirstOnly: Boolean = true,
    val canScheduleExactAlarms: Boolean = true,
    val taskAlertEnabled: Boolean = true,
    val taskAlertMilestonesHours: ImmutableSet<Int> = persistentSetOf(72, 24, 3),
    val announcementAlertEnabled: Boolean = true,
    val bundleAnnouncements: Boolean = true,
    val authAlertEnabled: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietStartMinute: Int = 0,
    val quietEndHour: Int = 7,
    val quietEndMinute: Int = 0,

    // Background sync
    val syncIntervalHours: Int = 4,
    val syncWifiOnly: Boolean = false,

    // Appearance & motion
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val reducedMotion: Boolean = false,

    // NttuEPass Token
    val tokenInput: String = "",
    val tokenStatusText: String = ""
) {
    val isAuthenticated: Boolean
        get() = sessionState is SessionState.Authenticated
}
