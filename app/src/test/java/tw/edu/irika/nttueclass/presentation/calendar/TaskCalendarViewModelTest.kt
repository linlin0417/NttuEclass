package tw.edu.irika.nttueclass.presentation.calendar

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.testutil.FakeTaskRepository
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class TaskCalendarViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeTaskRepo = FakeTaskRepository()
    private val fixedToday = LocalDate.of(2026, 12, 21)

    private fun createViewModel(): TaskCalendarViewModel {
        val d = mainDispatcherRule.testDispatcher
        return TaskCalendarViewModel(
            taskRepository = fakeTaskRepo,
            dispatchers = TestDispatcherProvider(io = d, default = d, main = d),
            todayProvider = { fixedToday }
        )
    }

    @Test
    fun groupsTasksByDateBuildsSeverityDotsAndSeparatesUndatedAndIgnored() = runTest {
        fakeTaskRepo.tasksFlow.value = listOf(
            TaskItem("t1", "101", "演算法", "作業1", TaskType.ASSIGNMENT, "2026/12/21 23:59", 10, TaskStatus.URGENT, isSubmitted = false),
            TaskItem("t2", "101", "演算法", "逾期作業", TaskType.ASSIGNMENT, "2026/12/21 08:00", -5, TaskStatus.OVERDUE, isSubmitted = false),
            TaskItem("t3", "101", "演算法", "已完成測驗", TaskType.QUIZ, "2026/12/21 12:00", 0, TaskStatus.COMPLETED, isSubmitted = true),
            TaskItem("t4", "102", "線代", "下月問卷", TaskType.QUESTIONNAIRE, "2027-01-05 23:59", 300, TaskStatus.PENDING, isSubmitted = false),
            TaskItem("t5", "102", "線代", "無期限作業", TaskType.ASSIGNMENT, "", 0, TaskStatus.PENDING, isSubmitted = false),
            TaskItem("t6", "102", "線代", "忽略作業", TaskType.ASSIGNMENT, "2026/12/21 23:59", 5, TaskStatus.URGENT, isSubmitted = false, isIgnored = true)
        )

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        val state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(YearMonth.of(2026, 12), state.displayedMonth)
        assertEquals(fixedToday, state.selectedDate)
        assertEquals(3, state.monthTaskCount)
        assertEquals(
            listOf("全部 (5)", "作業 (3)", "測驗 (1)", "問卷 (1)"),
            state.typeFilterOptions
        )
        assertEquals(
            listOf(CalendarDotSeverity.OVERDUE, CalendarDotSeverity.URGENT, CalendarDotSeverity.COMPLETED),
            state.dayMarkers[fixedToday]
        )
        assertEquals(listOf("t2", "t1", "t3"), state.selectedDateTasks.map { it.id })
        assertEquals(listOf("t5"), state.undatedTasks.map { it.id })

        job.cancel()
    }

    @Test
    fun monthNavigationSelectDateAndJumpTodayWork() = runTest {
        fakeTaskRepo.tasksFlow.value = listOf(
            TaskItem("t_jan", "101", "課", "一月作業", TaskType.ASSIGNMENT, "2027/01/10 23:59", 400, TaskStatus.PENDING)
        )
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        viewModel.nextMonth()
        runCurrent()
        var state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(YearMonth.of(2027, 1), state.displayedMonth)
        assertEquals(1, state.monthTaskCount)

        viewModel.previousMonth()
        runCurrent()
        state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(YearMonth.of(2026, 12), state.displayedMonth)

        viewModel.selectDate(LocalDate.of(2027, 1, 10))
        runCurrent()
        state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(YearMonth.of(2027, 1), state.displayedMonth)
        assertEquals(listOf("t_jan"), state.selectedDateTasks.map { it.id })

        viewModel.jumpToToday()
        runCurrent()
        state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(YearMonth.of(2026, 12), state.displayedMonth)
        assertEquals(fixedToday, state.selectedDate)

        job.cancel()
    }

    @Test
    fun typeFilterAndIgnoreEmitEventAndHideTask() = runTest {
        val task = TaskItem("t1", "101", "演算法", "作業1", TaskType.ASSIGNMENT, "2026/12/21 23:59", 10, TaskStatus.URGENT)
        val quiz = TaskItem("t2", "101", "演算法", "小考1", TaskType.QUIZ, "2026/12/21 23:59", 10, TaskStatus.URGENT)
        fakeTaskRepo.tasksFlow.value = listOf(task, quiz)

        val viewModel = createViewModel()
        val events = mutableListOf<TaskCalendarEvent>()
        val stateJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events.add(it) }
        }
        runCurrent()

        viewModel.onTypeFilterSelect(2)
        runCurrent()
        var state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(listOf("t2"), state.selectedDateTasks.map { it.id })

        viewModel.onTypeFilterSelect(0)
        viewModel.setTaskIgnored(task, true)
        runCurrent()
        state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(listOf("t2"), state.selectedDateTasks.map { it.id })
        assertTrue(events.any { it is TaskCalendarEvent.TaskIgnoredChanged && it.task.id == "t1" && it.ignored })

        stateJob.cancel()
        eventJob.cancel()
    }
}
