package tw.edu.irika.nttueclass.notification

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.data.local.db.entity.TimetableSlotEntity
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import tw.edu.irika.nttueclass.testutil.FakeContext
import tw.edu.irika.nttueclass.testutil.FakeIntent
import java.io.File
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class ClassReminderReceiverTest {

    private class FakeAuthSessionManager(var authenticated: Boolean) : IAuthSessionManager {
        private val _state = MutableStateFlow<SessionState>(
            if (authenticated) SessionState.Authenticated("11411188") else SessionState.LoggedOut
        )
        override val sessionState: StateFlow<SessionState> = _state
        override fun isAuthenticated(): Boolean = authenticated
        override fun currentStudentId(): String? = if (authenticated) "11411188" else null
        override fun isAutoReloginCircuitBroken(): Boolean = false
        override fun tripAutoReloginCircuitBreaker() {}
        override fun resetAutoReloginCircuitBreaker() {}
        override fun onLoginSuccess(studentId: String) { authenticated = true }
        override fun onAuthenticating() {}
        override fun onRefreshing(studentId: String) {}
        override fun onRefreshSucceeded(studentId: String) {}
        override fun onReauthRequired(studentId: String, reason: ReauthReason) { authenticated = false }
        override fun onLockedOut(studentId: String?, unlockAtMillis: Long) { authenticated = false }
        override fun onLoggedOut() { authenticated = false }
    }

    private class SpyNotificationHelper : NotificationHelper(FakeContext()) {
        val notifiedSlots = mutableListOf<Triple<TimetableSlot, String, Int>>()
        override fun showClassReminderNotification(slot: TimetableSlot, startTime: String, leadMinutes: Int) {
            notifiedSlots.add(Triple(slot, startTime, leadMinutes))
        }
    }

    private class SpyScheduler(
        auth: IAuthSessionManager,
        dispatchers: DispatcherProvider
    ) : ClassReminderScheduler(
        context = FakeContext(),
        timetableDao = createFakeDao(emptyList()),
        authSessionManager = auth,
        prefsRepository = sharedPrefsRepo,
        dispatchers = dispatchers
    ) {
        var cancelAllCalls = 0
        val cancelledSlots = mutableListOf<Pair<Int, Int>>()
        val rescheduledSlots = mutableListOf<Pair<TimetableSlot, Long>>()

        override fun cancelAllReminders() {
            cancelAllCalls++
        }

        override fun cancelSlotReminder(dayOfWeek: Int, periodNumber: Int) {
            cancelledSlots.add(dayOfWeek to periodNumber)
        }

        override fun scheduleSlotNextWeek(slot: TimetableSlot, leadMinutes: Long) {
            rescheduledSlots.add(slot to leadMinutes)
        }
    }

    private fun testDispatchers(dispatcher: CoroutineDispatcher) = object : DispatcherProvider {
        override val io = dispatcher
        override val default = dispatcher
        override val main = dispatcher
    }

    private fun buildReceiver(
        authenticated: Boolean,
        dbSlots: List<TimetableSlotEntity>,
        dispatcher: CoroutineDispatcher
    ): Triple<ClassReminderReceiver, SpyNotificationHelper, SpyScheduler> {
        val auth = FakeAuthSessionManager(authenticated)
        val dispatchers = testDispatchers(dispatcher)
        val notifier = SpyNotificationHelper()
        val scheduler = SpyScheduler(auth, dispatchers)
        val receiver = ClassReminderReceiver().apply {
            timetableDao = createFakeDao(dbSlots)
            authSessionManager = auth
            prefsRepository = sharedPrefsRepo
            notificationHelper = notifier
            classReminderScheduler = scheduler
            this.dispatchers = dispatchers
        }
        return Triple(receiver, notifier, scheduler)
    }

    @Test
    fun invalidDayAndPeriodReturnsEarlyWithoutAction() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val (receiver, notifier, scheduler) = buildReceiver(true, emptyList(), dispatcher)
        val intent = FakeIntent().apply {
            putExtra(ClassReminderReceiver.EXTRA_DAY_OF_WEEK, -1)
            putExtra(ClassReminderReceiver.EXTRA_PERIOD_NUMBER, 99)
        }

        receiver.handleReminder(intent)

        assertTrue(notifier.notifiedSlots.isEmpty())
        assertEquals(0, scheduler.cancelAllCalls)
        assertTrue(scheduler.rescheduledSlots.isEmpty())
    }

    @Test
    fun loggedOutCancelsAllRemindersAndDoesNotNotify() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val (receiver, notifier, scheduler) = buildReceiver(false, emptyList(), dispatcher)
        val intent = FakeIntent().apply {
            putExtra(ClassReminderReceiver.EXTRA_DAY_OF_WEEK, 1)
            putExtra(ClassReminderReceiver.EXTRA_PERIOD_NUMBER, 1)
        }

        receiver.handleReminder(intent)

        assertTrue(notifier.notifiedSlots.isEmpty())
        assertEquals(1, scheduler.cancelAllCalls)
        assertTrue(scheduler.rescheduledSlots.isEmpty())
    }

    @Test
    fun missingDbSlotCancelsThatSlotAndDoesNotNotify() = runTest {
        sharedPrefsRepo.setClassReminderEnabled(true)
        sharedPrefsRepo.setQuietHoursEnabled(false)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val (receiver, notifier, scheduler) = buildReceiver(true, emptyList(), dispatcher)
        val intent = FakeIntent().apply {
            putExtra(ClassReminderReceiver.EXTRA_DAY_OF_WEEK, 3)
            putExtra(ClassReminderReceiver.EXTRA_PERIOD_NUMBER, 2)
        }

        receiver.handleReminder(intent)

        assertTrue(notifier.notifiedSlots.isEmpty())
        assertEquals(listOf(3 to 2), scheduler.cancelledSlots)
        assertTrue(scheduler.rescheduledSlots.isEmpty())
    }

    @Test
    fun validSlotNotifiesUsingDbDataAndReschedulesNextWeek() = runTest {
        sharedPrefsRepo.setClassReminderEnabled(true)
        sharedPrefsRepo.setClassReminderLeadMinutes(10)
        sharedPrefsRepo.setQuietHoursEnabled(false)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dbSlot = TimetableSlotEntity("3_3", 3, 3, "c1", "軟體工程", "資工館 301", "李教授")
        val (receiver, notifier, scheduler) = buildReceiver(true, listOf(dbSlot), dispatcher)
        val intent = FakeIntent().apply {
            putExtra(ClassReminderReceiver.EXTRA_DAY_OF_WEEK, 3)
            putExtra(ClassReminderReceiver.EXTRA_PERIOD_NUMBER, 3)
            putExtra(ClassReminderReceiver.EXTRA_COURSE_NAME, "舊課程名稱")
        }

        receiver.handleReminder(intent)

        assertEquals(1, notifier.notifiedSlots.size)
        val (slot, startTime, leadMinutes) = notifier.notifiedSlots.first()
        assertEquals("軟體工程", slot.courseName)
        assertEquals("10:10", startTime)
        assertEquals(10, leadMinutes)
        assertEquals(1, scheduler.rescheduledSlots.size)
        assertEquals(10L, scheduler.rescheduledSlots.first().second)
    }

    @Test
    fun quietHoursSuppressesNotificationButStillReschedulesNextWeek() = runTest {
        val now = java.time.LocalTime.now()
        val start = now.minusHours(1)
        val end = now.plusHours(1)
        sharedPrefsRepo.setClassReminderEnabled(true)
        sharedPrefsRepo.setClassReminderLeadMinutes(15)
        sharedPrefsRepo.setQuietHoursEnabled(true)
        sharedPrefsRepo.setQuietStartHour(start.hour)
        sharedPrefsRepo.setQuietStartMinute(start.minute)
        sharedPrefsRepo.setQuietEndHour(end.hour)
        sharedPrefsRepo.setQuietEndMinute(end.minute)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dbSlot = TimetableSlotEntity("3_3", 3, 3, "c1", "軟體工程", "資工館 301", "李教授")
        val (receiver, notifier, scheduler) = buildReceiver(true, listOf(dbSlot), dispatcher)
        val intent = FakeIntent().apply {
            putExtra(ClassReminderReceiver.EXTRA_DAY_OF_WEEK, 3)
            putExtra(ClassReminderReceiver.EXTRA_PERIOD_NUMBER, 3)
        }

        receiver.handleReminder(intent)

        assertTrue(notifier.notifiedSlots.isEmpty())
        assertEquals(1, scheduler.rescheduledSlots.size)
    }

    companion object {
        private val tempDir: File by lazy {
            Files.createTempDirectory("nttu-notif-test").toFile().apply { deleteOnExit() }
        }

        private val sharedContext = object : FakeContext() {
            override fun getFilesDir(): File = tempDir
            override fun getCacheDir(): File = tempDir
        }

        private val sharedPrefsRepo: AppPreferencesRepository by lazy {
            AppPreferencesRepository(
                context = sharedContext,
                dispatchers = object : DispatcherProvider {
                    override val io = kotlinx.coroutines.Dispatchers.IO
                    override val default = kotlinx.coroutines.Dispatchers.Default
                    override val main = kotlinx.coroutines.Dispatchers.Main
                }
            )
        }

        private fun createFakeDao(slots: List<TimetableSlotEntity>): TimetableDao {
            val handler = InvocationHandler { _, method, _ ->
                when (method.name) {
                    "getAllSlotsList" -> slots
                    "getAllSlots" -> flowOf(slots)
                    else -> null
                }
            }
            return Proxy.newProxyInstance(
                TimetableDao::class.java.classLoader,
                arrayOf(TimetableDao::class.java),
                handler
            ) as TimetableDao
        }
    }
}
