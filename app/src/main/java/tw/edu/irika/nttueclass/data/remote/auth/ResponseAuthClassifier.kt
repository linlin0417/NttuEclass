package tw.edu.irika.nttueclass.data.remote.auth

object ResponseAuthClassifier {

    private val REGEX_LOGIN_JSON = Regex(""""logined"\s*:\s*0\b""")
    private val REGEX_STATUS_FALSE_JSON = Regex(""""status"\s*:\s*(?:false|"false")""")
    private val REGEX_TITLE_TAG = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val REGEX_PROTECTED_COURSE_PATH = Regex("""/course/(?:bulletin|material|homeworkList|examList|questionnaireList)/""")
    private val REGEX_LOGIN_FORM_MARKER = Regex("""id\s*=\s*["']login_form["']|action\s*=\s*["'][^"']*/index/login""", RegexOption.IGNORE_CASE)
    private val REGEX_LOGIN_CONTAINER_MARKER = Regex("""class\s*=\s*["'][^"']*login[^"']*["']""", RegexOption.IGNORE_CASE)
    private val REGEX_LOGOUT_LINK_MARKER = Regex("""href\s*=\s*["'][^"']*(?:logout|/user/\?action=mgr&mod=user&op=info)""", RegexOption.IGNORE_CASE)

    /**
     * Classifies whether an HTTP response represents an unauthenticated / expired session response.
     * Note: intentionally does NOT treat `name="anticsrf"` as unauthenticated because logged-in
     * FormosaSoft pages also include CSRF hidden inputs.
     */
    fun isAuthFailure(
        statusCode: Int,
        requestedUrl: String,
        finalUrl: String,
        body: String
    ): Boolean {
        if (statusCode == 401 || statusCode == 403) return true

        val lowerFinalUrl = finalUrl.lowercase()
        val lowerRequestedUrl = requestedUrl.lowercase()

        // 1. Redirected directly to login page
        if (isLoginUrl(lowerFinalUrl)) return true

        // 2. FormosaSoft redirects unauthenticated access on protected course subpages
        //    to the public /course/info/{id} page instead of returning 401/302-to-login.
        //    If we have an authenticated HTML body, do NOT falsely kill a valid session.
        if (REGEX_PROTECTED_COURSE_PATH.containsMatchIn(lowerRequestedUrl) &&
            lowerFinalUrl.contains("/course/info/")
        ) {
            if (body.isNotBlank() && isAuthenticatedHtml(body, finalUrl)) {
                return false
            }
            return true
        }

        if (body.isBlank()) return false

        // 3. JSON auth failure
        if (isJsonAuthFailure(body)) return true

        // 4. Login page HTML markers (without false-positive anticsrf check)
        return isLoginPageHtml(body)
    }

    fun isLoginUrl(url: String): Boolean {
        val lower = url.lowercase()
        val path = lower.substringAfter("://", lower).substringAfter("/", "").substringBefore("?").substringBefore("#")
        val normalizedPath = "/$path"
        return normalizedPath.startsWith("/index/login") || normalizedPath == "/login" || normalizedPath.startsWith("/login/")
    }

    fun isJsonAuthFailure(body: String): Boolean {
        if (REGEX_LOGIN_JSON.containsMatchIn(body)) return true
        if (REGEX_STATUS_FALSE_JSON.containsMatchIn(body) &&
            (body.contains("登入") || body.contains("login", ignoreCase = true) || body.contains("請先"))
        ) {
            return true
        }
        return false
    }

    fun isLoginPageHtml(html: String): Boolean {
        if (html.isBlank()) return false
        if (REGEX_LOGIN_FORM_MARKER.containsMatchIn(html)) return true
        if (html.contains("secimg.php", ignoreCase = true)) return true
        if (REGEX_LOGIN_JSON.containsMatchIn(html)) return true
        if (html.contains("請先登入")) return true

        val title = REGEX_TITLE_TAG.find(html)?.groupValues?.get(1).orEmpty()
        if (title.contains("帳號登入") || title.contains("會員登入") || title.contains("系統登入")) {
            return true
        }

        if (html.contains("帳號登入") && REGEX_LOGIN_CONTAINER_MARKER.containsMatchIn(html)) {
            return true
        }

        return false
    }

    /**
     * Positive authenticated-page check used after login / session probe.
     * Avoids trusting `function logout()` JS boilerplate present on guest pages.
     */
    fun isAuthenticatedHtml(html: String, finalUrl: String): Boolean {
        if (html.isBlank()) return false
        if (isLoginUrl(finalUrl)) return false
        if (isLoginPageHtml(html)) return false
        if (isJsonAuthFailure(html)) return false

        val hasLoggedInJson = html.contains("\"logined\":1") || html.contains("\"logined\": 1")
        val hasProfileLink = REGEX_LOGOUT_LINK_MARKER.containsMatchIn(html)
        val hasDashboardMarker = html.contains("我的首頁") ||
            html.contains("個人資訊") ||
            html.contains("歷年課程") ||
            html.contains("myTimeTable")
        return hasLoggedInJson || hasProfileLink || hasDashboardMarker
    }

    fun isHtmlContentType(contentType: String?): Boolean {
        if (contentType.isNullOrBlank()) return false
        val mime = contentType.substringBefore(";").trim().lowercase()
        return mime == "text/html" || mime == "application/xhtml+xml"
    }
}
