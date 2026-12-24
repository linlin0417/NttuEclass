package tw.edu.irika.nttueclass.data.remote.auth

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import tw.edu.irika.nttueclass.BuildConfig
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.data.remote.client.NttuCookieJar
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

sealed interface AuthResult {
    data class Success(val studentId: String) : AuthResult
    data class InvalidCredentials(val remainingAttempts: Int, val message: String) : AuthResult
    data class LockedOut(val remainingSeconds: Long, val message: String) : AuthResult
    data class NetworkError(val message: String) : AuthResult
    data class OcrExhausted(val message: String) : AuthResult
    data class EmptyInput(val message: String) : AuthResult
}

@Singleton
open class AuthManager(
    private val client: OkHttpClient,
    private val cookieJar: NttuCookieJar,
    open val lockoutManager: AuthLockoutManager,
    open val secureStorage: SecureCredentialStorage,
    private val context: Context? = null,
    private val authSessionManager: IAuthSessionManager? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        client: OkHttpClient,
        cookieJar: NttuCookieJar,
        lockoutManager: AuthLockoutManager,
        storage: SecureCredentialStorage,
        authSessionManager: IAuthSessionManager,
        dispatchers: DispatcherProvider
    ) : this(
        client = client,
        cookieJar = cookieJar,
        lockoutManager = lockoutManager,
        secureStorage = storage,
        context = context,
        authSessionManager = authSessionManager,
        ioDispatcher = dispatchers.io
    )

    internal sealed interface LoginResponseClassification {
        data object Success : LoginResponseClassification
        data object CaptchaMismatch : LoginResponseClassification
        data class ServerLockedOut(val minutes: Long, val rawMessage: String) : LoginResponseClassification
        data class CredentialError(val rawMessage: String) : LoginResponseClassification
        data class Unknown(val rawMessage: String) : LoginResponseClassification
    }

    companion object {
        private const val TAG = "AuthManager"
        const val MANUAL_MAX_ATTEMPTS = 15
        const val SILENT_MAX_ATTEMPTS = 12
        private val REGEX_LOCKOUT_MINUTES = Regex("""(\d+)\s*分鐘""")
        private val REGEX_HTML_TAGS = Regex("""<[^>]+>""")
        private val REGEX_POLICY_WARNING = Regex(
            """(?:連續|若|如|達)\s*(?:密碼)?錯誤\s*\d+\s*次.*(?:將|會)?.*鎖定"""
        )
        private val REGEX_ACTIVE_LOCKOUT = Regex(
            """(?:已(?:被)?鎖定|遭到?鎖定|帳號鎖定中|暫時鎖定|鎖定中|暫停登入|禁止登入|尚須等待\s*\d+\s*分鐘|請於\s*\d+\s*分鐘後再|locked\s*out|account\s+is\s+locked)""",
            RegexOption.IGNORE_CASE
        )

        private fun redactId(studentId: String): String {
            if (studentId.length <= 3) return "***"
            return studentId.take(2) + "***" + studentId.takeLast(1)
        }

        internal fun extractRetMessage(ret: JSONObject?): String {
            if (ret == null) return ""
            val rawMsg = ret.opt("msg") ?: return ""
            val parts = mutableListOf<String>()
            when (rawMsg) {
                is org.json.JSONArray -> {
                    for (i in 0 until rawMsg.length()) {
                        val item = rawMsg.opt(i) ?: continue
                        val text = when (item) {
                            is JSONObject -> item.optString("msg", "")
                            is String -> item
                            else -> ""
                        }
                        val cleaned = text.replace(REGEX_HTML_TAGS, " ").trim()
                        if (cleaned.isNotBlank()) parts.add(cleaned)
                    }
                }
                is String -> {
                    val cleaned = rawMsg.replace(REGEX_HTML_TAGS, " ").trim()
                    if (cleaned.isNotBlank()) parts.add(cleaned)
                }
            }
            return parts.joinToString(" ")
        }

        internal fun classifyLoginJsonResponse(responseBody: String): LoginResponseClassification? {
            if (responseBody.isBlank()) return null
            val json = try {
                JSONObject(responseBody)
            } catch (_: Exception) {
                return null
            }
            val ret = json.optJSONObject("ret") ?: return null
            val status = ret.optString("status", "")
            if (status == "true" || ret.optBoolean("status", false)) {
                return LoginResponseClassification.Success
            }

            val combinedMsg = extractRetMessage(ret)
            if (combinedMsg.isBlank()) {
                return LoginResponseClassification.Unknown("")
            }

            // 1. Captcha errors must NEVER count toward password failures or server lockouts
            if (combinedMsg.contains("驗證碼") || combinedMsg.contains("captcha", ignoreCase = true)) {
                return LoginResponseClassification.CaptchaMismatch
            }

            val mentionsCredentialFailure = combinedMsg.contains("密碼錯誤") ||
                combinedMsg.contains("帳號或密碼錯誤") ||
                combinedMsg.contains("帳號錯誤") ||
                combinedMsg.contains("登入失敗") ||
                combinedMsg.contains("密碼") ||
                combinedMsg.contains("帳號")

            val isPolicyWarning = REGEX_POLICY_WARNING.containsMatchIn(combinedMsg) ||
                (combinedMsg.contains("不提供人工解鎖") && mentionsCredentialFailure)

            val isActiveLockout = REGEX_ACTIVE_LOCKOUT.containsMatchIn(combinedMsg)

            // 2. Only treat as active server lockout when wording clearly says account IS locked
            if (isActiveLockout && !(isPolicyWarning && !combinedMsg.contains("已鎖定") && !combinedMsg.contains("已被鎖定") && !combinedMsg.contains("鎖定中"))) {
                val minutes = REGEX_LOCKOUT_MINUTES.find(combinedMsg)
                    ?.groupValues?.get(1)?.toLongOrNull() ?: 30L
                return LoginResponseClassification.ServerLockedOut(minutes = minutes, rawMessage = combinedMsg)
            }

            // 3. Credential error (including ones accompanied by a lockout policy reminder)
            if (mentionsCredentialFailure || combinedMsg.contains("invalid", ignoreCase = true)) {
                return LoginResponseClassification.CredentialError(rawMessage = combinedMsg)
            }

            return LoginResponseClassification.Unknown(rawMessage = combinedMsg)
        }
    }

    private fun debugLog(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }

    /**
     * 執行手動登入 (最多 15 次驗證碼辨識嘗試)
     */
    open suspend fun login(studentId: String, password: String): AuthResult {
        val trimmedId = studentId.trim()
        val previousState = authSessionManager?.sessionState?.value
        authSessionManager?.onAuthenticating()
        val result = performLogin(trimmedId, password, MANUAL_MAX_ATTEMPTS)
        when (result) {
            is AuthResult.Success -> authSessionManager?.onLoginSuccess(result.studentId)
            is AuthResult.LockedOut -> {
                val unlockAt = System.currentTimeMillis() + result.remainingSeconds * 1000L
                authSessionManager?.onLockedOut(trimmedId.ifBlank { null }, unlockAt)
            }
            is AuthResult.InvalidCredentials -> {
                if (secureStorage.isLoggedIn()) {
                    authSessionManager?.onReauthRequired(
                        trimmedId.ifBlank { secureStorage.getStudentId().orEmpty() },
                        ReauthReason.INVALID_CREDENTIALS
                    )
                } else {
                    authSessionManager?.onLoggedOut()
                }
            }
            is AuthResult.OcrExhausted -> {
                if (secureStorage.isLoggedIn()) {
                    authSessionManager?.onReauthRequired(
                        trimmedId.ifBlank { secureStorage.getStudentId().orEmpty() },
                        ReauthReason.OCR_EXHAUSTED
                    )
                } else {
                    authSessionManager?.onLoggedOut()
                }
            }
            is AuthResult.NetworkError, is AuthResult.EmptyInput -> {
                when (previousState) {
                    is SessionState.Authenticated -> authSessionManager?.onRefreshSucceeded(previousState.studentId)
                    is SessionState.ReauthRequired -> authSessionManager?.onReauthRequired(
                        previousState.studentId,
                        previousState.reason
                    )
                    else -> if (!secureStorage.isLoggedIn()) {
                        authSessionManager?.onLoggedOut()
                    }
                }
            }
        }
        return result
    }

    /**
     * 靜默刷新 Session (最多 6 次驗證碼辨識嘗試，絕不在密碼錯誤時重試)
     */
    open suspend fun silentRefreshSession(): AuthResult = withContext(ioDispatcher) {
        val id = secureStorage.getStudentId()
        val pwd = secureStorage.getPassword()
        if (id.isNullOrBlank() || pwd.isNullOrBlank()) {
            return@withContext AuthResult.EmptyInput("尚未儲存登入憑證")
        }

        if (lockoutManager.isLockedOut()) {
            val remainingSec = lockoutManager.getRemainingLockoutSeconds()
            return@withContext AuthResult.LockedOut(
                remainingSeconds = remainingSec,
                message = "帳號處於保護鎖定中，請等待 ${maxOf(1L, remainingSec / 60)} 分鐘後再試。"
            )
        }

        performLogin(id, pwd, SILENT_MAX_ATTEMPTS)
    }

    private suspend fun performLogin(
        studentId: String,
        password: String,
        maxAttempts: Int
    ): AuthResult = withContext(ioDispatcher) {
        val trimmedId = studentId.trim()
        debugLog("Login started for account=${redactId(trimmedId)}, maxAttempts=$maxAttempts")

        if (trimmedId.isBlank() || password.isBlank()) {
            return@withContext AuthResult.EmptyInput("學號或密碼不能為空")
        }

        if (lockoutManager.isLockedOut()) {
            val remainingSec = lockoutManager.getRemainingLockoutSeconds()
            return@withContext AuthResult.LockedOut(
                remainingSeconds = remainingSec,
                message = "帳號因多次登入失敗已啟動保護鎖定，請等待 ${maxOf(1L, remainingSec / 60)} 分鐘後再試。"
            )
        } else {
            lockoutManager.cleanExpiredLockout()
        }

        val ctx = context ?: return@withContext AuthResult.NetworkError("無法初始化驗證碼辨識模組，請重試")
        val solver = CaptchaSolver(ctx)
        if (!solver.init()) {
            return@withContext AuthResult.NetworkError("無法初始化驗證碼辨識模組，請重試")
        }

        try {
            for (attempt in 1..maxAttempts) {
                coroutineContext.ensureActive()
                debugLog("Login attempt $attempt/$maxAttempts")

                // 1. Fetch dashboard to check existing session / CSRF token
                val dashboardUrl = "${NttuHttpClient.BASE_URL}/dashboard"
                val (status1, finalUrl1, html1) = client.newCall(
                    Request.Builder().url(dashboardUrl).build()
                ).execute().use { res ->
                    Triple(res.code, res.request.url.toString(), res.body?.string().orEmpty())
                }

                // Require positive HTTP 200 AND positive authenticated marker (never infer success from empty anticsrf!)
                if (status1 in 200..299 && ResponseAuthClassifier.isAuthenticatedHtml(html1, finalUrl1)) {
                    debugLog("Existing authenticated session confirmed on dashboard")
                    lockoutManager.recordSuccess()
                    secureStorage.saveCredentials(trimmedId, password)
                    return@withContext AuthResult.Success(trimmedId)
                }

                val doc1 = Jsoup.parse(html1)
                var anticsrf = doc1.selectFirst("input[name=anticsrf]")?.attr("value").orEmpty()
                var hasLoginForm = html1.contains("id=\"login_form\"")

                if (!hasLoginForm || anticsrf.isEmpty()) {
                    debugLog("Fetching /index/login for CSRF token")
                    val (_, loginFinalUrl, loginHtml) = client.newCall(
                        Request.Builder().url("${NttuHttpClient.BASE_URL}/index/login").build()
                    ).execute().use { res ->
                        Triple(res.code, res.request.url.toString(), res.body?.string().orEmpty())
                    }
                    if (ResponseAuthClassifier.isAuthenticatedHtml(loginHtml, loginFinalUrl)) {
                        debugLog("Already authenticated after /index/login redirect")
                        lockoutManager.recordSuccess()
                        secureStorage.saveCredentials(trimmedId, password)
                        return@withContext AuthResult.Success(trimmedId)
                    }
                    val loginDoc = Jsoup.parse(loginHtml)
                    anticsrf = loginDoc.selectFirst("input[name=anticsrf]")?.attr("value").orEmpty()
                    hasLoginForm = loginHtml.contains("id=\"login_form\"")
                }

                if (anticsrf.isEmpty() && !hasLoginForm) {
                    debugLog("Login form unavailable and session not verified; retrying")
                    continue
                }

                // 2. Fetch captcha image
                val captchaUrl = "${NttuHttpClient.BASE_URL}/sys/libs/class/capcha/secimg.php?&charLens=6&codeType=num&t=${System.currentTimeMillis()}"
                val bitmap = client.newCall(
                    Request.Builder().url(captchaUrl).build()
                ).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val stream = res.body?.byteStream() ?: return@use null
                    BitmapFactory.decodeStream(stream)
                } ?: continue

                // 3. Solve captcha
                val captchaCode = try {
                    solver.solve(bitmap)
                } finally {
                    bitmap.recycle()
                }
                coroutineContext.ensureActive()

                if (captchaCode.length != 6) {
                    debugLog("OCR captcha length invalid (len=${captchaCode.length}), retrying")
                    continue
                }

                // 4. Submit login form
                val formBody = FormBody.Builder()
                    .add("next", "/dashboard")
                    .add("act", "keep")
                    .add("account", trimmedId)
                    .add("password", password)
                    .add("captcha", captchaCode)
                    .add("rememberMe_0", "1")
                    .add("anticsrf", anticsrf)
                    .add("_fmSubmit", "yes")
                    .add("formVer", "3.0")
                    .add("formId", "login_form")
                    .build()

                val request = Request.Builder()
                    .url("${NttuHttpClient.BASE_URL}/index/login")
                    .post(formBody)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Referer", "${NttuHttpClient.BASE_URL}/dashboard")
                    .build()

                val (loginStatus, loginRedirectUrl, responseBody) = client.newCall(request).execute().use { res ->
                    Triple(res.code, res.request.url.toString(), res.body?.string().orEmpty())
                }
                debugLog("Login POST status=$loginStatus, bodyLen=${responseBody.length}")

                // 5. Parse JSON login response
                val classification = classifyLoginJsonResponse(responseBody)
                if (classification != null) {
                    when (classification) {
                        LoginResponseClassification.Success -> {
                            debugLog("Login succeeded via JSON response")
                            lockoutManager.recordSuccess()
                            secureStorage.saveCredentials(trimmedId, password)
                            return@withContext AuthResult.Success(trimmedId)
                        }
                        LoginResponseClassification.CaptchaMismatch -> {
                            debugLog("Server reported captcha mismatch, retrying")
                            continue
                        }
                        is LoginResponseClassification.ServerLockedOut -> {
                            val minutes = classification.minutes
                            val durationMs = minutes * 60_000L
                            val unlockAt = lockoutManager.recordServerLockout(durationMs)
                            authSessionManager?.onLockedOut(trimmedId, unlockAt)
                            return@withContext AuthResult.LockedOut(
                                remainingSeconds = minutes * 60L,
                                message = "學校伺服器已鎖定此帳號，請等待 $minutes 分鐘後再嘗試登入。"
                            )
                        }
                        is LoginResponseClassification.CredentialError -> {
                            val failureCount = lockoutManager.recordFailure()
                            val remaining = lockoutManager.getRemainingAttempts()
                            return@withContext if (failureCount >= AuthLockoutManager.MAX_FAILED_ATTEMPTS) {
                                val unlockAt = System.currentTimeMillis() + AuthLockoutManager.LOCKOUT_DURATION_MS
                                authSessionManager?.onLockedOut(trimmedId, unlockAt)
                                AuthResult.LockedOut(
                                    remainingSeconds = AuthLockoutManager.LOCKOUT_DURATION_MS / 1000L,
                                    message = "已連續 5 次密碼錯誤！帳號已啟動 30 分鐘保護冷卻時間。"
                                )
                            } else {
                                AuthResult.InvalidCredentials(
                                    remainingAttempts = remaining,
                                    message = "學號或密碼錯誤！剩餘 $remaining 次嘗試機會。"
                                )
                            }
                        }
                        is LoginResponseClassification.Unknown -> {
                            debugLog("Unrecognized login error message")
                        }
                    }
                } else {
                    // Non-JSON response fallback: require HTTP 200 AND positive authenticated marker
                    if (loginStatus in 200..299 &&
                        ResponseAuthClassifier.isAuthenticatedHtml(responseBody, loginRedirectUrl)
                    ) {
                        debugLog("Login succeeded via authenticated HTML redirect")
                        lockoutManager.recordSuccess()
                        secureStorage.saveCredentials(trimmedId, password)
                        return@withContext AuthResult.Success(trimmedId)
                    }
                    if (responseBody.contains("圖形驗證碼") || responseBody.contains("驗證碼錯誤")) {
                        debugLog("HTML response reported captcha mismatch, retrying")
                        continue
                    }
                    if (REGEX_ACTIVE_LOCKOUT.containsMatchIn(responseBody) && !REGEX_POLICY_WARNING.containsMatchIn(responseBody)) {
                        val minutes = REGEX_LOCKOUT_MINUTES.find(responseBody)
                            ?.groupValues?.get(1)?.toLongOrNull() ?: 30L
                        val unlockAt = lockoutManager.recordServerLockout(minutes * 60_000L)
                        authSessionManager?.onLockedOut(trimmedId, unlockAt)
                        return@withContext AuthResult.LockedOut(
                            remainingSeconds = minutes * 60L,
                            message = "學校伺服器已鎖定此帳號，請等待 $minutes 分鐘後再嘗試登入。"
                        )
                    }
                    if (responseBody.contains("帳號或密碼錯誤") || responseBody.contains("密碼錯誤")) {
                        val failureCount = lockoutManager.recordFailure()
                        val remaining = lockoutManager.getRemainingAttempts()
                        return@withContext if (failureCount >= AuthLockoutManager.MAX_FAILED_ATTEMPTS) {
                            val unlockAt = System.currentTimeMillis() + AuthLockoutManager.LOCKOUT_DURATION_MS
                            authSessionManager?.onLockedOut(trimmedId, unlockAt)
                            AuthResult.LockedOut(
                                remainingSeconds = AuthLockoutManager.LOCKOUT_DURATION_MS / 1000L,
                                message = "已連續 5 次密碼錯誤！帳號已啟動 30 分鐘保護冷卻時間。"
                            )
                        } else {
                            AuthResult.InvalidCredentials(
                                remainingAttempts = remaining,
                                message = "學號或密碼錯誤！剩餘 $remaining 次嘗試機會。"
                            )
                        }
                    }
                }
            }

            AuthResult.OcrExhausted("自動識別驗證碼多次失敗，請稍後重試")
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            AuthResult.NetworkError("網路連線失敗，請檢查網路連線：${e.localizedMessage ?: "連線異常"}")
        } catch (e: Exception) {
            AuthResult.NetworkError("登入過程發生錯誤：${e.localizedMessage ?: "未知錯誤"}")
        } finally {
            solver.recycle()
        }
    }

    /**
     * 登出並清除所有本地權杖、Cookie 與 Session 狀態
     */
    open fun logout() {
        cookieJar.clearSession()
        secureStorage.clearCredentials()
        authSessionManager?.onLoggedOut()
    }
}
