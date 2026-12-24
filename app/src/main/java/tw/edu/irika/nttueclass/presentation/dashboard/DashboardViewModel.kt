package tw.edu.irika.nttueclass.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.auth.IAuthSessionManager
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.domain.model.AcademicTermHelper
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.StandardPeriods
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import tw.edu.irika.nttueclass.domain.repository.IAnnouncementRepository
import tw.edu.irika.nttueclass.domain.repository.ICourseRepository
import tw.edu.irika.nttueclass.domain.repository.IDataSyncCoordinator
import tw.edu.irika.nttueclass.domain.repository.ITaskRepository
import tw.edu.irika.nttueclass.domain.repository.ITimetableRepository
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val timetableRepository: ITimetableRepository,
    private val courseRepository: ICourseRepository,
    private val taskRepository: ITaskRepository,
    private val announcementRepository: IAnnouncementRepository,
    private val dataSyncCoordinator: IDataSyncCoordinator,
    private val authSessionManager: IAuthSessionManager,
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    private val _isSyncing = MutableStateFlow(false)

    private val tickerFlow = flow {
        while (true) {
            emit(LocalTime.now())
            delay(60_000L)
        }
    }

    private data class DashboardRawData(
        val timetableSlots: List<TimetableSlot>,
        val courses: List<Course>,
        val tasks: List<TaskItem>,
        val announcements: List<Announcement>
    )

    private data class PreparedDashboardData(
        val timetableSlots: List<TimetableSlot>,
        val courses: List<Course>,
        val coursesById: Map<String, Course>,
        val isScheduleEmpty: Boolean,
        val hasTasks: Boolean,
        val urgentTask: DashboardTaskSummary?,
        val upcomingExams: ImmutableList<DashboardExamSummary>,
        val latestNotices: ImmutableList<DashboardNoticeSummary>
    )

    private val rawDataFlow = combine(
        timetableRepository.getTimetableStream(),
        courseRepository.getCoursesStream(),
        taskRepository.getTasksStream(),
        announcementRepository.getAnnouncementsStream()
    ) { slots, courses, tasks, announcements ->
        DashboardRawData(slots, courses, tasks, announcements)
    }

    private val preparedDataFlow = combine(
        rawDataFlow,
        flow { emit(Unit) }
    ) { rawData, _ ->
        val coursesById = rawData.courses.associateBy { it.id }
        val activeTasks = rawData.tasks.filterNot { it.isIgnored }
        val nonExamTasks = activeTasks.filterNot { it.type == TaskType.EXAM }
        val urgentTask = computeUrgentTask(nonExamTasks)?.let { task ->
            DashboardTaskSummary(
                id = task.id,
                courseName = task.courseName,
                title = task.title,
                dueDateTime = task.dueDateTime,
                remainingHours = task.remainingHours,
                status = task.status,
                statusLabel = formatTaskStatusLabel(task)
            )
        }
        val upcomingExams = computeUpcomingExams(activeTasks, LocalDate.now()).toImmutableList()
        val latestNotices = rawData.announcements
            .take(2)
            .map { notice ->
                DashboardNoticeSummary(
                    id = notice.id,
                    courseName = notice.courseName,
                    title = notice.title,
                    date = notice.date
                )
            }.toImmutableList()

        PreparedDashboardData(
            timetableSlots = rawData.timetableSlots,
            courses = rawData.courses,
            coursesById = coursesById,
            isScheduleEmpty = rawData.timetableSlots.isEmpty(),
            hasTasks = activeTasks.isNotEmpty(),
            urgentTask = urgentTask,
            upcomingExams = upcomingExams,
            latestNotices = latestNotices
        )
    }.flowOn(dispatchers.default)

    val uiState: StateFlow<DashboardUiState> = combine(
        preparedDataFlow,
        authSessionManager.sessionState,
        tickerFlow,
        _isSyncing
    ) { prepared, sessionState, currentLocalTime, syncing ->
        computeSuccessState(
            prepared = prepared,
            sessionState = sessionState,
            currentLocalTime = currentLocalTime,
            isSyncing = syncing
        ) as DashboardUiState
    }.flowOn(dispatchers.default)
        .catch { e ->
            emit(DashboardUiState.Error(e.message ?: "無法載入首頁資料"))
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = DashboardUiState.Loading
        )

    private fun computeSuccessState(
        prepared: PreparedDashboardData,
        sessionState: SessionState,
        currentLocalTime: LocalTime,
        isSyncing: Boolean
    ): DashboardUiState.Success {
        val now = LocalDate.now()
        val todayWeekday = now.dayOfWeek.value // 1=Mon .. 7=Sun
        val weekdayStr = WEEKDAY_NAMES.getOrElse(todayWeekday - 1) { "今日" }
        val semesterDisplay = AcademicTermHelper.getCurrentSemesterDisplay(now)
        val dateSubtitle = "$semesterDisplay · 今日$weekdayStr · ${now.monthValue}月${now.dayOfMonth}日"

        val todaySlots = prepared.timetableSlots
            .filter { it.dayOfWeek == todayWeekday }
            .sortedBy { it.periodNumber }

        val todayClasses = todaySlots.map { slot ->
            toClassCard(slot, prepared.courses, prepared.coursesById)
        }.toImmutableList()

        val nextClass = todaySlots.firstOrNull { slot ->
            val endTime = periodEndTimes[slot.periodNumber]
            if (endTime != null) {
                currentLocalTime.isBefore(endTime)
            } else {
                true
            }
        }?.let { slot ->
            todayClasses.firstOrNull {
                it.dayOfWeek == slot.dayOfWeek && it.periodNumber == slot.periodNumber
            } ?: toClassCard(slot, prepared.courses, prepared.coursesById)
        }

        val isLoggedIn = sessionState is SessionState.Authenticated ||
            sessionState is SessionState.Refreshing
        val currentStudentId = when (sessionState) {
            is SessionState.Authenticated -> sessionState.studentId
            is SessionState.Refreshing -> sessionState.studentId
            is SessionState.ReauthRequired -> sessionState.studentId
            is SessionState.LockedOut -> sessionState.studentId
            SessionState.LoggedOut, SessionState.Authenticating -> null
        }
        val greeting = when {
            isLoggedIn && !currentStudentId.isNullOrBlank() -> "$currentStudentId 同學，你好！"
            sessionState is SessionState.ReauthRequired && sessionState.studentId.isNotBlank() ->
                "${sessionState.studentId} 同學，你好！"
            else -> "同學，你好！"
        }

        return DashboardUiState.Success(
            studentId = currentStudentId,
            isLoggedIn = isLoggedIn,
            sessionState = sessionState,
            greeting = greeting,
            dateSubtitle = dateSubtitle,
            nextClass = nextClass,
            todayClasses = todayClasses,
            isScheduleEmpty = prepared.isScheduleEmpty,
            urgentTask = prepared.urgentTask,
            upcomingExams = prepared.upcomingExams,
            hasTasks = prepared.hasTasks,
            latestNotices = prepared.latestNotices,
            isSyncing = isSyncing
        )
    }

    private fun toClassCard(
        slot: TimetableSlot,
        courses: List<Course>,
        coursesById: Map<String, Course>
    ): DashboardClassCard {
        val period = StandardPeriods.getByPeriodNumber(slot.periodNumber)
        return DashboardClassCard(
            dayOfWeek = slot.dayOfWeek,
            periodNumber = slot.periodNumber,
            periodLabel = period?.periodCode ?: "${slot.periodNumber}",
            timeRange = period?.timeRange.orEmpty(),
            courseId = slot.courseId,
            courseName = slot.courseName,
            classroom = slot.classroom,
            instructor = resolveInstructor(slot, courses, coursesById)
        )
    }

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

    private fun computeUpcomingExams(
        tasks: List<TaskItem>,
        today: LocalDate
    ): List<DashboardExamSummary> {
        return tasks
            .asSequence()
            .filter { it.type == TaskType.EXAM && !it.isPastExam }
            .mapNotNull { exam ->
                val examDate = TaskItem.parseDueDate(
                    dueDateTimeStr = exam.dueDateTime,
                    defaultYear = today.year,
                    today = today
                ) ?: return@mapNotNull null
                val days = ChronoUnit.DAYS.between(today, examDate)
                if (days !in 0L..14L) return@mapNotNull null
                val countdownLabel = when (days) {
                    0L -> "今天考試"
                    1L -> "明天"
                    else -> "剩 $days 天"
                }
                examDate to DashboardExamSummary(
                    id = exam.id,
                    courseName = exam.courseName,
                    title = exam.title,
                    dueDateTime = exam.dueDateTime,
                    timeRange = exam.formatExamTimeDisplay(),
                    location = exam.location,
                    daysRemaining = days,
                    countdownLabel = countdownLabel
                )
            }
            .sortedWith(compareBy({ it.first }, { it.second.timeRange }, { it.second.title }))
            .map { it.second }
            .take(2)
            .toList()
    }

    private fun computeUrgentTask(tasks: List<TaskItem>): TaskItem? {
        val activeTasks = tasks.filter { !it.isSubmitted && it.status != TaskStatus.OVERDUE }
        return if (activeTasks.isNotEmpty()) {
            activeTasks.sortedWith(
                compareBy(
                    { it.status != TaskStatus.URGENT },
                    { it.status != TaskStatus.WARNING },
                    { it.remainingHours }
                )
            ).firstOrNull()
        } else {
            tasks.filter { !it.isSubmitted && it.status == TaskStatus.OVERDUE }
                .maxByOrNull { it.remainingHours }
        }
    }

    private fun formatTaskStatusLabel(task: TaskItem): String {
        if (task.status == TaskStatus.OVERDUE) return "已逾期"
        if (task.remainingHours > 0) return "剩 ${task.remainingHours} 小時"
        return when (task.status) {
            TaskStatus.OVERDUE -> "已逾期"
            TaskStatus.URGENT -> "即將截止"
            TaskStatus.WARNING -> "注意截止"
            TaskStatus.COMPLETED -> "已完成"
            TaskStatus.PENDING -> "待繳交"
        }
    }

    fun syncData(onCompleted: ((Result<Unit>) -> Unit)? = null) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val result = dataSyncCoordinator.syncAllData()
                onCompleted?.invoke(result.map { Unit })
            } catch (e: Exception) {
                onCompleted?.invoke(Result.failure(e))
            } finally {
                _isSyncing.value = false
            }
        }
    }

    private companion object {
        val WEEKDAY_NAMES = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")
        val periodEndTimes: Map<Int, LocalTime> = StandardPeriods.allPeriods.associate { period ->
            val parts = period.endTime.split(":")
            val endHour = (parts.getOrNull(0)?.toIntOrNull() ?: 23).coerceIn(0, 23)
            val endMinute = (parts.getOrNull(1)?.toIntOrNull() ?: 59).coerceIn(0, 59)
            period.periodNumber to LocalTime.of(endHour, endMinute)
        }
    }
}
