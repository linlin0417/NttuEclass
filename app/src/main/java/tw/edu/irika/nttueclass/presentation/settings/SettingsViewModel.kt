package tw.edu.irika.nttueclass.presentation.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferences
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.local.preferences.ThemeMode
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import tw.edu.irika.nttueclass.pass.crypto.NttuCryptoManager
import tw.edu.irika.nttueclass.worker.SyncWorkScheduler
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel(
    private val prefsRepository: AppPreferencesRepository,
    private val authSessionManager: IAuthSessionManager,
    private val storage: SecureCredentialStorage,
    private val dispatchers: DispatcherProvider,
    private val checkExactAlarmPermission: () -> Boolean = { true },
    private val checkNotificationPermission: () -> Boolean = { true },
    private val onClassReminderScheduleChanged: suspend () -> Unit = {},
    private val onSyncScheduleChanged: suspend () -> Unit = {}
) : ViewModel() {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        prefsRepository: AppPreferencesRepository,
        authSessionManager: IAuthSessionManager,
        storage: SecureCredentialStorage,
        classReminderScheduler: ClassReminderScheduler,
        syncWorkScheduler: SyncWorkScheduler,
        dispatchers: DispatcherProvider
    ) : this(
        prefsRepository = prefsRepository,
        authSessionManager = authSessionManager,
        storage = storage,
        dispatchers = dispatchers,
        checkExactAlarmPermission = { classReminderScheduler.canScheduleExactAlarms() },
        checkNotificationPermission = {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        },
        onClassReminderScheduleChanged = { classReminderScheduler.syncScheduleFromDb() },
        onSyncScheduleChanged = { syncWorkScheduler.syncScheduleFromPrefs() }
    )

    private val initialToken = storage.getSpecialToken().orEmpty()
    private val initialTokenStatus = NttuCryptoManager.maskToken(
        NttuCryptoManager.normalizeToken(initialToken)
    )
    private val _tokenInput = MutableStateFlow(initialToken)
    private val _savedToken = MutableStateFlow(initialToken)
    private val _exactAlarmGranted = MutableStateFlow(checkExactAlarmPermission())
    private val _notificationPermissionGranted = MutableStateFlow(checkNotificationPermission())

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val permissionStateFlow = combine(
        _exactAlarmGranted,
        _notificationPermissionGranted
    ) { exactGranted, notifGranted -> exactGranted to notifGranted }

    private val savedTokenStatusFlow = _savedToken
        .map { NttuCryptoManager.maskToken(NttuCryptoManager.normalizeToken(it)) }
        .distinctUntilChanged()

    val uiState: StateFlow<SettingsUiState> = combine(
        prefsRepository.preferencesFlow,
        authSessionManager.sessionState,
        _tokenInput,
        savedTokenStatusFlow,
        permissionStateFlow
    ) { prefs: AppPreferences, session: SessionState, tokenIn: String, tokenStatusText: String, permissions: Pair<Boolean, Boolean> ->
        val (exactGranted, notifGranted) = permissions
        val notif = prefs.notifications
        val studentId = when (session) {
            is SessionState.Authenticated -> session.studentId
            is SessionState.Refreshing -> session.studentId
            is SessionState.ReauthRequired -> session.studentId
            is SessionState.LockedOut -> session.studentId
            SessionState.Authenticating, SessionState.LoggedOut -> authSessionManager.currentStudentId()
        }
        SettingsUiState(
            sessionState = session,
            studentId = studentId,
            autoReloginEnabled = prefs.autoReloginEnabled,
            hasNotificationPermission = notifGranted,
            classReminderEnabled = notif.classReminderEnabled,
            classReminderLeadMinutes = notif.classReminderLeadMinutes,
            consecutiveClassesFirstOnly = notif.consecutiveClassesFirstOnly,
            canScheduleExactAlarms = exactGranted,
            taskAlertEnabled = notif.taskAlertEnabled,
            taskAlertMilestonesHours = notif.taskAlertMilestonesHours.toImmutableSet(),
            announcementAlertEnabled = notif.announcementAlertEnabled,
            bundleAnnouncements = notif.bundleAnnouncements,
            authAlertEnabled = notif.authAlertEnabled,
            quietHoursEnabled = notif.quietHoursEnabled,
            quietStartHour = notif.quietStartHour,
            quietStartMinute = notif.quietStartMinute,
            quietEndHour = notif.quietEndHour,
            quietEndMinute = notif.quietEndMinute,
            syncIntervalHours = notif.syncIntervalHours,
            syncWifiOnly = notif.syncWifiOnly,
            themeMode = prefs.themeMode,
            reducedMotion = prefs.reducedMotion,
            tokenInput = tokenIn,
            tokenStatusText = tokenStatusText
        )
    }.flowOn(dispatchers.default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsUiState(
                sessionState = authSessionManager.sessionState.value,
                tokenInput = initialToken,
                tokenStatusText = initialTokenStatus,
                hasNotificationPermission = _notificationPermissionGranted.value,
                canScheduleExactAlarms = _exactAlarmGranted.value
            )
        )

    fun refreshExactAlarmPermission() {
        _exactAlarmGranted.value = checkExactAlarmPermission()
    }

    fun refreshNotificationPermission() {
        _notificationPermissionGranted.value = checkNotificationPermission()
    }

    fun refreshPermissions() {
        _exactAlarmGranted.value = checkExactAlarmPermission()
        _notificationPermissionGranted.value = checkNotificationPermission()
    }

    fun setAutoReloginEnabled(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setAutoReloginEnabled(enabled)
            if (enabled) {
                val current = authSessionManager.sessionState.value
                if (current is SessionState.ReauthRequired &&
                    current.reason == ReauthReason.AUTO_RELOGIN_DISABLED &&
                    storage.hasSavedCredentials()
                ) {
                    authSessionManager.onRefreshSucceeded(current.studentId)
                }
            }
        }
    }

    fun setClassReminderEnabled(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setClassReminderEnabled(enabled)
            runCatching { onClassReminderScheduleChanged() }
        }
    }

    fun setClassReminderLeadMinutes(minutes: Int) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setClassReminderLeadMinutes(minutes)
            runCatching { onClassReminderScheduleChanged() }
        }
    }

    fun setConsecutiveClassesFirstOnly(firstOnly: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setConsecutiveClassesFirstOnly(firstOnly)
            runCatching { onClassReminderScheduleChanged() }
        }
    }

    fun setTaskAlertEnabled(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setTaskAlertEnabled(enabled)
        }
    }

    fun toggleTaskAlertMilestone(hours: Int) {
        viewModelScope.launch(dispatchers.io) {
            val current = prefsRepository.getTaskAlertMilestonesHours().toMutableSet()
            if (!current.add(hours)) {
                current.remove(hours)
            }
            prefsRepository.setTaskAlertMilestonesHours(current)
        }
    }

    fun setAnnouncementAlertEnabled(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setAnnouncementAlertEnabled(enabled)
        }
    }

    fun setBundleAnnouncements(bundle: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setBundleAnnouncements(bundle)
        }
    }

    fun setAuthAlertEnabled(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setAuthAlertEnabled(enabled)
        }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setQuietHoursEnabled(enabled)
        }
    }

    fun setQuietStartTime(hour: Int, minute: Int) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setQuietStartHour(hour.coerceIn(0, 23))
            prefsRepository.setQuietStartMinute(minute.coerceIn(0, 59))
        }
    }

    fun setQuietEndTime(hour: Int, minute: Int) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setQuietEndHour(hour.coerceIn(0, 23))
            prefsRepository.setQuietEndMinute(minute.coerceIn(0, 59))
        }
    }

    fun setSyncIntervalHours(hours: Int) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setSyncIntervalHours(hours)
            runCatching { onSyncScheduleChanged() }
        }
    }

    fun setSyncWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setSyncWifiOnly(wifiOnly)
            runCatching { onSyncScheduleChanged() }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setThemeMode(mode)
        }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            prefsRepository.setReducedMotion(enabled)
        }
    }

    fun onTokenInputChange(input: String) {
        _tokenInput.value = input
    }

    fun saveToken() {
        val trimmed = _tokenInput.value.trim()
        _savedToken.value = trimmed
        _tokenInput.value = trimmed
        _events.tryEmit("已儲存專屬 Token")
        viewModelScope.launch(dispatchers.io) {
            storage.saveSpecialToken(trimmed)
        }
    }

    fun clearToken() {
        _savedToken.value = ""
        _tokenInput.value = ""
        _events.tryEmit("已清除 Token")
        viewModelScope.launch(dispatchers.io) {
            storage.saveSpecialToken("")
        }
    }
}
