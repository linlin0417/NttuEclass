package tw.edu.irika.nttueclass.data.remote.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskType

object TaskHtmlParser {

    private val REGEX_QUERY_ID = Regex("""[?&](?:id|hwId|examId|qid|surveyId)=(\d+)""", RegexOption.IGNORE_CASE)
    private val REGEX_PATH_ID = Regex("""/(?:homework|exam|questionnaire|survey|quiz|doc)(?:/[^/?#]+)?/(\d+)""", RegexOption.IGNORE_CASE)

    /**
     * 解析課程內或全域作業、測驗、問卷清單頁面
     * 修正：
     * - th 表頭欄位索引嚴格限縮於當前候選 <table>
     * - 若某版面表格未產出任何任務，不會提早中斷而會繼續嘗試其他表格與卡片 fallback
     * - 建立無碰撞複合 ID: "${courseId}_${type.name}_${rawId}"
     */
    fun parse(
        html: String,
        defaultCourseId: String = "",
        defaultCourseName: String = "",
        defaultType: TaskType = TaskType.ASSIGNMENT
    ): List<TaskItem> {
        if (html.isBlank()) return emptyList()

        val doc = Jsoup.parse(html)
        val list = mutableListOf<TaskItem>()
        val breadcrumb = doc.selectFirst(".breadcrumb, .fs-breadcrumb, .navigation")?.text().orEmpty()
        var inferredCourseName = defaultCourseName
        if (inferredCourseName.isBlank() && breadcrumb.contains("/")) {
            inferredCourseName = breadcrumb.substringBefore("/").trim()
        }

        // 1. 逐表掃描（每個表格使用其專屬的 th 索引）
        val tables = doc.select("table.table, table.custom, table")
        for (table in tables) {
            val tableRows = table.select("tbody tr:has(td), tr:has(td)")
            if (tableRows.isEmpty()) continue

            var titleCol = -1
            var dueDateCol = -1
            var fallbackTimeCol = -1
            var openDateCol = -1
            var submitCol = -1
            var scoreCol = -1
            var courseCol = -1

            // Strictly scope <th> lookup to THIS table
            val headerCells = table.select("thead tr th, tr.fs-th th, tr:first-child th")
            headerCells.forEachIndexed { index, th ->
                val headerText = th.text().trim()
                when {
                    headerText.contains("名稱") || headerText.contains("標題") || headerText.contains("題目") -> titleCol = index
                    headerText.contains("期限") || headerText.contains("截止") || headerText.contains("結束") -> dueDateCol = index
                    headerText.contains("作答時間") || headerText.contains("測驗時間") || headerText.contains("考試時間") || headerText.contains("時間") -> {
                        if (fallbackTimeCol == -1 && !headerText.contains("開放") && !headerText.contains("開始")) {
                            fallbackTimeCol = index
                        }
                    }
                    headerText.contains("開放") || headerText.contains("開始") -> {
                        if (openDateCol == -1) openDateCol = index
                    }
                    headerText.contains("繳交") || headerText.contains("狀態") || headerText.contains("是否") -> submitCol = index
                    headerText.contains("成績") || headerText.contains("分數") || headerText.contains("評分") -> scoreCol = index
                    headerText.contains("課程") -> courseCol = index
                }
            }
            if (dueDateCol == -1 && fallbackTimeCol != -1) {
                dueDateCol = fallbackTimeCol
            }

            val parsedFromTable = mutableListOf<TaskItem>()
            for (row in tableRows) {
                if (row.hasClass("fs-th") || row.parent()?.tagName() == "thead") continue
                val tds = row.select("> td")
                if (tds.isEmpty()) continue

                val titleCell = if (titleCol in tds.indices) tds[titleCol] else row.selectFirst("td:has(a)") ?: tds.getOrNull(1)
                val titleEl = titleCell?.selectFirst("a, .title") ?: row.selectFirst("a, .title") ?: continue
                val title = titleEl.text().trim()
                if (title.isBlank()) continue

                val rawHref = titleEl.attr("href").trim()
                val fullUrl = normalizeUrl(rawHref)

                val rowCourseName = (if (courseCol in tds.indices) tds[courseCol].text().trim() else null)
                    ?: row.selectFirst(".course-name")?.text()?.trim().orEmpty()
                val finalCourseName = defaultCourseName.ifBlank { rowCourseName.ifBlank { inferredCourseName } }
                val finalCourseId = defaultCourseId.ifBlank {
                    if (finalCourseName.isNotBlank()) "c_${finalCourseName.hashCode()}" else "c_general"
                }

                val rawId = extractRawId(row, titleEl, rawHref, title, finalCourseId)
                val compositeId = "${finalCourseId}_${defaultType.name}_$rawId"

                val rawDueDatePrimary = (if (dueDateCol in tds.indices) tds[dueDateCol].text() else null)
                    ?.trim()
                    .orEmpty()
                val rawDueDate = rawDueDatePrimary
                    .ifBlank { (if (openDateCol in tds.indices) tds[openDateCol].text() else null)?.trim().orEmpty() }
                    .ifBlank { row.selectFirst(".due-date, .col-date")?.text()?.trim().orEmpty() }
                val parsedRange = TaskItem.parseDateRange(rawDueDate)
                val dueDate = parsedRange.primaryDueDateTime

                val submitCell = if (submitCol in tds.indices) tds[submitCol] else row.selectFirst(".status")
                val submitText = submitCell?.text()?.trim().orEmpty()
                val hasCheckIcon = submitCell?.selectFirst(".fa-check, .glyphicon-ok, img[src*='check'], .icon-check, svg, .text-success") != null
                val isSubmitted = hasCheckIcon ||
                    submitText.contains("\u2714") ||
                    submitText.contains("\u2713") ||
                    (submitText.contains("已") && !submitText.contains("未"))

                val scoreCell = if (scoreCol in tds.indices) tds[scoreCol] else row.selectFirst(".score")
                val rawScore = scoreCell?.text()?.trim().orEmpty()
                val score = rawScore.takeIf { it.isNotBlank() && it != "-" && it != "--" }

                val (remainingHours, status) = TaskItem.calculateRemainingHoursAndStatus(dueDate, isSubmitted)

                parsedFromTable.add(
                    TaskItem(
                        id = compositeId,
                        courseId = finalCourseId,
                        courseName = finalCourseName,
                        title = title,
                        type = defaultType,
                        dueDateTime = dueDate,
                        remainingHours = remainingHours,
                        status = status,
                        score = score,
                        isSubmitted = isSubmitted,
                        url = fullUrl,
                        startTime = parsedRange.startTime,
                        endTime = parsedRange.endTime
                    )
                )
            }

            if (parsedFromTable.isNotEmpty()) {
                list.addAll(parsedFromTable)
                return list.distinctBy { it.id }
            }
        }

        // 2. 表格未產出任何任務時，執行卡片 / 列表結構 fallback
        val cardRows = doc.select(".task-item, .homework-item, .exam-item, .fs-list-node, .item")
        for (card in cardRows) {
            val titleEl = card.selectFirst("a, .title") ?: continue
            val title = titleEl.text().trim()
            if (title.isBlank()) continue

            val rawHref = titleEl.attr("href").trim()
            val fullUrl = normalizeUrl(rawHref)

            val cardCourseName = defaultCourseName.ifBlank {
                card.selectFirst(".course-name")?.text()?.trim().orEmpty().ifBlank { inferredCourseName }
            }
            val cardCourseId = defaultCourseId.ifBlank {
                if (cardCourseName.isNotBlank()) "c_${cardCourseName.hashCode()}" else "c_general"
            }

            val rawId = extractRawId(card, titleEl, rawHref, title, cardCourseId)
            val compositeId = "${cardCourseId}_${defaultType.name}_$rawId"

            val rawDueDate = card.selectFirst(".due-date, .col-date")?.text()?.trim().orEmpty()
            val parsedRange = TaskItem.parseDateRange(rawDueDate)
            val dueDate = parsedRange.primaryDueDateTime
            val statusText = card.selectFirst(".status")?.text()?.trim().orEmpty()
            val isSubmitted = statusText.contains("已繳") || statusText.contains("完成") ||
                statusText.contains("\u2714") || statusText.contains("\u2713")

            val (remainingHours, status) = TaskItem.calculateRemainingHoursAndStatus(dueDate, isSubmitted)
            val score = card.selectFirst(".score")?.text()?.trim()?.takeIf { it.isNotBlank() && it != "-" }

            list.add(
                TaskItem(
                    id = compositeId,
                    courseId = cardCourseId,
                    courseName = cardCourseName,
                    title = title,
                    type = defaultType,
                    dueDateTime = dueDate,
                    remainingHours = remainingHours,
                    status = status,
                    score = score,
                    isSubmitted = isSubmitted,
                    url = fullUrl,
                    startTime = parsedRange.startTime,
                    endTime = parsedRange.endTime
                )
            )
        }

        return list.distinctBy { it.id }
    }

    private fun extractRawId(
        container: Element,
        titleEl: Element,
        rawHref: String,
        title: String,
        courseId: String
    ): String {
        container.attr("data-id").trim().takeIf { it.isNotBlank() && it != courseId }?.let { return it }
        container.id().trim().takeIf { it.isNotBlank() && it != courseId }?.let { return it }
        titleEl.attr("data-id").trim().takeIf { it.isNotBlank() && it != courseId }?.let { return it }
        REGEX_QUERY_ID.find(rawHref)?.groupValues?.get(1)?.let { return it }
        REGEX_PATH_ID.find(rawHref)?.groupValues?.get(1)?.takeIf { it != courseId }?.let { return it }
        return "t_${(title + rawHref).hashCode()}"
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
