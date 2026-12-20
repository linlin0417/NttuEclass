package tw.edu.irika.nttueclass.presentation.pass

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.pass.barcode.BarcodeGenerator
import tw.edu.irika.nttueclass.pass.crypto.DonationIntegerHelper
import tw.edu.irika.nttueclass.pass.crypto.NttuCryptoManager
import javax.inject.Inject

@HiltViewModel
class PassViewModel @Inject constructor(
    private val storage: SecureCredentialStorage,
    private val authSessionManager: IAuthSessionManager,
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    private val _donationInt = MutableStateFlow(storage.getDonationInteger())
    private val _specialToken = MutableStateFlow(storage.getSpecialToken().orEmpty())
    private val _selectedTab = MutableStateFlow(0)
    private val _isMaxBrightness = MutableStateFlow(true)
    private val _barcode1DBitmap = MutableStateFlow<ImageBitmap?>(null)
    private val _qrCodeBitmap = MutableStateFlow<ImageBitmap?>(null)
    private val _qrPayloadPreview = MutableStateFlow("")

    private var barcode1DJob: Job? = null
    private var qrCodeJob: Job? = null

    private data class BarcodeAssets(
        val barcode1D: ImageBitmap?,
        val qrCode: ImageBitmap?,
        val qrPayload: String
    )

    private data class PassConfig(
        val donationInt: Long,
        val specialToken: String,
        val selectedTab: Int,
        val isMaxBrightness: Boolean
    )

    private val configFlow = combine(
        _donationInt,
        _specialToken,
        _selectedTab,
        _isMaxBrightness
    ) { donationInt, specialToken, selectedTab, isMaxBrightness ->
        PassConfig(
            donationInt = donationInt,
            specialToken = specialToken,
            selectedTab = selectedTab,
            isMaxBrightness = isMaxBrightness
        )
    }

    private val assetsFlow = combine(
        _barcode1DBitmap,
        _qrCodeBitmap,
        _qrPayloadPreview
    ) { barcode1D, qrCode, qrPayload ->
        BarcodeAssets(
            barcode1D = barcode1D,
            qrCode = qrCode,
            qrPayload = qrPayload
        )
    }

    val uiState: StateFlow<PassUiState> = combine(
        authSessionManager.sessionState,
        configFlow,
        assetsFlow
    ) { session, config, assets ->
        val isAuthenticated = session is SessionState.Authenticated
        val studentId = when (session) {
            is SessionState.Authenticated -> session.studentId
            is SessionState.Refreshing -> session.studentId
            is SessionState.ReauthRequired -> session.studentId
            is SessionState.LockedOut -> session.studentId
            SessionState.Authenticating, SessionState.LoggedOut -> null
        }

        val barcodeContent = if (!studentId.isNullOrBlank() && isAuthenticated) {
            NttuCryptoManager.generate1DBarcodeContent(studentId)
        } else {
            ""
        }

        val tokenStatusText = NttuCryptoManager.maskToken(
            NttuCryptoManager.normalizeToken(config.specialToken)
        )

        val donationData = DonationIntegerHelper.decode(config.donationInt)

        PassUiState.Success(
            sessionState = session,
            studentId = studentId,
            isAuthenticated = isAuthenticated,
            selectedTab = config.selectedTab,
            specialToken = config.specialToken,
            donationInt = config.donationInt,
            donationData = donationData,
            barcode1DBitmap = if (isAuthenticated) assets.barcode1D else null,
            barcode1DContent = barcodeContent,
            qrCodeBitmap = if (isAuthenticated) assets.qrCode else null,
            qrPayloadPreview = if (isAuthenticated) assets.qrPayload else "",
            tokenStatusText = tokenStatusText,
            isMaxBrightness = config.isMaxBrightness
        ) as PassUiState
    }.flowOn(dispatchers.default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = PassUiState.Loading
        )

    init {
        viewModelScope.launch(dispatchers.default) {
            authSessionManager.sessionState.collect { session ->
                when (session) {
                    is SessionState.Authenticated -> {
                        _donationInt.value = storage.getDonationInteger()
                        _specialToken.value = storage.getSpecialToken().orEmpty()
                        generateBarcodes(session.studentId)
                    }
                    else -> {
                        cancelBarcodeJobs()
                        _barcode1DBitmap.value = null
                        _qrCodeBitmap.value = null
                        _qrPayloadPreview.value = ""
                    }
                }
            }
        }
    }

    fun onTabSelect(tab: Int) {
        _selectedTab.value = tab
    }

    fun setMaxBrightness(enabled: Boolean) {
        _isMaxBrightness.value = enabled
    }

    fun toggleMaxBrightness() {
        _isMaxBrightness.value = !_isMaxBrightness.value
    }

    fun refreshQrCode() {
        _donationInt.value = storage.getDonationInteger()
        _specialToken.value = storage.getSpecialToken().orEmpty()
        val session = authSessionManager.sessionState.value
        if (session is SessionState.Authenticated && session.studentId.isNotBlank()) {
            generateBarcodes(session.studentId)
        }
    }

    private fun generateBarcodes(studentId: String) {
        if (studentId.isBlank()) return
        generate1DBarcode(studentId)
        generateQrCode(studentId)
    }

    private fun generate1DBarcode(studentId: String) {
        barcode1DJob?.cancel()
        barcode1DJob = viewModelScope.launch(dispatchers.default) {
            try {
                val content = NttuCryptoManager.generate1DBarcodeContent(studentId)
                val result = BarcodeGenerator.generateCode128(content, width = 850, height = 260)
                val imageBitmap = result.getOrNull()?.let { bitmap ->
                    runCatching { bitmap.asImageBitmap() }.getOrNull()
                }
                _barcode1DBitmap.value = imageBitmap
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _barcode1DBitmap.value = null
            }
        }
    }

    private fun generateQrCode(studentId: String) {
        qrCodeJob?.cancel()
        val currentDonation = _donationInt.value
        val currentToken = _specialToken.value
        qrCodeJob = viewModelScope.launch(dispatchers.default) {
            try {
                val encryptedPayload = NttuCryptoManager.encryptPayload(
                    studentId = studentId,
                    specialToken = currentToken,
                    donationInteger = currentDonation,
                    timestamp = System.currentTimeMillis()
                )
                _qrPayloadPreview.value = encryptedPayload
                val result = BarcodeGenerator.generateQrCode(encryptedPayload, size = 560)
                val imageBitmap = result.getOrNull()?.let { bitmap ->
                    runCatching { bitmap.asImageBitmap() }.getOrNull()
                }
                _qrCodeBitmap.value = imageBitmap
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _qrCodeBitmap.value = null
            }
        }
    }

    private fun cancelBarcodeJobs() {
        barcode1DJob?.cancel()
        barcode1DJob = null
        qrCodeJob?.cancel()
        qrCodeJob = null
    }

    override fun onCleared() {
        cancelBarcodeJobs()
        super.onCleared()
    }
}
