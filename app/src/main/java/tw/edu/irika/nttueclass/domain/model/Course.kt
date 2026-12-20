package tw.edu.irika.nttueclass.domain.model

import androidx.compose.runtime.Immutable
import tw.edu.irika.nttueclass.domain.util.ClassroomHelper

@Immutable
data class Course(
    val id: String,
    val code: String,
    val name: String,
    val instructor: String,
    val classroom: String,
    val credits: Int,
    val semester: String,
    val unreadAnnouncementsCount: Int = 0,
    val pendingTasksCount: Int = 0,
    val isManual: Boolean = false
) {
    val classroomCode: String = ClassroomHelper.extractClassroomCode(classroom)
    val buildingCode: String = ClassroomHelper.extractBuildingCode(classroom)
}
