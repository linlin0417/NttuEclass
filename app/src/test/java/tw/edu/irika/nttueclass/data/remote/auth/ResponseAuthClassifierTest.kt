package tw.edu.irika.nttueclass.data.remote.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponseAuthClassifierTest {

    @Test
    fun http401And403AreAuthFailures() {
        assertTrue(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 401,
                requestedUrl = "https://eclass2.nttu.edu.tw/dashboard",
                finalUrl = "https://eclass2.nttu.edu.tw/dashboard",
                body = ""
            )
        )
        assertTrue(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 403,
                requestedUrl = "https://eclass2.nttu.edu.tw/course/material/21187",
                finalUrl = "https://eclass2.nttu.edu.tw/course/material/21187",
                body = "Forbidden"
            )
        )
    }

    @Test
    fun loginRedirectsAreAuthFailures() {
        assertTrue(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 200,
                requestedUrl = "https://eclass2.nttu.edu.tw/dashboard",
                finalUrl = "https://eclass2.nttu.edu.tw/index/login?next=/dashboard",
                body = "<html></html>"
            )
        )
        assertTrue(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 200,
                requestedUrl = "https://eclass2.nttu.edu.tw/dashboard",
                finalUrl = "https://eclass2.nttu.edu.tw/login",
                body = "<html></html>"
            )
        )
    }

    @Test
    fun courseInfoRedirectForBulletinOrMaterialIsAuthFailure() {
        assertTrue(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 200,
                requestedUrl = "https://eclass2.nttu.edu.tw/course/bulletin/21187",
                finalUrl = "https://eclass2.nttu.edu.tw/course/info/21187",
                body = "<html><title>課程資訊</title></html>"
            )
        )
        assertTrue(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 200,
                requestedUrl = "https://eclass2.nttu.edu.tw/course/material/21187",
                finalUrl = "https://eclass2.nttu.edu.tw/course/info/21187",
                body = "<html><title>課程資訊</title></html>"
            )
        )
        // Directly requesting /course/info/* is NOT an auth failure
        assertFalse(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 200,
                requestedUrl = "https://eclass2.nttu.edu.tw/course/info/21187",
                finalUrl = "https://eclass2.nttu.edu.tw/course/info/21187",
                body = "<html><title>課程資訊</title></html>"
            )
        )
        // Logged-in redirect to /course/info/* with positive authenticated marker is NOT an auth failure
        val authedInfoHtml = """
            <html>
              <body>
                <a href="/user/?action=mgr&mod=user&op=info">個人資訊</a>
                <script>var ctx = {"logined":1};</script>
              </body>
            </html>
        """.trimIndent()
        assertFalse(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 200,
                requestedUrl = "https://eclass2.nttu.edu.tw/course/questionnaireList/21187",
                finalUrl = "https://eclass2.nttu.edu.tw/course/info/21187",
                body = authedInfoHtml
            )
        )
    }

    @Test
    fun anticsrfDoesNotTriggerFalsePositive() {
        val loggedInHtml = """
            <html>
              <head><title>我的首頁 | 臺東大學-網路學園3.0</title></head>
              <body>
                <a href="/user/?action=mgr&mod=user&op=info">個人資訊</a>
                <form id="search_form">
                  <input type="hidden" name="anticsrf" value="abcdef123456" />
                </form>
              </body>
            </html>
        """.trimIndent()

        assertFalse(ResponseAuthClassifier.isLoginPageHtml(loggedInHtml))
        assertFalse(
            ResponseAuthClassifier.isAuthFailure(
                statusCode = 200,
                requestedUrl = "https://eclass2.nttu.edu.tw/dashboard",
                finalUrl = "https://eclass2.nttu.edu.tw/dashboard",
                body = loggedInHtml
            )
        )
        assertTrue(ResponseAuthClassifier.isAuthenticatedHtml(loggedInHtml, "https://eclass2.nttu.edu.tw/dashboard"))
    }

    @Test
    fun jsonAuthFailuresDetected() {
        assertTrue(ResponseAuthClassifier.isJsonAuthFailure("""{"url":"/index/login","logined":0}"""))
        assertTrue(ResponseAuthClassifier.isJsonAuthFailure("""{"url":"/index/login","logined": 0}"""))
        assertTrue(ResponseAuthClassifier.isJsonAuthFailure("""{"status":false,"msg":"請先登入"}"""))
        assertFalse(ResponseAuthClassifier.isJsonAuthFailure("""{"url":"/dashboard","logined":1}"""))
    }

    @Test
    fun htmlContentTypeDetection() {
        assertTrue(ResponseAuthClassifier.isHtmlContentType("text/html; charset=utf-8"))
        assertTrue(ResponseAuthClassifier.isHtmlContentType("TEXT/HTML"))
        assertTrue(ResponseAuthClassifier.isHtmlContentType("application/xhtml+xml"))
        assertFalse(ResponseAuthClassifier.isHtmlContentType("application/pdf"))
        assertFalse(ResponseAuthClassifier.isHtmlContentType("application/octet-stream"))
        assertFalse(ResponseAuthClassifier.isHtmlContentType(null))
    }

    @Test
    fun guestPageWithLogoutJsFunctionIsNotAuthenticated() {
        val guestHtml = """
            <html>
              <body>
                <div>課程資訊</div>
                <script>
                  var link = {"url":"\/index\/login?next=%2Fcourse%2Finfo%2F21187","logined":0};
                  function logout() { $.post('/ajax/user.logout/'); }
                </script>
              </body>
            </html>
        """.trimIndent()
        assertFalse(ResponseAuthClassifier.isAuthenticatedHtml(guestHtml, "https://eclass2.nttu.edu.tw/course/info/21187"))
    }
}
