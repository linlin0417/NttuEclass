package tw.edu.irika.nttueclass.presentation.auth

import androidx.compose.runtime.Immutable
import tw.edu.irika.nttueclass.domain.auth.SessionState

@Immutable
sealed interface AuthUiState {
    data object Loading : AuthUiState

    @Immutable
    data class Success(
        val sessionState: SessionState = SessionState.LoggedOut,
        val isLoggedIn: Boolean = false,
        val studentId: String? = null,
        val isLockedOut: Boolean = false,
        val remainingAttempts: Int = 5,
        val shouldWarn: Boolean = false,
        val isLoggingIn: Boolean = false,
        val isSyncing: Boolean = false,
        val loginErrorMessage: String? = null
    ) : AuthUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : AuthUiState
}

sealed interface SyncUiEvent {
    data class Success(val message: String) : SyncUiEvent
    data class PartialFailure(val message: String) : SyncUiEvent
    data class Error(val message: String) : SyncUiEvent
    data class AuthExpired(val message: String) : SyncUiEvent
}
