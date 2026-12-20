package tw.edu.irika.nttueclass.presentation.timetable

import android.content.Context
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.db.dao.TimetableDao
import tw.edu.irika.nttueclass.data.local.preferences.AppPreferencesRepository
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import tw.edu.irika.nttueclass.testutil.FakeAuthSessionManager
import tw.edu.irika.nttueclass.testutil.FakeContext
import tw.edu.irika.nttueclass.testutil.FakeCourseRepository
import tw.edu.irika.nttueclass.testutil.FakeTimetableRepository
import tw.edu.irika.nttueclass.testutil.MainDispatcherRule
import tw.edu.irika.nttueclass.testutil.TestDispatcherProvider
import java.io.File
import java.lang.reflect.Proxy
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class TimetableViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeTimetableRepo = FakeTimetableRepository()
    private val fakeCourseRepo = FakeCourseRepository()
    private val testDispatchers = TestDispatcherProvider()
    private val fakeScheduler = FakeClassReminderScheduler()

    private fun createViewModel(
        today: LocalDate = LocalDate.of(2026, 10, 12), // Monday
        nowTime: LocalTime = LocalTime.of(12, 0)
    ): TimetableViewModel {
        return TimetableViewModel(
            timetableRepository = fakeTimetableRepo,
            courseRepository = fakeCourseRepo,
            classReminderScheduler = fakeScheduler,
            dispatchers = testDispatchers
        ).apply {
            todayProvider = { today }
            nowTimeProvider = { nowTime }
        }
    }

    @Test
    fun testInitialUiStateIsSuccessWithDefaultDay() = runTest {
        val slot = TimetableSlot(1, 1, "c1", "微積分", "E101", "張教授")
        fakeTimetableRepo.slotsFlow.value = listOf(slot)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertTrue(viewModel.uiState.value is TimetableUiState.Success)
        val state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals(1, state.slots.size)
        assertEquals("微積分", state.slots[0].courseName)
        assertFalse(state.isWeekView)
        assertNull(state.selectedSlotForDetail)
        assertEquals(SlotDialogState.Hidden, state.slotDialogState)

        job.cancel()
    }

    @Test
    fun testSelectDayAndToggleViewMode() = runTest {
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.selectDay(4)
        var state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals(4, state.selectedDay)

        viewModel.toggleViewMode()
        state = viewModel.uiState.value as TimetableUiState.Success
        assertTrue(state.isWeekView)

        viewModel.setWeekView(false)
        state = viewModel.uiState.value as TimetableUiState.Success
        assertFalse(state.isWeekView)

        viewModel.backToToday()
        state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals(viewModel.currentDayOfWeek, state.selectedDay)
        assertFalse(state.isWeekView)

        job.cancel()
    }

    @Test
    fun testBackToTodayResetsWeekViewAndSelectsRealSaturday() = runTest {
        val saturday = LocalDate.of(2026, 10, 17)
        assertEquals(DayOfWeek.SATURDAY, saturday.dayOfWeek)

        val viewModel = createViewModel(today = saturday)
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.selectDay(1)
        viewModel.setWeekView(true)
        var state = viewModel.uiState.value as TimetableUiState.Success
        assertTrue(state.isWeekView)
        assertEquals(1, state.selectedDay)

        viewModel.backToToday()
        state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals(6, viewModel.currentDayOfWeek)
        assertEquals(6, state.selectedDay)
        assertFalse(state.isWeekView)
        assertTrue(state.showWeekend)
        assertEquals(TimetableUiState.ALL_DAYS, state.visibleDays)

        job.cancel()
    }

    @Test
    fun testBackToTodayOnSundaySelectsDay7() = runTest {
        val sunday = LocalDate.of(2026, 10, 18)
        assertEquals(DayOfWeek.SUNDAY, sunday.dayOfWeek)

        val viewModel = createViewModel(today = sunday)
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.setWeekView(true)
        viewModel.backToToday()

        val state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals(7, viewModel.currentDayOfWeek)
        assertEquals(7, state.selectedDay)
        assertFalse(state.isWeekView)
        assertTrue(state.showWeekend)
        assertEquals(TimetableUiState.ALL_DAYS, state.visibleDays)

        job.cancel()
    }

    @Test
    fun testWeekendAutoDetectionAndToggle() = runTest {
        val monday = LocalDate.of(2026, 10, 12)
        val viewModel = createViewModel(today = monday)
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.selectDay(1)
        var state = viewModel.uiState.value as TimetableUiState.Success
        assertFalse(state.hasWeekendSlots)
        assertFalse(state.showWeekend)
        assertEquals(TimetableUiState.WEEKDAYS, state.visibleDays)

        // Adding a Saturday slot auto-enables 7-day mode
        fakeTimetableRepo.slotsFlow.value = listOf(
            TimetableSlot(6, 2, "c_sat", "週末專題", "H101", "林教授")
        )
        state = viewModel.uiState.value as TimetableUiState.Success
        assertTrue(state.hasWeekendSlots)
        assertTrue(state.showWeekend)
        assertEquals(TimetableUiState.ALL_DAYS, state.visibleDays)

        // Selecting Saturday and toggling weekend off falls back to Friday (5)
        viewModel.selectDay(6)
        viewModel.toggleWeekend()
        state = viewModel.uiState.value as TimetableUiState.Success
        assertFalse(state.showWeekend)
        assertEquals(TimetableUiState.WEEKDAYS, state.visibleDays)
        assertEquals(5, state.selectedDay)

        job.cancel()
    }

    @Test
    fun testSlotDialogStateNeverShowsAddAndEditSimultaneously() = runTest {
        val slot = TimetableSlot(2, 3, "c2", "演算法", "E202", "李教授")
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.selectSlotForDetail(slot)
        var state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals(slot, state.selectedSlotForDetail)
        assertEquals(SlotDialogState.Hidden, state.slotDialogState)

        // Open Add mode
        viewModel.openAddDialog()
        state = viewModel.uiState.value as TimetableUiState.Success
        assertTrue(state.slotDialogState is SlotDialogState.Add)

        // Switch directly to Edit mode — replaces Add instead of stacking both
        viewModel.openAddDialog(slot)
        state = viewModel.uiState.value as TimetableUiState.Success
        assertTrue(state.slotDialogState is SlotDialogState.Edit)
        assertEquals(slot, (state.slotDialogState as SlotDialogState.Edit).slot)

        // Switch back to Add mode — replaces Edit
        viewModel.openAddDialog()
        state = viewModel.uiState.value as TimetableUiState.Success
        assertTrue(state.slotDialogState is SlotDialogState.Add)

        viewModel.dismissAddDialog()
        state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals(SlotDialogState.Hidden, state.slotDialogState)

        job.cancel()
    }

    @Test
    fun testAddSlotMarksManualAndSyncsReminders() = runTest {
        val slot = TimetableSlot(3, 4, "c3", "資料結構", "E303", "陳教授", isManual = false)
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.openAddDialog()
        viewModel.addOrUpdateSlot(slot)

        assertEquals(1, fakeTimetableRepo.addedSlots.size)
        assertEquals(slot.copy(isManual = true), fakeTimetableRepo.addedSlots[0])
        assertTrue(fakeTimetableRepo.addedSlots[0].isManual)
        assertEquals(1, fakeScheduler.syncCalls)

        val state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals(SlotDialogState.Hidden, state.slotDialogState)
        assertNull(state.selectedSlotForDetail)

        job.cancel()
    }

    @Test
    fun testUpdateSlotWithChangedTimeDeletesOldMarksManualAndSyncsReminders() = runTest {
        val oldSlot = TimetableSlot(1, 1, "c1", "物理", "P1", "黃教授")
        val newSlot = TimetableSlot(1, 2, "c1", "物理", "P1", "黃教授", isManual = false)

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.updateSlot(oldSlot, newSlot)

        assertEquals(1, fakeTimetableRepo.deletedSlots.size)
        assertEquals(1 to 1, fakeTimetableRepo.deletedSlots[0])
        assertEquals(1, fakeTimetableRepo.addedSlots.size)
        assertEquals(newSlot.copy(isManual = true), fakeTimetableRepo.addedSlots[0])
        assertTrue(fakeTimetableRepo.addedSlots[0].isManual)
        assertEquals(1, fakeScheduler.syncCalls)

        job.cancel()
    }

    @Test
    fun testDeleteSlotDelegatesAndSyncsReminders() = runTest {
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.deleteSlot(5, 7)
        assertEquals(1, fakeTimetableRepo.deletedSlots.size)
        assertEquals(5 to 7, fakeTimetableRepo.deletedSlots[0])
        assertEquals(1, fakeScheduler.syncCalls)

        job.cancel()
    }

    @Test
    fun testWeekSlotsByDayAndInstructorResolution() = runTest {
        fakeCourseRepo.coursesFlow.value = listOf(
            Course("c1", "CS101", "線性代數", "張教授", "SEB104", 3, "115-1")
        )
        fakeTimetableRepo.slotsFlow.value = listOf(
            TimetableSlot(2, 3, "c1", "線性代數", "SEB104", "")
        )

        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.selectDay(2)
        val state = viewModel.uiState.value as TimetableUiState.Success
        assertEquals("張教授", state.daySlotsByPeriod[3]?.instructor)
        assertNotNull(state.weekSlotsByDay[2]?.get(3))
        assertEquals("張教授", state.weekSlotsByDay[2]?.get(3)?.instructor)

        job.cancel()
    }

    @Test
    fun testSyncTimetableSuccessAndFailure() = runTest {
        val viewModel = createViewModel()
        var callbackSuccess = false

        fakeTimetableRepo.syncResult = true
        viewModel.syncTimetable { res ->
            callbackSuccess = res.isSuccess
        }
        assertTrue(callbackSuccess)

        fakeTimetableRepo.syncResult = false
        var callbackFailed = false
        viewModel.syncTimetable { res ->
            callbackFailed = res.isFailure
        }
        assertTrue(callbackFailed)
    }

    @Test
    fun testActiveAndNextPeriodHighlight() = runTest {
        fakeTimetableRepo.slotsFlow.value = listOf(
            TimetableSlot(1, 2, "c1", "線性代數", "E101", "張教授"),
            TimetableSlot(1, 4, "c2", "演算法", "E202", "李教授")
        )

        // During period 2 (09:10 - 10:00) -> active=2, next scheduled=4
        val vmActive = createViewModel(nowTime = LocalTime.of(9, 30))
        val jobActive = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vmActive.uiState.collect()
        }
        val activeState = vmActive.uiState.value as TimetableUiState.Success
        assertEquals(2, activeState.activePeriodNumber)
        assertEquals(4, activeState.nextPeriodNumber)
        jobActive.cancel()

        // Break before period 2 -> active=null, next scheduled=2
        val vmBreak = createViewModel(nowTime = LocalTime.of(9, 5))
        val jobBreak = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vmBreak.uiState.collect()
        }
        val breakState = vmBreak.uiState.value as TimetableUiState.Success
        assertNull(breakState.activePeriodNumber)
        assertEquals(2, breakState.nextPeriodNumber)
        jobBreak.cancel()

        // After all classes end -> active=null, next=null
        val vmAfter = createViewModel(nowTime = LocalTime.of(22, 30))
        val jobAfter = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vmAfter.uiState.collect()
        }
        val afterState = vmAfter.uiState.value as TimetableUiState.Success
        assertNull(afterState.activePeriodNumber)
        assertNull(afterState.nextPeriodNumber)
        jobAfter.cancel()
    }

    @Test
    fun testRepositoryErrorEmitsErrorState() = runTest {
        fakeTimetableRepo.shouldThrowError = true
        val viewModel = createViewModel()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertTrue(viewModel.uiState.value is TimetableUiState.Error)
        val err = viewModel.uiState.value as TimetableUiState.Error
        assertTrue(err.message.contains("Fake Timetable Error"))

        job.cancel()
    }

    private class FakeClassReminderScheduler : ClassReminderScheduler(
        context = sharedPrefsContext,
        timetableDao = dummyTimetableDao,
        authSessionManager = FakeAuthSessionManager(),
        prefsRepository = sharedPrefsRepository,
        dispatchers = TestDispatcherProvider()
    ) {
        var syncCalls = 0

        override suspend fun syncScheduleFromDb() {
            syncCalls++
        }
    }

    private companion object {
        val tempFilesDir: File by lazy {
            File(System.getProperty("java.io.tmpdir"), "nttu_timetable_vm_test").apply { mkdirs() }
        }

        val sharedPrefsContext: Context by lazy {
            object : FakeContext() {
                override fun getApplicationContext(): Context = this
                override fun getFilesDir(): File = tempFilesDir
            }
        }

        val sharedPrefsRepository: AppPreferencesRepository by lazy {
            AppPreferencesRepository(
                context = sharedPrefsContext,
                dispatchers = TestDispatcherProvider()
            )
        }

        val dummyTimetableDao: TimetableDao by lazy {
            Proxy.newProxyInstance(
                TimetableDao::class.java.classLoader,
                arrayOf(TimetableDao::class.java)
            ) { _, _, _ -> null } as TimetableDao
        }
    }
}
