package tw.edu.irika.nttueclass.domain.model

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class TaskType {
    ASSIGNMENT,    // 作業
    QUIZ,          // 測驗
    EXAM,          // 考試
    QUESTIONNAIRE  // 問卷
}

enum class TaskStatus {
    PENDING,    // 待繳交
    URGENT,     // 小於 24 小時截止
    WARNING,    // 小於 3 天截止
    OVERDUE,    // 已逾期 (超過截止時間且未繳交)
    COMPLETED   // 已繳交 / 已評分
}

@Immutable
data class TaskItem(
    val id: String,
    val courseId: String,
    val courseName: String,
    val title: String,
    val type: TaskType,
    val dueDateTime: String,
    val remainingHours: Long,
    val status: TaskStatus,
    val score: String? = null,
    val isSubmitted: Boolean = false,
    val url: String = "",
    val content: String = "",
    val attachments: List<Attachment> = emptyList(),
    val isIgnored: Boolean = false,
    val isManual: Boolean = false,
    val startTime: String = "",
    val endTime: String = "",
    val location: String = "",
    val reminderOffsetsMinutes: List<Int> = emptyList()
) {
    val isExam: Boolean
        get() = type == TaskType.EXAM

    val isPastExam: Boolean
        get() = type == TaskType.EXAM && (status == TaskStatus.OVERDUE || isSubmitted)

    fun formatExamTimeDisplay(): String {
        val start = startTime.trim()
        val end = endTime.trim()
        return when {
            start.isNotBlank() && end.isNotBlank() -> "$start - $end"
            start.isNotBlank() -> start
            end.isNotBlank() -> end
            else -> ""
        }
    }

    data class ParsedDateRange(
        val primaryDueDateTime: String,
        val startTime: String = "",
        val endTime: String = ""
    )

    companion object {
        const val REMINDER_3_DAYS_MINUTES = 72 * 60
        const val REMINDER_1_DAY_MINUTES = 24 * 60
        const val REMINDER_1_HOUR_MINUTES = 60

        val DEFAULT_EXAM_REMINDER_OFFSETS = listOf(
            REMINDER_3_DAYS_MINUTES,
            REMINDER_1_DAY_MINUTES,
            REMINDER_1_HOUR_MINUTES
        )

        val SUPPORTED_EXAM_REMINDER_OFFSETS = listOf(
            7 * 24 * 60,
            REMINDER_3_DAYS_MINUTES,
            REMINDER_1_DAY_MINUTES,
            3 * 60,
            REMINDER_1_HOUR_MINUTES
        )

        fun encodeReminderOffsets(offsets: List<Int>): String {
            return offsets
                .filter { it > 0 }
                .distinct()
                .sortedDescending()
                .joinToString(",")
        }

        fun decodeReminderOffsets(csv: String): List<Int> {
            if (csv.isBlank()) return emptyList()
            return csv.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it > 0 }
                .distinct()
                .sortedDescending()
        }

        private val ZONE_ID: ZoneId by lazy { ZoneId.systemDefault() }

        private val FORMAT_DASH_DT_SEC = DateTimeFormatter.ofPattern("yyyy-M-d H:m:s")
        private val FORMAT_DASH_DT = DateTimeFormatter.ofPattern("yyyy-M-d H:m")
        private val FORMAT_SLASH_DT_SEC = DateTimeFormatter.ofPattern("yyyy/M/d H:m:s")
        private val FORMAT_SLASH_DT = DateTimeFormatter.ofPattern("yyyy/M/d H:m")

        private val DATE_WITH_TIME_FORMATTERS = listOf(
            FORMAT_DASH_DT_SEC,
            FORMAT_DASH_DT,
            FORMAT_SLASH_DT_SEC,
            FORMAT_SLASH_DT
        )

        private val FORMAT_DASH_DATE = DateTimeFormatter.ofPattern("yyyy-M-d")
        private val FORMAT_SLASH_DATE = DateTimeFormatter.ofPattern("yyyy/M/d")

        private val DATE_ONLY_FORMATTERS = listOf(
            FORMAT_DASH_DATE,
            FORMAT_SLASH_DATE
        )

        private fun parseNormalizedDateTimeFast(normalizedStr: String): LocalDateTime? {
            if (normalizedStr.length < 11 || !normalizedStr[0].isDigit()) return null
            val firstColon = normalizedStr.indexOf(':')
            if (firstColon == -1) return null
            val hasSeconds = normalizedStr.indexOf(':', firstColon + 1) != -1
            val usesSlash = normalizedStr.indexOf('/') != -1
            val preferred = when {
                usesSlash && hasSeconds -> FORMAT_SLASH_DT_SEC
                usesSlash -> FORMAT_SLASH_DT
                hasSeconds -> FORMAT_DASH_DT_SEC
                else -> FORMAT_DASH_DT
            }
            try {
                return LocalDateTime.parse(normalizedStr, preferred)
            } catch (_: Exception) {
            }
            for (formatter in DATE_WITH_TIME_FORMATTERS) {
                if (formatter === preferred) continue
                try {
                    return LocalDateTime.parse(normalizedStr, formatter)
                } catch (_: Exception) {
                }
            }
            return null
        }

        private fun parseNormalizedDateOnlyFast(normalizedStr: String): LocalDate? {
            if (normalizedStr.length < 8 || !normalizedStr[0].isDigit()) return null
            if (normalizedStr.indexOf(':') != -1) return null
            val preferred = if (normalizedStr.indexOf('/') != -1) FORMAT_SLASH_DATE else FORMAT_DASH_DATE
            try {
                return LocalDate.parse(normalizedStr, preferred)
            } catch (_: Exception) {
            }
            val fallback = if (preferred === FORMAT_SLASH_DATE) FORMAT_DASH_DATE else FORMAT_SLASH_DATE
            return try {
                LocalDate.parse(normalizedStr, fallback)
            } catch (_: Exception) {
                null
            }
        }

        private val DATE_NO_YEAR_REGEX = Regex("""^\d{1,2}[-/]\d{1,2}""")
        private val FOUR_DIGIT_YEAR_REGEX = Regex("""^\d{4}""")
        private val HOUR_REGEX = Regex("""(\d+)\s*(?:個)?小時""")
        private val DAY_REGEX = Regex("""(\d+)\s*天""")
        private val RANGE_SEPARATOR_REGEX = Regex("""\s*(?:~|～|至|\s-\s)\s*""")
        private val TIME_ONLY_REGEX = Regex("""^(\d{1,2}):(\d{2})(?::\d{2})?$""")
        private val EXTRACT_TIME_REGEX = Regex("""(?<!\d)(\d{1,2}):(\d{2})(?::\d{2})?(?!\d)""")
        private val DATE_PREFIX_REGEX = Regex("""^(\d{4}[-/]\d{1,2}[-/]\d{1,2}|\d{1,2}[-/]\d{1,2})""")

        private fun normalizeSingleDueDate(
            dueDateTimeStr: String,
            defaultYear: Int = LocalDate.now().year
        ): String {
            val trimmed = dueDateTimeStr.trim()
            if (trimmed.isBlank()) return ""
            return if (DATE_NO_YEAR_REGEX.containsMatchIn(trimmed) && !FOUR_DIGIT_YEAR_REGEX.containsMatchIn(trimmed)) {
                val separator = if (trimmed.contains("/")) "/" else "-"
                "$defaultYear$separator$trimmed"
            } else {
                trimmed
            }
        }

        private fun extractTimeHHmm(text: String): String {
            val match = EXTRACT_TIME_REGEX.find(text) ?: return ""
            val hour = match.groupValues[1].toIntOrNull() ?: return ""
            val minute = match.groupValues[2].toIntOrNull() ?: return ""
            if (hour !in 0..23 || minute !in 0..59) return ""
            return "%02d:%02d".format(hour, minute)
        }

        /**
         * 解析可能包含起訖區間的日期時間字串（如 "04-20 09:00 ~ 04-20 10:30"、"2026/04/20 09:00 ~ 10:30"）。
         */
        fun parseDateRange(
            raw: String,
            defaultYear: Int = LocalDate.now().year
        ): ParsedDateRange {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ParsedDateRange(primaryDueDateTime = "")

            val parts = trimmed.split(RANGE_SEPARATOR_REGEX, limit = 2)
            if (parts.size < 2) {
                return ParsedDateRange(primaryDueDateTime = normalizeSingleDueDate(trimmed, defaultYear))
            }

            val leftRaw = parts[0].trim()
            val rightRaw = parts[1].trim()
            if (leftRaw.isBlank() && rightRaw.isBlank()) {
                return ParsedDateRange(primaryDueDateTime = "")
            }
            if (rightRaw.isBlank()) {
                return ParsedDateRange(
                    primaryDueDateTime = normalizeSingleDueDate(leftRaw, defaultYear),
                    startTime = extractTimeHHmm(leftRaw)
                )
            }
            if (leftRaw.isBlank()) {
                return ParsedDateRange(
                    primaryDueDateTime = normalizeSingleDueDate(rightRaw, defaultYear),
                    endTime = extractTimeHHmm(rightRaw)
                )
            }

            val startTime = extractTimeHHmm(leftRaw)
            val endTime = extractTimeHHmm(rightRaw)
            val normalizedLeft = normalizeSingleDueDate(leftRaw, defaultYear)

            val resolvedRight = if (TIME_ONLY_REGEX.matches(rightRaw)) {
                val leftDatePrefix = DATE_PREFIX_REGEX.find(normalizedLeft)?.groupValues?.get(1)
                if (!leftDatePrefix.isNullOrBlank()) {
                    "$leftDatePrefix $rightRaw"
                } else {
                    rightRaw
                }
            } else {
                normalizeSingleDueDate(rightRaw, defaultYear)
            }

            return ParsedDateRange(
                primaryDueDateTime = resolvedRight,
                startTime = startTime,
                endTime = endTime
            )
        }

        /**
         * 將缺少西元年的 MM-dd HH:mm 格式標準化補齊年份 (如 06-19 23:59 -> 2026-06-19 23:59)
         * 若為區間字串則取結束時間作為主要期限。
         */
        fun normalizeDueDate(dueDateTimeStr: String, defaultYear: Int = LocalDate.now().year): String {
            val trimmed = dueDateTimeStr.trim()
            if (trimmed.isBlank()) return ""
            return if (RANGE_SEPARATOR_REGEX.containsMatchIn(trimmed)) {
                parseDateRange(trimmed, defaultYear).primaryDueDateTime
            } else {
                normalizeSingleDueDate(trimmed, defaultYear)
            }
        }

        /**
         * 解析截止時間字串為完整的 LocalDateTime。純日期時回傳當日 00:00；無法解析時回傳 null。
         */
        fun parseDueDateTime(
            dueDateTimeStr: String,
            defaultYear: Int = LocalDate.now().year
        ): LocalDateTime? {
            if (dueDateTimeStr.isBlank()) return null
            val normalizedStr = normalizeDueDate(dueDateTimeStr, defaultYear)
            if (normalizedStr.isBlank()) return null

            parseNormalizedDateTimeFast(normalizedStr)?.let { return it }
            parseNormalizedDateOnlyFast(normalizedStr)?.let { return it.atStartOfDay() }

            return null
        }

        /**
         * 解析截止時間字串為日期，供繳交日曆分組使用。無期限或無法解析時回傳 null。
         */
        fun parseDueDate(
            dueDateTimeStr: String,
            defaultYear: Int = LocalDate.now().year,
            today: LocalDate = LocalDate.now()
        ): LocalDate? {
            if (dueDateTimeStr.isBlank()) return null
            val parsedDateTime = parseDueDateTime(dueDateTimeStr, defaultYear)
            if (parsedDateTime != null) {
                return parsedDateTime.toLocalDate()
            }

            return when {
                dueDateTimeStr.contains("今天") -> today
                dueDateTimeStr.contains("明天") -> today.plusDays(1)
                else -> null
            }
        }

        /**
         * 統一依據截止時間與繳交狀態，計算剩餘小時數與即時狀態
         */
        fun calculateRemainingHoursAndStatus(
            dueDateTimeStr: String,
            isSubmitted: Boolean,
            nowMs: Long = System.currentTimeMillis()
        ): Pair<Long, TaskStatus> {
            if (isSubmitted) {
                return Pair(0L, TaskStatus.COMPLETED)
            }
            val zoneId = ZONE_ID
            val nowInstant = Instant.ofEpochMilli(nowMs)
            val nowZoned = nowInstant.atZone(zoneId)
            val currentYear = nowZoned.year
            val normalizedStr = normalizeDueDate(dueDateTimeStr, currentYear)
            if (normalizedStr.isBlank()) {
                return Pair(0L, TaskStatus.PENDING)
            }

            var targetTimeMs: Long? = null

            // 1. 先嘗試含時分的格式
            parseNormalizedDateTimeFast(normalizedStr)?.let { ldt ->
                targetTimeMs = ldt.atZone(zoneId).toInstant().toEpochMilli()
            }

            // 2. 若為純日期 (yyyy-MM-dd 或 yyyy/MM/dd)，截止時間預設為當日 23:59:59.999
            if (targetTimeMs == null) {
                parseNormalizedDateOnlyFast(normalizedStr)?.let { ld ->
                    val endOfDay = ld.atTime(23, 59, 59, 999_000_000)
                    targetTimeMs = endOfDay.atZone(zoneId).toInstant().toEpochMilli()
                }
            }

            // 3. 相對文字匹配 (如 "2小時", "3天")
            if (targetTimeMs == null) {
                val hourMatch = HOUR_REGEX.find(dueDateTimeStr)
                if (hourMatch != null) {
                    val hours = hourMatch.groupValues[1].toLongOrNull() ?: 0L
                    targetTimeMs = nowMs + hours * 3600 * 1000L
                } else {
                    val dayMatch = DAY_REGEX.find(dueDateTimeStr)
                    if (dayMatch != null) {
                        val days = dayMatch.groupValues[1].toLongOrNull() ?: 0L
                        targetTimeMs = nowMs + days * 24 * 3600 * 1000L
                    }
                }
            }

            if (targetTimeMs == null) {
                return if (dueDateTimeStr.contains("今天")) {
                    Pair(12L, TaskStatus.URGENT)
                } else {
                    Pair(0L, TaskStatus.PENDING)
                }
            }

            val diffMs = targetTimeMs - nowMs
            val remainingHours = diffMs / (1000 * 60 * 60)

            val status = when {
                diffMs < 0 -> TaskStatus.OVERDUE
                diffMs <= 24 * 3600 * 1000L || dueDateTimeStr.contains("今天") -> TaskStatus.URGENT
                diffMs <= 72 * 3600 * 1000L -> TaskStatus.WARNING
                else -> TaskStatus.PENDING
            }

            return Pair(remainingHours, status)
        }
    }
}
