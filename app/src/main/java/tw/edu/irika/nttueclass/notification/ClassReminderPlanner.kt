package tw.edu.irika.nttueclass.notification

import tw.edu.irika.nttueclass.domain.model.TimetableSlot

object ClassReminderPlanner {

    const val AUTH_REAUTH_KEY = "auth_reauth"

    fun announcementKey(id: String): String = "ann_$id"

    fun taskKey(id: String, milestoneHours: Int): String = "task_${id}_${milestoneHours}h"

    /**
     * 篩選並排序需要建立課前提醒鬧鐘的節次。
     * - 過濾空白課程名稱與無效星期/節次。
     * - 依 dayOfWeek、periodNumber 升冪排序。
     * - 若 consecutiveFirstOnly 為 true，同一天連堂且相同課程名稱時僅保留第一節。
     */
    fun selectSlotsForReminder(
        slots: List<TimetableSlot>,
        consecutiveFirstOnly: Boolean
    ): List<TimetableSlot> {
        val groupedByDay = slots
            .filter { it.courseName.isNotBlank() && it.dayOfWeek in 1..7 && it.periodNumber in 1..14 }
            .groupBy { it.dayOfWeek }
            .toSortedMap()

        val result = mutableListOf<TimetableSlot>()
        for ((_, daySlots) in groupedByDay) {
            val sorted = daySlots.sortedBy { it.periodNumber }
            if (!consecutiveFirstOnly) {
                result.addAll(sorted)
                continue
            }

            var prev: TimetableSlot? = null
            for (curr in sorted) {
                val isConsecutiveSameCourse = prev != null &&
                    prev.periodNumber + 1 == curr.periodNumber &&
                    prev.courseName.trim() == curr.courseName.trim()
                if (!isConsecutiveSameCourse) {
                    result.add(curr)
                }
                prev = curr
            }
        }
        return result
    }

    /**
     * 找出當前剩餘小時數對應且最緊急（數值最小）的啟用提醒里程碑。
     * - 已繳交、已逾期 (remainingHours < 0)、無啟用里程碑時回傳 null。
     * - 涵蓋最後 1 小時 (remainingHours == 0，即 0–59 分鐘)。
     */
    fun findTriggeredTaskMilestone(
        remainingHours: Long,
        isSubmitted: Boolean,
        enabledMilestones: Set<Int>
    ): Int? {
        if (isSubmitted || remainingHours < 0L || enabledMilestones.isEmpty()) {
            return null
        }

        return enabledMilestones
            .filter { it > 0 && remainingHours in 0L..it.toLong() }
            .minOrNull()
    }
}
