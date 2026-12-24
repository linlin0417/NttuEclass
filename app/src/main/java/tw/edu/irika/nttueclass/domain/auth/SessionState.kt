package tw.edu.irika.nttueclass.domain.auth

import kotlinx.coroutines.flow.StateFlow

enum class ReauthReason {
    SESSION_EXPIRED,
    INVALID_CREDENTIALS,
    AUTO_RELOGIN_DISABLED,
    OCR_EXHAUSTED
}

sealed interface SessionState {
    data object LoggedOut : SessionState
    data object Authenticating : SessionState
    data class Authenticated(val studentId: String) : SessionState
    data class Refreshing(val studentId: String) : SessionState
    data class ReauthRequired(val studentId: String, val reason: ReauthReason) : SessionState
    data class LockedOut(val studentId: String?, val unlockAtMillis: Long) : SessionState
}

interface IAuthSessionManager {
    val sessionState: StateFlow<SessionState>
    fun isAuthenticated(): Boolean
    fun currentStudentId(): String?
    fun isAutoReloginCircuitBroken(): Boolean
    fun tripAutoReloginCircuitBreaker()
    fun resetAutoReloginCircuitBreaker()
    fun onLoginSuccess(studentId: String)
    fun onAuthenticating()
    fun onRefreshing(studentId: String)
    fun onRefreshSucceeded(studentId: String)
    fun onReauthRequired(studentId: String, reason: ReauthReason)
    fun onLockedOut(studentId: String?, unlockAtMillis: Long)
    fun onLoggedOut()
    fun refreshLockoutStateIfExpired(): Boolean = false
}

interface ILogoutCoordinator {
    suspend fun logout(clearManualData: Boolean = false)
}
