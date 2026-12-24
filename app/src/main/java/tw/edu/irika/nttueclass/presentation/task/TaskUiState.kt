package tw.edu.irika.nttueclass.presentation.task

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import tw.edu.irika.nttueclass.domain.model.Attachment
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.TaskItem

@Immutable
sealed interface TaskUiState {
    data object Loading : TaskUiState

    @Immutable
    data class Success(
        val allTasks: ImmutableList<TaskItem> = persistentListOf(),
        val filteredTasks: ImmutableList<TaskItem> = persistentListOf(),
        val selectedCategory: Int = 0, // 0: 作業, 1: 測驗, 2: 考試, 3: 問卷
        val selectedFilter: Int = 0,
        val ignoredFilterIndex: Int = 5,
        val categoryTabs: ImmutableList<String> = persistentListOf(),
        val filterOptions: ImmutableList<String> = persistentListOf(),
        val isCurrentCategoryEmpty: Boolean = true,
        val categoryName: String = "作業",
        val courses: ImmutableList<Course> = persistentListOf(),
        val selectedTaskForDetail: TaskItem? = null,
        val selectedTaskAttachments: ImmutableList<Attachment> = persistentListOf(),
        val isLoadingTaskDetail: Boolean = false,
        val isSyncing: Boolean = false,
        val showExamDialog: Boolean = false,
        val editingExam: TaskItem? = null
    ) : TaskUiState

    @Immutable
    data class Error(val message: String, val canRetry: Boolean = true) : TaskUiState
}
