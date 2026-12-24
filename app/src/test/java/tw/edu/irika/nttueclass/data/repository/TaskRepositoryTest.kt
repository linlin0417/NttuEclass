package tw.edu.irika.nttueclass.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.db.dao.CourseDao
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.db.entity.CourseEntity
import tw.edu.irika.nttueclass.data.local.db.entity.TaskEntity
import tw.edu.irika.nttueclass.data.remote.auth.AuthLockoutManager
import tw.edu.irika.nttueclass.data.remote.auth.AuthManager
import tw.edu.irika.nttueclass.data.remote.client.NttuCookieJar
import tw.edu.irika.nttueclass.testutil.FakeAuthSessionManager
import tw.edu.irika.nttueclass.testutil.FakeCourseRepository
import tw.edu.irika.nttueclass.testutil.FakeSecureCredentialStorage
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import tw.edu.irika.nttueclass.testutil.createFakePrefs
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import javax.inject.Provider

class TaskRepositoryTest {

    private val fakeStorage = FakeSecureCredentialStorage()
    private val fakeCourseRepo = FakeCourseRepository()

    private fun createFakeTaskDao(tasks: MutableList<TaskEntity>): TaskDao {
        val handler = InvocationHandler { _, method, args ->
            when (method.name) {
                "getAllTasks" -> flowOf(tasks.toList())
                "getAllTasksList" -> tasks.toList()
                "updateDetail" -> {
                    val id = args[0] as String
                    val content = args[1] as String
                    val attachmentsJson = args[2] as String
                    val idx = tasks.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        tasks[idx] = tasks[idx].copy(content = content, attachmentsJson = attachmentsJson)
                    }
                    Unit
                }
                "setIgnored" -> {
                    val id = args[0] as String
                    val ignored = args[1] as Boolean
                    val idx = tasks.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        tasks[idx] = tasks[idx].copy(isIgnored = ignored)
                    }
                    Unit
                }
                "upsertTask" -> {
                    val entity = args[0] as TaskEntity
                    val idx = tasks.indexOfFirst { it.id == entity.id }
                    if (idx >= 0) tasks[idx] = entity else tasks.add(entity)
                    Unit
                }
                "getById" -> {
                    val id = args[0] as String
                    tasks.firstOrNull { it.id == id }
                }
                "getManualTasksList" -> tasks.filter { it.isManual }
                "deleteById" -> {
                    val id = args[0] as String
                    tasks.removeAll { it.id == id }
                    Unit
                }
                "deleteSyncedOnly" -> {
                    tasks.removeAll { !it.isManual }
                    Unit
                }
                "insertAll" -> {
                    @Suppress("UNCHECKED_CAST")
                    val list = args[0] as List<TaskEntity>
                    list.forEach { entity ->
                        val idx = tasks.indexOfFirst { it.id == entity.id }
                        if (idx >= 0) tasks[idx] = entity else tasks.add(entity)
                    }
                    Unit
                }
                "deleteAll" -> {
                    tasks.clear()
                    Unit
                }
                else -> null
            }
        }
        return Proxy.newProxyInstance(
            TaskDao::class.java.classLoader,
            arrayOf(TaskDao::class.java),
            handler
        ) as TaskDao
    }

    private fun createFakeCourseDao(courses: List<CourseEntity> = emptyList()): CourseDao {
        val handler = InvocationHandler { _, method, _ ->
            when (method.name) {
                "getAllCoursesList" -> courses
                else -> null
            }
        }
        return Proxy.newProxyInstance(
            CourseDao::class.java.classLoader,
            arrayOf(CourseDao::class.java),
            handler
        ) as CourseDao
    }

    private fun createSessionManager(): SessionManager {
        val authManager = AuthManager(
            client = OkHttpClient(),
            cookieJar = NttuCookieJar(),
            lockoutManager = AuthLockoutManager(createFakePrefs()),
            secureStorage = fakeStorage
        )
        return SessionManager(
            client = OkHttpClient(),
            cookieJar = NttuCookieJar(),
            storage = fakeStorage,
            authManager = authManager,
            authSessionManager = FakeAuthSessionManager(),
            dispatchers = TestDispatcherProvider()
        )
    }

    @Test
    fun testGetTasksStreamFiltersWhenLoggedOut() = runTest {
        val taskEntities = mutableListOf(
            TaskEntity(
                id = "t1",
                courseId = "c1",
                courseName = "演算法",
                title = "作業 1",
                type = "ASSIGNMENT",
                dueDateTime = "2026/10/20 23:59",
                remainingHours = 50L,
                status = "PENDING",
                score = null,
                isSubmitted = false
            )
        )
        val fakeTaskDao = createFakeTaskDao(taskEntities)
        val fakeCourseDao = createFakeCourseDao()
        val sessionManager = createSessionManager()

        val repo = TaskRepository(
            taskDao = fakeTaskDao,
            courseDao = fakeCourseDao,
            sessionManager = sessionManager,
            storage = fakeStorage,
            courseRepositoryProvider = Provider { fakeCourseRepo },
            dispatchers = TestDispatcherProvider()
        )

        // 1. 未登入狀態 -> 應遮蔽任務資料
        val loggedOut = repo.getTasksStream().first()
        assertTrue(loggedOut.isEmpty())

        // 2. 登入狀態 -> 正確轉換為 TaskItem
        fakeStorage.saveCredentials("11411188", "pass")
        val loggedIn = repo.getTasksStream().first()
        assertEquals(1, loggedIn.size)
        assertEquals("作業 1", loggedIn[0].title)
        assertEquals("演算法", loggedIn[0].courseName)
    }

    @Test
    fun testSyncTasksWithEmptyCoursesReturnsFalse() = runTest {
        val fakeTaskDao = createFakeTaskDao(mutableListOf())
        val fakeCourseDao = createFakeCourseDao(emptyList())
        val sessionManager = createSessionManager()
        fakeStorage.saveCredentials("11411188", "pass")

        val repo = TaskRepository(
            taskDao = fakeTaskDao,
            courseDao = fakeCourseDao,
            sessionManager = sessionManager,
            storage = fakeStorage,
            courseRepositoryProvider = Provider { fakeCourseRepo },
            dispatchers = TestDispatcherProvider()
        )

        val result = repo.syncTasks()
        assertEquals(false, result)
    }

    @Test
    fun testSetTaskIgnoredPersistsAndTriggersCounterUpdate() = runTest {
        val taskEntities = mutableListOf(
            TaskEntity(
                id = "t1",
                courseId = "101",
                courseName = "演算法",
                title = "作業 1",
                type = "ASSIGNMENT",
                dueDateTime = "2026/12/25 23:59",
                remainingHours = 50L,
                status = "PENDING",
                score = null,
                isSubmitted = false,
                isIgnored = false
            )
        )
        var counterUpdates = 0
        val countingCourseRepo = object : tw.edu.irika.nttueclass.domain.repository.ICourseRepository {
            override fun getCoursesStream() = fakeCourseRepo.getCoursesStream()
            override suspend fun syncCourses() = true
            override suspend fun addCourse(course: tw.edu.irika.nttueclass.domain.model.Course) {}
            override suspend fun deleteCourse(courseId: String) {}
            override suspend fun crossEnrichCoursesAndTimetable() {}
            override suspend fun updateCourseCounters() { counterUpdates++ }
        }
        val repo = TaskRepository(
            taskDao = createFakeTaskDao(taskEntities),
            courseDao = createFakeCourseDao(),
            sessionManager = createSessionManager(),
            storage = fakeStorage,
            courseRepositoryProvider = Provider { countingCourseRepo },
            dispatchers = TestDispatcherProvider()
        )
        fakeStorage.saveCredentials("11411188", "pass")

        repo.setTaskIgnored("t1", true)
        assertTrue(taskEntities[0].isIgnored)
        assertTrue(repo.getTasksStream().first()[0].isIgnored)
        assertEquals(1, counterUpdates)

        repo.setTaskIgnored("t1", false)
        assertEquals(false, taskEntities[0].isIgnored)
        assertEquals(2, counterUpdates)
    }

    @Test
    fun testSyncTasksPreservesIgnoredFlag() = runTest {
        val taskEntities = mutableListOf(
            TaskEntity(
                id = "101_ASSIGNMENT_55",
                courseId = "101",
                courseName = "演算法",
                title = "作業 1",
                type = "ASSIGNMENT",
                dueDateTime = "2026/12/25 23:59",
                remainingHours = 50L,
                status = "PENDING",
                score = null,
                isSubmitted = false,
                isIgnored = true
            )
        )
        val courses = listOf(CourseEntity("101", "CS101", "演算法", "陳老師", "R101", 3, "115-1"))
        val html = """
            <table class="table">
              <thead><tr><th>名稱</th><th>截止期限</th><th>繳交狀態</th></tr></thead>
              <tbody>
                <tr>
                  <td><a href="/course/homework/55">作業 1</a></td>
                  <td>2026/12/25 23:59</td>
                  <td>未繳交</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()
        val sessionManager = tw.edu.irika.nttueclass.testutil.FakeSessionManager(
            storage = fakeStorage,
            htmlToReturn = html
        )
        val repo = TaskRepository(
            taskDao = createFakeTaskDao(taskEntities),
            courseDao = createFakeCourseDao(courses),
            sessionManager = sessionManager,
            storage = fakeStorage,
            courseRepositoryProvider = Provider { fakeCourseRepo },
            dispatchers = TestDispatcherProvider()
        )
        fakeStorage.saveCredentials("11411188", "pass")

        val ok = repo.syncTasks()
        assertTrue(ok)
        val merged = taskEntities.firstOrNull { it.id == "101_ASSIGNMENT_55" }
        assertTrue(merged != null && merged.isIgnored)
    }

    @Test
    fun testManualExamsVisibleWhenLoggedOutAndPreservedDuringSync() = runTest {
        val taskEntities = mutableListOf<TaskEntity>()
        val syncedCourses = listOf(CourseEntity("101", "CS101", "演算法", "陳老師", "R101", 3, "115-1"))
        val html = """
            <table class="table">
              <thead><tr><th>名稱</th><th>截止期限</th><th>繳交狀態</th></tr></thead>
              <tbody>
                <tr>
                  <td><a href="/course/homework/99">遠端作業</a></td>
                  <td>2026/12/28 23:59</td>
                  <td>未繳交</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()
        val sessionManager = tw.edu.irika.nttueclass.testutil.FakeSessionManager(
            storage = fakeStorage,
            htmlToReturn = html
        )
        val repo = TaskRepository(
            taskDao = createFakeTaskDao(taskEntities),
            courseDao = createFakeCourseDao(syncedCourses),
            sessionManager = sessionManager,
            storage = fakeStorage,
            courseRepositoryProvider = Provider { fakeCourseRepo },
            dispatchers = TestDispatcherProvider()
        )

        // Add manual exam while logged out
        repo.upsertManualExam(
            tw.edu.irika.nttueclass.domain.model.TaskItem(
                id = "",
                courseId = "101",
                courseName = "演算法",
                title = "期中考",
                type = tw.edu.irika.nttueclass.domain.model.TaskType.EXAM,
                dueDateTime = "2026-12-30",
                remainingHours = 0L,
                status = tw.edu.irika.nttueclass.domain.model.TaskStatus.PENDING,
                startTime = "09:00",
                endTime = "10:30",
                location = "SEB104",
                isManual = true
            )
        )

        val loggedOutList = repo.getTasksStream().first()
        assertEquals(1, loggedOutList.size)
        assertEquals("期中考", loggedOutList[0].title)
        assertTrue(loggedOutList[0].isManual)
        assertTrue(loggedOutList[0].id.startsWith("manual_exam_"))

        // Log in and sync remote tasks: manual exam must remain intact
        fakeStorage.saveCredentials("11411188", "pass")
        val ok = repo.syncTasks()
        assertTrue(ok)
        val afterSync = repo.getTasksStream().first()
        assertTrue(afterSync.any { it.isManual && it.title == "期中考" })
        assertTrue(afterSync.any { !it.isManual && it.title == "遠端作業" })

        val examId = afterSync.first { it.isManual }.id
        repo.deleteManualExam(examId)
        assertTrue(repo.getTasksStream().first().none { it.id == examId })
    }
}
