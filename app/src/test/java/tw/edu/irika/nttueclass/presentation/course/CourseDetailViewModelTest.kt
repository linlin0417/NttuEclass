package tw.edu.irika.nttueclass.presentation.course

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.data.repository.ExternalMaterialLinkException
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import tw.edu.irika.nttueclass.domain.model.MaterialType
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import tw.edu.irika.nttueclass.domain.repository.ICourseMaterialRepository
import tw.edu.irika.nttueclass.testutil.FakeAnnouncementRepository
import tw.edu.irika.nttueclass.testutil.FakeCourseMaterialRepository
import tw.edu.irika.nttueclass.testutil.FakeCourseRepository
import tw.edu.irika.nttueclass.testutil.FakeTaskRepository
import tw.edu.irika.nttueclass.testutil.FakeTimetableRepository
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class CourseDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeMaterialRepo = FakeCourseMaterialRepository()
    private val fakeCourseRepo = FakeCourseRepository()
    private val fakeAnnouncementRepo = FakeAnnouncementRepository()
    private val fakeTaskRepo = FakeTaskRepository()
    private val fakeTimetableRepo = FakeTimetableRepository()

    private fun createViewModel(
        courseId: String = "101",
        materialRepo: ICourseMaterialRepository = fakeMaterialRepo
    ): CourseDetailViewModel {
        val d = mainDispatcherRule.testDispatcher
        return CourseDetailViewModel(
            courseId = courseId,
            courseMaterialRepository = materialRepo,
            courseRepository = fakeCourseRepo,
            announcementRepository = fakeAnnouncementRepo,
            taskRepository = fakeTaskRepo,
            timetableRepository = fakeTimetableRepo,
            dispatchers = TestDispatcherProvider(io = d, default = d, main = d)
        )
    }

    @Test
    fun testInitialUiStateMatchesCourseAndRelatedEntities() = runTest {
        val course = Course("101", "CS101", "數位系統導論", "陳老師", "SEB104", 3, "113-1")
        fakeCourseRepo.coursesFlow.value = listOf(course)

        val ann = Announcement(
            id = "a1", courseId = "101", courseName = "數位系統導論",
            title = "期中公告", date = "2026/10/01", author = "陳老師", contentSummary = "內容"
        )
        fakeAnnouncementRepo.announcementsFlow.value = listOf(ann)

        val task = TaskItem(
            id = "t1", courseId = "101", courseName = "數位系統導論", title = "作業1",
            type = TaskType.ASSIGNMENT, dueDateTime = "2026/10/20", remainingHours = 50,
            status = TaskStatus.PENDING, isSubmitted = false
        )
        fakeTaskRepo.tasksFlow.value = listOf(task)

        val slot = TimetableSlot(1, 1, "101", "數位系統導論", "SEB104", "陳老師")
        fakeTimetableRepo.slotsFlow.value = listOf(slot)

        val material = CourseMaterial(
            id = "m1", courseId = "101", title = "投影片1", chapterName = "第1章",
            fileExtension = "pdf", fileSize = 1024L, type = MaterialType.PDF,
            isFilePresentOnDisk = true
        )
        fakeMaterialRepo.materialsFlow.value = listOf(material)

        val viewModel = createViewModel("101")
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        assertTrue(viewModel.uiState.value is CourseDetailUiState.Success)
        val state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals("數位系統導論", state.course.name)
        assertEquals(1, state.materials.size)
        assertEquals(1, state.downloadedCount)
        assertEquals(1, state.groupedMaterials.size)
        assertEquals(1, state.courseAnnouncements.size)
        assertEquals(1, state.courseTasks.size)
        assertEquals(1, state.courseSlots.size)
        assertEquals("理工學院一館", state.buildingName)

        job.cancel()
    }

    @Test
    fun testNoEmptyCourseNameCrossContamination() = runTest {
        val course = Course("101", "CS101", "數位系統導論", "陳老師", "E101", 3, "113-1")
        fakeCourseRepo.coursesFlow.value = listOf(course)

        fakeAnnouncementRepo.announcementsFlow.value = listOf(
            // Should match (same courseId)
            Announcement("a1", "101", "數位系統導論", "本課公告", "2026/10/01", "陳老師", ""),
            // Should NOT match (different courseId, empty courseName)
            Announcement("a2", "999", "", "別課空名公告", "2026/10/01", "王老師", ""),
            // Should NOT match (empty courseId, empty courseName)
            Announcement("a3", "", "", "雙空公告", "2026/10/01", "王老師", ""),
            // Should NOT match (different courseId, even with same courseName)
            Announcement("a4", "202", "數位系統導論", "別班公告", "2026/10/01", "林老師", ""),
            // Should match (empty courseId, exact non-blank courseName)
            Announcement("a5", "", "數位系統導論", "無ID同名公告", "2026/10/01", "陳老師", "")
        )

        fakeTaskRepo.tasksFlow.value = listOf(
            TaskItem("t1", "101", "數位系統導論", "本課作業", TaskType.ASSIGNMENT, "", 10, TaskStatus.PENDING),
            TaskItem("t2", "999", "", "別課空名作業", TaskType.ASSIGNMENT, "", 10, TaskStatus.PENDING),
            TaskItem("t3", "", "", "雙空作業", TaskType.QUIZ, "", 10, TaskStatus.PENDING),
            TaskItem("t4", "202", "數位系統導論", "別班同名作業", TaskType.ASSIGNMENT, "", 10, TaskStatus.PENDING),
            TaskItem("t5", "", "數位系統導論", "無ID同名問卷", TaskType.QUESTIONNAIRE, "", 10, TaskStatus.PENDING)
        )

        fakeTimetableRepo.slotsFlow.value = listOf(
            TimetableSlot(1, 1, "101", "數位系統導論", "E101", "陳老師"),
            TimetableSlot(2, 2, "999", "", "E202", "王老師"),
            TimetableSlot(3, 3, "", "", "E303", "王老師")
        )

        val viewModel = createViewModel("101")
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        val state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals(listOf("a1", "a5"), state.courseAnnouncements.map { it.id })
        assertEquals(listOf("t1", "t5"), state.courseTasks.map { it.id })
        assertEquals(2, state.taskCounts.all)
        assertEquals(1, state.taskCounts.assignment)
        assertEquals(1, state.taskCounts.questionnaire)
        assertEquals(0, state.taskCounts.quiz)
        assertEquals(1, state.courseSlots.size)

        job.cancel()
    }

    @Test
    fun testDownloadProgressMapUpdatesAtomicallyInSeparateFlow() = runTest {
        val gate = CompletableDeferred<Unit>()
        var progressCallback: ((Float) -> Unit)? = null

        val controlledMaterialRepo = object : ICourseMaterialRepository {
            override fun getMaterialsStream(courseId: String): Flow<List<CourseMaterial>> =
                fakeMaterialRepo.getMaterialsStream(courseId)
            override suspend fun syncCourseMaterials(courseId: String): Result<List<CourseMaterial>> =
                Result.success(emptyList())
            override suspend fun downloadMaterial(material: CourseMaterial, onProgress: (Float) -> Unit): Result<File> {
                progressCallback = onProgress
                onProgress(0.35f)
                gate.await()
                onProgress(1.0f)
                return Result.success(File("/fake/path/${material.title}"))
            }
            override suspend fun deleteDownloadedMaterial(material: CourseMaterial) {}
            override suspend fun addCustomMaterial(material: CourseMaterial) {}
            override suspend fun deleteMaterial(materialId: String) {}
        }

        val material = CourseMaterial(
            id = "m1", courseId = "101", title = "講義", chapterName = "章節",
            fileExtension = "pdf", fileSize = 100L, type = MaterialType.PDF,
            isFilePresentOnDisk = false
        )
        fakeMaterialRepo.materialsFlow.value = listOf(material)

        val viewModel = createViewModel("101", materialRepo = controlledMaterialRepo)
        val progressJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.downloadProgressMap.collect()
        }
        val stateJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        var finishedSuccess = false
        viewModel.downloadMaterial(material) { res -> finishedSuccess = res.isSuccess }
        runCurrent()

        // While downloading, progress map holds 0.35f
        assertEquals(0.35f, viewModel.downloadProgressMap.value["m1"])

        // Atomic update to 0.75f
        progressCallback?.invoke(0.75f)
        runCurrent()
        assertEquals(0.75f, viewModel.downloadProgressMap.value["m1"])

        // Complete download -> cleared in finally
        gate.complete(Unit)
        runCurrent()
        assertTrue(finishedSuccess)
        assertFalse(viewModel.downloadProgressMap.value.containsKey("m1"))

        progressJob.cancel()
        stateJob.cancel()
    }

    @Test
    fun testDownloadExternalLinkEmitsOpenExternalUrlEvent() = runTest {
        val extRepo = object : ICourseMaterialRepository {
            override fun getMaterialsStream(courseId: String): Flow<List<CourseMaterial>> =
                fakeMaterialRepo.getMaterialsStream(courseId)
            override suspend fun syncCourseMaterials(courseId: String): Result<List<CourseMaterial>> =
                Result.success(emptyList())
            override suspend fun downloadMaterial(material: CourseMaterial, onProgress: (Float) -> Unit): Result<File> =
                Result.failure(ExternalMaterialLinkException("https://youtu.be/abc"))
            override suspend fun deleteDownloadedMaterial(material: CourseMaterial) {}
            override suspend fun addCustomMaterial(material: CourseMaterial) {}
            override suspend fun deleteMaterial(materialId: String) {}
        }

        val viewModel = createViewModel("101", materialRepo = extRepo)
        val receivedEvents = mutableListOf<CourseDetailEvent>()
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { receivedEvents.add(it) }
        }

        val material = CourseMaterial(id = "m_ext", courseId = "101", title = "影片", type = MaterialType.VIDEO)
        viewModel.downloadMaterial(material)
        runCurrent()

        assertTrue(receivedEvents.any { it is CourseDetailEvent.OpenExternalUrl && it.url == "https://youtu.be/abc" })
        eventJob.cancel()
    }

    @Test
    fun testMaterialSearchAndTypeFiltering() = runTest {
        val m1 = CourseMaterial(
            id = "m1", courseId = "101", title = "Ch1 簡介", chapterName = "第1章",
            fileExtension = "pdf", fileSize = 1024L, type = MaterialType.PDF, isFilePresentOnDisk = true
        )
        val m2 = CourseMaterial(
            id = "m2", courseId = "101", title = "實驗程式碼", chapterName = "程式",
            fileExtension = "zip", fileSize = 2048L, type = MaterialType.ARCHIVE, isFilePresentOnDisk = false
        )
        val m3 = CourseMaterial(
            id = "m3", courseId = "101", title = "Ch2 電路邏輯", chapterName = "第2章",
            fileExtension = "pdf", fileSize = 3072L, type = MaterialType.PDF, isFilePresentOnDisk = false
        )
        fakeMaterialRepo.materialsFlow.value = listOf(m1, m2, m3)

        val viewModel = createViewModel("101")
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        viewModel.onSearchChange("電路")
        advanceTimeBy(250L)
        runCurrent()
        var state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals(1, state.filteredMaterials.size)
        assertEquals("m3", state.filteredMaterials[0].id)
        assertEquals(1, state.groupedMaterials["第2章"]?.size)

        viewModel.onSearchChange("")
        viewModel.onTypeFilterSelect(MaterialType.ARCHIVE)
        runCurrent()
        state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals(1, state.filteredMaterials.size)
        assertEquals("m2", state.filteredMaterials[0].id)

        viewModel.onTypeFilterSelect(null)
        viewModel.onToggleOnlyDownloaded()
        runCurrent()
        state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals(1, state.filteredMaterials.size)
        assertEquals("m1", state.filteredMaterials[0].id)

        job.cancel()
    }

    @Test
    fun testDeleteCourseEmitsCourseDeletedEvent() = runTest {
        fakeCourseRepo.coursesFlow.value = listOf(Course("c_custom", "", "自訂課", "", "", 2, "113-1", isManual = true))
        val viewModel = createViewModel("c_custom")
        val events = mutableListOf<CourseDetailEvent>()
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events.add(it) }
        }

        viewModel.deleteCourse()
        runCurrent()

        assertEquals(listOf("c_custom"), fakeCourseRepo.deletedCourseIds)
        assertTrue(events.contains(CourseDetailEvent.CourseDeleted))
        eventJob.cancel()
    }

    @Test
    fun testRepositoryErrorEmitsErrorStateAndRetryRecovers() = runTest {
        fakeCourseRepo.shouldThrowError = true
        val viewModel = createViewModel("101")
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertTrue(viewModel.uiState.value is CourseDetailUiState.Error)
        val err = viewModel.uiState.value as CourseDetailUiState.Error
        assertTrue(err.message.contains("Fake Courses Error"))

        fakeCourseRepo.shouldThrowError = false
        fakeCourseRepo.coursesFlow.value = listOf(Course("101", "CS101", "系統程式", "陳老師", "E101", 3, "113-1"))
        viewModel.retry()
        runCurrent()

        assertTrue(viewModel.uiState.value is CourseDetailUiState.Success)
        job.cancel()
    }

    @Test
    fun testIgnoredTasksExcludedFromActiveCountsAndShownUnderIgnoredFilter() = runTest {
        val course = Course("101", "CS101", "系統程式", "陳老師", "E101", 3, "115-1")
        fakeCourseRepo.coursesFlow.value = listOf(course)
        val t1 = TaskItem("t1", "101", "系統程式", "作業1", TaskType.ASSIGNMENT, "2026/12/25", 40, TaskStatus.WARNING)
        val t2 = TaskItem("t2", "101", "系統程式", "小考1", TaskType.QUIZ, "2026/12/26", 60, TaskStatus.PENDING, isIgnored = true)
        fakeTaskRepo.tasksFlow.value = listOf(t1, t2)

        val viewModel = createViewModel("101")
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        var state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals(1, state.taskCounts.all)
        assertEquals(1, state.taskCounts.assignment)
        assertEquals(0, state.taskCounts.quiz)
        assertEquals(1, state.taskCounts.ignored)
        assertEquals(listOf("t1"), state.filteredCourseTasks.map { it.id })

        viewModel.onTaskTypeFilterSelect(5)
        runCurrent()
        state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals(listOf("t2"), state.filteredCourseTasks.map { it.id })

        job.cancel()
    }

    @Test
    fun testExamSeparatedFromQuizInCourseTaskCounts() = runTest {
        val course = Course("101", "CS101", "系統程式", "陳老師", "E101", 3, "115-1")
        fakeCourseRepo.coursesFlow.value = listOf(course)
        val quiz = TaskItem("q1", "101", "系統程式", "小考", TaskType.QUIZ, "2026/12/25", 40, TaskStatus.WARNING)
        val exam = TaskItem("e1", "101", "系統程式", "期中考", TaskType.EXAM, "2026/12/28", 120, TaskStatus.PENDING, isManual = true)
        fakeTaskRepo.tasksFlow.value = listOf(quiz, exam)

        val viewModel = createViewModel("101")
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        runCurrent()

        var state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals(2, state.taskCounts.all)
        assertEquals(1, state.taskCounts.quiz)
        assertEquals(1, state.taskCounts.exam)

        viewModel.onTaskTypeFilterSelect(3)
        runCurrent()
        state = viewModel.uiState.value as CourseDetailUiState.Success
        assertEquals(listOf("e1"), state.filteredCourseTasks.map { it.id })

        job.cancel()
    }
}
