package tw.edu.irika.nttueclass.worker

import androidx.work.ListenableWorker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.db.dao.AnnouncementDao
import tw.edu.irika.nttueclass.data.local.db.dao.NotifiedEventDao
import tw.edu.irika.nttueclass.data.local.db.dao.TaskDao
import tw.edu.irika.nttueclass.data.local.db.entity.AnnouncementEntity
import tw.edu.irika.nttueclass.data.local.db.entity.NotifiedEventEntity
import tw.edu.irika.nttueclass.data.local.db.entity.TaskEntity
import tw.edu.irika.nttueclass.data.local.preferences.NotificationPreferences
import tw.edu.irika.nttueclass.data.repository.SessionExpiredException
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.repository.SyncSummary
import tw.edu.irika.nttueclass.notification.ClassReminderPlanner
import tw.edu.irika.nttueclass.testutil.FakeAuthSessionManager
import tw.edu.irika.nttueclass.testutil.FakeDataSyncCoordinator
import java.io.IOException
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

class EclassSyncWorkerLogicTest {

    private class Harness(
        initialState: SessionState = SessionState.Authenticated("11411188")
    ) {
        val authSessionManager = FakeAuthSessionManager(initialState)
        val syncCoordinator = FakeDataSyncCoordinator()
        val notifiedStore = linkedMapOf<String, NotifiedEventEntity>()
        val announcements = mutableListOf<AnnouncementEntity>()
        val tasks = mutableListOf<TaskEntity>()

        var authReauthShown = 0
        val announcementSummaries = mutableListOf<Pair<Int, String>>()
        val individualAnnouncements = mutableListOf<Announcement>()
        val taskAlerts = mutableListOf<Pair<TaskItem, Int>>()
        var cancelPeriodicSyncCalls = 0
        var cancelAllRemindersCalls = 0

        private val notifiedEventDao: NotifiedEventDao = Proxy.newProxyInstance(
            NotifiedEventDao::class.java.classLoader,
            arrayOf(NotifiedEventDao::class.java),
            InvocationHandler { _, method, args ->
                when (method.name) {
                    "exists" -> notifiedStore.containsKey(args[0] as String)
                    "insert" -> {
                        val e = args[0] as NotifiedEventEntity
                        notifiedStore[e.eventKey] = e
                        Unit
                    }
                    "insertAll" -> {
                        @Suppress("UNCHECKED_CAST")
                        (args[0] as List<NotifiedEventEntity>).forEach { notifiedStore[it.eventKey] = it }
                        Unit
                    }
                    "deleteByPrefix" -> {
                        val prefix = args[0] as String
                        notifiedStore.keys.removeAll { it.startsWith(prefix) }
                        Unit
                    }
                    "deleteOlderThan" -> {
                        val cutoff = args[0] as Long
                        notifiedStore.entries.removeAll { it.value.notifiedAtMillis < cutoff }
                        Unit
                    }
                    "deleteAll" -> {
                        notifiedStore.clear()
                        Unit
                    }
                    else -> null
                }
            }
        ) as NotifiedEventDao

        private val announcementDao: AnnouncementDao = Proxy.newProxyInstance(
            AnnouncementDao::class.java.classLoader,
            arrayOf(AnnouncementDao::class.java),
            InvocationHandler { _, method, _ ->
                if (method.name == "getAllAnnouncementsList") announcements.toList() else null
            }
        ) as AnnouncementDao

        private val taskDao: TaskDao = Proxy.newProxyInstance(
            TaskDao::class.java.classLoader,
            arrayOf(TaskDao::class.java),
            InvocationHandler { _, method, _ ->
                if (method.name == "getAllTasksList") tasks.toList() else null
            }
        ) as TaskDao

        suspend fun run(
            notifPrefs: NotificationPreferences = NotificationPreferences(),
            nowMillis: Long = 1_700_000_000_000L,
            quietNow: Boolean = false
        ): ListenableWorker.Result = EclassSyncWorker.executeSyncWork(
            authSessionManager = authSessionManager,
            dataSyncCoordinator = syncCoordinator,
            notifPrefs = notifPrefs,
            notifiedEventDao = notifiedEventDao,
            announcementDao = announcementDao,
            taskDao = taskDao,
            onShowAuthReauth = { authReauthShown++ },
            onShowAnnouncementSummary = { count, title -> announcementSummaries.add(count to title) },
            onShowAnnouncement = { individualAnnouncements.add(it) },
            onShowTaskAlert = { task, milestone -> taskAlerts.add(task to milestone) },
            onCancelPeriodicSync = { cancelPeriodicSyncCalls++ },
            onCancelAllReminders = { cancelAllRemindersCalls++ },
            nowMillis = nowMillis,
            isQuietNow = { quietNow }
        )
    }

    private fun sampleAnnouncement(id: String, title: String, isUnread: Boolean = true, isRead: Boolean = false) =
        AnnouncementEntity(
            id = id,
            courseId = "c1",
            courseName = "資料結構",
            title = title,
            date = "2026-10-12",
            author = "陳教授",
            contentSummary = "摘要",
            isUnread = isUnread,
            hasAttachment = false,
            isRead = isRead
        )

    @Test
    fun authExpiryPostsSingleDedupedAlertAndPausesSyncWithoutRetrying() = runTest {
        val h = Harness()
        h.syncCoordinator.syncResult = Result.failure(SessionExpiredException("expired"))

        val first = h.run()
        val second = h.run()

        assertEquals(ListenableWorker.Result.success(), first)
        assertEquals(ListenableWorker.Result.success(), second)
        assertEquals(1, h.authReauthShown)
        assertEquals(2, h.cancelPeriodicSyncCalls)
        assertEquals(2, h.cancelAllRemindersCalls)
        assertTrue(h.notifiedStore.containsKey(ClassReminderPlanner.AUTH_REAUTH_KEY))
    }

    @Test
    fun partialSummaryWithAuthErrorAlsoPausesSyncWithoutRetrying() = runTest {
        val h = Harness()
        h.syncCoordinator.syncResult = Result.success(
            SyncSummary(
                succeeded = listOf("課表"),
                failed = mapOf("公告" to "登入已逾期"),
                authError = SessionExpiredException("expired")
            )
        )

        val result = h.run(NotificationPreferences(authAlertEnabled = false))

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(0, h.authReauthShown)
        assertEquals(1, h.cancelPeriodicSyncCalls)
        assertEquals(1, h.cancelAllRemindersCalls)
    }

    @Test
    fun transientNetworkFailureRetriesWithoutAlertingOrCancelingSync() = runTest {
        val h = Harness()
        h.syncCoordinator.syncResult = Result.failure(IOException("timeout"))

        val result = h.run()

        assertEquals(ListenableWorker.Result.retry(), result)
        assertEquals(0, h.authReauthShown)
        assertEquals(0, h.cancelPeriodicSyncCalls)
        assertEquals(0, h.cancelAllRemindersCalls)
    }

    @Test
    fun quietHoursSuppressesAlertsWhileSyncingDbAndClearingStaleAuthKey() = runTest {
        val h = Harness()
        h.notifiedStore[ClassReminderPlanner.AUTH_REAUTH_KEY] = NotifiedEventEntity(
            eventKey = ClassReminderPlanner.AUTH_REAUTH_KEY,
            eventType = EclassSyncWorker.EVENT_TYPE_AUTH,
            notifiedAtMillis = 1_699_000_000_000L
        )
        h.announcements.add(sampleAnnouncement("a1", "新公告"))
        h.tasks.add(
            TaskEntity(
                id = "t1",
                courseId = "c1",
                courseName = "資料結構",
                title = "作業一",
                type = "ASSIGNMENT",
                dueDateTime = "",
                remainingHours = 20L,
                status = "WARNING",
                score = null,
                isSubmitted = false
            )
        )

        val result = h.run(quietNow = true)

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, h.syncCoordinator.syncCalls)
        assertTrue(!h.notifiedStore.containsKey(ClassReminderPlanner.AUTH_REAUTH_KEY))
        assertTrue(h.announcementSummaries.isEmpty())
        assertTrue(h.individualAnnouncements.isEmpty())
        assertTrue(h.taskAlerts.isEmpty())
    }

    @Test
    fun announcementBundlingSendsSummaryForMultipleUnreadAndDeduplicatesNextRun() = runTest {
        val h = Harness()
        h.announcements.add(sampleAnnouncement("a1", "期中考通知"))
        h.announcements.add(sampleAnnouncement("a2", "教室異動"))
        h.announcements.add(sampleAnnouncement("a3", "已讀公告", isUnread = false, isRead = true))

        val prefs = NotificationPreferences(announcementAlertEnabled = true, bundleAnnouncements = true)
        assertEquals(ListenableWorker.Result.success(), h.run(notifPrefs = prefs))
        assertEquals(listOf(2 to "期中考通知"), h.announcementSummaries)
        assertTrue(h.individualAnnouncements.isEmpty())

        // Second run must not re-notify
        assertEquals(ListenableWorker.Result.success(), h.run(notifPrefs = prefs))
        assertEquals(1, h.announcementSummaries.size)
        assertTrue(h.individualAnnouncements.isEmpty())
    }

    @Test
    fun announcementUnbundledSendsIndividualNotificationsAndSingleUnreadAlsoIndividual() = runTest {
        val hUnbundled = Harness()
        hUnbundled.announcements.add(sampleAnnouncement("a1", "公告甲"))
        hUnbundled.announcements.add(sampleAnnouncement("a2", "公告乙"))
        hUnbundled.run(NotificationPreferences(announcementAlertEnabled = true, bundleAnnouncements = false))
        assertTrue(hUnbundled.announcementSummaries.isEmpty())
        assertEquals(listOf("a1", "a2"), hUnbundled.individualAnnouncements.map { it.id })

        val hSingle = Harness()
        hSingle.announcements.add(sampleAnnouncement("a9", "單一公告"))
        hSingle.run(NotificationPreferences(announcementAlertEnabled = true, bundleAnnouncements = true))
        assertTrue(hSingle.announcementSummaries.isEmpty())
        assertEquals(listOf("a9"), hSingle.individualAnnouncements.map { it.id })
    }

    @Test
    fun taskAlertTriggersOnceForEnabledMilestoneAndSkipsSubmittedOrOverdue() = runTest {
        val h = Harness()
        h.tasks.add(
            TaskEntity(
                id = "t_due",
                courseId = "c1",
                courseName = "演算法",
                title = "Lab 1",
                type = "ASSIGNMENT",
                dueDateTime = "",
                remainingHours = 20L,
                status = "WARNING",
                score = null,
                isSubmitted = false
            )
        )
        h.tasks.add(
            TaskEntity(
                id = "t_done",
                courseId = "c1",
                courseName = "演算法",
                title = "Lab 0",
                type = "ASSIGNMENT",
                dueDateTime = "",
                remainingHours = 5L,
                status = "COMPLETED",
                score = "100",
                isSubmitted = true
            )
        )
        h.tasks.add(
            TaskEntity(
                id = "t_overdue",
                courseId = "c1",
                courseName = "演算法",
                title = "Old Lab",
                type = "ASSIGNMENT",
                dueDateTime = "",
                remainingHours = -2L,
                status = "OVERDUE",
                score = null,
                isSubmitted = false
            )
        )

        val prefs = NotificationPreferences(
            taskAlertEnabled = true,
            taskAlertMilestonesHours = setOf(24, 6)
        )
        h.run(notifPrefs = prefs)
        h.run(notifPrefs = prefs)

        assertEquals(1, h.taskAlerts.size)
        assertEquals("t_due", h.taskAlerts.single().first.id)
        assertEquals(24, h.taskAlerts.single().second)
    }

    @Test
    fun taskAlertSkipsIgnoredTasks() = runTest {
        val h = Harness()
        h.tasks.add(
            TaskEntity(
                id = "t_ignored",
                courseId = "c1",
                courseName = "演算法",
                title = "Ignored Lab",
                type = "ASSIGNMENT",
                dueDateTime = "",
                remainingHours = 10L,
                status = "URGENT",
                score = null,
                isSubmitted = false,
                isIgnored = true
            )
        )

        val prefs = NotificationPreferences(
            taskAlertEnabled = true,
            taskAlertMilestonesHours = setOf(24, 3)
        )
        h.run(notifPrefs = prefs)

        assertTrue(h.taskAlerts.isEmpty())
    }

    @Test
    fun taskAlertSkipsManualExamsToAvoidDuplicateWithLocalAlarm() = runTest {
        val h = Harness()
        h.tasks.add(
            TaskEntity(
                id = "manual_exam_1",
                courseId = "c1",
                courseName = "演算法",
                title = "期中考",
                type = "EXAM",
                dueDateTime = "",
                remainingHours = 12L,
                status = "URGENT",
                score = null,
                isSubmitted = false,
                isManual = true
            )
        )

        val prefs = NotificationPreferences(
            taskAlertEnabled = true,
            taskAlertMilestonesHours = setOf(72, 24, 3)
        )
        h.run(notifPrefs = prefs)

        assertTrue(h.taskAlerts.isEmpty())
    }
}
