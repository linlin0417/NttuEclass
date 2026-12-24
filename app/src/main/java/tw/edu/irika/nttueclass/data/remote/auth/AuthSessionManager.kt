package tw.edu.irika.nttueclass.data.remote.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthSessionManager @Inject constructor(
    private val storage: SecureCredentialStorage,
    private val lockoutManager: AuthLockoutManager
) : IAuthSessionManager {

    private val autoReloginCircuitBroken = AtomicBoolean(false)

    private val _sessionState = MutableStateFlow<SessionState>(computeInitialState())
    override val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()

    private fun computeInitialState(): SessionState {
        val studentId = storage.getStudentId()
        if (lockoutManager.isLockedOut()) {
            val unlockAt = System.currentTimeMillis() + lockoutManager.getRemainingLockoutSeconds() * 1000L
            return SessionState.LockedOut(studentId = studentId, unlockAtMillis = unlockAt)
        }
        return if (storage.isLoggedIn() && !studentId.isNullOrBlank()) {
            SessionState.Authenticated(studentId)
        } else {
            SessionState.LoggedOut
        }
    }

    override fun isAuthenticated(): Boolean {
        refreshLockoutStateIfExpired()
        return _sessionState.value is SessionState.Authenticated
    }

    override fun refreshLockoutStateIfExpired(): Boolean {
        val current = _sessionState.value
        if (current is SessionState.LockedOut) {
            val expired = !lockoutManager.isLockedOut() || System.currentTimeMillis() >= current.unlockAtMillis
            if (expired) {
                lockoutManager.cleanExpiredLockout()
                val studentId = storage.getStudentId()
                if (storage.isLoggedIn() && !studentId.isNullOrBlank()) {
                    autoReloginCircuitBroken.set(false)
                    _sessionState.value = SessionState.Authenticated(studentId)
                } else {
                    _sessionState.value = SessionState.LoggedOut
                }
                return true
            }
        } else {
            lockoutManager.cleanExpiredLockout()
        }
        return false
    }

    override fun currentStudentId(): String? = when (val state = _sessionState.value) {
        is SessionState.Authenticated -> state.studentId
        is SessionState.Refreshing -> state.studentId
        is SessionState.ReauthRequired -> state.studentId
        is SessionState.LockedOut -> state.studentId
        SessionState.Authenticating, SessionState.LoggedOut -> storage.getStudentId()
    }

    override fun isAutoReloginCircuitBroken(): Boolean = autoReloginCircuitBroken.get()

    override fun tripAutoReloginCircuitBreaker() {
        autoReloginCircuitBroken.set(true)
    }

    override fun resetAutoReloginCircuitBreaker() {
        autoReloginCircuitBroken.set(false)
    }

    override fun onLoginSuccess(studentId: String) {
        autoReloginCircuitBroken.set(false)
        _sessionState.value = SessionState.Authenticated(studentId)
    }

    override fun onAuthenticating() {
        _sessionState.value = SessionState.Authenticating
    }

    override fun onRefreshing(studentId: String) {
        _sessionState.value = SessionState.Refreshing(studentId)
    }

    override fun onRefreshSucceeded(studentId: String) {
        autoReloginCircuitBroken.set(false)
        _sessionState.value = SessionState.Authenticated(studentId)
    }

    override fun onReauthRequired(studentId: String, reason: ReauthReason) {
        _sessionState.value = SessionState.ReauthRequired(studentId, reason)
    }

    override fun onLockedOut(studentId: String?, unlockAtMillis: Long) {
        _sessionState.value = SessionState.LockedOut(studentId, unlockAtMillis)
    }

    override fun onLoggedOut() {
        autoReloginCircuitBroken.set(false)
        _sessionState.value = SessionState.LoggedOut
    }
}
