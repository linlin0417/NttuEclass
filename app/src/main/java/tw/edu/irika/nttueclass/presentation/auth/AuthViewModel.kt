package tw.edu.irika.nttueclass.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferences
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.remote.auth.AuthManager
import tw.edu.irika.nttueclass.data.remote.auth.AuthResult
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ILogoutCoordinator
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.repository.IDataSyncCoordinator
import tw.edu.irika.nttueclass.domain.repository.SyncSummary
import tw.edu.irika.nttueclass.worker.SyncWorkScheduler
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class AuthViewModel(
    private val authManager: AuthManager,
    private val authSessionManager: IAuthSessionManager,
    private val logoutCoordinator: ILogoutCoordinator,
    private val dataSyncCoordinator: IDataSyncCoordinator,
    private val dispatchers: DispatcherProvider,
    private val appPreferencesRepository: AppPreferencesRepository? = null,
    private val onSyncScheduleFromPrefs: suspend () -> Unit = {}
) : ViewModel() {

    @Inject
    constructor(
        authManager: AuthManager,
        authSessionManager: IAuthSessionManager,
        logoutCoordinator: ILogoutCoordinator,
        dataSyncCoordinator: IDataSyncCoordinator,
        syncWorkScheduler: SyncWorkScheduler,
        appPreferencesRepository: AppPreferencesRepository,
        dispatchers: DispatcherProvider
    ) : this(
        authManager = authManager,
        authSessionManager = authSessionManager,
        logoutCoordinator = logoutCoordinator,
        dataSyncCoordinator = dataSyncCoordinator,
        dispatchers = dispatchers,
        appPreferencesRepository = appPreferencesRepository,
        onSyncScheduleFromPrefs = { syncWorkScheduler.syncScheduleFromPrefs() }
    )

    private val syncInProgress = AtomicBoolean(false)

    private val _isLoggingIn = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _loginErrorMessage = MutableStateFlow<String?>(null)
    private val _lockoutRefreshTrigger = MutableStateFlow(0)

    private val _syncEvents = MutableSharedFlow<SyncUiEvent>(extraBufferCapacity = 8)
    val syncEvents: SharedFlow<SyncUiEvent> = _syncEvents.asSharedFlow()

    val sessionState: StateFlow<SessionState> = authSessionManager.sessionState

    val appPreferences: StateFlow<AppPreferences> =
        appPreferencesRepository?.preferencesFlow?.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AppPreferences()
        ) ?: MutableStateFlow(AppPreferences()).asStateFlow()

    val uiState: StateFlow<AuthUiState> = combine(
        authSessionManager.sessionState,
        _isLoggingIn,
        _isSyncing,
        _loginErrorMessage,
        _lockoutRefreshTrigger
    ) { session, loggingIn, syncing, errorMsg, _ ->
        val isLoggedIn = session is SessionState.Authenticated || session is SessionState.Refreshing
        val studentId = when (session) {
            is SessionState.Authenticated -> session.studentId
            is SessionState.Refreshing -> session.studentId
            is SessionState.ReauthRequired -> session.studentId
            is SessionState.LockedOut -> session.studentId
            SessionState.Authenticating, SessionState.LoggedOut -> authSessionManager.currentStudentId()
        }
        val now = System.currentTimeMillis()
        val sessionLocked = session is SessionState.LockedOut && now < session.unlockAtMillis
        val isLocked = sessionLocked || authManager.lockoutManager.isLockedOut()
        val remainingAttempts = authManager.lockoutManager.getRemainingAttempts()
        val shouldWarn = authManager.lockoutManager.shouldWarnUser()

        AuthUiState.Success(
            sessionState = session,
            isLoggedIn = isLoggedIn,
            studentId = studentId,
            isLockedOut = isLocked,
            remainingAttempts = remainingAttempts,
            shouldWarn = shouldWarn,
            isLoggingIn = loggingIn,
            isSyncing = syncing,
            loginErrorMessage = errorMsg
        ) as AuthUiState
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AuthUiState.Loading
    )

    fun login(studentId: String, password: String, onSuccess: ((String) -> Unit)? = null) {
        if (_isLoggingIn.value) return
        val trimmedId = studentId.trim()
        if (trimmedId.isBlank() || password.isBlank()) {
            _loginErrorMessage.value = "學號與密碼不能為空"
            return
        }

        viewModelScope.launch(dispatchers.main) {
            _isLoggingIn.value = true
            _loginErrorMessage.value = null
            try {
                when (val result = authManager.login(trimmedId, password)) {
                    is AuthResult.Success -> {
                        authSessionManager.resetAutoReloginCircuitBreaker()
                        if (authSessionManager.sessionState.value !is SessionState.Authenticated) {
                            authSessionManager.onLoginSuccess(result.studentId)
                        }
                        _loginErrorMessage.value = null
                        _lockoutRefreshTrigger.value++
                        onSuccess?.invoke(result.studentId)
                        // Schedule periodic sync & trigger immediate sync inside ViewModel (avoids stale Compose closure)
                        launch(dispatchers.io) {
                            runCatching { onSyncScheduleFromPrefs() }
                        }
                        triggerSync(emitEvents = true)
                    }
                    is AuthResult.InvalidCredentials -> {
                        _loginErrorMessage.value = result.message
                        _lockoutRefreshTrigger.value++
                    }
                    is AuthResult.LockedOut -> {
                        _loginErrorMessage.value = result.message
                        _lockoutRefreshTrigger.value++
                    }
                    is AuthResult.NetworkError -> {
                        _loginErrorMessage.value = result.message
                    }
                    is AuthResult.OcrExhausted -> {
                        _loginErrorMessage.value = result.message
                    }
                    is AuthResult.EmptyInput -> {
                        _loginErrorMessage.value = result.message
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _loginErrorMessage.value = "登入發生未預期錯誤：${e.localizedMessage ?: "請稍後重試"}"
            } finally {
                _isLoggingIn.value = false
            }
        }
    }

    fun logout(clearManualData: Boolean = false, onCompleted: (() -> Unit)? = null) {
        viewModelScope.launch(dispatchers.main) {
            try {
                logoutCoordinator.logout(clearManualData = clearManualData)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            } finally {
                _loginErrorMessage.value = null
                _lockoutRefreshTrigger.value++
                onCompleted?.invoke()
            }
        }
    }

    fun refreshLockoutState() {
        authSessionManager.refreshLockoutStateIfExpired()
        _lockoutRefreshTrigger.value++
    }

    private suspend fun isAutoReloginEnabledNow(): Boolean {
        return appPreferencesRepository?.getAutoReloginEnabled() ?: true
    }

    private fun isRecoverableReauth(session: SessionState): Boolean {
        return session is SessionState.ReauthRequired &&
            (session.reason == ReauthReason.SESSION_EXPIRED || session.reason == ReauthReason.OCR_EXHAUSTED)
    }

    fun canAttemptAutoRelogin(): Boolean {
        authSessionManager.refreshLockoutStateIfExpired()
        if (!authManager.secureStorage.hasSavedCredentials()) return false
        if (authManager.lockoutManager.isLockedOut()) return false
        if (authSessionManager.isAutoReloginCircuitBroken()) return false
        return appPreferences.value.autoReloginEnabled
    }

    fun silentRefresh(onResult: ((Boolean) -> Unit)? = null) {
        refreshLockoutState()
        if (_isLoggingIn.value || authManager.lockoutManager.isLockedOut()) {
            onResult?.invoke(false)
            return
        }
        val studentId = authManager.secureStorage.getStudentId().orEmpty()
        if (!authManager.secureStorage.hasSavedCredentials()) {
            onResult?.invoke(false)
            return
        }
        viewModelScope.launch(dispatchers.main) {
            if (!isAutoReloginEnabledNow() || authSessionManager.isAutoReloginCircuitBroken()) {
                onResult?.invoke(false)
                return@launch
            }
            _isLoggingIn.value = true
            _loginErrorMessage.value = null
            authSessionManager.onRefreshing(studentId)
            try {
                when (val result = authManager.silentRefreshSession()) {
                    is AuthResult.Success -> {
                        authSessionManager.onRefreshSucceeded(result.studentId)
                        _lockoutRefreshTrigger.value++
                        onResult?.invoke(true)
                        triggerSync(emitEvents = true)
                    }
                    is AuthResult.InvalidCredentials -> {
                        authSessionManager.tripAutoReloginCircuitBreaker()
                        authSessionManager.onReauthRequired(studentId, ReauthReason.INVALID_CREDENTIALS)
                        _loginErrorMessage.value = result.message
                        _lockoutRefreshTrigger.value++
                        onResult?.invoke(false)
                    }
                    is AuthResult.LockedOut -> {
                        val unlockAt = System.currentTimeMillis() + result.remainingSeconds * 1000L
                        authSessionManager.onLockedOut(studentId.ifBlank { null }, unlockAt)
                        _loginErrorMessage.value = result.message
                        _lockoutRefreshTrigger.value++
                        onResult?.invoke(false)
                    }
                    is AuthResult.OcrExhausted -> {
                        authSessionManager.onReauthRequired(studentId, ReauthReason.OCR_EXHAUSTED)
                        _syncEvents.tryEmit(SyncUiEvent.AuthExpired(result.message))
                        onResult?.invoke(false)
                    }
                    is AuthResult.NetworkError -> {
                        authSessionManager.onRefreshSucceeded(studentId)
                        _syncEvents.tryEmit(SyncUiEvent.Error(result.message))
                        onResult?.invoke(false)
                    }
                    is AuthResult.EmptyInput -> {
                        authSessionManager.onReauthRequired(studentId, ReauthReason.INVALID_CREDENTIALS)
                        onResult?.invoke(false)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                onResult?.invoke(false)
            } finally {
                _isLoggingIn.value = false
            }
        }
    }

    fun clearErrorMessage() {
        _loginErrorMessage.value = null
    }

    fun triggerSync(emitEvents: Boolean = true) {
        authSessionManager.refreshLockoutStateIfExpired()
        val currentSession = authSessionManager.sessionState.value
        val canAutoRecover = isRecoverableReauth(currentSession) &&
            authManager.secureStorage.hasSavedCredentials() &&
            !authManager.lockoutManager.isLockedOut() &&
            !authSessionManager.isAutoReloginCircuitBroken() &&
            appPreferences.value.autoReloginEnabled

        if (!authSessionManager.isAuthenticated() && !canAutoRecover) {
            if (emitEvents) {
                _syncEvents.tryEmit(SyncUiEvent.Error("請先登入學號以同步學校資料"))
            }
            return
        }
        if (!syncInProgress.compareAndSet(false, true)) return

        viewModelScope.launch(dispatchers.main) {
            _isSyncing.value = true
            try {
                if (canAutoRecover) {
                    val studentId = authManager.secureStorage.getStudentId().orEmpty()
                    if (!isAutoReloginEnabledNow()) {
                        authSessionManager.onReauthRequired(studentId, ReauthReason.AUTO_RELOGIN_DISABLED)
                        if (emitEvents) {
                            _syncEvents.tryEmit(SyncUiEvent.AuthExpired("自動重新登入已關閉，請手動重新登入"))
                        }
                        return@launch
                    }
                    authSessionManager.onRefreshing(studentId)
                    when (val refreshRes = authManager.silentRefreshSession()) {
                        is AuthResult.Success -> {
                            authSessionManager.onRefreshSucceeded(refreshRes.studentId)
                            _lockoutRefreshTrigger.value++
                        }
                        is AuthResult.InvalidCredentials -> {
                            authSessionManager.tripAutoReloginCircuitBreaker()
                            authSessionManager.onReauthRequired(studentId, ReauthReason.INVALID_CREDENTIALS)
                            if (emitEvents) {
                                _syncEvents.tryEmit(SyncUiEvent.AuthExpired(refreshRes.message))
                            }
                            return@launch
                        }
                        is AuthResult.LockedOut -> {
                            val unlockAt = System.currentTimeMillis() + refreshRes.remainingSeconds * 1000L
                            authSessionManager.onLockedOut(studentId.ifBlank { null }, unlockAt)
                            if (emitEvents) {
                                _syncEvents.tryEmit(SyncUiEvent.Error(refreshRes.message))
                            }
                            return@launch
                        }
                        is AuthResult.OcrExhausted -> {
                            authSessionManager.onReauthRequired(studentId, ReauthReason.OCR_EXHAUSTED)
                            if (emitEvents) {
                                _syncEvents.tryEmit(SyncUiEvent.AuthExpired(refreshRes.message))
                            }
                            return@launch
                        }
                        is AuthResult.NetworkError -> {
                            if (emitEvents) {
                                _syncEvents.tryEmit(SyncUiEvent.Error(refreshRes.message))
                            }
                            return@launch
                        }
                        is AuthResult.EmptyInput -> {
                            authSessionManager.onReauthRequired(studentId, ReauthReason.INVALID_CREDENTIALS)
                            if (emitEvents) {
                                _syncEvents.tryEmit(SyncUiEvent.Error(refreshRes.message))
                            }
                            return@launch
                        }
                    }
                }

                val result = dataSyncCoordinator.syncAllData()
                if (emitEvents) {
                    emitSyncEvent(result)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (emitEvents) {
                    _syncEvents.tryEmit(
                        SyncUiEvent.Error("同步失敗：${e.localizedMessage ?: "請檢查網路連線"}")
                    )
                }
            } finally {
                _isSyncing.value = false
                syncInProgress.set(false)
            }
        }
    }

    suspend fun syncAllData(): Result<SyncSummary> {
        if (!syncInProgress.compareAndSet(false, true)) {
            return Result.success(SyncSummary())
        }
        _isSyncing.value = true
        return try {
            val result = dataSyncCoordinator.syncAllData()
            emitSyncEvent(result)
            result
        } finally {
            _isSyncing.value = false
            syncInProgress.set(false)
        }
    }

    private fun emitSyncEvent(result: Result<SyncSummary>) {
        result.fold(
            onSuccess = { summary ->
                when {
                    summary.authError != null -> {
                        _syncEvents.tryEmit(
                            SyncUiEvent.AuthExpired("學園登入已失效，請重新登入")
                        )
                    }
                    summary.isPartialFailure -> {
                        val failedNames = summary.failed.keys.joinToString("、")
                        _syncEvents.tryEmit(
                            SyncUiEvent.PartialFailure("部分資料同步失敗：$failedNames")
                        )
                    }
                    summary.failed.isNotEmpty() && !summary.hasAnySuccess -> {
                        val reason = summary.failed.values.firstOrNull().orEmpty()
                            .ifBlank { "請檢查網路連線" }
                        _syncEvents.tryEmit(
                            SyncUiEvent.Error("同步失敗：$reason")
                        )
                    }
                    else -> {
                        _syncEvents.tryEmit(SyncUiEvent.Success("資料同步完成！"))
                    }
                }
            },
            onFailure = { error ->
                _syncEvents.tryEmit(
                    SyncUiEvent.Error("同步失敗：${error.localizedMessage ?: "請檢查網路連線"}")
                )
            }
        )
    }

    fun checkSmartSync(displayVersionCode: Long) {
        authSessionManager.refreshLockoutStateIfExpired()
        val session = authSessionManager.sessionState.value
        val recoverableReauth = isRecoverableReauth(session) &&
            authManager.secureStorage.hasSavedCredentials() &&
            !authManager.lockoutManager.isLockedOut() &&
            !authSessionManager.isAutoReloginCircuitBroken()

        if (!authSessionManager.isAuthenticated() && !recoverableReauth) return

        viewModelScope.launch(dispatchers.io) {
            if (recoverableReauth) {
                if (isAutoReloginEnabledNow()) {
                    triggerSync(emitEvents = false)
                }
                return@launch
            }
            if (!authSessionManager.isAuthenticated()) return@launch
            val lastVersion = authManager.secureStorage.getLastAppVersionCode()
            val isUpgrade = lastVersion > 0 && displayVersionCode > lastVersion
            val isFirstRecordedVersion = lastVersion == 0L
            val lastSync = authManager.secureStorage.getLastSyncTimestamp()
            val isStale = (System.currentTimeMillis() - lastSync) > 12 * 60 * 60 * 1000L

            authManager.secureStorage.saveLastAppVersionCode(displayVersionCode)

            if (isUpgrade || isFirstRecordedVersion || isStale) {
                triggerSync(emitEvents = false)
            }
        }
    }
}
