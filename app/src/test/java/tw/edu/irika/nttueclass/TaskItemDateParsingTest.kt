package tw.edu.irika.nttueclass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tw.edu.irika.nttueclass.domain.model.TaskItem
import java.time.LocalDate

class TaskItemDateParsingTest {

    private val fixedToday = LocalDate.of(2026, 12, 21)

    @Test
    fun parsesStandardDateTimeFormats() {
        assertEquals(
            LocalDate.of(2026, 12, 25),
            TaskItem.parseDueDate("2026/12/25 23:59", defaultYear = 2026, today = fixedToday)
        )
        assertEquals(
            LocalDate.of(2026, 1, 5),
            TaskItem.parseDueDate("2026-1-5 9:5", defaultYear = 2026, today = fixedToday)
        )
        assertEquals(
            LocalDate.of(2026, 12, 31),
            TaskItem.parseDueDate("2026-12-31 23:59:59", defaultYear = 2026, today = fixedToday)
        )
    }

    @Test
    fun parsesDateOnlyAndYearlessFormats() {
        assertEquals(
            LocalDate.of(2026, 12, 28),
            TaskItem.parseDueDate("2026-12-28", defaultYear = 2026, today = fixedToday)
        )
        assertEquals(
            LocalDate.of(2026, 6, 19),
            TaskItem.parseDueDate("06-19 23:59", defaultYear = 2026, today = fixedToday)
        )
        assertEquals(
            LocalDate.of(2026, 6, 20),
            TaskItem.parseDueDate("06/20", defaultYear = 2026, today = fixedToday)
        )
    }

    @Test
    fun parsesRelativeChineseKeywordsAndInvalidReturnsNull() {
        assertEquals(
            fixedToday,
            TaskItem.parseDueDate("今天 23:59", defaultYear = 2026, today = fixedToday)
        )
        assertEquals(
            fixedToday.plusDays(1),
            TaskItem.parseDueDate("明天", defaultYear = 2026, today = fixedToday)
        )
        assertNull(TaskItem.parseDueDate("", defaultYear = 2026, today = fixedToday))
        assertNull(TaskItem.parseDueDate("無期限", defaultYear = 2026, today = fixedToday))
    }

    @Test
    fun parsesQuizTimeRangeFormats() {
        val fullRange = TaskItem.parseDateRange("04-20 09:00 ~ 04-20 10:30", defaultYear = 2026)
        assertEquals("2026-04-20 10:30", fullRange.primaryDueDateTime)
        assertEquals("09:00", fullRange.startTime)
        assertEquals("10:30", fullRange.endTime)
        assertEquals(
            LocalDate.of(2026, 4, 20),
            TaskItem.parseDueDate("04-20 09:00 ~ 04-20 10:30", defaultYear = 2026, today = fixedToday)
        )

        val sameDayRange = TaskItem.parseDateRange("2026/04/20 09:00 ~ 10:30", defaultYear = 2026)
        assertEquals("2026/04/20 10:30", sameDayRange.primaryDueDateTime)
        assertEquals("09:00", sameDayRange.startTime)
        assertEquals("10:30", sameDayRange.endTime)

        val chineseSepRange = TaskItem.parseDateRange("04-21 13:10 至 04-21 15:00", defaultYear = 2026)
        assertEquals("2026-04-21 15:00", chineseSepRange.primaryDueDateTime)
        assertEquals("13:10", chineseSepRange.startTime)
        assertEquals("15:00", chineseSepRange.endTime)
    }

    @Test
    fun encodesAndDecodesReminderOffsets() {
        val encoded = TaskItem.encodeReminderOffsets(listOf(60, 4320, 1440, 60, -10))
        assertEquals("4320,1440,60", encoded)
        assertEquals(listOf(4320, 1440, 60), TaskItem.decodeReminderOffsets("4320, 1440, bad, 60, 0"))
        assertEquals(emptyList<Int>(), TaskItem.decodeReminderOffsets(""))
    }
}
