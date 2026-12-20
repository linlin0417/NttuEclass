package tw.edu.irika.nttueclass.presentation.course

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.repository.IAnnouncementRepository
import tw.edu.irika.nttueclass.testutil.FakeAnnouncementRepository
import tw.edu.irika.nttueclass.testutil.FakeCourseRepository
import tw.edu.irika.nttueclass.testutil.FakeTaskRepository
import tw.edu.irika.nttueclass.testutil.FakeTimetableRepository
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider

@OptIn(ExperimentalCoroutinesApi::class)
class CourseViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeCourseRepo = FakeCourseRepository()
    private val fakeAnnouncementRepo = FakeAnnouncementRepository()
    private val fakeTaskRepo = FakeTaskRepository()
    private val fakeTimetableRepo = FakeTimetableRepository()

    private fun createViewModel(
        announcementRepo: IAnnouncementRepository = fakeAnnouncementRepo
    ): CourseViewModel {
        val d = mainDispatcherRule.testDispatcher
        return CourseViewModel(
            courseRepository = fakeCourseRepo,
            announcementRepository = announcementRepo,
            taskRepository = fakeTaskRepo,
            timetableRepository = fakeTimetableRepo,
            dispatchers = TestDispatcherProvider(io = d, default = d, main = d)
        )
    }

    @Test
    fun testInitialUiStateIsSuccess() = runTest {
        val course1 = Course("c1", "CS101", "資料結構", "張教授", "E101", 3, "113-1")
        fakeCourseRepo.coursesFlow.value = listOf(course1)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        assertTrue(viewModel.uiState.value is CourseUiState.Success)
        val state = viewModel.uiState.value as CourseUiState.Success
        assertEquals(1, state.courses.size)
        assertEquals(1, state.filteredCourses.size)
        assertEquals(1, state.filteredCoursesCount)
        assertEquals("全部", state.selectedSemester)
        assertTrue(state.availableSemesters.contains("113-1"))

        job.cancel()
    }

    @Test
    fun testSearchQueryFiltersCoursesAndAnnouncementsWithDebounce() = runTest {
        val course1 = Course("c1", "CS101", "演算法", "王教授", "E101", 3, "113-1")
        val course2 = Course("c2", "CS102", "資料結構", "李教授", "E202", 3, "113-1")
        fakeCourseRepo.coursesFlow.value = listOf(course1, course2)

        val ann1 = Announcement(
            id = "a1", courseId = "c1", courseName = "演算法", title = "期中考須知",
            date = "2026/10/01", author = "王教授", contentSummary = "請帶計算機"
        )
        val ann2 = Announcement(
            id = "a2", courseId = "c2", courseName = "資料結構", title = "第一次作業繳交",
            date = "2026/10/02", author = "李教授", contentSummary = "透過系統繳交"
        )
        fakeAnnouncementRepo.announcementsFlow.value = listOf(ann1, ann2)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        // 搜尋 "演算法" (debounce 200ms)
        viewModel.onSearchQueryChange("演算法")
        assertEquals("演算法", viewModel.searchQuery.value)
        advanceTimeBy(250L)
        runCurrent()

        var state = viewModel.uiState.value as CourseUiState.Success
        assertEquals(1, state.filteredCourses.size)
        assertEquals(1, state.filteredCoursesCount)
        assertEquals("演算法", state.filteredCourses[0].name)
        assertEquals(1, state.filteredAnnouncements.size)
        assertEquals(1, state.filteredAnnouncementsCount)
        assertEquals("期中考須知", state.filteredAnnouncements[0].title)

        // 搜尋教授名稱
        viewModel.onSearchQueryChange("李教授")
        advanceTimeBy(250L)
        runCurrent()

        state = viewModel.uiState.value as CourseUiState.Success
        assertEquals(1, state.filteredCourses.size)
        assertEquals("資料結構", state.filteredCourses[0].name)
        assertEquals(1, state.filteredAnnouncements.size)

        // 清空搜尋應立即生效
        viewModel.onSearchQueryChange("")
        runCurrent()
        state = viewModel.uiState.value as CourseUiState.Success
        assertEquals(2, state.filteredCoursesCount)
        assertEquals(2, state.filteredAnnouncementsCount)

        job.cancel()
    }

    @Test
    fun testSemesterFilteringUpdatesCountAccurately() = runTest {
        val course1 = Course("c1", "101", "微積分", "陳教授", "R1", 3, "112-2")
        val course2 = Course("c2", "102", "線性代數", "林教授", "R2", 3, "113-1")
        val course3 = Course("c3", "103", "離散數學", "林教授", "R3", 3, "113-1")
        fakeCourseRepo.coursesFlow.value = listOf(course1, course2, course3)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        var state = viewModel.uiState.value as CourseUiState.Success
        assertEquals(3, state.filteredCoursesCount)
        assertEquals(listOf("全部", "113-1", "112-2"), state.availableSemesters)

        viewModel.onSemesterSelect("112-2")
        runCurrent()
        state = viewModel.uiState.value as CourseUiState.Success
        assertEquals(1, state.filteredCourses.size)
        assertEquals(1, state.filteredCoursesCount)
        assertEquals("微積分", state.filteredCourses[0].name)

        viewModel.onSemesterSelect("113-1")
        runCurrent()
        state = viewModel.uiState.value as CourseUiState.Success
        assertEquals(2, state.filteredCourses.size)
        assertEquals(2, state.filteredCoursesCount)

        job.cancel()
    }

    @Test
    fun testAddManualCourseAndDeleteCourse() = runTest {
        val course = Course("c_new", "999", "人工智慧導論", "黃教授", "AI館", 3, "113-1")
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.showAddCourseDialog(true)
        var state = viewModel.uiState.value as CourseUiState.Success
        assertTrue(state.showAddCourseDialog)

        viewModel.addCourse(course)
        assertEquals(1, fakeCourseRepo.addedCourses.size)
        assertTrue(fakeCourseRepo.addedCourses[0].isManual)
        assertEquals("c_new", fakeCourseRepo.addedCourses[0].id)

        viewModel.selectCourseForDetail(course)
        state = viewModel.uiState.value as CourseUiState.Success
        assertEquals(course, state.selectedCourseForDetail)

        viewModel.deleteCourse("c_new")
        assertEquals(1, fakeCourseRepo.deletedCourseIds.size)
        assertEquals("c_new", fakeCourseRepo.deletedCourseIds[0])
        state = viewModel.uiState.value as CourseUiState.Success
        assertNull(state.selectedCourseForDetail)

        job.cancel()
    }

    @Test
    fun testOpenAnnouncementDetailMarksReadAndLoadsContent() = runTest {
        var markedId: String? = null
        val ann = Announcement(
            id = "a1", courseId = "101", courseName = "資料結構", title = "公告標題",
            date = "2026/10/01", author = "王教授", contentSummary = "摘要", isUnread = true
        )
        val detailedAnn = ann.copy(content = "完整公告內容", isRead = true, isUnread = false)

        val customAnnRepo = object : IAnnouncementRepository {
            override fun getAnnouncementsStream(): Flow<List<Announcement>> = fakeAnnouncementRepo.getAnnouncementsStream()
            override suspend fun syncAnnouncements(): Boolean = true
            override suspend fun syncCourseAnnouncements(courseId: String, courseName: String): Result<List<Announcement>> =
                Result.success(emptyList())
            override suspend fun markAsRead(id: String) { markedId = id }
            override suspend fun fetchAnnouncementDetail(id: String): Result<Announcement> =
                Result.success(detailedAnn)
        }

        val viewModel = createViewModel(announcementRepo = customAnnRepo)
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.openAnnouncementDetail(ann)
        runCurrent()

        assertEquals("a1", markedId)
        val state = viewModel.uiState.value as CourseUiState.Success
        assertEquals("完整公告內容", state.selectedAnnouncementForDetail?.content)
        assertEquals(false, state.isLoadingAnnouncementDetail)

        job.cancel()
    }

    @Test
    fun testSyncCoursesSuccessAndFailure() = runTest {
        val viewModel = createViewModel()
        var callbackSuccess = false

        fakeCourseRepo.syncResult = true
        viewModel.syncCourses { res ->
            callbackSuccess = res.isSuccess
        }
        assertTrue(callbackSuccess)

        fakeCourseRepo.syncResult = false
        var callbackFailure = false
        viewModel.syncCourses { res ->
            callbackFailure = res.isFailure
        }
        assertTrue(callbackFailure)
    }

    @Test
    fun testRepositoryErrorEmitsErrorStateAndRetryRecovers() = runTest {
        fakeCourseRepo.shouldThrowError = true
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertTrue(viewModel.uiState.value is CourseUiState.Error)
        val err = viewModel.uiState.value as CourseUiState.Error
        assertTrue(err.message.contains("Fake Courses Error"))

        fakeCourseRepo.shouldThrowError = false
        fakeCourseRepo.coursesFlow.value = listOf(Course("101", "CS101", "演算法", "王教授", "E101", 3, "113-1"))
        viewModel.retry()
        runCurrent()

        assertTrue(viewModel.uiState.value is CourseUiState.Success)
        assertEquals(1, (viewModel.uiState.value as CourseUiState.Success).filteredCoursesCount)

        job.cancel()
    }
}
