package tw.edu.irika.nttueclass.presentation.donation

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import tw.edu.irika.nttueclass.pass.crypto.DonationData

@Immutable
sealed interface DonationUiState {
    data object Loading : DonationUiState

    @Immutable
    data class Success(
        val isConnected: Boolean = false,
        val donationData: DonationData = DonationData(),
        val donationInteger: Long = 0L,
        val badges: ImmutableList<String> = persistentListOf(),
        val productPrices: ImmutableMap<String, String> = persistentMapOf(),
        val statusMessage: String = ""
    ) : DonationUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : DonationUiState
}
