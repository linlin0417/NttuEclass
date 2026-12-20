package tw.edu.irika.nttueclass.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tw.edu.irika.nttueclass.domain.model.TimetableSlot

class ClassReminderPlannerTest {

    private fun slot(day: Int, period: Int, courseName: String) = TimetableSlot(
        dayOfWeek = day,
        periodNumber = period,
        courseId = courseName,
        courseName = courseName,
        classroom = "C101",
        instructor = "王老師"
    )

    @Test
    fun consecutiveSameCourseKeepsOnlyFirstWhenEnabled() {
        val slots = listOf(
            slot(1, 3, "資料結構"),
            slot(1, 1, "資料結構"),
            slot(1, 2, "資料結構"),
            slot(1, 4, "演算法")
        )

        val selected = ClassReminderPlanner.selectSlotsForReminder(slots, consecutiveFirstOnly = true)

        assertEquals(2, selected.size)
        assertEquals(1, selected[0].periodNumber)
        assertEquals("資料結構", selected[0].courseName)
        assertEquals(4, selected[1].periodNumber)
        assertEquals("演算法", selected[1].courseName)
    }

    @Test
    fun consecutiveSameCourseKeepsAllWhenDisabled() {
        val slots = listOf(
            slot(1, 1, "資料結構"),
            slot(1, 2, "資料結構"),
            slot(1, 3, "資料結構")
        )

        val selected = ClassReminderPlanner.selectSlotsForReminder(slots, consecutiveFirstOnly = false)

        assertEquals(listOf(1, 2, 3), selected.map { it.periodNumber })
    }

    @Test
    fun differentCoursesAdjacentAndDifferentDaysAreKept() {
        val slots = listOf(
            slot(1, 1, "微積分"),
            slot(1, 2, "線性代數"),
            slot(2, 1, "微積分"),
            slot(2, 3, "微積分"), // 有空堂間隔，不屬連堂
            slot(3, 2, "   ") // 空白名稱應過濾
        )

        val selected = ClassReminderPlanner.selectSlotsForReminder(slots, consecutiveFirstOnly = true)

        assertEquals(4, selected.size)
        assertEquals(
            listOf(1 to 1, 1 to 2, 2 to 1, 2 to 3),
            selected.map { it.dayOfWeek to it.periodNumber }
        )
    }

    @Test
    fun findTriggeredTaskMilestoneSelectsMostUrgentIncludingFinalHour() {
        val milestones = setOf(72, 24, 3, 1)

        assertNull(ClassReminderPlanner.findTriggeredTaskMilestone(80, false, milestones))
        assertEquals(72, ClassReminderPlanner.findTriggeredTaskMilestone(72, false, milestones))
        assertEquals(72, ClassReminderPlanner.findTriggeredTaskMilestone(25, false, milestones))
        assertEquals(24, ClassReminderPlanner.findTriggeredTaskMilestone(24, false, milestones))
        assertEquals(24, ClassReminderPlanner.findTriggeredTaskMilestone(5, false, milestones))
        assertEquals(3, ClassReminderPlanner.findTriggeredTaskMilestone(3, false, milestones))
        assertEquals(3, ClassReminderPlanner.findTriggeredTaskMilestone(2, false, milestones))
        assertEquals(1, ClassReminderPlanner.findTriggeredTaskMilestone(1, false, milestones))
        assertEquals(1, ClassReminderPlanner.findTriggeredTaskMilestone(0, false, milestones))
        assertNull(ClassReminderPlanner.findTriggeredTaskMilestone(-1, false, milestones))
    }

    @Test
    fun findTriggeredTaskMilestoneRespectsSubmittedAndSubsetMilestones() {
        assertNull(ClassReminderPlanner.findTriggeredTaskMilestone(0, isSubmitted = true, setOf(72, 24, 3, 1)))
        assertNull(ClassReminderPlanner.findTriggeredTaskMilestone(2, isSubmitted = false, emptySet()))
        assertEquals(3, ClassReminderPlanner.findTriggeredTaskMilestone(0, isSubmitted = false, setOf(72, 24, 3)))
    }

    @Test
    fun dedupKeysFollowContractFormat() {
        assertEquals("auth_reauth", ClassReminderPlanner.AUTH_REAUTH_KEY)
        assertEquals("ann_12345", ClassReminderPlanner.announcementKey("12345"))
        assertEquals("task_hw9_24h", ClassReminderPlanner.taskKey("hw9", 24))
    }
}
