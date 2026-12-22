package tw.edu.irika.nttueclass.presentation.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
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
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

sealed interface TaskCalendarEvent {
    data class ShowMessage(val message: String) : TaskCalendarEvent
    data class TaskIgnoredChanged(val task: TaskItem, val ignored: Boolean) : TaskCalendarEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TaskCalendarViewModel internal constructor(
    private val taskRepository: ITaskRepository,
    private val dispatchers: DispatcherProvider,
    private val todayProvider: () -> LocalDate
) : ViewModel() {

    @Inject
    constructor(
        taskRepository: ITaskRepository,
        dispatchers: DispatcherProvider
    ) : this(
        taskRepository = taskRepository,
        dispatchers = dispatchers,
        todayProvider = { LocalDate.now() }
    )

    private val initialToday = todayProvider()
    private val _displayedMonth = MutableStateFlow(YearMonth.from(initialToday))
    private val _selectedDate = MutableStateFlow(initialToday)
    private val _selectedTypeFilter = MutableStateFlow(0)
    private val _isUndatedExpanded = MutableStateFlow(false)
    private val _selectedTaskForDetail = MutableStateFlow<TaskItem?>(null)
    private val _isLoadingTaskDetail = MutableStateFlow(false)
    private val _retryTrigger = MutableStateFlow(0)

    private val _events = Channel<TaskCalendarEvent>(Channel.BUFFERED)
    val events: Flow<TaskCalendarEvent> = _events.receiveAsFlow()

    private data class CalendarControls(
        val displayedMonth: YearMonth,
        val selectedDate: LocalDate,
        val selectedTypeFilter: Int,
        val isUndatedExpanded: Boolean,
        val selectedTaskForDetail: TaskItem?,
        val isLoadingTaskDetail: Boolean
    )

    private val dateControlsFlow = combine(
        _displayedMonth,
        _selectedDate,
        _selectedTypeFilter
    ) { month, date, typeFilter -> Triple(month, date, typeFilter) }

    private val detailControlsFlow = combine(
        _isUndatedExpanded,
        _selectedTaskForDetail,
        _isLoadingTaskDetail
    ) { undatedExpanded, detailTask, loadingDetail ->
        Triple(undatedExpanded, detailTask, loadingDetail)
    }

    private val controlsFlow = combine(dateControlsFlow, detailControlsFlow) { d, s ->
        CalendarControls(
            displayedMonth = d.first,
            selectedDate = d.second,
            selectedTypeFilter = d.third,
            isUndatedExpanded = s.first,
            selectedTaskForDetail = s.second,
            isLoadingTaskDetail = s.third
        )
    }

    val uiState: StateFlow<TaskCalendarUiState> = _retryTrigger
        .flatMapLatest {
            combine(
                taskRepository.getTasksStream(),
                controlsFlow
            ) { allTasks, controls ->
                val today = todayProvider()
                val activeTasks = allTasks.filterNot { it.isIgnored }

                var assignmentCount = 0
                var quizCount = 0
                var surveyCount = 0
                for (task in activeTasks) {
                    when (task.type) {
                        TaskType.ASSIGNMENT -> assignmentCount++
                        TaskType.QUIZ, TaskType.EXAM -> quizCount++
                        TaskType.QUESTIONNAIRE -> surveyCount++
                    }
                }

                val typeFilterOptions = listOf(
                    "全部 (${activeTasks.size})",
                    "作業 ($assignmentCount)",
                    "測驗 ($quizCount)",
                    "問卷 ($surveyCount)"
                ).toImmutableList()

                val filteredTasks = when (controls.selectedTypeFilter) {
                    1 -> activeTasks.filter { it.type == TaskType.ASSIGNMENT }
                    2 -> activeTasks.filter { it.type == TaskType.QUIZ || it.type == TaskType.EXAM }
                    3 -> activeTasks.filter { it.type == TaskType.QUESTIONNAIRE }
                    else -> activeTasks
                }

                val tasksByDate = LinkedHashMap<LocalDate, MutableList<TaskItem>>()
                val undatedTasks = ArrayList<TaskItem>()

                for (task in filteredTasks) {
                    val dueDate = TaskItem.parseDueDate(
                        dueDateTimeStr = task.dueDateTime,
                        defaultYear = today.year,
                        today = today
                    )
                    if (dueDate == null) {
                        undatedTasks.add(task)
                    } else {
                        tasksByDate.getOrPut(dueDate) { ArrayList() }.add(task)
                    }
                }

                val dayMarkers = tasksByDate.mapValues { (_, list) ->
                    buildSeverityDots(list)
                }.toImmutableMap()

                var monthTaskCount = 0
                for ((date, list) in tasksByDate) {
                    if (YearMonth.from(date) == controls.displayedMonth) {
                        monthTaskCount += list.size
                    }
                }

                val selectedDateTasks = tasksByDate[controls.selectedDate]
                    .orEmpty()
                    .sortedWith(compareBy<TaskItem> { it.isSubmitted }.thenBy { it.dueDateTime })
                    .toImmutableList()

                val sortedUndated = undatedTasks
                    .sortedWith(compareBy<TaskItem> { it.isSubmitted }.thenBy { it.title })
                    .toImmutableList()

                TaskCalendarUiState.Success(
                    displayedMonth = controls.displayedMonth,
                    selectedDate = controls.selectedDate,
                    today = today,
                    selectedTypeFilter = controls.selectedTypeFilter,
                    typeFilterOptions = typeFilterOptions,
                    dayMarkers = dayMarkers,
                    selectedDateTasks = selectedDateTasks,
                    undatedTasks = sortedUndated,
                    isUndatedExpanded = controls.isUndatedExpanded,
                    monthTaskCount = monthTaskCount,
                    selectedTaskForDetail = controls.selectedTaskForDetail,
                    selectedTaskAttachments = (controls.selectedTaskForDetail?.attachments ?: emptyList()).toImmutableList(),
                    isLoadingTaskDetail = controls.isLoadingTaskDetail
                ) as TaskCalendarUiState
            }.catch { e ->
                emit(TaskCalendarUiState.Error(e.message ?: "無法載入繳交日曆"))
            }
        }
        .flowOn(dispatchers.default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = TaskCalendarUiState.Loading
        )

    private fun buildSeverityDots(tasks: List<TaskItem>): ImmutableList<CalendarDotSeverity> {
        var hasOverdue = false
        var hasUrgent = false
        var hasPending = false
        var hasCompleted = false
        for (task in tasks) {
            when {
                task.isSubmitted -> hasCompleted = true
                task.status == TaskStatus.OVERDUE -> hasOverdue = true
                task.status == TaskStatus.URGENT || task.status == TaskStatus.WARNING -> hasUrgent = true
                else -> hasPending = true
            }
        }
        return buildList(4) {
            if (hasOverdue) add(CalendarDotSeverity.OVERDUE)
            if (hasUrgent) add(CalendarDotSeverity.URGENT)
            if (hasPending) add(CalendarDotSeverity.PENDING)
            if (hasCompleted) add(CalendarDotSeverity.COMPLETED)
        }.toImmutableList()
    }

    fun retry() {
        _retryTrigger.update { it + 1 }
    }

    fun previousMonth() {
        _displayedMonth.update { it.minusMonths(1) }
    }

    fun nextMonth() {
        _displayedMonth.update { it.plusMonths(1) }
    }

    fun selectDate(date: LocalDate) {
        _selectedDate.value = date
        val targetMonth = YearMonth.from(date)
        if (_displayedMonth.value != targetMonth) {
            _displayedMonth.value = targetMonth
        }
    }

    fun jumpToToday() {
        val today = todayProvider()
        _selectedDate.value = today
        _displayedMonth.value = YearMonth.from(today)
    }

    fun onTypeFilterSelect(index: Int) {
        _selectedTypeFilter.value = index.coerceIn(0, 3)
    }

    fun toggleUndatedExpanded() {
        _isUndatedExpanded.update { !it }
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
                        _events.send(TaskCalendarEvent.ShowMessage(e.message ?: "登入已逾期，請重新登入"))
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

    fun setTaskIgnored(task: TaskItem, ignored: Boolean) {
        viewModelScope.launch {
            try {
                taskRepository.setTaskIgnored(task.id, ignored)
                if (_selectedTaskForDetail.value?.id == task.id) {
                    _selectedTaskForDetail.value = if (ignored) null else _selectedTaskForDetail.value?.copy(isIgnored = false)
                }
                _events.send(TaskCalendarEvent.TaskIgnoredChanged(task, ignored))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskCalendarEvent.ShowMessage(e.message ?: "更新失敗"))
            }
        }
    }
}
