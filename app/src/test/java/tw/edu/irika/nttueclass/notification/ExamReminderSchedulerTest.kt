package tw.edu.irika.nttueclass.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import java.time.LocalDateTime
import java.time.ZoneId

class ExamReminderSchedulerTest {

    private val zoneId = ZoneId.of("Asia/Taipei")

    @Test
    fun calculateTriggerMillisUsesExplicitStartTime() {
        val exam = TaskItem(
            id = "manual_exam_1",
            courseId = "101",
            courseName = "微積分",
            title = "期中考",
            type = TaskType.EXAM,
            dueDateTime = "2026-12-30",
            remainingHours = 0L,
            status = TaskStatus.PENDING,
            isManual = true,
            startTime = "13:30",
            endTime = "15:00"
        )

        val oneHourBefore = ExamReminderScheduler.calculateTriggerMillis(
            exam = exam,
            offsetMinutes = 60,
            zoneId = zoneId,
            defaultYear = 2026
        )
        assertNotNull(oneHourBefore)
        val expected = LocalDateTime.of(2026, 12, 30, 12, 30).atZone(zoneId).toInstant().toEpochMilli()
        assertEquals(expected, oneHourBefore)
    }

    @Test
    fun calculateTriggerMillisDefaultsToNineAmWhenNoTimeSpecified() {
        val exam = TaskItem(
            id = "manual_exam_2",
            courseId = "101",
            courseName = "線代",
            title = "期末考",
            type = TaskType.EXAM,
            dueDateTime = "2027-01-12",
            remainingHours = 0L,
            status = TaskStatus.PENDING,
            isManual = true
        )

        val oneDayBefore = ExamReminderScheduler.calculateTriggerMillis(
            exam = exam,
            offsetMinutes = 24 * 60,
            zoneId = zoneId,
            defaultYear = 2027
        )
        val expected = LocalDateTime.of(2027, 1, 11, 9, 0).atZone(zoneId).toInstant().toEpochMilli()
        assertEquals(expected, oneDayBefore)
    }

    @Test
    fun calculateTriggerMillisReturnsNullForInvalidDateOrNonPositiveOffset() {
        val undated = TaskItem(
            id = "manual_exam_3",
            courseId = "",
            courseName = "",
            title = "未定考試",
            type = TaskType.EXAM,
            dueDateTime = "",
            remainingHours = 0L,
            status = TaskStatus.PENDING,
            isManual = true
        )
        assertNull(ExamReminderScheduler.calculateTriggerMillis(undated, 60, zoneId))

        val dated = undated.copy(dueDateTime = "2027-01-12")
        assertNull(ExamReminderScheduler.calculateTriggerMillis(dated, 0, zoneId))
        assertNull(ExamReminderScheduler.calculateTriggerMillis(dated, -30, zoneId))
    }

    @Test
    fun getRequestCodeDiffersByOffset() {
        val code1h = ExamReminderScheduler.getRequestCode("exam_a", 60)
        val code1d = ExamReminderScheduler.getRequestCode("exam_a", 1440)
        assertNotEquals(code1h, code1d)
    }
}
