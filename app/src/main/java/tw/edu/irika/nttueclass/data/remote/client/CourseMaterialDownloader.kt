package tw.edu.irika.nttueclass.data.remote.client

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import tw.edu.irika.nttueclass.data.remote.auth.ResponseAuthClassifier
import tw.edu.irika.nttueclass.data.repository.SessionExpiredException
import tw.edu.irika.nttueclass.data.repository.SessionManager
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

sealed interface MaterialDownloadResult {
    data class Success(val file: File, val mimeType: String, val fileName: String) : MaterialDownloadResult
    data class ExternalLink(val url: String) : MaterialDownloadResult
    data class Error(val message: String, val isAuthError: Boolean = false) : MaterialDownloadResult
}

object CourseMaterialDownloader {

    internal const val PROGRESS_MIN_DELTA = 0.02f
    internal const val PROGRESS_MIN_INTERVAL_MS = 80L

    internal class ProgressThrottle(
        private val minDelta: Float = PROGRESS_MIN_DELTA,
        private val minIntervalMs: Long = PROGRESS_MIN_INTERVAL_MS,
        private val clockMillis: () -> Long = System::currentTimeMillis,
        private val onEmit: (Float) -> Unit
    ) {
        private var lastEmittedProgress = -1f
        private var lastEmittedAtMs = 0L

        fun emitIfNeeded(progress: Float) {
            val clamped = progress.coerceIn(0f, 1f)
            val now = clockMillis()
            val delta = kotlin.math.abs(clamped - lastEmittedProgress)
            if (clamped >= 1f || delta >= minDelta || (now - lastEmittedAtMs) >= minIntervalMs) {
                lastEmittedProgress = clamped
                lastEmittedAtMs = now
                onEmit(clamped)
            }
        }
    }

    private val REGEX_FILENAME_UTF8 = Regex("""filename\*=UTF-8''([^;]+)""", RegexOption.IGNORE_CASE)
    private val REGEX_FILENAME_NORMAL = Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE)
    private val REGEX_SANITIZE_FILENAME = Regex("""[\\/:*?"<>|\r\n\t]""")
    private val REGEX_DOC_VIEWER_URL = Regex("""/media/doc/\d+""", RegexOption.IGNORE_CASE)
    private val REGEX_JS_ATTACH_URL = Regex("""(?:https?://[^\s"'<>]+)?/sys/read_attach/[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
    private val REGEX_JS_FILE_URL = Regex("""["']((?:https?://[^\s"'<>]+|/[^\s"'<>]+)\.(?:pdf|pptx?|docx?|xlsx?|zip|rar|7z|mp3|mp4|png|jpe?g|txt|csv)(?:\?[^\s"'<>]*)?)["']""", RegexOption.IGNORE_CASE)
    private val REGEX_DOWNLOAD_EXT = Regex("""\.(?:pdf|pptx?|docx?|xlsx?|zip|rar|7z|tar|gz|mp3|wav|m4a|mp4|mkv|avi|png|jpe?g|gif|webp|txt|csv)(?:\?|#|$)""", RegexOption.IGNORE_CASE)
    private val REGEX_EXTERNAL_VIDEO_HOSTS = listOf("youtube.com", "youtu.be", "vimeo.com", "drive.google.com", "docs.google.com", "meet.google.com")

    suspend fun download(
        context: Context,
        material: CourseMaterial,
        sessionManager: SessionManager,
        dispatchers: DispatcherProvider,
        onProgress: (Float) -> Unit
    ): MaterialDownloadResult = withContext(dispatchers.io) {
        val initialUrl = material.downloadUrl.trim()
        if (initialUrl.isBlank()) {
            return@withContext MaterialDownloadResult.Error("教材下載連結為空")
        }

        try {
            // Step 1: Resolve /media/doc/{id} viewer pages before attempting binary stream download
            val resolvedUrl = if (REGEX_DOC_VIEWER_URL.containsMatchIn(initialUrl)) {
                when (val resolution = resolveViewerPage(initialUrl, sessionManager)) {
                    is ViewerResolution.DownloadUrl -> resolution.url
                    is ViewerResolution.External -> return@withContext MaterialDownloadResult.ExternalLink(resolution.url)
                }
            } else {
                initialUrl
            }

            // Step 2: Authenticated binary download via SessionManager
            sessionManager.executeWithAuth(url = resolvedUrl) { response, finalUrl ->
                if (!response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    if (ResponseAuthClassifier.isAuthFailure(response.code, resolvedUrl, finalUrl, body)) {
                        throw SessionManager.AuthRedirectSignal()
                    }
                    return@executeWithAuth MaterialDownloadResult.Error("下載失敗，伺服器回傳錯誤狀態碼: ${response.code}")
                }

                val contentType = response.header("Content-Type")
                // Never save login/viewer HTML as a binary document
                if (ResponseAuthClassifier.isHtmlContentType(contentType)) {
                    val html = response.body?.string().orEmpty()
                    if (ResponseAuthClassifier.isAuthFailure(response.code, resolvedUrl, finalUrl, html)) {
                        throw SessionManager.AuthRedirectSignal()
                    }
                    val embedded = extractDownloadLinkFromHtml(html, finalUrl)
                    return@executeWithAuth if (embedded != null) {
                        MaterialDownloadResult.ExternalLink(embedded)
                    } else {
                        MaterialDownloadResult.ExternalLink(finalUrl)
                    }
                }

                val responseBody = response.body
                    ?: return@executeWithAuth MaterialDownloadResult.Error("伺服器未回傳檔案內容")

                val contentDisposition = response.header("Content-Disposition")
                val resolvedMime = contentType?.substringBefore(";")?.trim()
                    ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                    ?: material.mimeType
                val resolvedFileName = resolveFileName(contentDisposition, material, resolvedMime)

                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                val materialsDir = File(baseDir, "materials/${sanitizeFileName(material.courseId)}")
                if (!materialsDir.exists()) {
                    materialsDir.mkdirs()
                }

                val targetFile = File(materialsDir, resolvedFileName)
                val tempFile = File(materialsDir, "$resolvedFileName.part")

                val totalBytes = responseBody.contentLength()
                var bytesReadTotal = 0L
                val progressThrottle = ProgressThrottle(onEmit = onProgress)

                try {
                    responseBody.byteStream().use { inputStream ->
                        FileOutputStream(tempFile).use { outputStream ->
                            val buffer = ByteArray(8 * 1024)
                            var bytesRead: Int
                            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                outputStream.write(buffer, 0, bytesRead)
                                bytesReadTotal += bytesRead
                                if (totalBytes > 0) {
                                    progressThrottle.emitIfNeeded(bytesReadTotal.toFloat() / totalBytes)
                                } else {
                                    progressThrottle.emitIfNeeded(0.5f)
                                }
                            }
                            outputStream.flush()
                        }
                    }

                    try {
                        Files.move(
                            tempFile.toPath(),
                            targetFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE
                        )
                    } catch (_: AtomicMoveNotSupportedException) {
                        Files.move(
                            tempFile.toPath(),
                            targetFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING
                        )
                    }
                } catch (e: Exception) {
                    runCatching { tempFile.delete() }
                    throw e
                }

                progressThrottle.emitIfNeeded(1.0f)
                MaterialDownloadResult.Success(
                    file = targetFile,
                    mimeType = resolvedMime,
                    fileName = resolvedFileName
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SessionExpiredException) {
            MaterialDownloadResult.Error(e.message ?: "登入已逾期，請重新登入", isAuthError = true)
        } catch (e: IOException) {
            MaterialDownloadResult.Error(e.message ?: "網路錯誤，下載失敗", isAuthError = false)
        } catch (e: Exception) {
            MaterialDownloadResult.Error(e.localizedMessage ?: "下載失敗", isAuthError = false)
        }
    }

    private sealed interface ViewerResolution {
        data class DownloadUrl(val url: String) : ViewerResolution
        data class External(val url: String) : ViewerResolution
    }

    private suspend fun resolveViewerPage(
        viewerUrl: String,
        sessionManager: SessionManager
    ): ViewerResolution {
        return sessionManager.executeWithAuth(url = viewerUrl) { response, finalUrl ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                if (ResponseAuthClassifier.isAuthFailure(response.code, viewerUrl, finalUrl, errBody)) {
                    throw SessionManager.AuthRedirectSignal()
                }
                return@executeWithAuth ViewerResolution.External(finalUrl)
            }
            val contentType = response.header("Content-Type")
            if (!ResponseAuthClassifier.isHtmlContentType(contentType)) {
                // Directly served binary file!
                return@executeWithAuth ViewerResolution.DownloadUrl(finalUrl)
            }
            val html = response.body?.string().orEmpty()
            if (ResponseAuthClassifier.isAuthFailure(response.code, viewerUrl, finalUrl, html)) {
                throw SessionManager.AuthRedirectSignal()
            }
            val downloadUrl = extractDownloadLinkFromHtml(html, finalUrl)
            if (downloadUrl != null) {
                ViewerResolution.DownloadUrl(downloadUrl)
            } else {
                val external = extractExternalLinkFromHtml(html, finalUrl)
                ViewerResolution.External(external ?: finalUrl)
            }
        }
    }

    internal fun extractDownloadLinkFromHtml(html: String, baseUrl: String): String? {
        if (html.isBlank()) return null
        val doc = Jsoup.parse(html, baseUrl)

        // 1. Direct FormosaSoft attachment endpoint /sys/read_attach/...
        doc.selectFirst("a[href*='/sys/read_attach/']")?.attr("abs:href")
            ?.takeIf { it.isNotBlank() }?.let { return it }

        // 2. Explicit download button/link
        doc.select("a[download], a[href*='download'], a[href*='/sys/read_attach']").forEach { a ->
            val abs = a.attr("abs:href").trim()
            if (abs.isNotBlank() && !abs.startsWith("javascript:")) {
                return abs
            }
        }

        // 3. Direct file links by extension
        doc.select("a[href]").forEach { a ->
            val abs = a.attr("abs:href").trim()
            if (abs.isNotBlank() && REGEX_DOWNLOAD_EXT.containsMatchIn(abs)) {
                return abs
            }
        }

        // 4. Embedded iframe / embed / object
        doc.select("iframe[src], embed[src], object[data]").forEach { el ->
            val attr = if (el.tagName().equals("object", ignoreCase = true)) "abs:data" else "abs:src"
            val abs = el.attr(attr).trim()
            if (abs.contains("/sys/read_attach/") || REGEX_DOWNLOAD_EXT.containsMatchIn(abs)) {
                return abs
            }
            if (abs.contains("file=", ignoreCase = true)) {
                val nested = abs.substringAfter("file=").substringBefore("&")
                val decoded = runCatching { URLDecoder.decode(nested, StandardCharsets.UTF_8.name()) }.getOrNull()
                if (!decoded.isNullOrBlank()) {
                    return resolveAgainstBase(decoded, baseUrl)
                }
            }
        }

        // 5. Inline JS reference to /sys/read_attach/... or direct document URL
        REGEX_JS_ATTACH_URL.find(html)?.value?.replace("\\/", "/")?.let {
            return resolveAgainstBase(it, baseUrl)
        }
        REGEX_JS_FILE_URL.find(html)?.groupValues?.get(1)?.replace("\\/", "/")?.let {
            return resolveAgainstBase(it, baseUrl)
        }

        return null
    }

    internal fun extractExternalLinkFromHtml(html: String, baseUrl: String): String? {
        if (html.isBlank()) return null
        val doc = Jsoup.parse(html, baseUrl)
        doc.select("iframe[src], a[target='_blank'][href]").forEach { el ->
            val attr = if (el.tagName().equals("iframe", ignoreCase = true)) "abs:src" else "abs:href"
            val url = el.attr(attr).trim()
            val lower = url.lowercase(Locale.ROOT)
            if (REGEX_EXTERNAL_VIDEO_HOSTS.any { lower.contains(it) }) {
                return url
            }
        }
        return null
    }

    private fun resolveAgainstBase(raw: String, baseUrl: String): String {
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        return runCatching { URI(baseUrl).resolve(raw).toString() }
            .getOrElse {
                val normalized = if (raw.startsWith("/")) raw else "/$raw"
                "${NttuHttpClient.BASE_URL}$normalized"
            }
    }

    /**
     * 檢驗並取得本機已下載之教材檔案，供 Presentation 層開啟或處理
     */
    fun getDownloadedFile(material: CourseMaterial): Result<File> {
        val path = material.localFilePath
        if (path.isNullOrBlank()) {
            return Result.failure(IllegalStateException("檔案尚未下載"))
        }

        val file = File(path)
        if (!file.exists() || file.length() == 0L) {
            return Result.failure(IllegalStateException("本機檔案遺失或已損毀，請重新下載"))
        }

        return Result.success(file)
    }

    /**
     * 刪除本機已下載檔案
     */
    fun deleteLocalFile(filePath: String?): Boolean {
        if (filePath.isNullOrBlank()) return false
        val file = File(filePath)
        return if (file.exists()) file.delete() else false
    }

    private fun resolveFileName(
        contentDisposition: String?,
        material: CourseMaterial,
        mimeType: String
    ): String {
        var name: String? = null

        if (!contentDisposition.isNullOrBlank()) {
            val utf8Match = REGEX_FILENAME_UTF8.find(contentDisposition)
            if (utf8Match != null) {
                name = try {
                    URLDecoder.decode(utf8Match.groupValues[1].trim('"', '\''), StandardCharsets.UTF_8.name())
                } catch (_: Exception) { null }
            }
            if (name.isNullOrBlank()) {
                val normalMatch = REGEX_FILENAME_NORMAL.find(contentDisposition)
                if (normalMatch != null) {
                    name = normalMatch.groupValues[1].trim()
                }
            }
        }

        if (name.isNullOrBlank()) {
            name = material.title
        }

        val ext = material.fileExtension.removePrefix(".").ifBlank {
            extensionFromMime(mimeType)
        }
        if (ext.isNotBlank() && !name.endsWith(".$ext", ignoreCase = true)) {
            name = "$name.$ext"
        }

        return sanitizeFileName(name)
    }

    private fun extensionFromMime(mimeType: String): String = when (mimeType.lowercase(Locale.ROOT)) {
        "application/pdf" -> "pdf"
        "application/vnd.ms-powerpoint" -> "ppt"
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
        "application/msword" -> "doc"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.ms-excel" -> "xls"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "application/zip" -> "zip"
        "audio/mpeg" -> "mp3"
        "video/mp4" -> "mp4"
        "image/png" -> "png"
        "image/jpeg" -> "jpg"
        "text/plain" -> "txt"
        else -> ""
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(REGEX_SANITIZE_FILENAME, "_").trim().ifBlank { "downloaded_file" }
    }
}
