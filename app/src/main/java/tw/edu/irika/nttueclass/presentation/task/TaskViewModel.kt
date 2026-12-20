package tw.edu.irika.nttueclass.presentation.task

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.repository.SessionExpiredException
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.domain.repository.ITaskRepository
import java.io.IOException
import javax.inject.Inject

sealed interface TaskEvent {
    data class ShowMessage(val message: String) : TaskEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TaskViewModel @Inject constructor(
    private val taskRepository: ITaskRepository,
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow(0)
    private val _selectedFilter = MutableStateFlow(0)
    private val _selectedTaskForDetail = MutableStateFlow<TaskItem?>(null)
    private val _isLoadingTaskDetail = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)
    private val _retryTrigger = MutableStateFlow(0)

    private val _events = Channel<TaskEvent>(Channel.BUFFERED)
    val events: Flow<TaskEvent> = _events.receiveAsFlow()

    private data class TaskControls(
        val selectedCategory: Int,
        val selectedFilter: Int,
        val selectedTaskForDetail: TaskItem?,
        val isLoadingTaskDetail: Boolean,
        val isSyncing: Boolean
    )

    private val controlsFlow = combine(
        _selectedCategory,
        _selectedFilter,
        _selectedTaskForDetail,
        _isLoadingTaskDetail,
        _isSyncing
    ) { category, filter, detailTask, isLoadingDetail, isSyncing ->
        TaskControls(category, filter, detailTask, isLoadingDetail, isSyncing)
    }

    val uiState: StateFlow<TaskUiState> = _retryTrigger
        .flatMapLatest {
            combine(
                taskRepository.getTasksStream(),
                controlsFlow
            ) { tasks, controls ->
                val assignmentTasks = ArrayList<TaskItem>()
                val quizTasks = ArrayList<TaskItem>()
                val surveyTasks = ArrayList<TaskItem>()

                for (task in tasks) {
                    when (task.type) {
                        TaskType.ASSIGNMENT -> assignmentTasks.add(task)
                        TaskType.QUIZ, TaskType.EXAM -> quizTasks.add(task)
                        TaskType.QUESTIONNAIRE -> surveyTasks.add(task)
                    }
                }

                val categoryTabs = listOf(
                    "作業 (${assignmentTasks.size})",
                    "測驗 (${quizTasks.size})",
                    "問卷 (${surveyTasks.size})"
                ).toImmutableList()

                val currentCategoryTasks = when (controls.selectedCategory) {
                    0 -> assignmentTasks
                    1 -> quizTasks
                    2 -> surveyTasks
                    else -> assignmentTasks
                }

                var pendingCount = 0
                var urgentCount = 0
                var overdueCount = 0
                var completedCount = 0
                val filteredTasks = ArrayList<TaskItem>(currentCategoryTasks.size)

                for (task in currentCategoryTasks) {
                    val isPending = !task.isSubmitted && task.status != TaskStatus.OVERDUE
                    val isUrgent = !task.isSubmitted &&
                        (task.status == TaskStatus.URGENT || task.status == TaskStatus.WARNING)
                    val isOverdue = !task.isSubmitted && task.status == TaskStatus.OVERDUE
                    val isCompleted = task.isSubmitted

                    if (isPending) pendingCount++
                    if (isUrgent) urgentCount++
                    if (isOverdue) overdueCount++
                    if (isCompleted) completedCount++

                    val matchesFilter = when (controls.selectedFilter) {
                        1 -> isPending
                        2 -> isUrgent
                        3 -> isOverdue
                        4 -> isCompleted
                        else -> true
                    }
                    if (matchesFilter) {
                        filteredTasks.add(task)
                    }
                }

                val filterOptions = listOf(
                    "全部 (${currentCategoryTasks.size})",
                    "待繳交 ($pendingCount)",
                    "即將截止 ($urgentCount)",
                    "已逾期 ($overdueCount)",
                    "已完成 ($completedCount)"
                ).toImmutableList()

                val categoryName = when (controls.selectedCategory) {
                    0 -> "作業"
                    1 -> "測驗"
                    2 -> "問卷"
                    else -> "項目"
                }

                TaskUiState.Success(
                    allTasks = tasks.toImmutableList(),
                    filteredTasks = filteredTasks.toImmutableList(),
                    selectedCategory = controls.selectedCategory,
                    selectedFilter = controls.selectedFilter,
                    categoryTabs = categoryTabs,
                    filterOptions = filterOptions,
                    isCurrentCategoryEmpty = currentCategoryTasks.isEmpty(),
                    categoryName = categoryName,
                    selectedTaskForDetail = controls.selectedTaskForDetail,
                    selectedTaskAttachments = (controls.selectedTaskForDetail?.attachments ?: emptyList()).toImmutableList(),
                    isLoadingTaskDetail = controls.isLoadingTaskDetail,
                    isSyncing = controls.isSyncing
                ) as TaskUiState
            }.catch { e ->
                emit(TaskUiState.Error(e.message ?: "無法載入待辦任務"))
            }
        }
        .flowOn(dispatchers.default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = TaskUiState.Loading
        )

    fun retry() {
        _retryTrigger.update { it + 1 }
    }

    fun onCategorySelect(category: Int) {
        _selectedCategory.value = category.coerceIn(0, 2)
        _selectedFilter.value = 0
    }

    fun onFilterSelect(filter: Int) {
        _selectedFilter.value = filter.coerceIn(0, 4)
    }

    fun selectTaskForDetail(task: TaskItem?) {
        _selectedTaskForDetail.value = task
        if (task == null) {
            _isLoadingTaskDetail.value = false
        }
    }

    fun openTaskDetail(task: TaskItem) {
        _selectedTaskForDetail.value = task
        _isLoadingTaskDetail.value = true
        viewModelScope.launch {
            try {
                val res = taskRepository.fetchTaskDetail(task.id)
                res.onSuccess { detailed ->
                    if (_selectedTaskForDetail.value?.id == task.id) {
                        _selectedTaskForDetail.value = detailed
                    }
                }.onFailure { e ->
                    if (e is SessionExpiredException) {
                        _events.send(TaskEvent.ShowMessage(e.message ?: "登入已逾期，請重新登入"))
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                if (_selectedTaskForDetail.value?.id == task.id) {
                    _isLoadingTaskDetail.value = false
                }
            }
        }
    }

    fun syncTasks(onCompleted: ((Result<Unit>) -> Unit)? = null) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val ok = taskRepository.syncTasks()
                if (ok) {
                    onCompleted?.invoke(Result.success(Unit))
                } else {
                    val err = IOException("作業與測驗同步失敗，請檢查網路連線")
                    _events.send(TaskEvent.ShowMessage(err.message ?: "同步失敗"))
                    onCompleted?.invoke(Result.failure(err))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskEvent.ShowMessage(e.message ?: "同步失敗"))
                onCompleted?.invoke(Result.failure(e))
            } finally {
                _isSyncing.value = false
            }
        }
    }
}
