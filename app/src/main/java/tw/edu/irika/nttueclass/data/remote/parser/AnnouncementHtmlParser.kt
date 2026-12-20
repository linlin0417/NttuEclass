package tw.edu.irika.nttueclass.data.remote.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.domain.model.Announcement

object AnnouncementHtmlParser {

    private val REGEX_BULLETIN_PATH_ID = Regex("""/(?:bulletin|announcement)/(?:view/|show/|detail/)?(\d+)""", RegexOption.IGNORE_CASE)
    private val REGEX_DOC_ID = Regex("""/media/(?:doc|bulletin)/(\d+)""", RegexOption.IGNORE_CASE)
    private val REGEX_QUERY_ID = Regex("""[?&](?:id|bid|bulletinId)=(\d+)""", RegexOption.IGNORE_CASE)
    private val REGEX_DATE_LIKE = Regex("""\d{2,4}[-/]\d{1,2}(?:[-/]\d{1,2})?""")

    /**
     * 解析公告 HTML（支援 FormosaSoft 全站公告頁與單一課程公告頁）
     * FormosaSoft 標準欄位：項次 | 標題 | 發表人 | 人氣 | 討論 | 更新時間
     */
    fun parse(
        html: String,
        defaultCourseId: String = "",
        defaultCourseName: String = ""
    ): List<Announcement> {
        if (html.isBlank()) return emptyList()

        val list = mutableListOf<Announcement>()
        var doc: Document? = Jsoup.parse(html)

        try {
            val breadcrumb = doc?.selectFirst(".breadcrumb, .fs-breadcrumb, .navigation")?.text().orEmpty()
            val inferredCourseName = defaultCourseName.ifBlank {
                if (breadcrumb.contains("/")) breadcrumb.substringBefore("/").trim() else ""
            }

            // 1. 優先解析表格結構 (FormosaSoft table)
            val table = doc?.selectFirst("table#bulletinListTable, table.custom, table.table")
                ?: doc?.selectFirst("table:has(tr td)")
            val tableRows = table?.select("tbody tr:has(td), tr:has(td)").orEmpty()

            if (table != null && tableRows.isNotEmpty()) {
                val headers = table.select("thead tr th, tr.fs-th th")
                var titleCol = -1
                var authorCol = -1
                var dateCol = -1
                var courseCol = -1
                var summaryCol = -1

                headers.forEachIndexed { idx, th ->
                    val h = th.text().trim()
                    when {
                        h.contains("標題") || h.contains("主旨") || h.contains("公告") -> titleCol = idx
                        h.contains("發表人") || h.contains("發佈者") || h.contains("發布者") || h.contains("作者") -> authorCol = idx
                        h.contains("時間") || h.contains("日期") || h.contains("更新") -> dateCol = idx
                        h.contains("課程") -> courseCol = idx
                        h.contains("內容") || h.contains("摘要") -> summaryCol = idx
                    }
                }

                for (row in tableRows) {
                    if (row.hasClass("fs-th") || row.parent()?.tagName() == "thead") continue
                    val tds = row.select("> td")
                    if (tds.isEmpty()) continue

                    // 若無明確表頭且欄位數為 6，套用 FormosaSoft 預設順序：項次 | 標題 | 發表人 | 人氣 | 討論 | 更新時間
                    val effTitleCol = when {
                        titleCol in tds.indices -> titleCol
                        tds.size >= 6 -> 1
                        else -> tds.indexOfFirst { it.selectFirst("a") != null }.takeIf { it >= 0 } ?: 0
                    }
                    val effAuthorCol = when {
                        authorCol in tds.indices -> authorCol
                        tds.size >= 6 -> 2
                        else -> -1
                    }
                    val effDateCol = when {
                        dateCol in tds.indices -> dateCol
                        tds.size >= 6 -> 5
                        else -> -1
                    }

                    val titleEl = tds.getOrNull(effTitleCol)?.selectFirst("a, .title")
                        ?: row.selectFirst("a, .title")
                        ?: continue
                    val title = titleEl.text().trim()
                    if (title.isBlank()) continue

                    val rawHref = titleEl.attr("href").trim()
                    val fullUrl = normalizeUrl(rawHref)

                    val rowCourseName = if (courseCol in tds.indices) {
                        tds[courseCol].text().trim()
                    } else {
                        row.selectFirst(".course, .course-name")?.text()?.trim().orEmpty()
                    }
                    // Preserve defaultCourseName when table has no course column
                    val resolvedCourseName = defaultCourseName.ifBlank {
                        rowCourseName.ifBlank { inferredCourseName }
                    }
                    val resolvedCourseId = defaultCourseId.ifBlank {
                        if (resolvedCourseName.isNotBlank()) "c_${resolvedCourseName.hashCode()}" else "c_general"
                    }

                    val author = if (effAuthorCol in tds.indices) {
                        tds[effAuthorCol].text().trim()
                    } else {
                        row.selectFirst(".col-name, .author")?.text()?.trim().orEmpty()
                    }

                    val date = row.selectFirst(".col-date, .date, td.date")?.text()?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: if (effDateCol in tds.indices) {
                            tds[effDateCol].text().trim()
                        } else {
                            // Never pick view count digits; only pick date-like cells
                            tds.map { it.text().trim() }.lastOrNull { REGEX_DATE_LIKE.containsMatchIn(it) }.orEmpty()
                        }

                    val summary = if (summaryCol in tds.indices) {
                        tds[summaryCol].text().trim()
                    } else {
                        row.selectFirst(".summary, .content")?.text()?.trim().orEmpty()
                    }

                    val hasAttachment = row.selectFirst(".attachment, i.fa-paperclip, span.fa-paperclip, img[src*=attach]") != null
                    val isUnread = row.hasClass("unread") || row.selectFirst(".new, .badge-danger") != null
                    val rawId = extractAnnouncementId(row, titleEl, rawHref, title, resolvedCourseId)
                    val uniqueId = buildUniqueId(resolvedCourseId, rawId)

                    list.add(
                        Announcement(
                            id = uniqueId,
                            courseId = resolvedCourseId,
                            courseName = resolvedCourseName,
                            title = title,
                            date = date,
                            author = author,
                            contentSummary = summary.ifBlank { "點擊以查閱本則公告完整詳情與附件內容。" },
                            isUnread = isUnread,
                            hasAttachment = hasAttachment,
                            url = fullUrl
                        )
                    )
                }
            }

            // 2. Fallback: 若表格沒有解析到公告，改掃描卡片 / 列表節點 (修正原 ?: 死碼 bug)
            if (list.isEmpty()) {
                val cardNodes = doc?.select(".fs-list-node, .list-group-item, .bulletin-item, .news-item").orEmpty()
                for (node in cardNodes) {
                    val titleEl = node.selectFirst("a, .title") ?: continue
                    val title = titleEl.text().trim()
                    if (title.isBlank()) continue

                    val rawHref = titleEl.attr("href").trim()
                    val fullUrl = normalizeUrl(rawHref)
                    val rowCourseName = node.selectFirst(".course, .course-name")?.text()?.trim().orEmpty()
                    val resolvedCourseName = defaultCourseName.ifBlank {
                        rowCourseName.ifBlank { inferredCourseName }
                    }
                    val resolvedCourseId = defaultCourseId.ifBlank {
                        if (resolvedCourseName.isNotBlank()) "c_${resolvedCourseName.hashCode()}" else "c_general"
                    }
                    val author = node.selectFirst(".author, .col-name")?.text()?.trim().orEmpty()
                    val date = node.selectFirst(".date, .col-date")?.text()?.trim().orEmpty()
                    val summary = node.selectFirst(".summary, .content")?.text()?.trim().orEmpty()
                    val hasAttachment = node.selectFirst(".attachment, i.fa-paperclip, span.fa-paperclip, img[src*=attach]") != null
                    val isUnread = node.hasClass("unread") || node.selectFirst(".new, .badge-danger") != null
                    val rawId = extractAnnouncementId(node, titleEl, rawHref, title, resolvedCourseId)
                    val uniqueId = buildUniqueId(resolvedCourseId, rawId)

                    list.add(
                        Announcement(
                            id = uniqueId,
                            courseId = resolvedCourseId,
                            courseName = resolvedCourseName,
                            title = title,
                            date = date,
                            author = author,
                            contentSummary = summary.ifBlank { "點擊以查閱本則公告完整詳情與附件內容。" },
                            isUnread = isUnread,
                            hasAttachment = hasAttachment,
                            url = fullUrl
                        )
                    )
                }
            }
        } finally {
            doc = null
        }

        return list.distinctBy { it.id }
    }

    private fun extractAnnouncementId(
        container: Element,
        titleEl: Element,
        href: String,
        title: String,
        courseId: String
    ): String {
        container.attr("data-id").trim().takeIf { it.isNotBlank() && it != courseId }?.let { return it }
        container.id().trim().takeIf { it.isNotBlank() && it != courseId }?.let { return it }
        titleEl.attr("data-id").trim().takeIf { it.isNotBlank() && it != courseId }?.let { return it }

        REGEX_QUERY_ID.find(href)?.groupValues?.get(1)?.let { return it }
        REGEX_BULLETIN_PATH_ID.find(href)?.groupValues?.get(1)?.takeIf { it != courseId }?.let { return it }
        REGEX_DOC_ID.find(href)?.groupValues?.get(1)?.let { return it }

        return "ann_${(title + href).hashCode()}"
    }

    private fun buildUniqueId(courseId: String, rawId: String): String {
        return if (courseId.isNotBlank() && !rawId.startsWith("${courseId}_")) {
            "${courseId}_$rawId"
        } else {
            rawId
        }
    }

    private fun normalizeUrl(rawHref: String): String {
        if (rawHref.isBlank() || rawHref == "#" || rawHref.startsWith("javascript:", ignoreCase = true)) return ""
        return when {
            rawHref.startsWith("http://") || rawHref.startsWith("https://") -> rawHref
            rawHref.startsWith("/") -> "${NttuHttpClient.BASE_URL}$rawHref"
            else -> "${NttuHttpClient.BASE_URL}/$rawHref"
        }
    }
}
