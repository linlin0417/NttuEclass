package tw.edu.irika.nttueclass.presentation.course

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.Attachment
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import tw.edu.irika.nttueclass.domain.model.MaterialType
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TimetableSlot

@Immutable
data class TaskTypeCounts(
    val all: Int = 0,
    val assignment: Int = 0,
    val quiz: Int = 0,
    val exam: Int = 0,
    val questionnaire: Int = 0,
    val ignored: Int = 0
)

@Immutable
sealed interface CourseDetailUiState {
    data object Loading : CourseDetailUiState

    @Immutable
    data class Success(
        val course: Course,
        val materials: ImmutableList<CourseMaterial> = persistentListOf(),
        val filteredMaterials: ImmutableList<CourseMaterial> = persistentListOf(),
        val groupedMaterials: ImmutableMap<String, ImmutableList<CourseMaterial>> = persistentMapOf(),
        val downloadedCount: Int = 0,
        val courseAnnouncements: ImmutableList<Announcement> = persistentListOf(),
        val courseTasks: ImmutableList<TaskItem> = persistentListOf(),
        val filteredCourseTasks: ImmutableList<TaskItem> = persistentListOf(),
        val taskTypeFilter: Int = 0,
        val taskCounts: TaskTypeCounts = TaskTypeCounts(),
        val courseSlots: ImmutableList<TimetableSlot> = persistentListOf(),
        val selectedTab: Int = 0,
        val searchQuery: String = "",
        val selectedTypeFilter: MaterialType? = null,
        val showOnlyDownloaded: Boolean = false,
        val isSyncingMaterials: Boolean = false,
        val isSyncingTasks: Boolean = false,
        val isSyncingAnnouncements: Boolean = false,
        val showAddMaterialDialog: Boolean = false,
        val showExamDialog: Boolean = false,
        val editingExam: TaskItem? = null,
        val selectedAnnouncementForDetail: Announcement? = null,
        val selectedAnnouncementAttachments: ImmutableList<Attachment> = persistentListOf(),
        val isLoadingAnnouncementDetail: Boolean = false,
        val selectedTaskForDetail: TaskItem? = null,
        val selectedTaskAttachments: ImmutableList<Attachment> = persistentListOf(),
        val isLoadingTaskDetail: Boolean = false,
        val isManualCourse: Boolean = false,
        val buildingName: String = ""
    ) : CourseDetailUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : CourseDetailUiState
}
