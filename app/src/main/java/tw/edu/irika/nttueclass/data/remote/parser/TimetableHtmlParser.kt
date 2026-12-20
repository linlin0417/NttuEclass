package tw.edu.irika.nttueclass.data.remote.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import tw.edu.irika.nttueclass.domain.model.StandardPeriods
import tw.edu.irika.nttueclass.domain.model.TimetableSlot

object TimetableHtmlParser {

    // 預編譯 Regex 與對應表常數：避免在解析迴圈中反覆建立物件
    private val REGEX_EXPLICIT_DIGIT_PERIOD = Regex("""(?:第|節次)\s*(\d{1,2})|(\d{1,2})\s*節""")
    private val REGEX_BARE_DIGIT_PERIOD = Regex("""(?<![:\d])(\d{1,2})(?![:\d])""")
    private val REGEX_COURSE_ID = Regex("""/course/(?:info/)?(\d+)""")
    private val REGEX_QUERY_ID = Regex("""[?&]id=(\d+)""")
    private val REGEX_TEACHER_LABEL = Regex("""^(?:老師|教師|教授|授課教師|授課老師|指導教授|指導老師|講師)\s*[:：]?\s*(.+)|(?:老師|教師|教授|授課教師|授課老師|指導教授|指導老師|講師)\s*[:：]\s*([^,，;；/\r\n]+)""")
    private val REGEX_ROOM_LABEL = Regex("""^(?:教室|地點|上課教室|上課地點)\s*[:：]?\s*(.+)|(?:教室|地點|上課教室|上課地點)\s*[:：]\s*([^,，;；/\r\n]+)""")
    private val REGEX_FULL_TEXT_TEACHER = Regex("""(?:老師|教師|教授|授課教師|授課老師|指導教授|講師)\s*[:：]\s*([^\s/()（）\[\]]+)""")
    private val REGEX_SEPARATOR = Regex("""[/／,，·・]""")
    private val REGEX_SLASH = Regex("""[/／·・]""")
    private val REGEX_CLASSROOM_PATTERN = Regex("""(?i)\b[A-Z]{1,4}[-_]?\d{2,4}(?:-[A-Z0-9]+)?\b""")
    private val REGEX_CLEAN_INSTRUCTOR_PREFIX = Regex("""^(?:老師|教師|授課教師|授課老師|指導教授|指導教師|講師)[:：]?\s*""")
    private val REGEX_CLEAN_BRACKETS = Regex("""[()（）\[\]【】]""")
    private val REGEX_CLEAN_CLASSROOM_PREFIX = Regex("""^(?:教室|地點|上課教室|上課地點)[:：]?\s*""")
    private val REGEX_HINT_TRAILING = Regex("""^[\s/／,，·・-]+|[\s/／,，·・-]+$""")
    private val REGEX_SPACES = Regex("""\s+""")

    // Multi-char Chinese numerals MUST be checked BEFORE single-char numerals
    private val MULTI_CHAR_CHINESE_PERIODS: List<Pair<String, Int>> = listOf(
        "十四" to 14,
        "十三" to 13,
        "十二" to 12,
        "十一" to 11,
        "十" to 10
    )

    private val SINGLE_CHAR_CHINESE_PERIODS: List<Pair<Char, Int>> = listOf(
        '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )

    private fun buildLetterRegex(letter: String): Regex =
        Regex("""(?i)(?:第|節次)\s*$letter|$letter\s*節|\b$letter\b""")

    private val LETTER_REGEXES: List<Pair<Regex, Int>> = listOf(
        buildLetterRegex("A") to 10,
        buildLetterRegex("B") to 11,
        buildLetterRegex("C") to 12,
        buildLetterRegex("D") to 13,
        buildLetterRegex("E") to 14
    )

    /**
     * 解析臺東大學網路學園 3.0 個人課表 HTML (/dashboard/myTimeTable, /schedule)
     * 支援桌機版與行動版 DOM 結構，以及首欄為 <th> 或 <td> 之列結構
     */
    fun parse(html: String): List<TimetableSlot> {
        if (html.isBlank()) return emptyList()

        val result = mutableListOf<TimetableSlot>()
        var doc: Document? = Jsoup.parse(html)

        try {
            val table = doc?.selectFirst("table#myTimeTable")
                ?: doc?.selectFirst("table.custom")
                ?: doc?.selectFirst("table.schedule")
                ?: doc?.selectFirst("table.table-hover")
                ?: doc?.selectFirst("table.table-bordered")
                ?: doc?.selectFirst("table")

            if (table != null) {
                // 1. 動態建立欄位索引 (0-based within row cells) 與星期幾 (1:週一 ~ 7:週日) 的對應
                val headerCells = table.select("thead tr th, tr.fs-th th, tr:first-child th")
                val dayColumnMap = mutableMapOf<Int, Int>()
                for ((idx, th) in headerCells.withIndex()) {
                    val day = parseDayOfWeek(th.text().trim())
                    if (day != null) {
                        dayColumnMap[idx] = day
                    }
                }

                // 2. 遍歷每一列 (row)
                val rows = table.select("tbody tr, tr:has(td)")
                for (row in rows) {
                    if (row.hasClass("fs-th") || row.parent()?.tagName() == "thead" || row.select("td").isEmpty()) continue

                    // 取得該列所有直接欄位 (保留 <th> 與 <td> 之原始順序，避免 Monday 被錯誤 drop)
                    val rowCells = row.select("> th, > td")
                    if (rowCells.size < 2) continue

                    val periodHeader = row.selectFirst("> th, > td.col-time, > td.period, > td:first-child") ?: continue
                    val periodText = periodHeader.text().trim()
                    val periodNumber = parsePeriodNumber(periodText) ?: continue

                    // 若首欄是 <th> 或在 rowCells[0] 的 <td>，統一跳過第 0 欄取得所有星期欄位
                    val startColIdx = if (rowCells.first() == periodHeader) 1 else 0
                    val dayCells = if (periodHeader.tagName().equals("th", ignoreCase = true)) {
                        val headerIndex = rowCells.indexOf(periodHeader)
                        rowCells.filterIndexed { index, el -> index != headerIndex && el.tagName().equals("td", ignoreCase = true) }
                    } else {
                        rowCells.drop(startColIdx).filter { it.tagName().equals("td", ignoreCase = true) }
                    }

                    for ((idx, cell) in dayCells.withIndex()) {
                        val colIndex = idx + 1
                        val dayOfWeek = dayColumnMap[colIndex] ?: colIndex
                        if (dayOfWeek !in 1..7) continue

                        val cellText = cell.text().trim()
                        if (cellText.isBlank() || cellText == "無排課" || cellText == "-") continue

                        val titleLink = cell.selectFirst(".my-time-table-cell-title a, a[href*='/course/'], a[href*='course']")
                        val courseName = titleLink?.attr("title")?.ifBlank { titleLink.text() }
                            ?: cell.selectFirst(".my-time-table-cell-title, .course-name, b, strong")?.text()?.trim()
                            ?: cellText.lines().firstOrNull()?.trim()
                            ?: cellText

                        if (courseName.isBlank() || courseName == "-") continue

                        val href = titleLink?.attr("href").orEmpty()
                        val courseId = extractCourseId(href, courseName)
                        val (classroom, instructor) = extractClassroomAndInstructor(cell, cellText)

                        result.add(
                            TimetableSlot(
                                dayOfWeek = dayOfWeek,
                                periodNumber = periodNumber,
                                courseId = courseId,
                                courseName = courseName.trim(),
                                classroom = classroom.trim(),
                                instructor = instructor.trim()
                            )
                        )
                    }
                }
            }
        } finally {
            doc = null
        }

        return result
    }

    private fun extractCourseId(href: String, courseName: String): String {
        REGEX_COURSE_ID.find(href)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let { return it }
        REGEX_QUERY_ID.find(href)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let { return it }
        return "c_${courseName.hashCode()}"
    }

    private fun parseDayOfWeek(text: String): Int? {
        return when {
            text.contains("一") || text.contains("Mon", ignoreCase = true) -> 1
            text.contains("二") || text.contains("Tue", ignoreCase = true) -> 2
            text.contains("三") || text.contains("Wed", ignoreCase = true) -> 3
            text.contains("四") || text.contains("Thu", ignoreCase = true) -> 4
            text.contains("五") || text.contains("Fri", ignoreCase = true) -> 5
            text.contains("六") || text.contains("Sat", ignoreCase = true) -> 6
            text.contains("日") || text.contains("天") || text.contains("Sun", ignoreCase = true) -> 7
            else -> null
        }
    }

    fun parsePeriodNumber(text: String): Int? {
        if (text.contains("備註")) return null

        // 1. 多字元中文數字優先 (十一 ~ 十四, 十)
        for ((token, num) in MULTI_CHAR_CHINESE_PERIODS) {
            if (text.contains(token)) return num
        }

        // 2. 明確標示之阿拉伯數字節次 (第 11 節, 節次 11, 11 節)
        val explicitDigitMatch = REGEX_EXPLICIT_DIGIT_PERIOD.find(text)
        if (explicitDigitMatch != null) {
            val d = (explicitDigitMatch.groups[1] ?: explicitDigitMatch.groups[2])?.value?.toIntOrNull()
            if (d != null && d in 1..14) return d
        }

        // 3. 單字元中文數字 (一 ~ 九) — 必須在裸數字之前，避免 "第一節 08:10" 誤抓 08
        for ((ch, num) in SINGLE_CHAR_CHINESE_PERIODS) {
            if (text.contains(ch)) return num
        }

        // 4. 英文字母節次（夜間 A ~ E）
        for ((regex, num) in LETTER_REGEXES) {
            if (regex.containsMatchIn(text)) return num
        }

        // 5. 透過開始時間精確比對 StandardPeriods
        for (period in StandardPeriods.allPeriods) {
            if (text.contains(period.startTime)) return period.periodNumber
        }

        // 6. 裸阿拉伯數字 (排除時間格式 HH:mm)
        val bareDigitMatch = REGEX_BARE_DIGIT_PERIOD.find(text)
        if (bareDigitMatch != null) {
            val d = bareDigitMatch.groups[1]?.value?.toIntOrNull()
            if (d != null && d in 1..14) return d
        }

        return null
    }

    private fun extractClassroomAndInstructor(cell: Element, cellText: String): Pair<String, String> {
        var classroom = cell.selectFirst(".classroom, .room, span.location")?.text()?.trim().orEmpty()
        var instructor = cell.selectFirst(".instructor, .teacher, .prof, [class*='teacher'], [class*='instructor']")?.text()?.trim().orEmpty()

        if (classroom.isNotBlank() && instructor.isNotBlank()) {
            return Pair(classroom, instructor)
        }

        val hintElements = cell.select(".fs-hint")
        for (hint in hintElements) {
            val hintText = hint.text().trim()
            if (hintText.isBlank()) continue

            val segments = if (REGEX_SEPARATOR.containsMatchIn(hintText)) {
                hintText.split(REGEX_SEPARATOR).map { it.trim() }
            } else {
                listOf(hintText)
            }

            for (seg in segments) {
                val teacherMatch = REGEX_TEACHER_LABEL.find(seg)
                if (teacherMatch != null && instructor.isBlank()) {
                    val rawTeacher = (teacherMatch.groups[1] ?: teacherMatch.groups[2])?.value?.trim().orEmpty()
                    if (rawTeacher.isNotBlank()) instructor = cleanInstructor(rawTeacher)
                } else if (isLikelyInstructor(seg) && instructor.isBlank()) {
                    instructor = cleanInstructor(seg)
                }

                val roomMatch = REGEX_ROOM_LABEL.find(seg)
                if (roomMatch != null && classroom.isBlank()) {
                    val rawRoom = (roomMatch.groups[1] ?: roomMatch.groups[2])?.value?.trim().orEmpty()
                    if (rawRoom.isNotBlank()) classroom = cleanClassroom(rawRoom)
                } else if (isLikelyClassroom(seg) && classroom.isBlank()) {
                    classroom = cleanClassroom(seg)
                }

                if (classroom.isBlank() || instructor.isBlank()) {
                    val spaceTokens = seg.split(REGEX_SPACES).filter { it.isNotBlank() }
                    if (spaceTokens.size >= 2) {
                        val lastToken = spaceTokens.last()
                        if (isLikelyInstructor(lastToken) && instructor.isBlank()) {
                            val remaining = spaceTokens.dropLast(1).joinToString(" ")
                            if (isLikelyClassroom(remaining) && classroom.isBlank()) {
                                classroom = cleanClassroom(remaining)
                                instructor = cleanInstructor(lastToken)
                            }
                        }
                    }
                }
            }
        }

        if (instructor.isBlank()) {
            val teacherMatch = REGEX_FULL_TEXT_TEACHER.find(cellText)
            if (teacherMatch != null) {
                instructor = teacherMatch.groupValues[1].trim()
            }
        }

        val lines = cellText.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.size > 1) {
            for (i in 1 until lines.size) {
                val line = lines[i]
                if (line == "-") continue

                if (REGEX_SLASH.containsMatchIn(line)) {
                    val parts = line.split(REGEX_SLASH).map { it.trim() }
                    for (part in parts) {
                        if (isLikelyClassroom(part) && classroom.isBlank()) {
                            classroom = cleanClassroom(part)
                        } else if (isLikelyInstructor(part) && instructor.isBlank()) {
                            instructor = cleanInstructor(part)
                        }
                    }
                    continue
                }

                if (isLikelyClassroom(line)) {
                    if (classroom.isBlank()) classroom = cleanClassroom(line)
                } else if (isLikelyInstructor(line)) {
                    if (instructor.isBlank()) instructor = cleanInstructor(line)
                }
            }
        }

        if (classroom.isBlank()) {
            val hintText = cell.selectFirst(".fs-hint")?.text()?.trim().orEmpty()
            if (hintText.isNotBlank()) {
                var cleanHint = hintText
                if (instructor.isNotBlank()) {
                    val teacherRemoveRegex = Regex("""(?:老師|教師|教授|授課教師|師)?\s*[:：]?\s*""" + Regex.escape(instructor))
                    cleanHint = cleanHint.replace(teacherRemoveRegex, "")
                        .replace(REGEX_HINT_TRAILING, "")
                        .trim()
                }
                if (cleanHint.isNotBlank()) {
                    classroom = cleanClassroom(cleanHint)
                }
            }
        }

        return Pair(classroom.trim(), instructor.trim())
    }

    private fun isLikelyClassroom(text: String): Boolean {
        return text.contains("教室") || text.contains("樓") || text.contains("館") ||
            text.contains("堂") || text.contains("室") || text.contains("Lab", ignoreCase = true) ||
            REGEX_CLASSROOM_PATTERN.containsMatchIn(text)
    }

    private fun isLikelyInstructor(text: String): Boolean {
        val cleaned = cleanInstructor(text)
        return cleaned.length in 2..8 && !cleaned.any { it.isDigit() } &&
            !isLikelyClassroom(text) && !cleaned.contains("必修") && !cleaned.contains("選修")
    }

    private fun cleanInstructor(text: String): String {
        return text.replace(REGEX_CLEAN_INSTRUCTOR_PREFIX, "")
            .replace(REGEX_CLEAN_BRACKETS, "")
            .trim()
    }

    private fun cleanClassroom(text: String): String {
        return text.replace(REGEX_CLEAN_CLASSROOM_PREFIX, "")
            .replace(REGEX_CLEAN_BRACKETS, "")
            .trim()
    }
}
