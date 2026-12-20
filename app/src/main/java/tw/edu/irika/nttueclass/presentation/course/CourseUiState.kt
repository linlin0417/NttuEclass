package tw.edu.irika.nttueclass.presentation.course

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.Attachment
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TimetableSlot

@Immutable
sealed interface CourseUiState {
    data object Loading : CourseUiState

    @Immutable
    data class Success(
        val courses: ImmutableList<Course> = persistentListOf(),
        val filteredCourses: ImmutableList<Course> = persistentListOf(),
        val filteredCoursesCount: Int = 0,
        val announcements: ImmutableList<Announcement> = persistentListOf(),
        val filteredAnnouncements: ImmutableList<Announcement> = persistentListOf(),
        val filteredAnnouncementsCount: Int = 0,
        val tasks: ImmutableList<TaskItem> = persistentListOf(),
        val timetableSlots: ImmutableList<TimetableSlot> = persistentListOf(),
        val searchQuery: String = "",
        val selectedSemester: String = "全部",
        val availableSemesters: ImmutableList<String> = persistentListOf("全部"),
        val selectedTab: Int = 0,
        val showAddCourseDialog: Boolean = false,
        val selectedCourseForDetail: Course? = null,
        val selectedAnnouncementForDetail: Announcement? = null,
        val selectedAnnouncementAttachments: ImmutableList<Attachment> = persistentListOf(),
        val isLoadingAnnouncementDetail: Boolean = false,
        val isSyncing: Boolean = false
    ) : CourseUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : CourseUiState
}
