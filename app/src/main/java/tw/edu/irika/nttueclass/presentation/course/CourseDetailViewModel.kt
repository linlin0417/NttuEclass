package tw.edu.irika.nttueclass.presentation.course

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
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
import kotlinx.coroutines.withContext
import tw.edu.irika.nttueclass.data.remote.client.CourseMaterialDownloader
import tw.edu.irika.nttueclass.data.repository.ExternalMaterialLinkException
import tw.edu.irika.nttueclass.data.repository.SessionExpiredException
import tw.edu.irika.nttueclass.di.DispatcherProvider
import tw.edu.irika.nttueclass.domain.model.Announcement
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import tw.edu.irika.nttueclass.domain.model.MaterialType
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import tw.edu.irika.nttueclass.domain.repository.IAnnouncementRepository
import tw.edu.irika.nttueclass.domain.repository.ICourseMaterialRepository
import tw.edu.irika.nttueclass.domain.repository.ICourseRepository
import tw.edu.irika.nttueclass.domain.repository.ITaskRepository
import tw.edu.irika.nttueclass.domain.repository.ITimetableRepository
import tw.edu.irika.nttueclass.domain.util.ClassroomHelper
import java.io.File
import javax.inject.Inject

sealed interface CourseDetailEvent {
    data class ShowMessage(val message: String) : CourseDetailEvent
    data class OpenLocalFile(
        val file: File,
        val mimeType: String,
        val title: String,
        val fileExtension: String
    ) : CourseDetailEvent
    data class OpenExternalUrl(val url: String, val noticeMessage: String? = null) : CourseDetailEvent
    data class TaskIgnoredChanged(val task: TaskItem, val ignored: Boolean) : CourseDetailEvent
    data class ExamDeleted(val exam: TaskItem) : CourseDetailEvent
    data object CourseDeleted : CourseDetailEvent
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class CourseDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val courseMaterialRepository: ICourseMaterialRepository,
    private val courseRepository: ICourseRepository,
    private val announcementRepository: IAnnouncementRepository,
    private val taskRepository: ITaskRepository,
    private val timetableRepository: ITimetableRepository,
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    val courseId: String = savedStateHandle.get<String>("courseId").orEmpty()

    constructor(
        courseId: String,
        courseMaterialRepository: ICourseMaterialRepository,
        courseRepository: ICourseRepository,
        announcementRepository: IAnnouncementRepository,
        taskRepository: ITaskRepository,
        timetableRepository: ITimetableRepository,
        dispatchers: DispatcherProvider
    ) : this(
        SavedStateHandle(mapOf("courseId" to courseId)),
        courseMaterialRepository,
        courseRepository,
        announcementRepository,
        taskRepository,
        timetableRepository,
        dispatchers
    )

    private val _selectedTab = MutableStateFlow(0)
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedTypeFilter = MutableStateFlow<MaterialType?>(null)
    private val _showOnlyDownloaded = MutableStateFlow(false)
    private val _taskTypeFilter = MutableStateFlow(0)
    private val _isSyncingMaterials = MutableStateFlow(false)
    private val _isSyncingTasks = MutableStateFlow(false)
    private val _isSyncingAnnouncements = MutableStateFlow(false)
    private val _showAddMaterialDialog = MutableStateFlow(false)
    private val _showExamDialog = MutableStateFlow(false)
    private val _editingExam = MutableStateFlow<TaskItem?>(null)
    private val _selectedAnnouncementForDetail = MutableStateFlow<Announcement?>(null)
    private val _isLoadingAnnouncementDetail = MutableStateFlow(false)
    private val _selectedTaskForDetail = MutableStateFlow<TaskItem?>(null)
    private val _isLoadingTaskDetail = MutableStateFlow(false)
    private val _retryTrigger = MutableStateFlow(0)

    // Separate atomic progress flow so download ticks never trigger full uiState re-filtering
    private val _downloadProgressMap = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgressMap: StateFlow<ImmutableMap<String, Float>> = _downloadProgressMap
        .map { it.toImmutableMap() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = persistentMapOf()
        )

    private val _events = Channel<CourseDetailEvent>(Channel.BUFFERED)
    val events: Flow<CourseDetailEvent> = _events.receiveAsFlow()

    private var didAutoSync = false

    private val debouncedSearchQueryFlow = _searchQuery
        .map { it.trim() }
        .debounce { query -> if (query.isEmpty()) 0L else 200L }
        .distinctUntilChanged()

    private data class RawDetailData(
        val courses: List<Course>,
        val materials: List<CourseMaterial>,
        val announcements: List<Announcement>,
        val tasks: List<TaskItem>,
        val timetableSlots: List<TimetableSlot>
    )

    private data class FilterControls(
        val selectedTab: Int,
        val searchQuery: String,
        val selectedTypeFilter: MaterialType?,
        val showOnlyDownloaded: Boolean,
        val taskTypeFilter: Int
    )

    private data class SyncAndDialogControls(
        val isSyncingMaterials: Boolean,
        val isSyncingTasks: Boolean,
        val isSyncingAnnouncements: Boolean,
        val showAddMaterialDialog: Boolean,
        val showExamDialog: Boolean,
        val editingExam: TaskItem?,
        val selectedAnnouncementForDetail: Announcement?,
        val isLoadingAnnouncementDetail: Boolean,
        val selectedTaskForDetail: TaskItem?,
        val isLoadingTaskDetail: Boolean
    )

    private val filterControlsFlow = combine(
        _selectedTab,
        debouncedSearchQueryFlow,
        _selectedTypeFilter,
        _showOnlyDownloaded,
        _taskTypeFilter
    ) { tab, query, typeFilter, onlyDownloaded, taskFilter ->
        FilterControls(tab, query, typeFilter, onlyDownloaded, taskFilter)
    }

    private val examDialogControlsFlow = combine(_showExamDialog, _editingExam) { show, editing ->
        show to editing
    }

    private val syncAndDialogControlsFlow = combine(
        _isSyncingMaterials,
        _isSyncingTasks,
        _isSyncingAnnouncements,
        _showAddMaterialDialog
    ) { syncMat, syncTasks, syncAnn, showAdd ->
        Quad(syncMat, syncTasks, syncAnn, showAdd)
    }.combine(
        combine(
            _selectedAnnouncementForDetail,
            _isLoadingAnnouncementDetail,
            _selectedTaskForDetail,
            _isLoadingTaskDetail
        ) { ann, loadingAnn, task, loadingTask ->
            Quad(ann, loadingAnn, task, loadingTask)
        }
    ) { s, d ->
        s to d
    }.combine(examDialogControlsFlow) { (s, d), e ->
        SyncAndDialogControls(
            isSyncingMaterials = s.a,
            isSyncingTasks = s.b,
            isSyncingAnnouncements = s.c,
            showAddMaterialDialog = s.d,
            showExamDialog = e.first,
            editingExam = e.second,
            selectedAnnouncementForDetail = d.a,
            isLoadingAnnouncementDetail = d.b,
            selectedTaskForDetail = d.c,
            isLoadingTaskDetail = d.d
        )
    }

    val uiState: StateFlow<CourseDetailUiState> = _retryTrigger
        .flatMapLatest {
            combine(
                courseRepository.getCoursesStream(),
                courseMaterialRepository.getMaterialsStream(courseId),
                announcementRepository.getAnnouncementsStream(),
                taskRepository.getTasksStream(),
                timetableRepository.getTimetableStream()
            ) { courses, materials, announcements, tasks, timetableSlots ->
                RawDetailData(courses, materials, announcements, tasks, timetableSlots)
            }.combine(filterControlsFlow) { raw, filters ->
                Pair(raw, filters)
            }.combine(syncAndDialogControlsFlow) { (raw, filters), syncAndDialogs ->
                val course = raw.courses.firstOrNull { it.id == courseId } ?: Course(
                    id = courseId,
                    code = "",
                    name = "課程專區",
                    instructor = "",
                    classroom = "",
                    credits = 0,
                    semester = ""
                )

                val isManualCourse = course.isManual || course.id.startsWith("c_")
                val buildingName = if (course.buildingCode.isNotBlank()) {
                    ClassroomHelper.getBuildingName(course.buildingCode)
                } else {
                    ClassroomHelper.getBuildingName(course.classroomCode)
                }

                val courseAnnouncements = raw.announcements
                    .filter { matchesCourse(it.courseId, it.courseName, course) }
                    .toImmutableList()

                val courseTasks = raw.tasks
                    .filter { matchesCourse(it.courseId, it.courseName, course) }
                val activeCourseTasks = courseTasks.filterNot { it.isIgnored }
                val ignoredCourseTasks = courseTasks.filter { it.isIgnored }

                var assignmentCount = 0
                var quizCount = 0
                var examCount = 0
                var questionnaireCount = 0
                for (task in activeCourseTasks) {
                    when (task.type) {
                        TaskType.ASSIGNMENT -> assignmentCount++
                        TaskType.QUIZ -> quizCount++
                        TaskType.EXAM -> examCount++
                        TaskType.QUESTIONNAIRE -> questionnaireCount++
                    }
                }
                val taskCounts = TaskTypeCounts(
                    all = activeCourseTasks.size,
                    assignment = assignmentCount,
                    quiz = quizCount,
                    exam = examCount,
                    questionnaire = questionnaireCount,
                    ignored = ignoredCourseTasks.size
                )

                val filteredCourseTasks = when (filters.taskTypeFilter) {
                    1 -> activeCourseTasks.filter { it.type == TaskType.ASSIGNMENT }
                    2 -> activeCourseTasks.filter { it.type == TaskType.QUIZ }
                    3 -> activeCourseTasks.filter { it.type == TaskType.EXAM }
                    4 -> activeCourseTasks.filter { it.type == TaskType.QUESTIONNAIRE }
                    5 -> ignoredCourseTasks
                    else -> activeCourseTasks
                }.toImmutableList()

                val courseSlots = raw.timetableSlots
                    .filter { matchesCourse(it.courseId, it.courseName, course) }
                    .sortedWith(compareBy({ it.dayOfWeek }, { it.periodNumber }))
                    .toImmutableList()

                val downloadedCount = raw.materials.count { it.isFilePresentOnDisk }

                val query = filters.searchQuery
                val filteredMaterials = raw.materials.filter { material ->
                    val matchesSearch = query.isBlank() ||
                        material.title.contains(query, ignoreCase = true) ||
                        material.chapterName.contains(query, ignoreCase = true) ||
                        material.fileExtension.contains(query, ignoreCase = true)
                    val matchesType = filters.selectedTypeFilter == null || material.type == filters.selectedTypeFilter
                    val matchesDownloaded = !filters.showOnlyDownloaded || material.isFilePresentOnDisk
                    matchesSearch && matchesType && matchesDownloaded
                }

                val groupedMaterials: ImmutableMap<String, ImmutableList<CourseMaterial>> =
                    filteredMaterials
                        .groupBy { it.chapterName.ifBlank { "一般講義與課程資源" } }
                        .mapValues { (_, items) -> items.toImmutableList() }
                        .toImmutableMap()

                CourseDetailUiState.Success(
                    course = course,
                    materials = raw.materials.toImmutableList(),
                    filteredMaterials = filteredMaterials.toImmutableList(),
                    groupedMaterials = groupedMaterials,
                    downloadedCount = downloadedCount,
                    courseAnnouncements = courseAnnouncements,
                    courseTasks = courseTasks.toImmutableList(),
                    filteredCourseTasks = filteredCourseTasks,
                    taskTypeFilter = filters.taskTypeFilter,
                    taskCounts = taskCounts,
                    courseSlots = courseSlots,
                    selectedTab = filters.selectedTab,
                    searchQuery = query,
                    selectedTypeFilter = filters.selectedTypeFilter,
                    showOnlyDownloaded = filters.showOnlyDownloaded,
                    isSyncingMaterials = syncAndDialogs.isSyncingMaterials,
                    isSyncingTasks = syncAndDialogs.isSyncingTasks,
                    isSyncingAnnouncements = syncAndDialogs.isSyncingAnnouncements,
                    showAddMaterialDialog = syncAndDialogs.showAddMaterialDialog,
                    showExamDialog = syncAndDialogs.showExamDialog,
                    editingExam = syncAndDialogs.editingExam,
                    selectedAnnouncementForDetail = syncAndDialogs.selectedAnnouncementForDetail,
                    selectedAnnouncementAttachments = (syncAndDialogs.selectedAnnouncementForDetail?.attachments ?: emptyList()).toImmutableList(),
                    isLoadingAnnouncementDetail = syncAndDialogs.isLoadingAnnouncementDetail,
                    selectedTaskForDetail = syncAndDialogs.selectedTaskForDetail,
                    selectedTaskAttachments = (syncAndDialogs.selectedTaskForDetail?.attachments ?: emptyList()).toImmutableList(),
                    isLoadingTaskDetail = syncAndDialogs.isLoadingTaskDetail,
                    isManualCourse = isManualCourse,
                    buildingName = buildingName
                ) as CourseDetailUiState
            }.catch { e ->
                emit(CourseDetailUiState.Error(e.message ?: "無法載入課程詳情"))
            }
        }
        .flowOn(dispatchers.default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = CourseDetailUiState.Loading
        )

    private fun matchesCourse(
        itemCourseId: String,
        itemCourseName: String,
        course: Course
    ): Boolean {
        if (itemCourseId.isNotBlank() && course.id.isNotBlank()) {
            return itemCourseId == course.id
        }
        return itemCourseName.isNotBlank() &&
            course.name.isNotBlank() &&
            course.name != "課程專區" &&
            itemCourseName == course.name
    }

    fun retry() {
        _retryTrigger.update { it + 1 }
    }

    fun onTabSelect(tab: Int) {
        _selectedTab.value = tab.coerceIn(0, 3)
    }

    fun onSearchChange(query: String) {
        _searchQuery.value = query
    }

    fun onTypeFilterSelect(filter: MaterialType?) {
        _selectedTypeFilter.value = filter
    }

    fun onToggleOnlyDownloaded() {
        _showOnlyDownloaded.update { !it }
    }

    fun onTaskTypeFilterSelect(filterIndex: Int) {
        _taskTypeFilter.value = filterIndex.coerceIn(0, 5)
    }

    fun openAddExamDialog() {
        _editingExam.value = null
        _showExamDialog.value = true
    }

    fun openEditExamDialog(exam: TaskItem) {
        _selectedTaskForDetail.value = null
        _isLoadingTaskDetail.value = false
        _editingExam.value = exam
        _showExamDialog.value = true
    }

    fun dismissExamDialog() {
        _showExamDialog.value = false
        _editingExam.value = null
    }

    fun saveManualExam(exam: TaskItem) {
        viewModelScope.launch {
            try {
                taskRepository.upsertManualExam(exam)
                _showExamDialog.value = false
                _editingExam.value = null
                _events.send(CourseDetailEvent.ShowMessage(if (exam.id.isBlank()) "已新增考試「${exam.title}」" else "已更新考試「${exam.title}」"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("儲存考試失敗", e)
            }
        }
    }

    fun deleteManualExam(exam: TaskItem) {
        viewModelScope.launch {
            try {
                taskRepository.deleteManualExam(exam.id)
                _showExamDialog.value = false
                _editingExam.value = null
                if (_selectedTaskForDetail.value?.id == exam.id) {
                    _selectedTaskForDetail.value = null
                }
                _events.send(CourseDetailEvent.ExamDeleted(exam))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("刪除考試失敗", e)
            }
        }
    }

    fun restoreExam(exam: TaskItem) {
        viewModelScope.launch {
            try {
                taskRepository.upsertManualExam(exam)
                _events.send(CourseDetailEvent.ShowMessage("已復原考試「${exam.title}」"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("復原考試失敗", e)
            }
        }
    }

    fun setTaskIgnored(task: TaskItem, ignored: Boolean) {
        viewModelScope.launch {
            try {
                taskRepository.setTaskIgnored(task.id, ignored)
                if (_selectedTaskForDetail.value?.id == task.id) {
                    _selectedTaskForDetail.value = _selectedTaskForDetail.value?.copy(isIgnored = ignored)
                }
                _events.send(CourseDetailEvent.TaskIgnoredChanged(task, ignored))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("更新失敗", e)
            }
        }
    }

    fun setShowAddMaterialDialog(show: Boolean) {
        _showAddMaterialDialog.value = show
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
                        _events.send(CourseDetailEvent.ShowMessage(e.message ?: "登入已逾期，請重新登入"))
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                if (_selectedAnnouncementForDetail.value?.id == announcement.id) {
                    _isLoadingAnnouncementDetail.value = false
                }
            }
        }
    }

    fun selectTaskForDetail(task: TaskItem?) {
        _selectedTaskForDetail.value = task
        if (task == null) {
            _isLoadingTaskDetail.value = false
        }
    }

    fun openTaskDetail(task: TaskItem) {
        _selectedTaskForDetail.value = task
        if (task.isManual) {
            _isLoadingTaskDetail.value = false
            return
        }
        _isLoadingTaskDetail.value = true
        viewModelScope.launch {
            try {
                val res = taskRepository.fetchTaskDetail(task.id)
                res.onSuccess { detailed ->
                    if (_selectedTaskForDetail.value?.id == task.id) {
                        _selectedTaskForDetail.value = detailed
                    }
                }.onFailure { e ->
                    if (e is SessionExpiredException) {
                        _events.send(CourseDetailEvent.ShowMessage(e.message ?: "登入已逾期，請重新登入"))
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                if (_selectedTaskForDetail.value?.id == task.id) {
                    _isLoadingTaskDetail.value = false
                }
            }
        }
    }

    fun autoSyncIfEmpty(
        materialsEmpty: Boolean,
        announcementsEmpty: Boolean,
        tasksEmpty: Boolean,
        courseName: String
    ) {
        if (didAutoSync || courseId.isBlank() || courseId.startsWith("c_")) return
        didAutoSync = true
        if (materialsEmpty) syncMaterials()
        if (announcementsEmpty) syncAnnouncements(courseName)
        if (tasksEmpty) syncTasks(courseName)
    }

    fun syncAll(courseName: String = "") {
        if (courseId.startsWith("c_")) {
            viewModelScope.launch {
                _events.send(CourseDetailEvent.ShowMessage("此為本機自訂課程，無法從 eClass 同步"))
            }
            return
        }
        syncMaterials()
        syncAnnouncements(courseName)
        syncTasks(courseName)
    }

    fun syncMaterials(onCompleted: ((Result<List<CourseMaterial>>) -> Unit)? = null) {
        if (_isSyncingMaterials.value) return
        if (courseId.startsWith("c_")) {
            onCompleted?.invoke(Result.success(emptyList()))
            return
        }
        viewModelScope.launch {
            _isSyncingMaterials.value = true
            try {
                val res = courseMaterialRepository.syncCourseMaterials(courseId)
                res.onFailure { e ->
                    emitErrorMessage("教材同步失敗", e)
                }
                onCompleted?.invoke(res)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("教材同步失敗", e)
                onCompleted?.invoke(Result.failure(e))
            } finally {
                _isSyncingMaterials.value = false
            }
        }
    }

    fun syncAnnouncements(
        courseName: String = "",
        onCompleted: ((Result<List<Announcement>>) -> Unit)? = null
    ) {
        if (_isSyncingAnnouncements.value) return
        if (courseId.startsWith("c_")) {
            onCompleted?.invoke(Result.success(emptyList()))
            return
        }
        viewModelScope.launch {
            _isSyncingAnnouncements.value = true
            try {
                val res = announcementRepository.syncCourseAnnouncements(courseId, courseName)
                res.onFailure { e ->
                    emitErrorMessage("公告同步失敗", e)
                }
                onCompleted?.invoke(res)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("公告同步失敗", e)
                onCompleted?.invoke(Result.failure(e))
            } finally {
                _isSyncingAnnouncements.value = false
            }
        }
    }

    fun syncTasks(
        courseName: String = "",
        onCompleted: ((Result<List<TaskItem>>) -> Unit)? = null
    ) {
        if (_isSyncingTasks.value) return
        if (courseId.startsWith("c_")) {
            onCompleted?.invoke(Result.success(emptyList()))
            return
        }
        viewModelScope.launch {
            _isSyncingTasks.value = true
            try {
                val res = taskRepository.syncCourseTasks(courseId, courseName)
                res.onFailure { e ->
                    emitErrorMessage("作業同步失敗", e)
                }
                onCompleted?.invoke(res)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("作業同步失敗", e)
                onCompleted?.invoke(Result.failure(e))
            } finally {
                _isSyncingTasks.value = false
            }
        }
    }

    fun downloadMaterial(
        material: CourseMaterial,
        onResult: ((Result<File>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _downloadProgressMap.update { it + (material.id to 0.05f) }
            try {
                val res = courseMaterialRepository.downloadMaterial(material) { p ->
                    _downloadProgressMap.update { it + (material.id to p) }
                }
                res.fold(
                    onSuccess = {
                        _events.send(CourseDetailEvent.ShowMessage("「${material.title}」下載完成"))
                    },
                    onFailure = { error ->
                        when (error) {
                            is ExternalMaterialLinkException -> {
                                _events.send(
                                    CourseDetailEvent.OpenExternalUrl(
                                        url = error.url,
                                        noticeMessage = "此教材為外部線上連結，已為您開啟瀏覽器"
                                    )
                                )
                            }
                            is SessionExpiredException -> {
                                _events.send(
                                    CourseDetailEvent.ShowMessage(error.message ?: "登入已逾期，請重新登入")
                                )
                            }
                            else -> {
                                _events.send(
                                    CourseDetailEvent.ShowMessage("下載失敗：${error.localizedMessage ?: "請稍後重試"}")
                                )
                            }
                        }
                    }
                )
                onResult?.invoke(res)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("下載失敗", e)
                onResult?.invoke(Result.failure(e))
            } finally {
                _downloadProgressMap.update { it - material.id }
            }
        }
    }

    fun openMaterial(material: CourseMaterial) {
        viewModelScope.launch {
            val fileResult = withContext(dispatchers.io) {
                CourseMaterialDownloader.getDownloadedFile(material)
            }
            fileResult.fold(
                onSuccess = { file ->
                    _events.send(
                        CourseDetailEvent.OpenLocalFile(
                            file = file,
                            mimeType = material.mimeType,
                            title = material.title,
                            fileExtension = material.fileExtension
                        )
                    )
                },
                onFailure = { error ->
                    _events.send(CourseDetailEvent.ShowMessage(error.message ?: "無法開啟檔案"))
                }
            )
        }
    }

    fun deleteDownloadedMaterial(material: CourseMaterial) {
        viewModelScope.launch {
            try {
                courseMaterialRepository.deleteDownloadedMaterial(material)
                _events.send(CourseDetailEvent.ShowMessage("已刪除「${material.title}」本機下載檔案"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("刪除檔案失敗", e)
            }
        }
    }

    fun addCustomMaterial(material: CourseMaterial) {
        viewModelScope.launch {
            try {
                courseMaterialRepository.addCustomMaterial(material)
                _showAddMaterialDialog.value = false
                _events.send(CourseDetailEvent.ShowMessage("已新增教材項目"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("新增教材失敗", e)
            }
        }
    }

    fun deleteMaterial(materialId: String) {
        viewModelScope.launch {
            try {
                courseMaterialRepository.deleteMaterial(materialId)
                _events.send(CourseDetailEvent.ShowMessage("已刪除自訂項目"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("刪除項目失敗", e)
            }
        }
    }

    fun deleteCourse() {
        viewModelScope.launch {
            try {
                courseRepository.deleteCourse(courseId)
                _events.send(CourseDetailEvent.CourseDeleted)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitErrorMessage("刪除課程失敗", e)
            }
        }
    }

    private suspend fun emitErrorMessage(prefix: String, error: Throwable) {
        val message = if (error is SessionExpiredException) {
            error.message ?: "登入已逾期，請重新登入"
        } else {
            "$prefix：${error.localizedMessage ?: "請稍後重試"}"
        }
        _events.send(CourseDetailEvent.ShowMessage(message))
    }

    private data class Quad<A, B, C, D>(
        val a: A,
        val b: B,
        val c: C,
        val d: D
    )
}
