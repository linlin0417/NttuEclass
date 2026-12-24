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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.repository.SessionExpiredException
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.domain.repository.ICourseRepository
import tw.edu.irika.nttueclass.domain.repository.ITaskRepository
import java.io.IOException
import javax.inject.Inject

sealed interface TaskEvent {
    data class ShowMessage(val message: String) : TaskEvent
    data class TaskIgnoredChanged(val task: TaskItem, val ignored: Boolean) : TaskEvent
    data class ExamDeleted(val exam: TaskItem) : TaskEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TaskViewModel private constructor(
    private val taskRepository: ITaskRepository,
    private val dispatchers: DispatcherProvider,
    private val courseRepository: ICourseRepository?
) : ViewModel() {

    @Inject
    constructor(
        taskRepository: ITaskRepository,
        courseRepository: ICourseRepository,
        dispatchers: DispatcherProvider
    ) : this(
        taskRepository,
        dispatchers,
        courseRepository
    )

    internal constructor(
        taskRepository: ITaskRepository,
        dispatchers: DispatcherProvider
    ) : this(
        taskRepository,
        dispatchers,
        null
    )

    private val _selectedCategory = MutableStateFlow(0)
    private val _selectedFilter = MutableStateFlow(0)
    private val _selectedTaskForDetail = MutableStateFlow<TaskItem?>(null)
    private val _isLoadingTaskDetail = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)
    private val _showExamDialog = MutableStateFlow(false)
    private val _editingExam = MutableStateFlow<TaskItem?>(null)
    private val _retryTrigger = MutableStateFlow(0)

    private val _events = Channel<TaskEvent>(Channel.BUFFERED)
    val events: Flow<TaskEvent> = _events.receiveAsFlow()

    private data class TaskControls(
        val selectedCategory: Int,
        val selectedFilter: Int,
        val selectedTaskForDetail: TaskItem?,
        val isLoadingTaskDetail: Boolean,
        val isSyncing: Boolean,
        val showExamDialog: Boolean,
        val editingExam: TaskItem?
    )

    private val baseControlsFlow = combine(
        _selectedCategory,
        _selectedFilter,
        _selectedTaskForDetail,
        _isLoadingTaskDetail,
        _isSyncing
    ) { category, filter, detailTask, isLoadingDetail, isSyncing ->
        BaseControls(category, filter, detailTask, isLoadingDetail, isSyncing)
    }

    private val examControlsFlow = combine(_showExamDialog, _editingExam) { show, editing ->
        show to editing
    }

    private val controlsFlow = combine(baseControlsFlow, examControlsFlow) { base, exam ->
        TaskControls(
            selectedCategory = base.selectedCategory,
            selectedFilter = base.selectedFilter,
            selectedTaskForDetail = base.selectedTaskForDetail,
            isLoadingTaskDetail = base.isLoadingTaskDetail,
            isSyncing = base.isSyncing,
            showExamDialog = exam.first,
            editingExam = exam.second
        )
    }

    private val coursesFlow: Flow<List<Course>> =
        courseRepository?.getCoursesStream() ?: flowOf(emptyList())

    val uiState: StateFlow<TaskUiState> = _retryTrigger
        .flatMapLatest {
            combine(
                taskRepository.getTasksStream(),
                coursesFlow,
                controlsFlow
            ) { tasks, courses, controls ->
                val activeAssignments = ArrayList<TaskItem>()
                val activeQuizzes = ArrayList<TaskItem>()
                val activeExams = ArrayList<TaskItem>()
                val activeSurveys = ArrayList<TaskItem>()
                val ignoredAssignments = ArrayList<TaskItem>()
                val ignoredQuizzes = ArrayList<TaskItem>()
                val ignoredExams = ArrayList<TaskItem>()
                val ignoredSurveys = ArrayList<TaskItem>()

                for (task in tasks) {
                    if (task.isIgnored) {
                        when (task.type) {
                            TaskType.ASSIGNMENT -> ignoredAssignments.add(task)
                            TaskType.QUIZ -> ignoredQuizzes.add(task)
                            TaskType.EXAM -> ignoredExams.add(task)
                            TaskType.QUESTIONNAIRE -> ignoredSurveys.add(task)
                        }
                    } else {
                        when (task.type) {
                            TaskType.ASSIGNMENT -> activeAssignments.add(task)
                            TaskType.QUIZ -> activeQuizzes.add(task)
                            TaskType.EXAM -> activeExams.add(task)
                            TaskType.QUESTIONNAIRE -> activeSurveys.add(task)
                        }
                    }
                }

                val categoryTabs = listOf(
                    "作業 (${activeAssignments.size})",
                    "測驗 (${activeQuizzes.size})",
                    "考試 (${activeExams.size})",
                    "問卷 (${activeSurveys.size})"
                ).toImmutableList()

                val isExamTab = controls.selectedCategory == 2
                val activeCurrentCategory = when (controls.selectedCategory) {
                    0 -> activeAssignments
                    1 -> activeQuizzes
                    2 -> activeExams
                    3 -> activeSurveys
                    else -> activeAssignments
                }
                val ignoredCurrentCategory = when (controls.selectedCategory) {
                    0 -> ignoredAssignments
                    1 -> ignoredQuizzes
                    2 -> ignoredExams
                    3 -> ignoredSurveys
                    else -> ignoredAssignments
                }

                val filteredTasks = ArrayList<TaskItem>()
                val filterOptions: List<String>
                val ignoredFilterIndex: Int

                if (isExamTab) {
                    ignoredFilterIndex = 3
                    var upcomingCount = 0
                    var pastCount = 0
                    for (exam in activeCurrentCategory) {
                        if (exam.isPastExam) pastCount++ else upcomingCount++
                        val matches = when (controls.selectedFilter) {
                            1 -> !exam.isPastExam
                            2 -> exam.isPastExam
                            3 -> false
                            else -> true
                        }
                        if (matches) filteredTasks.add(exam)
                    }
                    if (controls.selectedFilter == 3) {
                        filteredTasks.addAll(ignoredCurrentCategory)
                    }
                    filterOptions = listOf(
                        "全部 (${activeCurrentCategory.size})",
                        "即將考試 ($upcomingCount)",
                        "已結束 ($pastCount)",
                        "已忽略 (${ignoredCurrentCategory.size})"
                    )
                } else {
                    ignoredFilterIndex = 5
                    var pendingCount = 0
                    var urgentCount = 0
                    var overdueCount = 0
                    var completedCount = 0
                    for (task in activeCurrentCategory) {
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
                            5 -> false
                            else -> true
                        }
                        if (matchesFilter) {
                            filteredTasks.add(task)
                        }
                    }
                    if (controls.selectedFilter == 5) {
                        filteredTasks.addAll(ignoredCurrentCategory)
                    }
                    filterOptions = listOf(
                        "全部 (${activeCurrentCategory.size})",
                        "待繳交 ($pendingCount)",
                        "即將截止 ($urgentCount)",
                        "已逾期 ($overdueCount)",
                        "已完成 ($completedCount)",
                        "已忽略 (${ignoredCurrentCategory.size})"
                    )
                }

                val categoryName = when (controls.selectedCategory) {
                    0 -> "作業"
                    1 -> "測驗"
                    2 -> "考試"
                    3 -> "問卷"
                    else -> "項目"
                }

                TaskUiState.Success(
                    allTasks = tasks.toImmutableList(),
                    filteredTasks = filteredTasks.toImmutableList(),
                    selectedCategory = controls.selectedCategory,
                    selectedFilter = controls.selectedFilter,
                    ignoredFilterIndex = ignoredFilterIndex,
                    categoryTabs = categoryTabs,
                    filterOptions = filterOptions.toImmutableList(),
                    isCurrentCategoryEmpty = activeCurrentCategory.isEmpty() && ignoredCurrentCategory.isEmpty(),
                    categoryName = categoryName,
                    courses = courses.sortedBy { it.name }.toImmutableList(),
                    selectedTaskForDetail = controls.selectedTaskForDetail,
                    selectedTaskAttachments = (controls.selectedTaskForDetail?.attachments ?: emptyList()).toImmutableList(),
                    isLoadingTaskDetail = controls.isLoadingTaskDetail,
                    isSyncing = controls.isSyncing,
                    showExamDialog = controls.showExamDialog,
                    editingExam = controls.editingExam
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
        _selectedCategory.value = category.coerceIn(0, 3)
        _selectedFilter.value = 0
    }

    fun onFilterSelect(filter: Int) {
        val maxFilter = if (_selectedCategory.value == 2) 3 else 5
        _selectedFilter.value = filter.coerceIn(0, maxFilter)
    }

    fun openAddExamDialog() {
        _editingExam.value = null
        _showExamDialog.value = true
    }

    fun openEditExamDialog(exam: TaskItem) {
        _selectedTaskForDetail.value = null
        _isLoadingTaskDetail.value = false
        _editingExam.value = exam
        _showExamDialog.value = true
    }

    fun dismissExamDialog() {
        _showExamDialog.value = false
        _editingExam.value = null
    }

    fun saveManualExam(exam: TaskItem) {
        viewModelScope.launch {
            try {
                taskRepository.upsertManualExam(exam)
                _showExamDialog.value = false
                _editingExam.value = null
                _events.send(TaskEvent.ShowMessage(if (exam.id.isBlank()) "已新增考試「${exam.title}」" else "已更新考試「${exam.title}」"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskEvent.ShowMessage(e.message ?: "儲存考試失敗"))
            }
        }
    }

    fun deleteManualExam(exam: TaskItem) {
        viewModelScope.launch {
            try {
                taskRepository.deleteManualExam(exam.id)
                _showExamDialog.value = false
                _editingExam.value = null
                if (_selectedTaskForDetail.value?.id == exam.id) {
                    _selectedTaskForDetail.value = null
                }
                _events.send(TaskEvent.ExamDeleted(exam))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskEvent.ShowMessage(e.message ?: "刪除考試失敗"))
            }
        }
    }

    fun restoreExam(exam: TaskItem) {
        viewModelScope.launch {
            try {
                taskRepository.upsertManualExam(exam)
                _events.send(TaskEvent.ShowMessage("已復原考試「${exam.title}」"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskEvent.ShowMessage(e.message ?: "復原考試失敗"))
            }
        }
    }

    fun setTaskIgnored(task: TaskItem, ignored: Boolean) {
        viewModelScope.launch {
            try {
                taskRepository.setTaskIgnored(task.id, ignored)
                if (_selectedTaskForDetail.value?.id == task.id) {
                    _selectedTaskForDetail.value = _selectedTaskForDetail.value?.copy(isIgnored = ignored)
                }
                _events.send(TaskEvent.TaskIgnoredChanged(task, ignored))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskEvent.ShowMessage(e.message ?: "更新失敗"))
            }
        }
    }

    fun selectTaskForDetail(task: TaskItem?) {
        _selectedTaskForDetail.value = task
        if (task == null) {
            _isLoadingTaskDetail.value = false
        }
    }

    fun openTaskDetail(task: TaskItem) {
        _selectedTaskForDetail.value = task
        if (task.isManual) {
            _isLoadingTaskDetail.value = false
            return
        }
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

    private data class BaseControls(
        val selectedCategory: Int,
        val selectedFilter: Int,
        val selectedTaskForDetail: TaskItem?,
        val isLoadingTaskDetail: Boolean,
        val isSyncing: Boolean
    )
}
