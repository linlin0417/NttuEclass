package tw.edu.irika.nttueclass.data.remote.client

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tw.edu.irika.nttueclass.data.repository.SessionManager
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import tw.edu.irika.nttueclass.testutil.FakeAuthManager
import tw.edu.irika.nttueclass.testutil.FakeAuthSessionManager
import tw.edu.irika.nttueclass.testutil.FakeContext
import tw.edu.irika.nttueclass.testutil.FakeSecureCredentialStorage
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import java.io.File

class CourseMaterialDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class ScriptedSessionManager(
        private val responder: (String) -> Pair<Response, String>
    ) : SessionManager(
        client = OkHttpClient(),
        cookieJar = NttuCookieJar(),
        storage = FakeSecureCredentialStorage(),
        authManager = FakeAuthManager(),
        authSessionManager = FakeAuthSessionManager(),
        dispatchers = TestDispatcherProvider()
    ) {
        val requestedUrls = mutableListOf<String>()

        override suspend fun <T> executeWithAuth(
            url: String,
            buildRequest: (String) -> Request,
            responseHandler: (response: Response, finalUrl: String) -> T
        ): T {
            requestedUrls.add(url)
            val (response, finalUrl) = responder(url)
            return response.use { responseHandler(it, finalUrl) }
        }
    }

    private fun testContext() = object : FakeContext() {
        override fun getFilesDir(): File = tempFolder.root
        override fun getCacheDir(): File = tempFolder.root
        override fun getExternalFilesDir(type: String?): File = tempFolder.root
    }

    private fun buildResponse(
        url: String,
        contentType: String,
        bodyBytes: ByteArray,
        contentDisposition: String? = null
    ): Response {
        val builder = Response.Builder()
            .request(Request.Builder().url(url).build())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", contentType)
            .body(bodyBytes.toResponseBody(contentType.toMediaType()))
        if (contentDisposition != null) {
            builder.header("Content-Disposition", contentDisposition)
        }
        return builder.build()
    }

    @Test
    fun twoStepViewerHtmlResolvesAttachEndpointAndDownloadsBinary() = runTest {
        val viewerUrl = "https://eclass2.nttu.edu.tw/media/doc/12345"
        val attachUrl = "https://eclass2.nttu.edu.tw/sys/read_attach/abc/def.pdf"
        val pdfBytes = ("%PDF-1.4\n" + "0".repeat(2048)).toByteArray()

        val sessionManager = ScriptedSessionManager { url ->
            if (url == viewerUrl) {
                val html = """
                    <html><body>
                      <a href="/sys/read_attach/abc/def.pdf">下載檔案</a>
                    </body></html>
                """.trimIndent()
                buildResponse(viewerUrl, "text/html; charset=utf-8", html.toByteArray()) to viewerUrl
            } else {
                buildResponse(
                    attachUrl,
                    "application/pdf",
                    pdfBytes,
                    contentDisposition = """attachment; filename="lecture1.pdf""""
                ) to attachUrl
            }
        }

        val material = CourseMaterial(
            id = "m1",
            courseId = "course_101",
            title = "第一週講義",
            fileExtension = "pdf",
            downloadUrl = viewerUrl
        )
        val progressEvents = mutableListOf<Float>()

        val result = CourseMaterialDownloader.download(
            context = testContext(),
            material = material,
            sessionManager = sessionManager,
            dispatchers = TestDispatcherProvider(),
            onProgress = { progressEvents.add(it) }
        )

        assertEquals(listOf(viewerUrl, attachUrl), sessionManager.requestedUrls)
        assertTrue(result is MaterialDownloadResult.Success)
        val success = result as MaterialDownloadResult.Success
        assertEquals("lecture1.pdf", success.fileName)
        assertEquals("application/pdf", success.mimeType)
        assertTrue(success.file.exists())
        assertEquals(pdfBytes.size.toLong(), success.file.length())
        assertEquals(1.0f, progressEvents.last(), 0.001f)
    }

    @Test
    fun pureExternalViewerReturnsExternalLink() = runTest {
        val viewerUrl = "https://eclass2.nttu.edu.tw/media/doc/999"
        val youtubeUrl = "https://www.youtube.com/embed/dQw4w9WgXcQ"

        val sessionManager = ScriptedSessionManager {
            val html = """
                <html><body>
                  <h1>教學影片</h1>
                  <iframe src="$youtubeUrl"></iframe>
                </body></html>
            """.trimIndent()
            buildResponse(viewerUrl, "text/html; charset=utf-8", html.toByteArray()) to viewerUrl
        }

        val material = CourseMaterial(
            id = "m2",
            courseId = "course_101",
            title = "外部教學影片",
            downloadUrl = viewerUrl
        )

        val result = CourseMaterialDownloader.download(
            context = testContext(),
            material = material,
            sessionManager = sessionManager,
            dispatchers = TestDispatcherProvider(),
            onProgress = {}
        )

        assertEquals(MaterialDownloadResult.ExternalLink(youtubeUrl), result)
        assertEquals(listOf(viewerUrl), sessionManager.requestedUrls)
    }

    @Test
    fun textHtmlResponseOnBinaryDownloadIsRejectedWithoutSavingFile() = runTest {
        val downloadUrl = "https://eclass2.nttu.edu.tw/sys/read_attach/not_a_pdf"
        val htmlBody = "<html><body><h1>歡迎來到教學頁面</h1><p>無附件</p></body></html>"

        val sessionManager = ScriptedSessionManager {
            buildResponse(downloadUrl, "text/html; charset=utf-8", htmlBody.toByteArray()) to downloadUrl
        }

        val material = CourseMaterial(
            id = "m3",
            courseId = "course_202",
            title = "教材說明",
            fileExtension = "pdf",
            downloadUrl = downloadUrl
        )

        val result = CourseMaterialDownloader.download(
            context = testContext(),
            material = material,
            sessionManager = sessionManager,
            dispatchers = TestDispatcherProvider(),
            onProgress = {}
        )

        assertEquals(MaterialDownloadResult.ExternalLink(downloadUrl), result)
        val materialsDir = File(tempFolder.root, "materials/course_202")
        assertFalse(materialsDir.exists())
    }

    @Test
    fun progressThrottleEmitsOnTwoPercentDelta80msIntervalAndCompletion() {
        var fakeClockMs = 1_000L
        val emitted = mutableListOf<Float>()
        val throttle = CourseMaterialDownloader.ProgressThrottle(
            clockMillis = { fakeClockMs },
            onEmit = { emitted.add(it) }
        )

        // First emit always goes through (delta from -1f >= 0.02f)
        throttle.emitIfNeeded(0.00f)
        // Small delta (0.01f) within 80ms -> suppressed
        fakeClockMs += 40L
        throttle.emitIfNeeded(0.01f)
        // Delta reaches exact 0.02f within 80ms -> emitted
        fakeClockMs += 10L
        throttle.emitIfNeeded(0.02f)
        // Tiny delta (0.005f) before 80ms -> suppressed
        fakeClockMs += 50L
        throttle.emitIfNeeded(0.025f)
        // Same tiny delta after >= 80ms (total 80ms since last emit at 1050L) -> emitted
        fakeClockMs += 30L
        throttle.emitIfNeeded(0.025f)
        // Completion (1f) always emitted immediately even with tiny delta and 0ms elapsed
        throttle.emitIfNeeded(0.995f)
        throttle.emitIfNeeded(1.0f)

        assertEquals(listOf(0.00f, 0.02f, 0.025f, 0.995f, 1.0f), emitted)
    }
}
