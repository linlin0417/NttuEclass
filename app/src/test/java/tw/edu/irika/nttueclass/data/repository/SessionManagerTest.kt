package tw.edu.irika.nttueclass.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tw.edu.irika.nttueclass.data.remote.auth.AuthLockoutManager
import tw.edu.irika.nttueclass.data.remote.auth.AuthResult
import tw.edu.irika.nttueclass.data.remote.client.NttuCookieJar
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.testutil.FakeAuthManager
import tw.edu.irika.nttueclass.testutil.FakeAuthSessionManager
import tw.edu.irika.nttueclass.testutil.FakeSecureCredentialStorage
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import tw.edu.irika.nttueclass.testutil.createFakePrefs
import java.util.concurrent.atomic.AtomicInteger

class SessionManagerTest {

    @Test
    fun testLoginPageHtmlDetection_noAnticsrfFalsePositive() {
        assertFalse(SessionManager.isLoginPageHtml(""))
        assertFalse(SessionManager.isLoginPageHtml("   "))
        assertFalse(SessionManager.isLoginPageHtml("<html><body><h1>普通課程頁面</h1><p>課程大綱介紹</p></body></html>"))
        // anticsrf appears on authenticated FormosaSoft pages and MUST NOT trigger auth failure!
        assertFalse(SessionManager.isLoginPageHtml("""<html><body><input type="hidden" name="anticsrf" value="token123"/><div>我的首頁</div></body></html>"""))

        assertTrue(SessionManager.isLoginPageHtml("""<form id="login_form" method="post"></form>"""))
        assertTrue(SessionManager.isLoginPageHtml("""<form action="/index/login"></form>"""))
        assertTrue(SessionManager.isLoginPageHtml("""<img src="/sys/libs/class/capcha/secimg.php"/>"""))
        assertTrue(SessionManager.isLoginPageHtml("""{"status":"error","logined":0}"""))
        assertTrue(SessionManager.isLoginPageHtml("""<div>請先登入以繼續操作</div>"""))
    }

    @Test
    fun testCourseMatchAndNormalize() {
        assertEquals("微積分", CourseRepository.normalizeName("微積分(一)"))
        assertEquals("微積分", CourseRepository.normalizeName("【必修】微積分"))
        assertEquals("資料結構", CourseRepository.normalizeName("資料結構 [A班]"))

        assertTrue(CourseRepository.isCourseMatch("101", "微積分", "101", "微積分"))
        assertTrue(CourseRepository.isCourseMatch("c_1", "微積分(一)", "c_2", "微積分"))
        assertFalse(CourseRepository.isCourseMatch("c_1", "線性代數", "c_2", "微積分"))
    }

    @Test
    fun testSingleFlightEpochDedup_multipleConcurrent401sTriggerOnlyOneRefresh() = runTest {
        val storage = FakeSecureCredentialStorage().apply {
            saveCredentials("11411188", "secret")
        }
        val cookieJar = NttuCookieJar()
        val authSessionManager = FakeAuthSessionManager(SessionState.Authenticated("11411188"))
        val sessionValid = AtomicInteger(0)

        // Seed an expired/stale PHPSESSID so cold-start pre-check is skipped
        cookieJar.saveFromResponse(
            "https://eclass2.nttu.edu.tw/".toHttpUrl(),
            listOf(
                Cookie.Builder()
                    .name("PHPSESSID")
                    .value("stale_token")
                    .domain("eclass2.nttu.edu.tw")
                    .path("/")
                    .expiresAt(System.currentTimeMillis() + 60_000L)
                    .build()
            )
        )

        val authManager = object : FakeAuthManager(storage, AuthLockoutManager(createFakePrefs())) {
            override suspend fun silentRefreshSession(): AuthResult {
                silentRefreshCalls++
                delay(50)
                sessionValid.set(1)
                cookieJar.saveFromResponse(
                    "https://eclass2.nttu.edu.tw/".toHttpUrl(),
                    listOf(
                        Cookie.Builder()
                            .name("PHPSESSID")
                            .value("fresh_token")
                            .domain("eclass2.nttu.edu.tw")
                            .path("/")
                            .expiresAt(System.currentTimeMillis() + 60_000L)
                            .build()
                    )
                )
                return AuthResult.Success("11411188")
            }
        }

        val okHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val isFresh = sessionValid.get() == 1
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(if (isFresh) 200 else 401)
                    .message(if (isFresh) "OK" else "Unauthorized")
                    .body((if (isFresh) "<html>ok</html>" else "<html>unauthorized</html>").toResponseBody("text/html".toMediaType()))
                    .build()
            })
            .build()

        val manager = SessionManager(
            client = okHttp,
            cookieJar = cookieJar,
            storage = storage,
            authManager = authManager,
            authSessionManager = authSessionManager,
            dispatchers = TestDispatcherProvider(io = Dispatchers.Default, default = Dispatchers.Default)
        )

        val results = (1..3).map {
            async { manager.fetchHtmlWithAuth("https://eclass2.nttu.edu.tw/course/bulletin/101") }
        }.awaitAll()

        assertEquals(listOf("<html>ok</html>", "<html>ok</html>", "<html>ok</html>"), results)
        assertEquals("Single-flight refresh should run only once across concurrent 401s", 1, authManager.silentRefreshCalls)
        assertEquals(SessionState.Authenticated("11411188"), authSessionManager.sessionState.value)
    }

    @Test
    fun testInvalidCredentialsTripsCircuitBreakerAndPreventsFurtherAutoRelogin() = runTest {
        val storage = FakeSecureCredentialStorage().apply {
            saveCredentials("11411188", "wrong_pass")
        }
        val cookieJar = NttuCookieJar()
        cookieJar.saveFromResponse(
            "https://eclass2.nttu.edu.tw/".toHttpUrl(),
            listOf(
                Cookie.Builder()
                    .name("PHPSESSID")
                    .value("stale_token")
                    .domain("eclass2.nttu.edu.tw")
                    .path("/")
                    .expiresAt(System.currentTimeMillis() + 60_000L)
                    .build()
            )
        )
        val authSessionManager = FakeAuthSessionManager(SessionState.Authenticated("11411188"))
        val authManager = FakeAuthManager(storage, AuthLockoutManager(createFakePrefs())).apply {
            silentRefreshAuthResult = AuthResult.InvalidCredentials(4, "密碼錯誤")
        }

        val okHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .body("unauthorized".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        val manager = SessionManager(
            client = okHttp,
            cookieJar = cookieJar,
            storage = storage,
            authManager = authManager,
            authSessionManager = authSessionManager,
            dispatchers = TestDispatcherProvider()
        )

        try {
            manager.fetchHtmlWithAuth("https://eclass2.nttu.edu.tw/course/bulletin/101")
            fail("Expected SessionExpiredException")
        } catch (_: SessionExpiredException) {
            // expected
        }

        assertTrue(authSessionManager.isAutoReloginCircuitBroken())
        assertEquals(
            SessionState.ReauthRequired("11411188", ReauthReason.INVALID_CREDENTIALS),
            authSessionManager.sessionState.value
        )
        assertEquals(1, authManager.silentRefreshCalls)

        // Second call MUST NOT invoke silentRefreshSession again
        try {
            manager.fetchHtmlWithAuth("https://eclass2.nttu.edu.tw/course/bulletin/101")
            fail("Expected SessionExpiredException")
        } catch (_: SessionExpiredException) {
            // expected
        }
        assertEquals(1, authManager.silentRefreshCalls)
    }
}
