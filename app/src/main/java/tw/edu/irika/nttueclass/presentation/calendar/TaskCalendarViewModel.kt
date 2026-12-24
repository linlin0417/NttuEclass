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
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import javax.inject.Inject

sealed interface TaskCalendarEvent {
    data class ShowMessage(val message: String) : TaskCalendarEvent
    data class TaskIgnoredChanged(val task: TaskItem, val ignored: Boolean) : TaskCalendarEvent
    data class ExamDeleted(val exam: TaskItem) : TaskCalendarEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TaskCalendarViewModel internal constructor(
    private val taskRepository: ITaskRepository,
    private val courseRepository: ICourseRepository?,
    private val dispatchers: DispatcherProvider,
    private val todayProvider: () -> LocalDate
) : ViewModel() {

    @Inject
    constructor(
        taskRepository: ITaskRepository,
        courseRepository: ICourseRepository,
        dispatchers: DispatcherProvider
    ) : this(
        taskRepository = taskRepository,
        courseRepository = courseRepository,
        dispatchers = dispatchers,
        todayProvider = { LocalDate.now() }
    )

    internal constructor(
        taskRepository: ITaskRepository,
        dispatchers: DispatcherProvider,
        todayProvider: () -> LocalDate = { LocalDate.now() }
    ) : this(
        taskRepository = taskRepository,
        courseRepository = null,
        dispatchers = dispatchers,
        todayProvider = todayProvider
    )

    private val initialToday = todayProvider()
    private val _displayedMonth = MutableStateFlow(YearMonth.from(initialToday))
    private val _selectedDate = MutableStateFlow(initialToday)
    private val _viewMode = MutableStateFlow(CalendarViewMode.MONTH)
    private val _selectedTypeFilter = MutableStateFlow(0)
    private val _isUndatedExpanded = MutableStateFlow(false)
    private val _isPastTimelineExpanded = MutableStateFlow(false)
    private val _selectedTaskForDetail = MutableStateFlow<TaskItem?>(null)
    private val _isLoadingTaskDetail = MutableStateFlow(false)
    private val _showExamDialog = MutableStateFlow(false)
    private val _editingExam = MutableStateFlow<TaskItem?>(null)
    private val _retryTrigger = MutableStateFlow(0)

    private val _events = Channel<TaskCalendarEvent>(Channel.BUFFERED)
    val events: Flow<TaskCalendarEvent> = _events.receiveAsFlow()

    private data class CalendarControls(
        val displayedMonth: YearMonth,
        val selectedDate: LocalDate,
        val viewMode: CalendarViewMode,
        val selectedTypeFilter: Int,
        val isUndatedExpanded: Boolean,
        val isPastTimelineExpanded: Boolean,
        val selectedTaskForDetail: TaskItem?,
        val isLoadingTaskDetail: Boolean,
        val showExamDialog: Boolean,
        val editingExam: TaskItem?
    )

    private val dateControlsFlow = combine(
        _displayedMonth,
        _selectedDate,
        _viewMode,
        _selectedTypeFilter
    ) { month, date, viewMode, typeFilter ->
        Quad(month, date, viewMode, typeFilter)
    }

    private val sectionControlsFlow = combine(
        _isUndatedExpanded,
        _isPastTimelineExpanded,
        _selectedTaskForDetail,
        _isLoadingTaskDetail
    ) { undatedExpanded, pastExpanded, detailTask, loadingDetail ->
        Quad(undatedExpanded, pastExpanded, detailTask, loadingDetail)
    }

    private val examDialogControlsFlow = combine(
        _showExamDialog,
        _editingExam
    ) { showDialog, editing -> showDialog to editing }

    private val controlsFlow = combine(
        dateControlsFlow,
        sectionControlsFlow,
        examDialogControlsFlow
    ) { d, s, e ->
        CalendarControls(
            displayedMonth = d.a,
            selectedDate = d.b,
            viewMode = d.c,
            selectedTypeFilter = d.d,
            isUndatedExpanded = s.a,
            isPastTimelineExpanded = s.b,
            selectedTaskForDetail = s.c,
            isLoadingTaskDetail = s.d,
            showExamDialog = e.first,
            editingExam = e.second
        )
    }

    private val coursesFlow: Flow<List<Course>> =
        courseRepository?.getCoursesStream() ?: flowOf(emptyList())

    val uiState: StateFlow<TaskCalendarUiState> = _retryTrigger
        .flatMapLatest {
            combine(
                taskRepository.getTasksStream(),
                coursesFlow,
                controlsFlow
            ) { allTasks, courses, controls ->
                val today = todayProvider()
                // Calendar focuses on assignments, quizzes, and exams (questionnaires stay in Tasks tab)
                val activeTasks = allTasks.filter {
                    !it.isIgnored && it.type != TaskType.QUESTIONNAIRE
                }

                var assignmentCount = 0
                var quizCount = 0
                var examCount = 0
                for (task in activeTasks) {
                    when (task.type) {
                        TaskType.ASSIGNMENT -> assignmentCount++
                        TaskType.QUIZ -> quizCount++
                        TaskType.EXAM -> examCount++
                        TaskType.QUESTIONNAIRE -> Unit
                    }
                }

                val typeFilterOptions = listOf(
                    "全部 (${activeTasks.size})",
                    "作業 ($assignmentCount)",
                    "測驗 ($quizCount)",
                    "考試 ($examCount)"
                ).toImmutableList()

                val filteredTasks = when (controls.selectedTypeFilter) {
                    1 -> activeTasks.filter { it.type == TaskType.ASSIGNMENT }
                    2 -> activeTasks.filter { it.type == TaskType.QUIZ }
                    3 -> activeTasks.filter { it.type == TaskType.EXAM }
                    else -> activeTasks
                }

                val tasksByDate = LinkedHashMap<LocalDate, MutableList<TaskItem>>()
                val undatedTasks = ArrayList<TaskItem>()
                val taskCountdownLabels = HashMap<String, String>()

                for (task in filteredTasks) {
                    val dueDate = TaskItem.parseDueDate(
                        dueDateTimeStr = task.dueDateTime,
                        defaultYear = today.year,
                        today = today
                    )
                    if (task.type == TaskType.EXAM) {
                        taskCountdownLabels[task.id] = if (task.isPastExam) {
                            "已結束"
                        } else if (dueDate != null) {
                            val days = ChronoUnit.DAYS.between(today, dueDate)
                            when {
                                days <= 0L -> "今天考試"
                                days == 1L -> "明天考試"
                                else -> "倒數 $days 天"
                            }
                        } else {
                            "即將考試"
                        }
                    }
                    if (dueDate == null) {
                        undatedTasks.add(task)
                    } else {
                        tasksByDate.getOrPut(dueDate) { ArrayList() }.add(task)
                    }
                }

                val dayMarkers = tasksByDate.mapValues { (_, list) ->
                    buildDayMarkerInfo(list)
                }.toImmutableMap()

                val monthCells = buildMonthCells(
                    displayedMonth = controls.displayedMonth,
                    today = today,
                    dayMarkers = dayMarkers
                )

                var monthTaskCount = 0
                for ((date, list) in tasksByDate) {
                    if (YearMonth.from(date) == controls.displayedMonth) {
                        monthTaskCount += list.size
                    }
                }

                val selectedDateTasks = sortTasksForDay(tasksByDate[controls.selectedDate].orEmpty())

                val upcomingDates = tasksByDate.keys
                    .filter { !it.isBefore(today) }
                    .sorted()
                val timelineGroups = upcomingDates.map { date ->
                    TimelineDateGroup(
                        date = date,
                        relativeLabel = formatRelativeDateLabel(date, today),
                        tasks = sortTasksForDay(tasksByDate[date].orEmpty())
                    )
                }.toImmutableList()

                val pastTimelineTasks = tasksByDate.entries
                    .filter { (date, _) -> date.isBefore(today) }
                    .sortedByDescending { (date, _) -> date }
                    .flatMap { (_, list) -> sortTasksForDay(list) }
                    .toImmutableList()

                val sortedUndated = undatedTasks
                    .sortedWith(
                        compareBy<TaskItem> { it.isSubmitted || it.isPastExam }
                            .thenBy { it.type != TaskType.EXAM }
                            .thenBy { it.title }
                    )
                    .toImmutableList()

                TaskCalendarUiState.Success(
                    displayedMonth = controls.displayedMonth,
                    selectedDate = controls.selectedDate,
                    today = today,
                    selectedEpochDay = controls.selectedDate.toEpochDay(),
                    viewMode = controls.viewMode,
                    selectedTypeFilter = controls.selectedTypeFilter,
                    typeFilterOptions = typeFilterOptions,
                    dayMarkers = dayMarkers,
                    monthCells = monthCells,
                    taskCountdownLabels = taskCountdownLabels.toImmutableMap(),
                    selectedDateTasks = selectedDateTasks,
                    timelineGroups = timelineGroups,
                    pastTimelineTasks = pastTimelineTasks,
                    isPastTimelineExpanded = controls.isPastTimelineExpanded,
                    undatedTasks = sortedUndated,
                    isUndatedExpanded = controls.isUndatedExpanded,
                    monthTaskCount = monthTaskCount,
                    courses = courses.sortedBy { it.name }.toImmutableList(),
                    selectedTaskForDetail = controls.selectedTaskForDetail,
                    selectedTaskAttachments = (controls.selectedTaskForDetail?.attachments ?: emptyList()).toImmutableList(),
                    isLoadingTaskDetail = controls.isLoadingTaskDetail,
                    showExamDialog = controls.showExamDialog,
                    editingExam = controls.editingExam
                ) as TaskCalendarUiState
            }.catch { e ->
                emit(TaskCalendarUiState.Error(e.message ?: "無法載入日曆"))
            }
        }
        .flowOn(dispatchers.default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = TaskCalendarUiState.Loading
        )

    private fun sortTasksForDay(tasks: List<TaskItem>): ImmutableList<TaskItem> {
        return tasks.sortedWith(
            compareBy<TaskItem> { it.isSubmitted || it.isPastExam }
                .thenBy { it.type != TaskType.EXAM }
                .thenBy { it.startTime.ifBlank { it.dueDateTime } }
                .thenBy { it.dueDateTime }
        ).toImmutableList()
    }

    private fun buildMonthCells(
        displayedMonth: YearMonth,
        today: LocalDate,
        dayMarkers: Map<LocalDate, CalendarDayMarkerInfo>
    ): ImmutableList<CalendarGridCell> {
        val firstOfMonth = displayedMonth.atDay(1)
        val leadingEmptyCells = firstOfMonth.dayOfWeek.value - 1
        val daysInMonth = displayedMonth.lengthOfMonth()
        val totalCells = ((leadingEmptyCells + daysInMonth + 6) / 7) * 7
        val cells = ArrayList<CalendarGridCell>(totalCells)
        for (cellIndex in 0 until totalCells) {
            val dayOfMonth = cellIndex - leadingEmptyCells + 1
            if (dayOfMonth in 1..daysInMonth) {
                val date = displayedMonth.atDay(dayOfMonth)
                val marker = dayMarkers[date]
                var dotMask = 0
                if (marker != null) {
                    for (dot in marker.dots) {
                        dotMask = dotMask or when (dot) {
                            CalendarEventTypeMarker.EXAM -> CalendarGridCell.DOT_EXAM
                            CalendarEventTypeMarker.QUIZ -> CalendarGridCell.DOT_QUIZ
                            CalendarEventTypeMarker.ASSIGNMENT -> CalendarGridCell.DOT_ASSIGNMENT
                            CalendarEventTypeMarker.COMPLETED -> CalendarGridCell.DOT_COMPLETED
                        }
                    }
                }
                cells.add(
                    CalendarGridCell(
                        epochDay = date.toEpochDay(),
                        dayOfMonth = dayOfMonth,
                        isToday = date == today,
                        hasActiveExam = marker?.hasActiveExam == true,
                        dotMask = dotMask
                    )
                )
            } else {
                cells.add(
                    CalendarGridCell(
                        epochDay = 0L,
                        dayOfMonth = 0,
                        isToday = false,
                        hasActiveExam = false,
                        dotMask = 0
                    )
                )
            }
        }
        return cells.toImmutableList()
    }

    private fun buildDayMarkerInfo(tasks: List<TaskItem>): CalendarDayMarkerInfo {
        var hasActiveExam = false
        var hasActiveQuiz = false
        var hasActiveAssignment = false
        var hasCompleted = false

        for (task in tasks) {
            val isFinished = task.isSubmitted || task.isPastExam
            if (isFinished) {
                hasCompleted = true
                continue
            }
            when (task.type) {
                TaskType.EXAM -> hasActiveExam = true
                TaskType.QUIZ -> hasActiveQuiz = true
                TaskType.ASSIGNMENT -> hasActiveAssignment = true
                TaskType.QUESTIONNAIRE -> Unit
            }
        }

        val dots = buildList(4) {
            if (hasActiveExam) add(CalendarEventTypeMarker.EXAM)
            if (hasActiveQuiz) add(CalendarEventTypeMarker.QUIZ)
            if (hasActiveAssignment) add(CalendarEventTypeMarker.ASSIGNMENT)
            if (hasCompleted) add(CalendarEventTypeMarker.COMPLETED)
        }.toImmutableList()

        return CalendarDayMarkerInfo(
            dots = dots,
            hasActiveExam = hasActiveExam
        )
    }

    private fun formatRelativeDateLabel(date: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(today, date)
        return when {
            days == 0L -> "今天"
            days == 1L -> "明天"
            days > 1L -> "$days 天後"
            days == -1L -> "昨天"
            else -> "${-days} 天前"
        }
    }

    fun retry() {
        _retryTrigger.update { it + 1 }
    }

    fun setViewMode(mode: CalendarViewMode) {
        _viewMode.value = mode
    }

    fun previousMonth() {
        _displayedMonth.update { it.minusMonths(1) }
    }

    fun nextMonth() {
        _displayedMonth.update { it.plusMonths(1) }
    }

    fun selectEpochDay(epochDay: Long) = selectDate(LocalDate.ofEpochDay(epochDay))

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

    fun togglePastTimelineExpanded() {
        _isPastTimelineExpanded.update { !it }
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
                val savedDate = TaskItem.parseDueDate(
                    exam.dueDateTime,
                    defaultYear = todayProvider().year,
                    today = todayProvider()
                )
                if (savedDate != null) {
                    _selectedDate.value = savedDate
                    _displayedMonth.value = YearMonth.from(savedDate)
                }
                _events.send(TaskCalendarEvent.ShowMessage(if (exam.id.isBlank()) "已新增考試「${exam.title}」" else "已更新考試「${exam.title}」"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskCalendarEvent.ShowMessage(e.message ?: "儲存考試失敗"))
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
                _events.send(TaskCalendarEvent.ExamDeleted(exam))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskCalendarEvent.ShowMessage(e.message ?: "刪除考試失敗"))
            }
        }
    }

    fun restoreExam(exam: TaskItem) {
        viewModelScope.launch {
            try {
                taskRepository.upsertManualExam(exam)
                _events.send(TaskCalendarEvent.ShowMessage("已復原考試「${exam.title}」"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(TaskCalendarEvent.ShowMessage(e.message ?: "復原考試失敗"))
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

    private data class Quad<A, B, C, D>(
        val a: A,
        val b: B,
        val c: C,
        val d: D
    )
}
