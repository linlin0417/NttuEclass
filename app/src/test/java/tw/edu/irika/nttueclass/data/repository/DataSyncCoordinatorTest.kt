package tw.edu.irika.nttueclass.data.repository

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.db.dao.AnnouncementDao
import tw.edu.irika.nttueclass.data.local.db.dao.CourseDao
import tw.edu.irika.nttueclass.data.local.db.dao.CourseMaterialDao
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.testutil.FakeAnnouncementRepository
import tw.edu.irika.nttueclass.testutil.FakeCourseRepository
import tw.edu.irika.nttueclass.testutil.FakeSecureCredentialStorage
import tw.edu.irika.nttueclass.testutil.FakeTaskRepository
import tw.edu.irika.nttueclass.testutil.FakeTimetableRepository
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

class DataSyncCoordinatorTest {

    private val fakeTimetableRepo = FakeTimetableRepository()
    private val fakeCourseRepo = FakeCourseRepository()
    private val fakeAnnouncementRepo = FakeAnnouncementRepository()
    private val fakeTaskRepo = FakeTaskRepository()
    private val fakeStorage = FakeSecureCredentialStorage()

    private var timetableDeleteCalls = 0
    private var courseDeleteCalls = 0
    private var announcementDeleteCalls = 0
    private var taskDeleteCalls = 0
    private var taskDeleteSyncedOnlyCalls = 0
    private var materialDeleteCalls = 0
    private var reminderCancelCalls = 0
    private var reminderRescheduleCalls = 0

    private fun createFakeContext(): Context {
        return tw.edu.irika.nttueclass.testutil.FakeContext()
    }

    private fun createFakeTimetableDao(): TimetableDao {
        val handler = InvocationHandler { _, method, _ ->
            when (method.name) {
                "deleteAll" -> {
                    timetableDeleteCalls++
                    null
                }
                "getAllSlotsList" -> emptyList<tw.edu.irika.nttueclass.data.local.db.entity.TimetableSlotEntity>()
                else -> null
            }
        }
        return Proxy.newProxyInstance(TimetableDao::class.java.classLoader, arrayOf(TimetableDao::class.java), handler) as TimetableDao
    }

    private fun createFakeCourseDao(): CourseDao {
        val handler = InvocationHandler { _, method, _ ->
            if (method.name == "deleteAll") courseDeleteCalls++
            null
        }
        return Proxy.newProxyInstance(CourseDao::class.java.classLoader, arrayOf(CourseDao::class.java), handler) as CourseDao
    }

    private fun createFakeAnnouncementDao(): AnnouncementDao {
        val handler = InvocationHandler { _, method, _ ->
            if (method.name == "deleteAll") announcementDeleteCalls++
            null
        }
        return Proxy.newProxyInstance(AnnouncementDao::class.java.classLoader, arrayOf(AnnouncementDao::class.java), handler) as AnnouncementDao
    }

    private fun createFakeTaskDao(): TaskDao {
        val handler = InvocationHandler { _, method, _ ->
            when (method.name) {
                "deleteAll" -> taskDeleteCalls++
                "deleteSyncedOnly" -> taskDeleteSyncedOnlyCalls++
            }
            null
        }
        return Proxy.newProxyInstance(TaskDao::class.java.classLoader, arrayOf(TaskDao::class.java), handler) as TaskDao
    }

    private fun createFakeMaterialDao(): CourseMaterialDao {
        val handler = InvocationHandler { _, method, _ ->
            if (method.name == "deleteAll") materialDeleteCalls++
            null
        }
        return Proxy.newProxyInstance(CourseMaterialDao::class.java.classLoader, arrayOf(CourseMaterialDao::class.java), handler) as CourseMaterialDao
    }

    private fun createCoordinator(): DataSyncCoordinator {
        return DataSyncCoordinator(
            context = createFakeContext(),
            timetableRepository = fakeTimetableRepo,
            courseRepository = fakeCourseRepo,
            announcementRepository = fakeAnnouncementRepo,
            taskRepository = fakeTaskRepo,
            timetableDao = createFakeTimetableDao(),
            courseDao = createFakeCourseDao(),
            announcementDao = createFakeAnnouncementDao(),
            taskDao = createFakeTaskDao(),
            courseMaterialDao = createFakeMaterialDao(),
            storage = fakeStorage,
            dispatchers = TestDispatcherProvider(),
            onRescheduleReminders = { reminderRescheduleCalls++ },
            onCancelReminders = { reminderCancelCalls++ }
        )
    }

    @Test
    fun testSyncAllDataSucceedsWhenAtLeastOneModuleSucceeds() = runTest {
        fakeTimetableRepo.syncResult = true
        fakeCourseRepo.syncResult = false
        fakeAnnouncementRepo.syncResult = false
        fakeTaskRepo.syncResult = false

        val coordinator = createCoordinator()
        val result = coordinator.syncAllData()

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().refreshedTimetable)
        assertEquals(1, reminderRescheduleCalls)
        assertTrue(fakeStorage.getLastSyncTimestamp() > 0L)
    }

    @Test
    fun testSyncAllDataFailsWhenAllModulesFail() = runTest {
        fakeTimetableRepo.syncResult = false
        fakeCourseRepo.syncResult = false
        fakeAnnouncementRepo.syncResult = false
        fakeTaskRepo.syncResult = false

        val coordinator = createCoordinator()
        val result = coordinator.syncAllData()

        assertTrue(result.isFailure)
        assertEquals("無法從學校伺服器取得最新資料，請檢查網路連線", result.exceptionOrNull()?.message)
    }

    @Test
    fun testClearAllDataPreservesManualTasksByDefaultAndDeletesAllWhenRequested() = runTest {
        val coordinator = createCoordinator()
        coordinator.clearAllData()

        assertEquals(1, timetableDeleteCalls)
        assertEquals(1, courseDeleteCalls)
        assertEquals(1, announcementDeleteCalls)
        assertEquals(0, taskDeleteCalls)
        assertEquals(1, taskDeleteSyncedOnlyCalls)
        assertEquals(1, materialDeleteCalls)
        assertEquals(1, reminderCancelCalls)

        coordinator.clearAllData(clearManualData = true)
        assertEquals(1, taskDeleteCalls)
    }

    @Test
    fun testSyncSummaryUsesTraditionalChineseLabels() = runTest {
        fakeTimetableRepo.syncResult = true
        fakeCourseRepo.syncResult = false
        fakeAnnouncementRepo.syncResult = true
        fakeTaskRepo.syncResult = false

        val coordinator = createCoordinator()
        val summary = coordinator.syncAllData().getOrThrow()

        assertEquals(listOf("課表", "公告"), summary.succeeded)
        assertEquals(setOf("課程", "作業"), summary.failed.keys)
        assertEquals("未取得課程資料", summary.failed["課程"])
        assertEquals("未取得作業資料", summary.failed["作業"])
    }

    @Test
    fun testSyncAllDataRethrowsCancellationExceptionFromTimetable() = runTest {
        val cancellingTimetableRepo = object : tw.edu.irika.nttueclass.domain.repository.ITimetableRepository {
            override fun getTimetableStream() = fakeTimetableRepo.getTimetableStream()
            override suspend fun syncTimetable(): Boolean = throw CancellationException("cancelled")
            override suspend fun addTimetableSlot(slot: tw.edu.irika.nttueclass.domain.model.TimetableSlot) {}
            override suspend fun deleteTimetableSlot(dayOfWeek: Int, periodNumber: Int) {}
        }

        val coordinator = DataSyncCoordinator(
            context = createFakeContext(),
            timetableRepository = cancellingTimetableRepo,
            courseRepository = fakeCourseRepo,
            announcementRepository = fakeAnnouncementRepo,
            taskRepository = fakeTaskRepo,
            timetableDao = createFakeTimetableDao(),
            courseDao = createFakeCourseDao(),
            announcementDao = createFakeAnnouncementDao(),
            taskDao = createFakeTaskDao(),
            courseMaterialDao = createFakeMaterialDao(),
            storage = fakeStorage,
            dispatchers = TestDispatcherProvider(),
            onRescheduleReminders = { reminderRescheduleCalls++ },
            onCancelReminders = { reminderCancelCalls++ }
        )

        try {
            coordinator.syncAllData()
            fail("Expected CancellationException to be rethrown")
        } catch (_: CancellationException) {
            // Expected
        }
    }

    @Test
    fun testSyncAllDataRethrowsCancellationExceptionFromRescheduleCallback() = runTest {
        fakeTimetableRepo.syncResult = true
        val coordinator = DataSyncCoordinator(
            context = createFakeContext(),
            timetableRepository = fakeTimetableRepo,
            courseRepository = fakeCourseRepo,
            announcementRepository = fakeAnnouncementRepo,
            taskRepository = fakeTaskRepo,
            timetableDao = createFakeTimetableDao(),
            courseDao = createFakeCourseDao(),
            announcementDao = createFakeAnnouncementDao(),
            taskDao = createFakeTaskDao(),
            courseMaterialDao = createFakeMaterialDao(),
            storage = fakeStorage,
            dispatchers = TestDispatcherProvider(),
            onRescheduleReminders = { throw CancellationException("reschedule cancelled") },
            onCancelReminders = { reminderCancelCalls++ }
        )

        try {
            coordinator.syncAllData()
            fail("Expected CancellationException from reschedule callback to be rethrown")
        } catch (_: CancellationException) {
            // Expected
        }
    }
}
