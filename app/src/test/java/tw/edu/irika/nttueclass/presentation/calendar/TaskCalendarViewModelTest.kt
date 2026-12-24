package tw.edu.irika.nttueclass.presentation.calendar

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.testutil.FakeCourseRepository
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
    private val fakeCourseRepo = FakeCourseRepository()
    private val fixedToday = LocalDate.of(2026, 12, 21)

    private fun createViewModel(): TaskCalendarViewModel {
        val d = mainDispatcherRule.testDispatcher
        return TaskCalendarViewModel(
            taskRepository = fakeTaskRepo,
            courseRepository = fakeCourseRepo,
            dispatchers = TestDispatcherProvider(io = d, default = d, main = d),
            todayProvider = { fixedToday }
        )
    }

    @Test
    fun groupsTasksByDateBuildsTypeMarkersHidesQuestionnairesAndHighlightsExamDays() = runTest {
        fakeTaskRepo.tasksFlow.value = listOf(
            TaskItem("t1", "101", "演算法", "作業1", TaskType.ASSIGNMENT, "2026/12/21 23:59", 10, TaskStatus.URGENT, isSubmitted = false),
            TaskItem("t2", "101", "演算法", "期中考", TaskType.EXAM, "2026/12/21 09:00", 2, TaskStatus.URGENT, isSubmitted = false, isManual = true, startTime = "09:00", endTime = "10:30", location = "SEB104"),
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
        // Questionnaire is hidden from calendar filters
        assertEquals(
            listOf("全部 (4)", "作業 (2)", "測驗 (1)", "考試 (1)"),
            state.typeFilterOptions
        )
        val marker = state.dayMarkers[fixedToday]!!
        assertTrue(marker.hasActiveExam)
        assertEquals(
            listOf(CalendarEventTypeMarker.EXAM, CalendarEventTypeMarker.ASSIGNMENT, CalendarEventTypeMarker.COMPLETED),
            marker.dots
        )
        // Exams sorted ahead of assignments, completed items last
        assertEquals(listOf("t2", "t1", "t3"), state.selectedDateTasks.map { it.id })
        assertEquals(listOf("t5"), state.undatedTasks.map { it.id })

        job.cancel()
    }

    @Test
    fun timelineModeGroupsUpcomingDatesAndSeparatesPastItems() = runTest {
        fakeTaskRepo.tasksFlow.value = listOf(
            TaskItem("past", "101", "演算法", "舊作業", TaskType.ASSIGNMENT, "2026/12/10 23:59", -200, TaskStatus.OVERDUE),
            TaskItem("today_hw", "101", "演算法", "今日作業", TaskType.ASSIGNMENT, "2026/12/21 23:59", 10, TaskStatus.URGENT),
            TaskItem("exam_later", "101", "演算法", "期末考", TaskType.EXAM, "2026/12/26", 120, TaskStatus.PENDING, isManual = true)
        )

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        viewModel.setViewMode(CalendarViewMode.TIMELINE)
        runCurrent()
        val state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(CalendarViewMode.TIMELINE, state.viewMode)
        assertEquals(2, state.timelineGroups.size)
        assertEquals("今天", state.timelineGroups[0].relativeLabel)
        assertEquals("5 天後", state.timelineGroups[1].relativeLabel)
        assertEquals(listOf("past"), state.pastTimelineTasks.map { it.id })

        job.cancel()
    }

    @Test
    fun saveAndDeleteManualExamUpdatesStateAndEmitsDeletedEvent() = runTest {
        val viewModel = createViewModel()
        val events = mutableListOf<TaskCalendarEvent>()
        val stateJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events.add(it) }
        }
        runCurrent()

        val exam = TaskItem(
            id = "",
            courseId = "101",
            courseName = "演算法",
            title = "期中考",
            type = TaskType.EXAM,
            dueDateTime = "2026-12-25",
            remainingHours = 96,
            status = TaskStatus.PENDING,
            isManual = true,
            startTime = "09:00",
            endTime = "10:30",
            location = "C302"
        )
        viewModel.saveManualExam(exam)
        runCurrent()

        var state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(LocalDate.of(2026, 12, 25), state.selectedDate)
        assertEquals(1, state.selectedDateTasks.size)
        assertFalse(state.showExamDialog)
        val saved = state.selectedDateTasks[0]

        viewModel.deleteManualExam(saved)
        runCurrent()
        state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertTrue(state.selectedDateTasks.isEmpty())
        assertTrue(events.any { it is TaskCalendarEvent.ExamDeleted && it.exam.id == saved.id })

        stateJob.cancel()
        eventJob.cancel()
    }

    @Test
    fun typeFilterAndIgnoreEmitEventAndHideTask() = runTest {
        val task = TaskItem("t1", "101", "演算法", "作業1", TaskType.ASSIGNMENT, "2026/12/21 23:59", 10, TaskStatus.URGENT)
        val quiz = TaskItem("t2", "101", "演算法", "小考1", TaskType.QUIZ, "2026/12/21 23:59", 10, TaskStatus.URGENT)
        val exam = TaskItem("t3", "101", "演算法", "期末考", TaskType.EXAM, "2026/12/21 09:00", 5, TaskStatus.URGENT, isManual = true)
        fakeTaskRepo.tasksFlow.value = listOf(task, quiz, exam)

        val viewModel = createViewModel()
        val events = mutableListOf<TaskCalendarEvent>()
        val stateJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events.add(it) }
        }
        runCurrent()

        viewModel.onTypeFilterSelect(2) // Quiz
        runCurrent()
        var state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(listOf("t2"), state.selectedDateTasks.map { it.id })

        viewModel.onTypeFilterSelect(3) // Exam
        runCurrent()
        state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(listOf("t3"), state.selectedDateTasks.map { it.id })

        viewModel.onTypeFilterSelect(0)
        viewModel.setTaskIgnored(task, true)
        runCurrent()
        state = viewModel.uiState.value as TaskCalendarUiState.Success
        assertEquals(listOf("t3", "t2"), state.selectedDateTasks.map { it.id })
        assertTrue(events.any { it is TaskCalendarEvent.TaskIgnoredChanged && it.task.id == "t1" && it.ignored })

        stateJob.cancel()
        eventJob.cancel()
    }
}
