package tw.edu.irika.nttueclass.data.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.data.remote.auth.AuthManager
import tw.edu.irika.nttueclass.data.remote.auth.AuthResult
import tw.edu.irika.nttueclass.data.remote.auth.ResponseAuthClassifier
import tw.edu.irika.nttueclass.data.remote.client.NttuCookieJar
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

class SessionExpiredException(message: String) : Exception(message)

@Singleton
open class SessionManager private constructor(
    private val client: OkHttpClient,
    private val cookieJar: NttuCookieJar,
    private val storage: SecureCredentialStorage,
    private val authManager: AuthManager,
    private val authSessionManager: IAuthSessionManager,
    private val appPreferencesRepository: AppPreferencesRepository?,
    private val dispatchers: DispatcherProvider,
    private val autoReloginProvider: (suspend () -> Boolean)?
) {
    @Inject
    constructor(
        client: OkHttpClient,
        cookieJar: NttuCookieJar,
        storage: SecureCredentialStorage,
        authManager: AuthManager,
        authSessionManager: IAuthSessionManager,
        appPreferencesRepository: AppPreferencesRepository,
        dispatchers: DispatcherProvider
    ) : this(
        client = client,
        cookieJar = cookieJar,
        storage = storage,
        authManager = authManager,
        authSessionManager = authSessionManager,
        appPreferencesRepository = appPreferencesRepository,
        dispatchers = dispatchers,
        autoReloginProvider = null
    )

    internal constructor(
        client: OkHttpClient,
        cookieJar: NttuCookieJar,
        storage: SecureCredentialStorage,
        authManager: AuthManager,
        authSessionManager: IAuthSessionManager,
        dispatchers: DispatcherProvider,
        autoReloginEnabled: suspend () -> Boolean = { true }
    ) : this(
        client = client,
        cookieJar = cookieJar,
        storage = storage,
        authManager = authManager,
        authSessionManager = authSessionManager,
        appPreferencesRepository = null,
        dispatchers = dispatchers,
        autoReloginProvider = autoReloginEnabled
    )
    // 限流 Semaphore：並行上限設為 3 個請求，僅在網路 I/O 期間持有，進入 refreshMutex 前必須先釋放以避免死鎖
    val requestSemaphore = Semaphore(3)

    // 互斥鎖：確保 Session 逾期時僅有一條協程執行靜默重登
    private val refreshMutex = Mutex()

    // Session 世代計數：成功刷新後遞增，讓並行失敗的請求識別是否已被刷新
    private val sessionEpoch = AtomicLong(0L)

    // OCR/網路失敗冷卻時間戳，防止並行請求形成重登風暴
    private val cooldownUntilMillis = AtomicLong(0L)

    @Volatile
    private var lastCooldownWasNetworkError: Boolean = false

    @Volatile
    private var lastCooldownMessage: String? = null

    private data class AttemptResult<T>(
        val isAuthFailure: Boolean,
        val value: T? = null
    )

    open suspend fun fetchHtmlWithAuth(url: String): String {
        return executeWithAuth(url = url) { response, finalUrl ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                if (ResponseAuthClassifier.isAuthFailure(response.code, url, finalUrl, errBody)) {
                    throw AuthRedirectSignal()
                }
                return@executeWithAuth ""
            }
            val html = response.body?.string().orEmpty()
            if (ResponseAuthClassifier.isAuthFailure(response.code, url, finalUrl, html)) {
                throw AuthRedirectSignal()
            }
            html
        }
    }

    /**
     * Executes an authenticated HTTP request with semaphore throttling, response auth classification,
     * and single-flight session refresh (releasing the semaphore permit BEFORE acquiring refreshMutex).
     */
    open suspend fun <T> executeWithAuth(
        url: String,
        buildRequest: (String) -> Request = { Request.Builder().url(it).build() },
        responseHandler: (response: Response, finalUrl: String) -> T
    ): T = withContext(dispatchers.io) {
        // Cold-start pre-check outside semaphore permit so parallel requests share one refresh
        if (!cookieJar.hasValidSession() && storage.isLoggedIn()) {
            ensureRefreshedSession(sessionEpoch.get())
        }

        val failedEpoch = sessionEpoch.get()
        val firstAttempt = requestSemaphore.withPermit {
            executeOnce(url, buildRequest, responseHandler)
        }
        if (!firstAttempt.isAuthFailure) {
            @Suppress("UNCHECKED_CAST")
            return@withContext firstAttempt.value as T
        }

        // Semaphore permit is RELEASED before calling ensureRefreshedSession / acquiring refreshMutex
        ensureRefreshedSession(failedEpoch)

        val retryAttempt = requestSemaphore.withPermit {
            executeOnce(url, buildRequest, responseHandler)
        }
        if (retryAttempt.isAuthFailure) {
            val studentId = storage.getStudentId().orEmpty()
            authSessionManager.onReauthRequired(studentId, ReauthReason.SESSION_EXPIRED)
            throw SessionExpiredException("學校學園系統登入已逾期，請重新登入")
        }

        @Suppress("UNCHECKED_CAST")
        retryAttempt.value as T
    }

    private fun <T> executeOnce(
        url: String,
        buildRequest: (String) -> Request,
        responseHandler: (response: Response, finalUrl: String) -> T
    ): AttemptResult<T> {
        val request = buildRequest(url)
        return client.newCall(request).execute().use { response ->
            val finalUrl = response.request.url.toString()
            if (response.code == 401 || response.code == 403 || ResponseAuthClassifier.isLoginUrl(finalUrl)) {
                return@use AttemptResult(isAuthFailure = true)
            }
            if (ResponseAuthClassifier.isAuthFailure(response.code, url, finalUrl, "")) {
                return@use AttemptResult(isAuthFailure = true)
            }
            try {
                AttemptResult(isAuthFailure = false, value = responseHandler(response, finalUrl))
            } catch (_: AuthRedirectSignal) {
                AttemptResult(isAuthFailure = true)
            }
        }
    }

    private suspend fun ensureRefreshedSession(failedEpoch: Long) {
        val studentId = storage.getStudentId().orEmpty()
        if (!storage.isLoggedIn()) {
            throw SessionExpiredException("尚未登入學校學園系統")
        }

        val autoReloginEnabled = isAutoReloginEnabled()
        if (!autoReloginEnabled) {
            authSessionManager.onReauthRequired(studentId, ReauthReason.AUTO_RELOGIN_DISABLED)
            throw SessionExpiredException("自動重新登入已關閉，請手動重新登入")
        }

        if (authSessionManager.isAutoReloginCircuitBroken()) {
            authSessionManager.onReauthRequired(studentId, ReauthReason.INVALID_CREDENTIALS)
            throw SessionExpiredException("帳號或密碼可能已變更，請手動重新登入")
        }

        refreshMutex.withLock {
            // Double-checked epoch guard: another coroutine already refreshed the session
            if (sessionEpoch.get() != failedEpoch && cookieJar.hasValidSession()) {
                return@withLock
            }
            if (authSessionManager.isAutoReloginCircuitBroken()) {
                authSessionManager.onReauthRequired(studentId, ReauthReason.INVALID_CREDENTIALS)
                throw SessionExpiredException("帳號或密碼可能已變更，請手動重新登入")
            }

            val now = System.currentTimeMillis()
            if (now < cooldownUntilMillis.get()) {
                val msg = lastCooldownMessage ?: "靜默重新登入暫時冷卻中，請稍後再試"
                if (lastCooldownWasNetworkError) {
                    throw IOException(msg)
                } else {
                    throw SessionExpiredException(msg)
                }
            }

            authSessionManager.onRefreshing(studentId)
            cookieJar.clearSession()

            when (val result = authManager.silentRefreshSession()) {
                is AuthResult.Success -> {
                    cooldownUntilMillis.set(0L)
                    lastCooldownMessage = null
                    lastCooldownWasNetworkError = false
                    sessionEpoch.incrementAndGet()
                    authSessionManager.onRefreshSucceeded(result.studentId)
                }
                is AuthResult.InvalidCredentials -> {
                    authSessionManager.tripAutoReloginCircuitBreaker()
                    authSessionManager.onReauthRequired(studentId, ReauthReason.INVALID_CREDENTIALS)
                    throw SessionExpiredException(result.message)
                }
                is AuthResult.LockedOut -> {
                    val unlockAt = System.currentTimeMillis() + result.remainingSeconds * 1000L
                    authSessionManager.onLockedOut(studentId.ifBlank { null }, unlockAt)
                    throw SessionExpiredException(result.message)
                }
                is AuthResult.OcrExhausted -> {
                    cooldownUntilMillis.set(System.currentTimeMillis() + OCR_COOLDOWN_MS)
                    lastCooldownWasNetworkError = false
                    lastCooldownMessage = result.message
                    authSessionManager.onReauthRequired(studentId, ReauthReason.OCR_EXHAUSTED)
                    throw SessionExpiredException(result.message)
                }
                is AuthResult.NetworkError -> {
                    cooldownUntilMillis.set(System.currentTimeMillis() + NETWORK_COOLDOWN_MS)
                    lastCooldownWasNetworkError = true
                    lastCooldownMessage = result.message
                    // Preserve Authenticated state on transient network failure
                    if (studentId.isNotBlank()) {
                        authSessionManager.onRefreshSucceeded(studentId)
                    }
                    throw IOException(result.message)
                }
                is AuthResult.EmptyInput -> {
                    authSessionManager.onReauthRequired(studentId, ReauthReason.INVALID_CREDENTIALS)
                    throw SessionExpiredException(result.message)
                }
            }
        }
    }

    protected open suspend fun isAutoReloginEnabled(): Boolean =
        autoReloginProvider?.invoke() ?: appPreferencesRepository?.getAutoReloginEnabled() ?: true

    internal class AuthRedirectSignal : RuntimeException()

    companion object {
        const val OCR_COOLDOWN_MS = 30_000L
        const val NETWORK_COOLDOWN_MS = 10_000L

        fun isLoginPageHtml(html: String): Boolean = ResponseAuthClassifier.isLoginPageHtml(html)
    }
}
