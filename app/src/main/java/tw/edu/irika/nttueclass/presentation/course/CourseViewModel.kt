package tw.edu.irika.nttueclass.presentation.course

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.repository.SessionExpiredException
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import tw.edu.irika.nttueclass.domain.repository.IAnnouncementRepository
import tw.edu.irika.nttueclass.domain.repository.ICourseRepository
import tw.edu.irika.nttueclass.domain.repository.ITaskRepository
import tw.edu.irika.nttueclass.domain.repository.ITimetableRepository
import java.io.IOException
import javax.inject.Inject

sealed interface CourseEvent {
    data class ShowMessage(val message: String) : CourseEvent
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class CourseViewModel @Inject constructor(
    private val courseRepository: ICourseRepository,
    private val announcementRepository: IAnnouncementRepository,
    private val taskRepository: ITaskRepository,
    private val timetableRepository: ITimetableRepository,
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedSemester = MutableStateFlow("全部")
    private val _selectedTab = MutableStateFlow(0)
    private val _showAddCourseDialog = MutableStateFlow(false)
    private val _selectedCourseForDetail = MutableStateFlow<Course?>(null)
    private val _selectedAnnouncementForDetail = MutableStateFlow<Announcement?>(null)
    private val _isLoadingAnnouncementDetail = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)
    private val _retryTrigger = MutableStateFlow(0)

    private val _events = Channel<CourseEvent>(Channel.BUFFERED)
    val events: Flow<CourseEvent> = _events.receiveAsFlow()

    private val debouncedSearchQueryFlow = _searchQuery
        .map { it.trim() }
        .debounce { query -> if (query.isEmpty()) 0L else 200L }
        .distinctUntilChanged()

    private data class CourseRawData(
        val courses: List<Course>,
        val announcements: List<Announcement>,
        val tasks: List<TaskItem>,
        val timetableSlots: List<TimetableSlot>
    )

    private data class CourseControlState(
        val selectedSemester: String,
        val selectedTab: Int,
        val showAddCourseDialog: Boolean,
        val selectedCourseForDetail: Course?,
        val selectedAnnouncementForDetail: Announcement?,
        val isLoadingAnnouncementDetail: Boolean,
        val isSyncing: Boolean
    )

    private val controlStateFlow = combine(
        _selectedSemester,
        _selectedTab,
        _showAddCourseDialog,
        _selectedCourseForDetail
    ) { semester, tab, showAdd, detailCourse ->
        Tuple4(semester, tab, showAdd, detailCourse)
    }.combine(
        combine(
            _selectedAnnouncementForDetail,
            _isLoadingAnnouncementDetail,
            _isSyncing
        ) { detailAnn, isLoadingDetail, syncing ->
            Triple(detailAnn, isLoadingDetail, syncing)
        }
    ) { t4, (detailAnn, isLoadingDetail, syncing) ->
        CourseControlState(
            selectedSemester = t4.a,
            selectedTab = t4.b,
            showAddCourseDialog = t4.c,
            selectedCourseForDetail = t4.d,
            selectedAnnouncementForDetail = detailAnn,
            isLoadingAnnouncementDetail = isLoadingDetail,
            isSyncing = syncing
        )
    }

    val uiState: StateFlow<CourseUiState> = _retryTrigger
        .flatMapLatest {
            combine(
                courseRepository.getCoursesStream(),
                announcementRepository.getAnnouncementsStream(),
                taskRepository.getTasksStream(),
                timetableRepository.getTimetableStream()
            ) { courses, announcements, tasks, timetableSlots ->
                CourseRawData(courses, announcements, tasks, timetableSlots)
            }.combine(debouncedSearchQueryFlow) { rawData, query ->
                Pair(rawData, query)
            }.combine(controlStateFlow) { (rawData, query), controls ->
                val distinctSemesters = rawData.courses
                    .asSequence()
                    .map { it.semester }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sortedDescending()
                    .toList()
                val availableSemesters = (listOf("全部") + distinctSemesters).toImmutableList()

                val effectiveSemester = if (controls.selectedSemester in availableSemesters) {
                    controls.selectedSemester
                } else {
                    "全部"
                }

                val semesterFiltered = if (effectiveSemester == "全部") {
                    rawData.courses
                } else {
                    rawData.courses.filter { it.semester == effectiveSemester }
                }

                val filteredCourses = if (query.isBlank()) {
                    semesterFiltered
                } else {
                    semesterFiltered.filter {
                        it.name.contains(query, ignoreCase = true) ||
                            it.instructor.contains(query, ignoreCase = true) ||
                            it.classroom.contains(query, ignoreCase = true) ||
                            it.code.contains(query, ignoreCase = true)
                    }
                }.toImmutableList()

                val filteredAnnouncements = if (query.isBlank()) {
                    rawData.announcements
                } else {
                    rawData.announcements.filter {
                        it.title.contains(query, ignoreCase = true) ||
                            it.courseName.contains(query, ignoreCase = true) ||
                            it.author.contains(query, ignoreCase = true) ||
                            it.contentSummary.contains(query, ignoreCase = true)
                    }
                }.toImmutableList()

                CourseUiState.Success(
                    courses = rawData.courses.toImmutableList(),
                    filteredCourses = filteredCourses,
                    filteredCoursesCount = filteredCourses.size,
                    announcements = rawData.announcements.toImmutableList(),
                    filteredAnnouncements = filteredAnnouncements,
                    filteredAnnouncementsCount = filteredAnnouncements.size,
                    tasks = rawData.tasks.toImmutableList(),
                    timetableSlots = rawData.timetableSlots.toImmutableList(),
                    searchQuery = query,
                    selectedSemester = effectiveSemester,
                    availableSemesters = availableSemesters,
                    selectedTab = controls.selectedTab,
                    showAddCourseDialog = controls.showAddCourseDialog,
                    selectedCourseForDetail = controls.selectedCourseForDetail,
                    selectedAnnouncementForDetail = controls.selectedAnnouncementForDetail,
                    selectedAnnouncementAttachments = (controls.selectedAnnouncementForDetail?.attachments ?: emptyList()).toImmutableList(),
                    isLoadingAnnouncementDetail = controls.isLoadingAnnouncementDetail,
                    isSyncing = controls.isSyncing
                ) as CourseUiState
            }.catch { e ->
                emit(CourseUiState.Error(e.message ?: "無法載入課程與公告資料"))
            }
        }
        .flowOn(dispatchers.default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = CourseUiState.Loading
        )

    fun retry() {
        _retryTrigger.update { it + 1 }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onSemesterSelect(semester: String) {
        _selectedSemester.value = semester
    }

    fun onTabSelect(tab: Int) {
        _selectedTab.value = tab.coerceIn(0, 1)
    }

    fun showAddCourseDialog(show: Boolean) {
        _showAddCourseDialog.value = show
    }

    fun selectCourseForDetail(course: Course?) {
        _selectedCourseForDetail.value = course
    }

    fun selectAnnouncementForDetail(announcement: Announcement?) {
        _selectedAnnouncementForDetail.value = announcement
        if (announcement == null) {
            _isLoadingAnnouncementDetail.value = false
        }
    }

    fun openAnnouncementDetail(announcement: Announcement) {
        _selectedAnnouncementForDetail.value = announcement
        _isLoadingAnnouncementDetail.value = true
        viewModelScope.launch {
            launch {
                runCatching { announcementRepository.markAsRead(announcement.id) }
            }
            try {
                val res = announcementRepository.fetchAnnouncementDetail(announcement.id)
                res.onSuccess { detailed ->
                    if (_selectedAnnouncementForDetail.value?.id == announcement.id) {
                        _selectedAnnouncementForDetail.value = detailed
                    }
                }.onFailure { e ->
                    if (e is SessionExpiredException) {
                        _events.send(CourseEvent.ShowMessage(e.message ?: "登入已逾期，請重新登入"))
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (e is SessionExpiredException) {
                    _events.send(CourseEvent.ShowMessage(e.message ?: "登入已逾期，請重新登入"))
                }
            } finally {
                if (_selectedAnnouncementForDetail.value?.id == announcement.id) {
                    _isLoadingAnnouncementDetail.value = false
                }
            }
        }
    }

    fun addCourse(course: Course) {
        viewModelScope.launch {
            try {
                val finalCourse = if (course.id.startsWith("c_")) course.copy(isManual = true) else course
                courseRepository.addCourse(finalCourse)
                _showAddCourseDialog.value = false
                _events.send(CourseEvent.ShowMessage("已新增「${finalCourse.name}」課程"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(CourseEvent.ShowMessage("新增課程失敗：${e.message ?: "請稍後重試"}"))
            }
        }
    }

    fun deleteCourse(courseId: String) {
        viewModelScope.launch {
            try {
                courseRepository.deleteCourse(courseId)
                _selectedCourseForDetail.value = null
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(CourseEvent.ShowMessage("刪除課程失敗：${e.message ?: "請稍後重試"}"))
            }
        }
    }

    fun syncCourses(onCompleted: ((Result<Unit>) -> Unit)? = null) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val ok = courseRepository.syncCourses()
                if (ok) {
                    onCompleted?.invoke(Result.success(Unit))
                } else {
                    val err = IOException("課程同步失敗，請檢查網路連線")
                    _events.send(CourseEvent.ShowMessage(err.message ?: "課程同步失敗"))
                    onCompleted?.invoke(Result.failure(err))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _events.send(CourseEvent.ShowMessage(e.message ?: "課程同步失敗"))
                onCompleted?.invoke(Result.failure(e))
            } finally {
                _isSyncing.value = false
            }
        }
    }

    private data class Tuple4<A, B, C, D>(
        val a: A,
        val b: B,
        val c: C,
        val d: D
    )
}
