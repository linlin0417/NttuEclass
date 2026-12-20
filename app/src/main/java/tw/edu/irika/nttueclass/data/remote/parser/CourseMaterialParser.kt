package tw.edu.irika.nttueclass.data.remote.parser

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import tw.edu.irika.nttueclass.domain.model.MaterialDownloadStatus
import tw.edu.irika.nttueclass.domain.model.MaterialType
import java.util.Locale

object CourseMaterialParser {

    private val SIZE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(KB|MB|GB|B)""", RegexOption.IGNORE_CASE)
    private val DATE_REGEX = Regex("""(\d{4}[-/])?\d{1,2}[-/]\d{1,2}""")
    private val DOC_ID_REGEX = Regex("""/media/doc/(\d+)""", RegexOption.IGNORE_CASE)
    private val IGNORED_TITLES = setOf("下載", "檢視", "回首頁", "上一頁", "更多", "登入", "登出", "課程總覽", "點名", "成績")

    /**
     * 解析從伺服器回傳的內容 (自動辨識 JSON 或 HTML)
     */
    fun parse(courseId: String, rawContent: String): List<CourseMaterial> {
        val trimmed = rawContent.trim()
        if (trimmed.isBlank()) return emptyList()

        return if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseJson(courseId, trimmed)
        } else {
            parseHtml(courseId, trimmed)
        }
    }

    /**
     * 保留 JSON 解析能力供既有測試相容
     */
    fun parseJson(courseId: String, jsonStr: String): List<CourseMaterial> {
        val result = mutableListOf<CourseMaterial>()
        try {
            if (jsonStr.trim().startsWith("[")) {
                parseActivitiesArray(courseId, JSONArray(jsonStr), "一般教材", result)
            } else {
                val obj = JSONObject(jsonStr)
                obj.optJSONArray("activities")?.let { parseActivitiesArray(courseId, it, "課程教材", result) }
                val syllabusArray = obj.optJSONArray("syllabus") ?: obj.optJSONArray("modules") ?: obj.optJSONArray("units")
                if (syllabusArray != null) {
                    for (i in 0 until syllabusArray.length()) {
                        val chapterObj = syllabusArray.optJSONObject(i) ?: continue
                        val chapterTitle = chapterObj.optString("title").ifBlank { chapterObj.optString("name", "章節 ${i + 1}") }
                        val chapterActivities = chapterObj.optJSONArray("activities") ?: chapterObj.optJSONArray("items")
                        if (chapterActivities != null) {
                            parseActivitiesArray(courseId, chapterActivities, chapterTitle, result)
                        }
                    }
                }
                if (result.isEmpty() && (obj.has("uploads") || obj.has("reference_id") || obj.has("file_url"))) {
                    parseSingleActivity(courseId, obj, "課程教材", result)
                }
            }
        } catch (_: Exception) {
        }
        return result.distinctBy { it.id }
    }

    private fun parseActivitiesArray(
        courseId: String,
        array: JSONArray,
        defaultChapter: String,
        output: MutableList<CourseMaterial>
    ) {
        for (i in 0 until array.length()) {
            val act = array.optJSONObject(i) ?: continue
            parseSingleActivity(courseId, act, defaultChapter, output)
        }
    }

    private fun parseSingleActivity(
        courseId: String,
        act: JSONObject,
        defaultChapter: String,
        output: MutableList<CourseMaterial>
    ) {
        val title = act.optString("title").ifBlank { act.optString("name", "未命名教材") }
        val fallbackActId = "act_" + "${courseId}_${title}_${act.optString("url")}".hashCode()
        val actId = act.optString("id").ifBlank { fallbackActId }
        val typeStr = act.optString("type", "").lowercase(Locale.getDefault())
        val desc = act.optString("description", "")
        val chapter = act.optString("chapter_name").ifBlank { act.optString("module_name").ifBlank { defaultChapter } }
        val uploadDate = act.optString("created_at").ifBlank { act.optString("updated_at", "") }.take(10)

        val uploads = act.optJSONArray("uploads") ?: act.optJSONArray("upload_references")
        if (uploads != null && uploads.length() > 0) {
            for (j in 0 until uploads.length()) {
                val upload = uploads.optJSONObject(j) ?: continue
                val uploadId = upload.optString("id").ifBlank { "${actId}_$j" }
                val fileName = upload.optString("name").ifBlank { title }
                val size = upload.optLong("size", 0L)
                val ext = extractExtension(fileName)
                val rawUrl = upload.optString("url").ifBlank { upload.optString("download_url") }
                output.add(
                    CourseMaterial(
                        id = "m_${courseId}_$uploadId",
                        courseId = courseId,
                        title = fileName,
                        description = desc,
                        type = CourseMaterial.inferTypeFromExtension(ext),
                        fileExtension = ext,
                        fileSize = size,
                        formattedSize = CourseMaterial.formatFileSize(size),
                        downloadUrl = resolveFullUrl(rawUrl),
                        chapterName = chapter,
                        uploadDate = uploadDate,
                        downloadStatus = MaterialDownloadStatus.NOT_DOWNLOADED
                    )
                )
            }
        } else {
            val rawUrl = act.optString("url").ifBlank { act.optString("download_url") }
            val ext = extractExtension(title)
            val size = act.optLong("size", 0L)
            val materialType = if (typeStr == "link" || rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                CourseMaterial.inferTypeFromExtension(ext).takeIf { it != MaterialType.OTHER } ?: MaterialType.LINK
            } else {
                CourseMaterial.inferTypeFromExtension(ext)
            }
            output.add(
                CourseMaterial(
                    id = "m_${courseId}_$actId",
                    courseId = courseId,
                    title = title,
                    description = desc,
                    type = materialType,
                    fileExtension = ext,
                    fileSize = size,
                    formattedSize = CourseMaterial.formatFileSize(size),
                    downloadUrl = resolveFullUrl(rawUrl),
                    chapterName = chapter,
                    uploadDate = uploadDate,
                    downloadStatus = MaterialDownloadStatus.NOT_DOWNLOADED
                )
            )
        }
    }

    /**
     * 嚴格解析 FormosaSoft 網路學園 3.0 `/course/material/{id}` 頁面
     * 優先鎖定 `table#materialListTable`，辨識 FontAwesome icon class 判斷教材類型，
     * 並保留 `/media/doc/{id}` 連結供 CourseMaterialDownloader 進行兩階段解析。
     */
    fun parseHtml(courseId: String, html: String): List<CourseMaterial> {
        val result = mutableListOf<CourseMaterial>()
        var doc: Document? = Jsoup.parse(html)

        try {
            // 1. Primary: FormosaSoft #materialListTable
            val primaryTable = doc?.selectFirst("table#materialListTable")
            if (primaryTable != null) {
                parseMaterialTable(courseId, primaryTable, "課程教材", result)
            }

            // 2. Secondary: structured material table/cards (avoid broad `, a` nav scraping!)
            if (result.isEmpty()) {
                val secondaryTables = doc?.select("table.custom, table.table").orEmpty()
                for (table in secondaryTables) {
                    val chapter = findPrecedingChapterTitle(table) ?: "課程教材"
                    parseMaterialTable(courseId, table, chapter, result)
                    if (result.isNotEmpty()) break
                }
            }

            if (result.isEmpty()) {
                var currentChapter = "課程教材"
                val elements = doc?.select(
                    ".chapter-title, .module-item, .activity-item, .material-item, a[href*='/media/doc/'], a[href*='/sys/read_attach/'], a[href*='download'], a[href*='courseware']"
                ).orEmpty()

                for (el in elements) {
                    if (el.hasClass("chapter-title") || el.tagName() in listOf("h2", "h3", "h4")) {
                        val heading = el.text().trim()
                        if (heading.isNotBlank() && heading.length <= 40) {
                            currentChapter = heading
                        }
                        continue
                    }

                    val linkEl = if (el.tagName() == "a") {
                        el
                    } else {
                        el.selectFirst("a[href*='/media/doc/'], a[href*='/sys/read_attach/'], a[href*='download'], a[href*='upload'], a[href*='reference'], a[href*='courseware']")
                    } ?: continue

                    addMaterialFromElement(courseId, el, linkEl, currentChapter, result)
                }
            }
        } finally {
            doc = null
        }

        return result.distinctBy { it.downloadUrl.ifBlank { it.title } }
    }

    private fun findPrecedingChapterTitle(table: Element): String? {
        var prev = table.previousElementSibling()
        while (prev != null) {
            if (prev.hasClass("chapter-title") || prev.tagName() in listOf("h2", "h3", "h4")) {
                val heading = prev.text().trim()
                if (heading.isNotBlank() && heading.length <= 40) return heading
            }
            prev = prev.previousElementSibling()
        }
        return null
    }

    private fun parseMaterialTable(
        courseId: String,
        table: Element,
        defaultChapter: String,
        output: MutableList<CourseMaterial>
    ) {
        val rows = table.select("tbody tr:has(td), tr:has(td)")
        for (row in rows) {
            if (row.hasClass("fs-th") || row.parent()?.tagName() == "thead") continue
            val linkEl = row.selectFirst(
                "a[href*='/media/doc/'], a[href*='/sys/read_attach/'], a[href*='download'], a[href*='courseware'], a[href*='upload']"
            ) ?: continue
            addMaterialFromElement(courseId, row, linkEl, defaultChapter, output)
        }
    }

    private fun addMaterialFromElement(
        courseId: String,
        container: Element,
        linkEl: Element,
        chapterName: String,
        output: MutableList<CourseMaterial>
    ) {
        val href = linkEl.attr("href").trim()
        if (href.isBlank() || href == "#" || href.startsWith("javascript:", ignoreCase = true)) return

        val rawTitle = linkEl.selectFirst(".text")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: linkEl.text().trim()
            .ifBlank { container.selectFirst(".title, .name")?.text().orEmpty().trim() }
        if (rawTitle.isBlank() || rawTitle in IGNORED_TITLES) return

        val ext = extractExtension(rawTitle).ifBlank { extractExtension(href) }
        val iconClass = collectIconClasses(container, linkEl)
        val type = inferTypeFromIconOrExtension(iconClass, ext)

        val allText = container.text()
        val sizeMatch = SIZE_REGEX.find(allText)
        val formattedSize = sizeMatch?.value.orEmpty()
        val bytes = parseBytes(formattedSize)

        val uploadDate = container.selectFirst(".col-date, .date")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: DATE_REGEX.find(allText)?.value.orEmpty()
        val author = container.selectFirst(".col-name, .author")?.text()?.trim().orEmpty()

        val docId = DOC_ID_REGEX.find(href)?.groupValues?.get(1)
        val materialId = if (docId != null) {
            "h_${courseId}_$docId"
        } else {
            "h_${courseId}_${(rawTitle + href).hashCode()}"
        }

        output.add(
            CourseMaterial(
                id = materialId,
                courseId = courseId,
                title = rawTitle,
                description = if (author.isNotBlank()) "發表人：$author" else "",
                type = type,
                fileExtension = ext,
                fileSize = bytes,
                formattedSize = formattedSize.ifBlank { CourseMaterial.formatFileSize(bytes) },
                downloadUrl = resolveFullUrl(href),
                chapterName = chapterName,
                uploadDate = uploadDate,
                downloadStatus = MaterialDownloadStatus.NOT_DOWNLOADED
            )
        )
    }

    private fun collectIconClasses(container: Element, linkEl: Element): String {
        val linkIcons = linkEl.select("span[class*='fa-'], i[class*='fa-']")
        if (linkIcons.isNotEmpty()) {
            return linkIcons.joinToString(" ") { it.className() }.lowercase(Locale.ROOT)
        }
        return container.select("span[class*='fa-'], i[class*='fa-']")
            .joinToString(" ") { it.className() }
            .lowercase(Locale.ROOT)
    }

    internal fun inferTypeFromIconOrExtension(iconClasses: String, extension: String): MaterialType {
        val byExt = CourseMaterial.inferTypeFromExtension(extension)
        if (byExt != MaterialType.OTHER) return byExt

        return when {
            iconClasses.contains("fa-file-pdf") -> MaterialType.PDF
            iconClasses.contains("fa-file-powerpoint") || iconClasses.contains("fa-file-ppt") -> MaterialType.SLIDES
            iconClasses.contains("fa-file-word") || iconClasses.contains("fa-file-alt") || iconClasses.contains("fa-file-text") -> MaterialType.DOCUMENT
            iconClasses.contains("fa-file-excel") || iconClasses.contains("fa-file-csv") -> MaterialType.SPREADSHEET
            iconClasses.contains("fa-file-audio") -> MaterialType.AUDIO
            iconClasses.contains("fa-file-video") -> MaterialType.VIDEO
            iconClasses.contains("fa-file-image") -> MaterialType.IMAGE
            iconClasses.contains("fa-file-archive") || iconClasses.contains("fa-file-zip") -> MaterialType.ARCHIVE
            iconClasses.contains("fa-link") || iconClasses.contains("fa-external-link") -> MaterialType.LINK
            else -> MaterialType.OTHER
        }
    }

    private fun extractExtension(filename: String): String {
        val clean = filename.substringBefore("?").substringBefore("#")
        val lastDot = clean.lastIndexOf('.')
        if (lastDot != -1 && lastDot < clean.length - 1) {
            val ext = clean.substring(lastDot + 1).trim()
            if (ext.length in 1..8 && ext.all { it.isLetterOrDigit() }) {
                return ext.lowercase(Locale.getDefault())
            }
        }
        return ""
    }

    private fun parseBytes(sizeStr: String): Long {
        if (sizeStr.isBlank()) return 0L
        val match = SIZE_REGEX.find(sizeStr) ?: return 0L
        val num = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val unit = match.groupValues[2].uppercase(Locale.getDefault())
        return when (unit) {
            "GB" -> (num * 1024 * 1024 * 1024).toLong()
            "MB" -> (num * 1024 * 1024).toLong()
            "KB" -> (num * 1024).toLong()
            else -> num.toLong()
        }
    }

    private fun resolveFullUrl(path: String): String {
        if (path.isBlank()) return ""
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val sanitizedPath = if (path.startsWith("/")) path else "/$path"
        return "${NttuHttpClient.BASE_URL}$sanitizedPath"
    }
}
