package tw.edu.irika.nttueclass.data.remote.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.domain.model.Attachment
import java.net.URI
import java.util.Locale

data class ParsedItemDetail(
    val content: String,
    val attachments: List<Attachment>
)

object ItemDetailHtmlParser {

    private val REGEX_SIZE = Regex("""\(?(\d+(?:\.\d+)?\s*(?:KB|MB|GB|B))\)?""", RegexOption.IGNORE_CASE)
    private val REGEX_EXCESS_NEWLINES = Regex("""\n{3,}""")
    private val REGEX_MULTI_SPACES = Regex("""[ \t]{2,}""")
    private val REGEX_DIRECT_FILE = Regex("""\.(?:pdf|pptx?|docx?|xlsx?|zip|rar|7z|tar|gz|mp3|wav|m4a|mp4|mkv|avi|png|jpe?g|gif|webp|txt|csv)(?:\?|#|$)""", RegexOption.IGNORE_CASE)

    fun parse(html: String, baseUrl: String = NttuHttpClient.BASE_URL): ParsedItemDetail {
        if (html.isBlank()) return ParsedItemDetail("", emptyList())

        val doc: Document = Jsoup.parse(html, baseUrl)

        val contentRoot: Element = doc.selectFirst(
            ".fs-text, .article-content, .bulletin-content, .homework-content, .exam-content, .fs-panel .panel-body, #fs-content, main, body"
        ) ?: doc.body()

        // 1. Extract attachment links BEFORE removing chrome/links
        val attachments = extractAttachments(contentRoot, baseUrl)

        // 2. Clone and clean content node to extract readable body text with paragraph breaks
        val cleanNode = contentRoot.clone()
        cleanNode.select("script, style, noscript, nav, .breadcrumb, .fs-page-header, .fs-page-header-mobile, .modal, .fs-attach, .attachments, .attachment-list").remove()
        cleanNode.select("br").append("\\n")
        cleanNode.select("p, div, li, h1, h2, h3, h4, h5, tr").prepend("\\n").append("\\n")

        val rawText = cleanNode.text()
            .replace("\\n", "\n")
            .lines()
            .map { it.replace(REGEX_MULTI_SPACES, " ").trim() }
            .joinToString("\n")
            .replace(REGEX_EXCESS_NEWLINES, "\n\n")
            .trim()

        return ParsedItemDetail(
            content = rawText,
            attachments = attachments
        )
    }

    private fun extractAttachments(root: Element, baseUrl: String): List<Attachment> {
        val seenUrls = mutableSetOf<String>()
        val results = mutableListOf<Attachment>()

        val links = root.select(
            "a[href*='/sys/read_attach/'], a[href*='/media/'], a[download], a[href*='download'], a[href]"
        )
        for (a in links) {
            val rawHref = a.attr("href").trim()
            if (rawHref.isBlank() || rawHref == "#" || rawHref.startsWith("javascript:", ignoreCase = true)) continue

            val isAttachment = rawHref.contains("/sys/read_attach/", ignoreCase = true) ||
                rawHref.contains("/media/", ignoreCase = true) ||
                a.hasAttr("download") ||
                REGEX_DIRECT_FILE.containsMatchIn(rawHref)
            if (!isAttachment) continue

            val resolvedUrl = resolveUrl(rawHref, baseUrl)
            if (!seenUrls.add(resolvedUrl)) continue

            val name = a.text().trim()
                .ifBlank { a.attr("title").trim() }
                .ifBlank { resolvedUrl.substringAfterLast("/").substringBefore("?") }
                .ifBlank { "附件" }

            val containerText = a.parent()?.text().orEmpty()
            val sizeText = REGEX_SIZE.find(containerText)?.groupValues?.get(1).orEmpty()
            val mimeType = inferMimeType(name, resolvedUrl)

            results.add(
                Attachment(
                    name = name,
                    url = resolvedUrl,
                    sizeText = sizeText,
                    mimeType = mimeType
                )
            )
        }
        return results
    }

    private fun resolveUrl(rawHref: String, baseUrl: String): String {
        if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) return rawHref
        return runCatching { URI(baseUrl).resolve(rawHref).toString() }
            .getOrElse {
                val normalized = if (rawHref.startsWith("/")) rawHref else "/$rawHref"
                "${NttuHttpClient.BASE_URL}$normalized"
            }
    }

    private fun inferMimeType(name: String, url: String): String {
        val candidate = name.ifBlank { url }.substringBefore("?").substringBefore("#").lowercase(Locale.ROOT)
        val ext = candidate.substringAfterLast('.', "")
        return when (ext) {
            "pdf" -> "application/pdf"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "zip" -> "application/zip"
            "rar" -> "application/x-rar-compressed"
            "7z" -> "application/x-7z-compressed"
            "mp3" -> "audio/mpeg"
            "mp4" -> "video/mp4"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "txt" -> "text/plain"
            "csv" -> "text/csv"
            else -> ""
        }
    }
}
