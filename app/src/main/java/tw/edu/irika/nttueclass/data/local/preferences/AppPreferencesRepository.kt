package tw.edu.irika.nttueclass.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.di.DispatcherProvider
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nttu_app_prefs"
)

@Singleton
class AppPreferencesRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider
) {
    private val dataStore = context.appPreferencesDataStore

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val AUTO_RELOGIN_ENABLED = booleanPreferencesKey("auto_relogin_enabled")

        val CLASS_REMINDER_ENABLED = booleanPreferencesKey("class_reminder_enabled")
        val CLASS_REMINDER_LEAD_MINUTES = intPreferencesKey("class_reminder_lead_minutes")
        val CONSECUTIVE_CLASSES_FIRST_ONLY = booleanPreferencesKey("consecutive_classes_first_only")
        val TASK_ALERT_ENABLED = booleanPreferencesKey("task_alert_enabled")
        val TASK_ALERT_MILESTONES_HOURS = stringSetPreferencesKey("task_alert_milestones_hours")
        val ANNOUNCEMENT_ALERT_ENABLED = booleanPreferencesKey("announcement_alert_enabled")
        val BUNDLE_ANNOUNCEMENTS = booleanPreferencesKey("bundle_announcements")
        val AUTH_ALERT_ENABLED = booleanPreferencesKey("auth_alert_enabled")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_START_HOUR = intPreferencesKey("quiet_start_hour")
        val QUIET_START_MINUTE = intPreferencesKey("quiet_start_minute")
        val QUIET_END_HOUR = intPreferencesKey("quiet_end_hour")
        val QUIET_END_MINUTE = intPreferencesKey("quiet_end_minute")
        val SYNC_INTERVAL_HOURS = intPreferencesKey("sync_interval_hours")
        val SYNC_WIFI_ONLY = booleanPreferencesKey("sync_wifi_only")

        val LAST_SYNC_TIMESTAMP = longPreferencesKey("last_sync_timestamp")
        val LAST_APP_VERSION_CODE = intPreferencesKey("last_app_version_code")
    }

    private val rawData: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    val preferencesFlow: Flow<AppPreferences> = rawData
        .map { prefs -> mapPreferences(prefs) }
        .flowOn(dispatchers.io)

    val lastSyncTimestamp: Flow<Long> = rawData
        .map { prefs -> prefs[Keys.LAST_SYNC_TIMESTAMP] ?: 0L }
        .flowOn(dispatchers.io)

    val lastAppVersionCode: Flow<Int> = rawData
        .map { prefs -> prefs[Keys.LAST_APP_VERSION_CODE] ?: 0 }
        .flowOn(dispatchers.io)

    private fun mapPreferences(prefs: Preferences): AppPreferences {
        val defaultNotif = NotificationPreferences()
        val themeMode = prefs[Keys.THEME_MODE]
            ?.let { raw -> runCatching { ThemeMode.valueOf(raw) }.getOrNull() }
            ?: ThemeMode.SYSTEM
        val milestones = prefs[Keys.TASK_ALERT_MILESTONES_HOURS]
            ?.mapNotNull { it.toIntOrNull() }
            ?.toSet()
            ?: defaultNotif.taskAlertMilestonesHours

        return AppPreferences(
            themeMode = themeMode,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            autoReloginEnabled = prefs[Keys.AUTO_RELOGIN_ENABLED] ?: true,
            notifications = NotificationPreferences(
                classReminderEnabled = prefs[Keys.CLASS_REMINDER_ENABLED] ?: defaultNotif.classReminderEnabled,
                classReminderLeadMinutes = prefs[Keys.CLASS_REMINDER_LEAD_MINUTES] ?: defaultNotif.classReminderLeadMinutes,
                consecutiveClassesFirstOnly = prefs[Keys.CONSECUTIVE_CLASSES_FIRST_ONLY] ?: defaultNotif.consecutiveClassesFirstOnly,
                taskAlertEnabled = prefs[Keys.TASK_ALERT_ENABLED] ?: defaultNotif.taskAlertEnabled,
                taskAlertMilestonesHours = milestones,
                announcementAlertEnabled = prefs[Keys.ANNOUNCEMENT_ALERT_ENABLED] ?: defaultNotif.announcementAlertEnabled,
                bundleAnnouncements = prefs[Keys.BUNDLE_ANNOUNCEMENTS] ?: defaultNotif.bundleAnnouncements,
                authAlertEnabled = prefs[Keys.AUTH_ALERT_ENABLED] ?: defaultNotif.authAlertEnabled,
                quietHoursEnabled = prefs[Keys.QUIET_HOURS_ENABLED] ?: defaultNotif.quietHoursEnabled,
                quietStartHour = prefs[Keys.QUIET_START_HOUR] ?: defaultNotif.quietStartHour,
                quietStartMinute = prefs[Keys.QUIET_START_MINUTE] ?: defaultNotif.quietStartMinute,
                quietEndHour = prefs[Keys.QUIET_END_HOUR] ?: defaultNotif.quietEndHour,
                quietEndMinute = prefs[Keys.QUIET_END_MINUTE] ?: defaultNotif.quietEndMinute,
                syncIntervalHours = prefs[Keys.SYNC_INTERVAL_HOURS] ?: defaultNotif.syncIntervalHours,
                syncWifiOnly = prefs[Keys.SYNC_WIFI_ONLY] ?: defaultNotif.syncWifiOnly
            )
        )
    }

    suspend fun getPreferences(): AppPreferences = preferencesFlow.first()

    suspend fun getThemeMode(): ThemeMode = getPreferences().themeMode
    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.THEME_MODE] = mode.name }

    suspend fun getReducedMotion(): Boolean = getPreferences().reducedMotion
    suspend fun setReducedMotion(enabled: Boolean) = edit { it[Keys.REDUCED_MOTION] = enabled }

    suspend fun getAutoReloginEnabled(): Boolean = getPreferences().autoReloginEnabled
    suspend fun setAutoReloginEnabled(enabled: Boolean) = edit { it[Keys.AUTO_RELOGIN_ENABLED] = enabled }

    suspend fun getClassReminderEnabled(): Boolean = getPreferences().notifications.classReminderEnabled
    suspend fun setClassReminderEnabled(enabled: Boolean) = edit { it[Keys.CLASS_REMINDER_ENABLED] = enabled }

    suspend fun getClassReminderLeadMinutes(): Int = getPreferences().notifications.classReminderLeadMinutes
    suspend fun setClassReminderLeadMinutes(minutes: Int) = edit { it[Keys.CLASS_REMINDER_LEAD_MINUTES] = minutes }

    suspend fun getConsecutiveClassesFirstOnly(): Boolean = getPreferences().notifications.consecutiveClassesFirstOnly
    suspend fun setConsecutiveClassesFirstOnly(firstOnly: Boolean) = edit { it[Keys.CONSECUTIVE_CLASSES_FIRST_ONLY] = firstOnly }

    suspend fun getTaskAlertEnabled(): Boolean = getPreferences().notifications.taskAlertEnabled
    suspend fun setTaskAlertEnabled(enabled: Boolean) = edit { it[Keys.TASK_ALERT_ENABLED] = enabled }

    suspend fun getTaskAlertMilestonesHours(): Set<Int> = getPreferences().notifications.taskAlertMilestonesHours
    suspend fun setTaskAlertMilestonesHours(hours: Set<Int>) = edit {
        it[Keys.TASK_ALERT_MILESTONES_HOURS] = hours.map { h -> h.toString() }.toSet()
    }

    suspend fun getAnnouncementAlertEnabled(): Boolean = getPreferences().notifications.announcementAlertEnabled
    suspend fun setAnnouncementAlertEnabled(enabled: Boolean) = edit { it[Keys.ANNOUNCEMENT_ALERT_ENABLED] = enabled }

    suspend fun getBundleAnnouncements(): Boolean = getPreferences().notifications.bundleAnnouncements
    suspend fun setBundleAnnouncements(bundle: Boolean) = edit { it[Keys.BUNDLE_ANNOUNCEMENTS] = bundle }

    suspend fun getAuthAlertEnabled(): Boolean = getPreferences().notifications.authAlertEnabled
    suspend fun setAuthAlertEnabled(enabled: Boolean) = edit { it[Keys.AUTH_ALERT_ENABLED] = enabled }

    suspend fun getQuietHoursEnabled(): Boolean = getPreferences().notifications.quietHoursEnabled
    suspend fun setQuietHoursEnabled(enabled: Boolean) = edit { it[Keys.QUIET_HOURS_ENABLED] = enabled }

    suspend fun getQuietStartHour(): Int = getPreferences().notifications.quietStartHour
    suspend fun setQuietStartHour(hour: Int) = edit { it[Keys.QUIET_START_HOUR] = hour }

    suspend fun getQuietStartMinute(): Int = getPreferences().notifications.quietStartMinute
    suspend fun setQuietStartMinute(minute: Int) = edit { it[Keys.QUIET_START_MINUTE] = minute }

    suspend fun getQuietEndHour(): Int = getPreferences().notifications.quietEndHour
    suspend fun setQuietEndHour(hour: Int) = edit { it[Keys.QUIET_END_HOUR] = hour }

    suspend fun getQuietEndMinute(): Int = getPreferences().notifications.quietEndMinute
    suspend fun setQuietEndMinute(minute: Int) = edit { it[Keys.QUIET_END_MINUTE] = minute }

    suspend fun getSyncIntervalHours(): Int = getPreferences().notifications.syncIntervalHours
    suspend fun setSyncIntervalHours(hours: Int) = edit { it[Keys.SYNC_INTERVAL_HOURS] = hours }

    suspend fun getSyncWifiOnly(): Boolean = getPreferences().notifications.syncWifiOnly
    suspend fun setSyncWifiOnly(wifiOnly: Boolean) = edit { it[Keys.SYNC_WIFI_ONLY] = wifiOnly }

    suspend fun getLastSyncTimestamp(): Long = lastSyncTimestamp.first()
    suspend fun setLastSyncTimestamp(timestamp: Long) = edit { it[Keys.LAST_SYNC_TIMESTAMP] = timestamp }

    suspend fun getLastAppVersionCode(): Int = lastAppVersionCode.first()
    suspend fun setLastAppVersionCode(versionCode: Int) = edit { it[Keys.LAST_APP_VERSION_CODE] = versionCode }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        withContext(dispatchers.io) {
            dataStore.edit(block)
        }
    }
}
