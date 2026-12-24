package tw.edu.irika.nttueclass.presentation.calendar

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import tw.edu.irika.nttueclass.domain.model.Attachment
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.TaskItem
import java.time.LocalDate
import java.time.YearMonth

enum class CalendarViewMode {
    MONTH,
    TIMELINE
}

enum class CalendarEventTypeMarker {
    EXAM,
    QUIZ,
    ASSIGNMENT,
    COMPLETED
}

@Immutable
data class CalendarGridCell(
    val epochDay: Long,
    val dayOfMonth: Int,
    val isToday: Boolean,
    val hasActiveExam: Boolean,
    val dotMask: Int
) {
    companion object {
        const val DOT_EXAM = 1 shl 0
        const val DOT_QUIZ = 1 shl 1
        const val DOT_ASSIGNMENT = 1 shl 2
        const val DOT_COMPLETED = 1 shl 3
    }
}

@Immutable
data class CalendarDayMarkerInfo(
    val dots: ImmutableList<CalendarEventTypeMarker> = persistentListOf(),
    val hasActiveExam: Boolean = false
)

@Immutable
data class TimelineDateGroup(
    val date: LocalDate,
    val relativeLabel: String,
    val tasks: ImmutableList<TaskItem> = persistentListOf()
)

@Immutable
sealed interface TaskCalendarUiState {
    data object Loading : TaskCalendarUiState

    @Immutable
    data class Success(
        val displayedMonth: YearMonth,
        val selectedDate: LocalDate,
        val today: LocalDate,
        val selectedEpochDay: Long = 0L,
        val viewMode: CalendarViewMode = CalendarViewMode.MONTH,
        val selectedTypeFilter: Int = 0, // 0: 全部, 1: 作業, 2: 測驗, 3: 考試
        val typeFilterOptions: ImmutableList<String> = persistentListOf(),
        val dayMarkers: ImmutableMap<LocalDate, CalendarDayMarkerInfo> = persistentMapOf(),
        val monthCells: ImmutableList<CalendarGridCell> = persistentListOf(),
        val taskCountdownLabels: ImmutableMap<String, String> = persistentMapOf(),
        val selectedDateTasks: ImmutableList<TaskItem> = persistentListOf(),
        val timelineGroups: ImmutableList<TimelineDateGroup> = persistentListOf(),
        val pastTimelineTasks: ImmutableList<TaskItem> = persistentListOf(),
        val isPastTimelineExpanded: Boolean = false,
        val undatedTasks: ImmutableList<TaskItem> = persistentListOf(),
        val isUndatedExpanded: Boolean = false,
        val monthTaskCount: Int = 0,
        val courses: ImmutableList<Course> = persistentListOf(),
        val selectedTaskForDetail: TaskItem? = null,
        val selectedTaskAttachments: ImmutableList<Attachment> = persistentListOf(),
        val isLoadingTaskDetail: Boolean = false,
        val showExamDialog: Boolean = false,
        val editingExam: TaskItem? = null
    ) : TaskCalendarUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : TaskCalendarUiState
}
