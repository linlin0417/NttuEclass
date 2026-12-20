package tw.edu.irika.nttueclass.data.remote.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import tw.edu.irika.nttueclass.domain.model.AcademicTermHelper
import tw.edu.irika.nttueclass.domain.model.Course

object CourseHtmlParser {

    private val HINT_TEACHER_REGEX = Regex("""(?:老師|教師|授課教師|授課老師|指導教授|指導老師|講師|教授)\s*[:：]\s*([^,，;；/\r\n]+)""")
    private val HINT_CODE_REGEX = Regex("""(?:代碼|課號)\s*[:：]\s*([^\s,，;；/\r\n]+)""")
    private val HINT_ROOM_REGEX = Regex("""(?:教室|地點|上課教室|上課地點)\s*[:：]\s*([^,，;；/\r\n]+)""")
    private val HINT_SEM_REGEX = Regex("""(?:期間|學期)\s*[:：]\s*([^,，;；/\r\n]+)""")
    private val CARD_TEACHER_REGEX = Regex("""(?:老師|教師|授課教師|授課老師|講師|教授|Instructor|Teacher)\s*[:：]\s*([^,，;；/\r\n]+)""")
    private val ROW_TEACHER_REGEX = Regex("""(?:老師|教師|授課教師|授課老師|講師|教授)\s*[:：]\s*([^,，;；/\r\n]+)""")
    private val CLEAN_TITLE_REGEX = Regex("""[*＊]""")
    private val COURSE_ID_PATH_REGEX = Regex("""/course/(?:info/)?(\d+)""")
    private val COURSE_ID_QUERY_REGEX = Regex("""[?&](?:id|csid)=(\d+)""")
    private val IGNORED_NAMES = setOf("課程名稱", "科目名稱", "學期課表", "課程代碼", "課程列表", "我的課程")

    /**
     * 解析本學期課程列表 (/dashboard, /course, /app/course/)
     * 若主卡片結構 (.fs-caption 等) 已成功解析出課程，則不執行泛型表格 fallback，避免 /dashboard 公告/作業表格污染課程清單
     */
    fun parse(html: String): List<Course> {
        if (html.isBlank()) return emptyList()

        val list = mutableListOf<Course>()
        var doc: Document? = Jsoup.parse(html)

        try {
            val currentSem = AcademicTermHelper.getCurrentSemesterCode()

            // 1. 主要卡片結構 (.fs-caption, .fs-card, .course-card, .course-item)
            val cardElements = doc?.select(".fs-caption, .fs-card, .course-card, .course-item")
            if (!cardElements.isNullOrEmpty()) {
                for (item in cardElements) {
                    val titleLink = item.selectFirst(".fs-label a, .course-title a, a[href*='/course/'], a[href*='course']")
                        ?: continue

                    val courseName = cleanCourseTitle(titleLink.text().trim())
                    if (courseName.isBlank() || isHeaderOrSystemName(courseName)) continue

                    val href = titleLink.attr("href").orEmpty()
                    val id = extractCourseId(href, courseName)

                    var instructor = ""
                    var code = ""
                    var classroom = ""
                    var semester = currentSem

                    val hintChildren = item.select(".fs-hint > *")
                    val hintElements = if (hintChildren.isNotEmpty()) hintChildren else item.select(".fs-hint")
                    for (hint in hintElements) {
                        val text = hint.text().trim()
                        if (text.isBlank()) continue

                        if (instructor.isBlank()) {
                            HINT_TEACHER_REGEX.find(text)?.let { instructor = it.groupValues[1].trim() }
                        }
                        if (code.isBlank()) {
                            HINT_CODE_REGEX.find(text)?.let { code = it.groupValues[1].trim() }
                        }
                        if (classroom.isBlank()) {
                            HINT_ROOM_REGEX.find(text)?.let { classroom = it.groupValues[1].trim() }
                        }
                        HINT_SEM_REGEX.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }?.let {
                            semester = it
                        }
                    }

                    if (instructor.isBlank()) {
                        val teacherMatch = CARD_TEACHER_REGEX.find(item.text())
                        if (teacherMatch != null) {
                            instructor = teacherMatch.groupValues[1].trim()
                        } else {
                            val directTeacher = item.selectFirst(".teacher, .instructor")?.text()?.trim()
                            if (!directTeacher.isNullOrBlank()) instructor = directTeacher
                        }
                    }

                    if (code.isBlank()) {
                        code = item.selectFirst(".course-code")?.text()?.trim().orEmpty()
                    }
                    if (classroom.isBlank()) {
                        classroom = item.selectFirst(".classroom, .room")?.text()?.trim().orEmpty()
                    }

                    list.add(
                        Course(
                            id = id,
                            code = code,
                            name = courseName,
                            instructor = instructor,
                            classroom = classroom,
                            credits = 0,
                            semester = semester
                        )
                    )
                }
            }

            // 2. 僅在主卡片結構未取得任何課程時，才執行表格 fallback
            if (list.isEmpty()) {
                val explicitTableRows = doc?.select("table.course-list tr:has(td)")
                val tableRows = if (!explicitTableRows.isNullOrEmpty()) {
                    explicitTableRows
                } else {
                    doc?.select("table.table tr:has(td), table tr:has(td)")
                }

                if (!tableRows.isNullOrEmpty()) {
                    for (row in tableRows) {
                        val titleLink = row.selectFirst("a[href*='/course/'], a[href*='course'], a[href*='csid']")
                        // Avoid scraping arbitrary non-course tables when no course link exists
                        if (titleLink == null && explicitTableRows.isNullOrEmpty()) continue

                        val rawName = titleLink?.text() ?: row.selectFirst("td:nth-child(2)")?.text().orEmpty()
                        val courseName = cleanCourseTitle(rawName)
                        if (courseName.isBlank() || isHeaderOrSystemName(courseName)) continue

                        val href = titleLink?.attr("href").orEmpty()
                        val id = extractCourseId(href, courseName)

                        var instructor = row.selectFirst(".teacher, .instructor")?.text()?.trim().orEmpty()
                        if (instructor.isBlank()) {
                            val teacherMatch = ROW_TEACHER_REGEX.find(row.text())
                            if (teacherMatch != null) {
                                instructor = teacherMatch.groupValues[1].trim()
                            } else {
                                val tds = row.select("td")
                                if (tds.size >= 3) {
                                    for (i in 2 until tds.size) {
                                        val t = tds[i].text().trim()
                                        if (t.isNotBlank() && t.length in 2..8 && !t.any { it.isDigit() } && !t.contains("必修") && !t.contains("選修")) {
                                            instructor = t
                                            break
                                        }
                                    }
                                }
                            }
                        }

                        val code = row.selectFirst(".course-code, td:nth-child(1)")?.text()?.trim().orEmpty()
                        val classroom = row.selectFirst(".classroom, .room")?.text()?.trim().orEmpty()
                        val creditsText = row.selectFirst(".credits, td:nth-child(5)")?.text()?.trim().orEmpty()
                        val credits = creditsText.filter { it.isDigit() }.toIntOrNull() ?: 0

                        list.add(
                            Course(
                                id = id,
                                code = code,
                                name = courseName,
                                instructor = instructor,
                                classroom = classroom,
                                credits = credits,
                                semester = currentSem
                            )
                        )
                    }
                }
            }
        } finally {
            doc = null
        }

        val grouped = list.groupBy { it.id.ifBlank { it.name } }
        return grouped.values.map { courses ->
            courses.reduce { acc, next ->
                acc.copy(
                    code = acc.code.ifBlank { next.code },
                    instructor = acc.instructor.ifBlank { next.instructor },
                    classroom = acc.classroom.ifBlank { next.classroom },
                    credits = if (acc.credits > 0) acc.credits else next.credits
                )
            }
        }
    }

    private fun extractCourseId(href: String, courseName: String): String {
        COURSE_ID_PATH_REGEX.find(href)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let { return it }
        COURSE_ID_QUERY_REGEX.find(href)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let { return it }
        return "c_${courseName.hashCode()}"
    }

    private fun cleanCourseTitle(raw: String): String {
        return raw.replace(CLEAN_TITLE_REGEX, "").trim()
    }

    private fun isHeaderOrSystemName(name: String): Boolean {
        return name in IGNORED_NAMES
    }
}
