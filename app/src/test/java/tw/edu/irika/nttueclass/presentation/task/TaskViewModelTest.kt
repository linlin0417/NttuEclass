package tw.edu.irika.nttueclass.presentation.task

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.domain.repository.ITaskRepository
import tw.edu.irika.nttueclass.testutil.FakeTaskRepository
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider

@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeTaskRepo = FakeTaskRepository()

    private fun createViewModel(taskRepo: ITaskRepository = fakeTaskRepo): TaskViewModel {
        val d = mainDispatcherRule.testDispatcher
        return TaskViewModel(
            taskRepository = taskRepo,
            dispatchers = TestDispatcherProvider(io = d, default = d, main = d)
        )
    }

    @Test
    fun testCategoryTabsSeparationAndCounts() = runTest {
        val assignment = TaskItem("t1", "c1", "課1", "作業1", TaskType.ASSIGNMENT, "2026/10/20", 50, TaskStatus.PENDING, isSubmitted = false)
        val quiz = TaskItem("t2", "c1", "課1", "期中小考", TaskType.QUIZ, "2026/10/21", 60, TaskStatus.PENDING, isSubmitted = false)
        val exam = TaskItem("t3", "c1", "課1", "期末大考", TaskType.EXAM, "2026/10/22", 70, TaskStatus.PENDING, isSubmitted = false)
        val survey = TaskItem("t4", "c1", "課1", "教學問卷", TaskType.QUESTIONNAIRE, "2026/10/23", 80, TaskStatus.PENDING, isSubmitted = false)

        fakeTaskRepo.tasksFlow.value = listOf(assignment, quiz, exam, survey)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        assertTrue(viewModel.uiState.value is TaskUiState.Success)
        var state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(listOf("作業 (1)", "測驗 (1)", "考試 (1)", "問卷 (1)"), state.categoryTabs)
        assertEquals(0, state.selectedCategory)
        assertEquals("作業", state.categoryName)
        assertEquals(1, state.filteredTasks.size)
        assertEquals("作業1", state.filteredTasks[0].title)

        viewModel.onCategorySelect(1)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(1, state.selectedCategory)
        assertEquals("測驗", state.categoryName)
        assertEquals(1, state.filteredTasks.size)
        assertEquals("期中小考", state.filteredTasks[0].title)

        viewModel.onCategorySelect(2)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(2, state.selectedCategory)
        assertEquals("考試", state.categoryName)
        assertEquals(1, state.filteredTasks.size)
        assertEquals("期末大考", state.filteredTasks[0].title)

        viewModel.onCategorySelect(3)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(3, state.selectedCategory)
        assertEquals("問卷", state.categoryName)
        assertEquals(1, state.filteredTasks.size) // survey

        job.cancel()
    }

    @Test
    fun testTaskStatusFiltersAndCounts() = runTest {
        val pendingTask = TaskItem("t1", "c1", "課", "待繳作業", TaskType.ASSIGNMENT, "2026/10/20", 100, TaskStatus.PENDING, isSubmitted = false)
        val urgentTask = TaskItem("t2", "c1", "課", "即將截止作業", TaskType.ASSIGNMENT, "2026/10/13", 6, TaskStatus.URGENT, isSubmitted = false)
        val overdueTask = TaskItem("t3", "c1", "課", "已逾期作業", TaskType.ASSIGNMENT, "2026/10/01", -20, TaskStatus.OVERDUE, isSubmitted = false)
        val completedTask = TaskItem("t4", "c1", "課", "已完成作業", TaskType.ASSIGNMENT, "2026/10/10", 10, TaskStatus.COMPLETED, isSubmitted = true)

        fakeTaskRepo.tasksFlow.value = listOf(pendingTask, urgentTask, overdueTask, completedTask)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        var state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(
            listOf("全部 (4)", "待繳交 (2)", "即將截止 (1)", "已逾期 (1)", "已完成 (1)", "已忽略 (0)"),
            state.filterOptions
        )

        viewModel.onFilterSelect(1)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(2, state.filteredTasks.size)

        viewModel.onFilterSelect(2)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(1, state.filteredTasks.size)
        assertEquals("t2", state.filteredTasks[0].id)

        viewModel.onFilterSelect(3)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(1, state.filteredTasks.size)
        assertEquals("t3", state.filteredTasks[0].id)

        viewModel.onFilterSelect(4)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(1, state.filteredTasks.size)
        assertEquals("t4", state.filteredTasks[0].id)

        job.cancel()
    }

    @Test
    fun testOpenTaskDetailFetchesFullContent() = runTest {
        val task = TaskItem("t1", "c1", "課", "問卷標題", TaskType.QUESTIONNAIRE, "2026/10/20", 10, TaskStatus.PENDING)
        val detailed = task.copy(content = "完整問卷說明")

        val customRepo = object : ITaskRepository {
            override fun getTasksStream(): Flow<List<TaskItem>> = fakeTaskRepo.getTasksStream()
            override suspend fun syncTasks(): Boolean = true
            override suspend fun syncCourseTasks(courseId: String, courseName: String): Result<List<TaskItem>> =
                Result.success(emptyList())
            override suspend fun fetchTaskDetail(id: String): Result<TaskItem> = Result.success(detailed)
        }

        val viewModel = createViewModel(taskRepo = customRepo)
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.openTaskDetail(task)
        runCurrent()
        var state = viewModel.uiState.value as TaskUiState.Success
        assertEquals("完整問卷說明", state.selectedTaskForDetail?.content)
        assertEquals(false, state.isLoadingTaskDetail)

        viewModel.selectTaskForDetail(null)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertNull(state.selectedTaskForDetail)

        job.cancel()
    }

    @Test
    fun testSyncTasksSuccessAndFailure() = runTest {
        val viewModel = createViewModel()

        fakeTaskRepo.syncResult = true
        var successCalled = false
        viewModel.syncTasks { res -> successCalled = res.isSuccess }
        assertTrue(successCalled)

        fakeTaskRepo.syncResult = false
        var failureCalled = false
        viewModel.syncTasks { res -> failureCalled = res.isFailure }
        assertTrue(failureCalled)
    }

    @Test
    fun testRepositoryErrorEmitsErrorStateAndRetryRecovers() = runTest {
        fakeTaskRepo.shouldThrowError = true
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertTrue(viewModel.uiState.value is TaskUiState.Error)
        val err = viewModel.uiState.value as TaskUiState.Error
        assertTrue(err.message.contains("Fake Tasks Error"))

        fakeTaskRepo.shouldThrowError = false
        fakeTaskRepo.tasksFlow.value = listOf(
            TaskItem("t1", "101", "課", "作業", TaskType.ASSIGNMENT, "", 10, TaskStatus.PENDING)
        )
        viewModel.retry()
        runCurrent()

        assertTrue(viewModel.uiState.value is TaskUiState.Success)
        job.cancel()
    }

    @Test
    fun testIgnoreAndRestoreTaskUpdatesCountsAndFilters() = runTest {
        val activeTask = TaskItem("t1", "c1", "課", "作業1", TaskType.ASSIGNMENT, "2026/12/25", 40, TaskStatus.WARNING)
        val otherTask = TaskItem("t2", "c1", "課", "作業2", TaskType.ASSIGNMENT, "2026/12/28", 100, TaskStatus.PENDING)
        fakeTaskRepo.tasksFlow.value = listOf(activeTask, otherTask)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        viewModel.setTaskIgnored(activeTask, true)
        runCurrent()

        var state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(listOf("作業 (1)", "測驗 (0)", "考試 (0)", "問卷 (0)"), state.categoryTabs)
        assertEquals(
            listOf("全部 (1)", "待繳交 (1)", "即將截止 (0)", "已逾期 (0)", "已完成 (0)", "已忽略 (1)"),
            state.filterOptions
        )
        assertEquals(listOf("t2"), state.filteredTasks.map { it.id })

        viewModel.onFilterSelect(5)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(listOf("t1"), state.filteredTasks.map { it.id })

        viewModel.setTaskIgnored(activeTask.copy(isIgnored = true), false)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(listOf("作業 (2)", "測驗 (0)", "考試 (0)", "問卷 (0)"), state.categoryTabs)
        assertTrue(state.filteredTasks.isEmpty())

        job.cancel()
    }

    @Test
    fun testExamTabUsesUpcomingAndPastFilters() = runTest {
        val upcomingExam = TaskItem("e1", "c1", "演算法", "期末考", TaskType.EXAM, "2027-01-10", 300, TaskStatus.PENDING, isManual = true)
        val pastExam = TaskItem("e2", "c1", "演算法", "期中考", TaskType.EXAM, "2025-11-10", -1000, TaskStatus.OVERDUE, isManual = true)
        fakeTaskRepo.tasksFlow.value = listOf(upcomingExam, pastExam)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        viewModel.onCategorySelect(2)
        runCurrent()
        var state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(listOf("全部 (2)", "即將考試 (1)", "已結束 (1)", "已忽略 (0)"), state.filterOptions)
        assertEquals(3, state.ignoredFilterIndex)

        viewModel.onFilterSelect(1)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(listOf("e1"), state.filteredTasks.map { it.id })

        viewModel.onFilterSelect(2)
        runCurrent()
        state = viewModel.uiState.value as TaskUiState.Success
        assertEquals(listOf("e2"), state.filteredTasks.map { it.id })

        job.cancel()
    }
}
