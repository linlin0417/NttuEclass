package tw.edu.irika.nttueclass.presentation.pass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.pass.crypto.DonationData

@Immutable
sealed interface PassUiState {
    data object Loading : PassUiState

    @Immutable
    data class Success(
        val sessionState: SessionState = SessionState.LoggedOut,
        val studentId: String? = null,
        val isAuthenticated: Boolean = false,
        val selectedTab: Int = 0,
        val specialToken: String = "",
        val donationInt: Long = 0L,
        val donationData: DonationData = DonationData(),
        val barcode1DBitmap: ImageBitmap? = null,
        val barcode1DContent: String = "",
        val qrCodeBitmap: ImageBitmap? = null,
        val qrPayloadPreview: String = "",
        val tokenStatusText: String = "",
        val isMaxBrightness: Boolean = true
    ) : PassUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : PassUiState
}
