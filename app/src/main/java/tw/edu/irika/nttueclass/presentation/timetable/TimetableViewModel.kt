package tw.edu.irika.nttueclass.presentation.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.StandardPeriods
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import tw.edu.irika.nttueclass.domain.repository.ICourseRepository
import tw.edu.irika.nttueclass.domain.repository.ITimetableRepository
import tw.edu.irika.nttueclass.domain.util.ClassroomHelper
import tw.edu.irika.nttueclass.notification.ClassReminderScheduler
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

@HiltViewModel
class TimetableViewModel @Inject constructor(
    private val timetableRepository: ITimetableRepository,
    private val courseRepository: ICourseRepository,
    private val classReminderScheduler: ClassReminderScheduler,
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    internal var todayProvider: () -> LocalDate = { LocalDate.now() }
    internal var nowTimeProvider: () -> LocalTime = { LocalTime.now() }

    val currentDayOfWeek: Int
        get() = todayProvider().dayOfWeek.value // 1=Mon .. 7=Sun (do NOT coerce Sat/Sun!)

    private val _selectedDay = MutableStateFlow(LocalDate.now().dayOfWeek.value)
    private val _isWeekView = MutableStateFlow(false)
    private val _showWeekendOverride = MutableStateFlow<Boolean?>(null)
    private val _selectedSlotForDetail = MutableStateFlow<TimetableSlot?>(null)
    private val _slotDialogState = MutableStateFlow<SlotDialogState>(SlotDialogState.Hidden)
    private val _isSyncing = MutableStateFlow(false)

    private var lastEffectiveShowWeekend: Boolean = LocalDate.now().dayOfWeek.value in 6..7

    private data class ViewControlState(
        val selectedDay: Int,
        val isWeekView: Boolean,
        val showWeekendOverride: Boolean?,
        val selectedSlotForDetail: TimetableSlot?,
        val slotDialogState: SlotDialogState,
        val isSyncing: Boolean
    )

    private val controlStateFlow = combine(
        _selectedDay,
        _isWeekView,
        _showWeekendOverride,
        _selectedSlotForDetail,
        _slotDialogState
    ) { day, weekView, weekendOverride, detailSlot, dialogState ->
        Tuple5(day, weekView, weekendOverride, detailSlot, dialogState)
    }.combine(_isSyncing) { tuple, syncing ->
        ViewControlState(
            selectedDay = tuple.a,
            isWeekView = tuple.b,
            showWeekendOverride = tuple.c,
            selectedSlotForDetail = tuple.d,
            slotDialogState = tuple.e,
            isSyncing = syncing
        )
    }

    private data class ResolvedTimetableData(
        val resolvedSlots: ImmutableList<TimetableSlot>,
        val courses: List<Course>,
        val coursesById: Map<String, Course>,
        val hasWeekendSlots: Boolean,
        val weekSlotsByDay: ImmutableMap<Int, ImmutableMap<Int, TimetableSlot>>
    )

    private val resolvedDataFlow = combine(
        timetableRepository.getTimetableStream(),
        courseRepository.getCoursesStream()
    ) { rawSlots, courses ->
        val coursesById = courses.associateBy { it.id }
        val resolvedSlots = rawSlots.map { slot ->
            val instructor = resolveInstructor(slot, courses, coursesById)
            if (instructor != slot.instructor) slot.copy(instructor = instructor) else slot
        }.toImmutableList()

        val hasWeekendSlots = resolvedSlots.any { it.dayOfWeek in 6..7 }
        val weekSlotsByDay: ImmutableMap<Int, ImmutableMap<Int, TimetableSlot>> = resolvedSlots
            .groupBy { it.dayOfWeek }
            .mapValues { (_, list) ->
                list.sortedBy { it.periodNumber }.associateBy { it.periodNumber }.toImmutableMap()
            }
            .toImmutableMap()

        ResolvedTimetableData(
            resolvedSlots = resolvedSlots,
            courses = courses,
            coursesById = coursesById,
            hasWeekendSlots = hasWeekendSlots,
            weekSlotsByDay = weekSlotsByDay
        )
    }.flowOn(dispatchers.default)

    val uiState: StateFlow<TimetableUiState> = combine(
        resolvedDataFlow,
        controlStateFlow
    ) { data, controls ->
        val today = currentDayOfWeek
        val showWeekend = controls.showWeekendOverride
            ?: (data.hasWeekendSlots || today in 6..7 || controls.selectedDay in 6..7)
        lastEffectiveShowWeekend = showWeekend

        val visibleDays = if (showWeekend) {
            TimetableUiState.ALL_DAYS
        } else {
            TimetableUiState.WEEKDAYS
        }

        val effectiveSelectedDay = if (!showWeekend && controls.selectedDay in 6..7) {
            5
        } else {
            controls.selectedDay.coerceIn(1, 7)
        }

        val daySlotsByPeriod = data.weekSlotsByDay[effectiveSelectedDay] ?: persistentMapOf()
        val daySlots = if (daySlotsByPeriod.isEmpty()) {
            persistentListOf()
        } else {
            daySlotsByPeriod.values.toImmutableList()
        }

        val todaySlotsByPeriod = data.weekSlotsByDay[today].orEmpty()
        val (activePeriodNumber, nextPeriodNumber) = computePeriodHighlight(
            now = nowTimeProvider(),
            todaySlotPeriods = todaySlotsByPeriod.keys
        )

        val resolvedDetailSlot = controls.selectedSlotForDetail?.let { slot ->
            val instructor = resolveInstructor(slot, data.courses, data.coursesById)
            if (instructor != slot.instructor) slot.copy(instructor = instructor) else slot
        }

        val detailBuildingName = resolvedDetailSlot?.let { slot ->
            val code = slot.buildingCode.ifBlank { slot.classroomCode }
            if (code.isNotBlank()) ClassroomHelper.getBuildingName(code) else ""
        }.orEmpty()

        val resolvedDialogState = when (val dialog = controls.slotDialogState) {
            is SlotDialogState.Edit -> {
                val instructor = resolveInstructor(dialog.slot, data.courses, data.coursesById)
                if (instructor != dialog.slot.instructor) {
                    SlotDialogState.Edit(dialog.slot.copy(instructor = instructor))
                } else {
                    dialog
                }
            }
            SlotDialogState.Add, SlotDialogState.Hidden -> dialog
        }

        TimetableUiState.Success(
            slots = data.resolvedSlots,
            daySlots = daySlots,
            daySlotsByPeriod = daySlotsByPeriod,
            weekSlotsByDay = data.weekSlotsByDay,
            visibleDays = visibleDays,
            hasWeekendSlots = data.hasWeekendSlots,
            showWeekend = showWeekend,
            selectedDay = effectiveSelectedDay,
            isWeekView = controls.isWeekView,
            currentDayOfWeek = today,
            activePeriodNumber = activePeriodNumber,
            nextPeriodNumber = nextPeriodNumber,
            selectedSlotForDetail = resolvedDetailSlot,
            selectedSlotBuildingName = detailBuildingName,
            slotDialogState = resolvedDialogState,
            isSyncing = controls.isSyncing
        ) as TimetableUiState
    }.flowOn(dispatchers.default)
        .catch { e ->
            emit(TimetableUiState.Error(e.message ?: "無法載入課表資料"))
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = TimetableUiState.Loading
        )

    private fun resolveInstructor(
        slot: TimetableSlot,
        courses: List<Course>,
        coursesById: Map<String, Course>
    ): String {
        if (slot.instructor.isNotBlank()) return slot.instructor
        coursesById[slot.courseId]?.instructor?.takeIf { it.isNotBlank() }?.let { return it }
        if (slot.courseName.isBlank()) return ""
        return courses.firstOrNull { c ->
            c.name.isNotBlank() && (c.name.contains(slot.courseName) || slot.courseName.contains(c.name))
        }?.instructor.orEmpty()
    }

    fun selectDay(day: Int) {
        val validDay = day.coerceIn(1, 7)
        _selectedDay.value = validDay
        if (validDay in 6..7) {
            _showWeekendOverride.value = true
        }
    }

    fun toggleWeekend() {
        val next = !lastEffectiveShowWeekend
        _showWeekendOverride.value = next
        if (!next && _selectedDay.value in 6..7) {
            _selectedDay.value = 5
        }
    }

    fun toggleViewMode() {
        _isWeekView.value = !_isWeekView.value
    }

    fun setWeekView(isWeekView: Boolean) {
        _isWeekView.value = isWeekView
    }

    fun backToToday() {
        val today = currentDayOfWeek
        _selectedDay.value = today
        _isWeekView.value = false
        if (today in 6..7) {
            _showWeekendOverride.value = true
        }
    }

    fun selectSlotForDetail(slot: TimetableSlot?) {
        _selectedSlotForDetail.value = slot
    }

    fun openAddDialog(slotToEdit: TimetableSlot? = null) {
        _slotDialogState.value = if (slotToEdit == null) {
            SlotDialogState.Add
        } else {
            SlotDialogState.Edit(slotToEdit)
        }
    }

    fun dismissAddDialog() {
        _slotDialogState.value = SlotDialogState.Hidden
    }

    fun addOrUpdateSlot(slot: TimetableSlot) {
        viewModelScope.launch {
            try {
                val manualSlot = slot.copy(isManual = true)
                timetableRepository.addTimetableSlot(manualSlot)
                classReminderScheduler.syncScheduleFromDb()
                dismissAddDialog()
                _selectedSlotForDetail.value = null
            } catch (_: Exception) {
            }
        }
    }

    fun updateSlot(oldSlot: TimetableSlot, updatedSlot: TimetableSlot) {
        viewModelScope.launch {
            try {
                if (updatedSlot.dayOfWeek != oldSlot.dayOfWeek || updatedSlot.periodNumber != oldSlot.periodNumber) {
                    timetableRepository.deleteTimetableSlot(oldSlot.dayOfWeek, oldSlot.periodNumber)
                }
                val manualSlot = updatedSlot.copy(isManual = true)
                timetableRepository.addTimetableSlot(manualSlot)
                classReminderScheduler.syncScheduleFromDb()
                dismissAddDialog()
                _selectedSlotForDetail.value = null
            } catch (_: Exception) {
            }
        }
    }

    fun deleteSlot(dayOfWeek: Int, periodNumber: Int) {
        viewModelScope.launch {
            try {
                timetableRepository.deleteTimetableSlot(dayOfWeek, periodNumber)
                classReminderScheduler.syncScheduleFromDb()
                _selectedSlotForDetail.value = null
            } catch (_: Exception) {
            }
        }
    }

    fun syncTimetable(onCompleted: ((Result<Unit>) -> Unit)? = null) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val ok = timetableRepository.syncTimetable()
                if (ok) {
                    onCompleted?.invoke(Result.success(Unit))
                } else {
                    onCompleted?.invoke(Result.failure(IOException("課表同步失敗，請檢查網路連線")))
                }
            } catch (e: Exception) {
                onCompleted?.invoke(Result.failure(e))
            } finally {
                _isSyncing.value = false
            }
        }
    }

    private fun computePeriodHighlight(
        now: LocalTime,
        todaySlotPeriods: Set<Int>
    ): Pair<Int?, Int?> {
        var activePeriod: Int? = null
        var nextClassPeriod: Int? = null
        for (period in parsedPeriods) {
            if (activePeriod == null && !now.isBefore(period.start) && now.isBefore(period.end)) {
                activePeriod = period.periodNumber
            } else if (nextClassPeriod == null && period.start.isAfter(now) && period.periodNumber in todaySlotPeriods) {
                nextClassPeriod = period.periodNumber
            }
        }
        return activePeriod to nextClassPeriod
    }

    private data class ParsedPeriod(
        val periodNumber: Int,
        val start: LocalTime,
        val end: LocalTime
    )

    private data class Tuple5<A, B, C, D, E>(
        val a: A, val b: B, val c: C, val d: D, val e: E
    )

    private companion object {
        val parsedPeriods: List<ParsedPeriod> = StandardPeriods.allPeriods.map { period ->
            ParsedPeriod(
                periodNumber = period.periodNumber,
                start = LocalTime.parse(period.startTime),
                end = LocalTime.parse(period.endTime)
            )
        }
    }
}
