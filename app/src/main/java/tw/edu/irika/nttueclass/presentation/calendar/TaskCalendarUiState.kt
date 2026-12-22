package tw.edu.irika.nttueclass.presentation.calendar

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import tw.edu.irika.nttueclass.domain.model.Attachment
import tw.edu.irika.nttueclass.domain.model.TaskItem
import java.time.LocalDate
import java.time.YearMonth

enum class CalendarDotSeverity {
    OVERDUE,
    URGENT,
    PENDING,
    COMPLETED
}

@Immutable
sealed interface TaskCalendarUiState {
    data object Loading : TaskCalendarUiState

    @Immutable
    data class Success(
        val displayedMonth: YearMonth,
        val selectedDate: LocalDate,
        val today: LocalDate,
        val selectedTypeFilter: Int = 0, // 0: 全部, 1: 作業, 2: 測驗, 3: 問卷
        val typeFilterOptions: ImmutableList<String> = persistentListOf(),
        val dayMarkers: ImmutableMap<LocalDate, ImmutableList<CalendarDotSeverity>> = persistentMapOf(),
        val selectedDateTasks: ImmutableList<TaskItem> = persistentListOf(),
        val undatedTasks: ImmutableList<TaskItem> = persistentListOf(),
        val isUndatedExpanded: Boolean = false,
        val monthTaskCount: Int = 0,
        val selectedTaskForDetail: TaskItem? = null,
        val selectedTaskAttachments: ImmutableList<Attachment> = persistentListOf(),
        val isLoadingTaskDetail: Boolean = false
    ) : TaskCalendarUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : TaskCalendarUiState
}
