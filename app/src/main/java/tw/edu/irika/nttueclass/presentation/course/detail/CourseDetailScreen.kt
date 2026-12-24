package tw.edu.irika.nttueclass.presentation.course.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.launch
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import tw.edu.irika.nttueclass.domain.model.MaterialType
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.presentation.calendar.AddEditExamDialog
import tw.edu.irika.nttueclass.presentation.calendar.formatReminderOffsetsSummary
import tw.edu.irika.nttueclass.presentation.common.ItemDetailSheet
import tw.edu.irika.nttueclass.presentation.common.safeOpenLocalFile
import tw.edu.irika.nttueclass.presentation.common.safeOpenUrl
import tw.edu.irika.nttueclass.presentation.course.CourseDetailEvent
import tw.edu.irika.nttueclass.presentation.course.CourseDetailUiState
import tw.edu.irika.nttueclass.presentation.course.CourseDetailViewModel
import tw.edu.irika.nttueclass.ui.motion.CourseListSkeleton
import tw.edu.irika.nttueclass.ui.motion.MotionStateContent
import tw.edu.irika.nttueclass.ui.motion.MotionTabContent

/**
 * 課程詳情主畫面 (包含教材、公告、作業、課程資訊分頁)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailScreen(
    courseId: String,
    initialTab: Int = 0,
    onNavigateBack: () -> Unit,
    viewModel: CourseDetailViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()

    LaunchedEffect(initialTab) {
        viewModel.onTabSelect(initialTab)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is CourseDetailEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is CourseDetailEvent.OpenLocalFile -> {
                    val contentUri = try {
                        FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            event.file
                        )
                    } catch (_: Exception) {
                        null
                    }
                    if (contentUri == null) {
                        snackbarHostState.showSnackbar("找不到可開啟此檔案格式的應用程式")
                    } else {
                        val error = safeOpenLocalFile(
                            context = context,
                            uri = contentUri,
                            mimeType = event.mimeType,
                            chooserTitle = "開啟教材：「${event.title}」"
                        )
                        if (error != null) {
                            snackbarHostState.showSnackbar(error)
                        }
                    }
                }
                is CourseDetailEvent.OpenExternalUrl -> {
                    val error = safeOpenUrl(context, event.url, baseUrl = NttuHttpClient.BASE_URL)
                    if (error != null) {
                        snackbarHostState.showSnackbar(error)
                    } else if (!event.noticeMessage.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(event.noticeMessage)
                    }
                }
                is CourseDetailEvent.TaskIgnoredChanged -> {
                    if (event.ignored) {
                        val action = snackbarHostState.showSnackbar(
                            message = "已忽略「${event.task.title}」",
                            actionLabel = "復原",
                            duration = SnackbarDuration.Long
                        )
                        if (action == SnackbarResult.ActionPerformed) {
                            viewModel.setTaskIgnored(event.task, false)
                        }
                    } else {
                        snackbarHostState.showSnackbar("已還原「${event.task.title}」")
                    }
                }
                is CourseDetailEvent.ExamDeleted -> {
                    val action = snackbarHostState.showSnackbar(
                        message = "已刪除考試「${event.exam.title}」",
                        actionLabel = "復原",
                        duration = SnackbarDuration.Long
                    )
                    if (action == SnackbarResult.ActionPerformed) {
                        viewModel.restoreExam(event.exam)
                    }
                }
                is CourseDetailEvent.CourseDeleted -> {
                    onNavigateBack()
                }
            }
        }
    }

    val isLoaded = uiState is CourseDetailUiState.Success
    LaunchedEffect(courseId, isLoaded) {
        val success = uiState as? CourseDetailUiState.Success ?: return@LaunchedEffect
        viewModel.autoSyncIfEmpty(
            materialsEmpty = success.materials.isEmpty(),
            announcementsEmpty = success.courseAnnouncements.isEmpty(),
            tasksEmpty = success.courseTasks.isEmpty(),
            courseName = success.course.name
        )
    }

    MotionStateContent(
        targetState = uiState,
        contentKey = { it::class },
        label = "CourseDetailState",
        modifier = Modifier.fillMaxSize()
    ) { state ->
        when (state) {
            is CourseDetailUiState.Loading -> {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("課程專區", style = MaterialTheme.typography.titleMedium) },
                            navigationIcon = {
                                IconButton(onClick = onNavigateBack) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "返回課程列表"
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        )
                    }
                ) { innerPadding ->
                    CourseListSkeleton(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
            is CourseDetailUiState.Error -> {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("課程專區", style = MaterialTheme.typography.titleMedium) },
                            navigationIcon = {
                                IconButton(onClick = onNavigateBack) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "返回課程列表"
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = state.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center
                            )
                            if (state.canRetry) {
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { viewModel.retry() },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("重試載入")
                                }
                            }
                        }
                    }
                }
            }
            is CourseDetailUiState.Success -> {
                val course = state.course
                val isAnySyncing = state.isSyncingMaterials ||
                    state.isSyncingAnnouncements ||
                    state.isSyncingTasks
                val isSyncingCurrent = when (state.selectedTab) {
                    0 -> state.isSyncingMaterials
                    1 -> state.isSyncingAnnouncements
                    2 -> state.isSyncingTasks
                    else -> isAnySyncing
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text(
                                        text = course.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (course.instructor.isNotBlank()) {
                                        Text(
                                            text = "授課教師：${course.instructor}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            },
                            navigationIcon = {
                                IconButton(onClick = onNavigateBack) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "返回課程列表"
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = {
                                        when (state.selectedTab) {
                                            0 -> viewModel.syncMaterials()
                                            1 -> viewModel.syncAnnouncements(course.name)
                                            2 -> viewModel.syncTasks(course.name)
                                            else -> viewModel.syncAll(course.name)
                                        }
                                    },
                                    enabled = !isSyncingCurrent && !state.isManualCourse
                                ) {
                                    val refreshDesc = when (state.selectedTab) {
                                        0 -> "同步教材"
                                        1 -> "同步公告"
                                        2 -> "同步作業"
                                        else -> "同步全部課程資料"
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = refreshDesc,
                                        tint = if (isSyncingCurrent || state.isManualCourse) {
                                            MaterialTheme.colorScheme.outline
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (state.isManualCourse) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("此為本機自訂課程，無對應 eClass 網頁版")
                                            }
                                        } else {
                                            val url = "${NttuHttpClient.BASE_URL}/course/${course.id}"
                                            val error = safeOpenUrl(context, url, baseUrl = NttuHttpClient.BASE_URL)
                                            if (error != null) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(error)
                                                }
                                            }
                                        }
                                    },
                                    enabled = !state.isManualCourse
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInBrowser,
                                        contentDescription = if (state.isManualCourse) {
                                            "本機自訂課程無網頁版"
                                        } else {
                                            "開啟網頁版 eClass"
                                        },
                                        tint = if (state.isManualCourse) {
                                            MaterialTheme.colorScheme.outline
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        )
                    },
                    floatingActionButton = {
                        if (state.selectedTab == 0) {
                            FloatingActionButton(
                                onClick = { viewModel.setShowAddMaterialDialog(true) },
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "新增本機教材或筆記"
                                )
                            }
                        } else if (state.selectedTab == 2) {
                            FloatingActionButton(
                                onClick = viewModel::openAddExamDialog,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "新增課程考試"
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                    ) {
                        CourseHeaderCard(
                            course = course,
                            materialsCount = state.materials.size,
                            downloadedCount = state.downloadedCount,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )

                        PrimaryTabRow(
                            selectedTabIndex = state.selectedTab,
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary
                        ) {
                            Tab(
                                selected = state.selectedTab == 0,
                                onClick = { viewModel.onTabSelect(0) },
                                text = {
                                    Text(
                                        text = "教材 (${state.materials.size})",
                                        fontWeight = if (state.selectedTab == 0) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            )
                            Tab(
                                selected = state.selectedTab == 1,
                                onClick = { viewModel.onTabSelect(1) },
                                text = {
                                    Text(
                                        text = "公告 (${state.courseAnnouncements.size})",
                                        fontWeight = if (state.selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            )
                            Tab(
                                selected = state.selectedTab == 2,
                                onClick = { viewModel.onTabSelect(2) },
                                text = {
                                    Text(
                                        text = "作業 (${state.taskCounts.all})",
                                        fontWeight = if (state.selectedTab == 2) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            )
                            Tab(
                                selected = state.selectedTab == 3,
                                onClick = { viewModel.onTabSelect(3) },
                                text = {
                                    Text(
                                        text = "資訊",
                                        fontWeight = if (state.selectedTab == 3) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            )
                        }

                        if (isAnySyncing) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        MotionTabContent(
                            selectedTab = state.selectedTab,
                            label = "CourseDetailTabContent",
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) { tab ->
                            when (tab) {
                                0 -> {
                                    CourseMaterialsTabHost(
                                        groupedMaterials = state.groupedMaterials,
                                        hasAnyMaterials = state.materials.isNotEmpty(),
                                        searchQuery = searchQuery,
                                        selectedTypeFilter = state.selectedTypeFilter,
                                        showOnlyDownloaded = state.showOnlyDownloaded,
                                        isManualCourse = state.isManualCourse,
                                        downloadProgressFlow = viewModel.downloadProgressMap,
                                        onSearchChange = { viewModel.onSearchChange(it) },
                                        onTypeFilterSelect = { viewModel.onTypeFilterSelect(it) },
                                        onToggleOnlyDownloaded = { viewModel.onToggleOnlyDownloaded() },
                                        onDownloadMaterial = { viewModel.downloadMaterial(it) },
                                        onOpenMaterial = { viewModel.openMaterial(it) },
                                        onDeleteLocalFile = { viewModel.deleteDownloadedMaterial(it) },
                                        onDeleteCustomMaterial = { viewModel.deleteMaterial(it.id) },
                                        onSync = { viewModel.syncMaterials() }
                                    )
                                }
                                1 -> {
                                    CourseAnnouncementsTabContent(
                                        announcements = state.courseAnnouncements,
                                        onSelectAnnouncement = { viewModel.openAnnouncementDetail(it) },
                                        onSync = { viewModel.syncAnnouncements(course.name) },
                                        isManualCourse = state.isManualCourse
                                    )
                                }
                                2 -> {
                                    CourseTasksTabContent(
                                        filteredTasks = state.filteredCourseTasks,
                                        taskCounts = state.taskCounts,
                                        selectedTypeFilter = state.taskTypeFilter,
                                        onTypeFilterSelect = { viewModel.onTaskTypeFilterSelect(it) },
                                        onSelectTask = { viewModel.openTaskDetail(it) },
                                        onEditExam = { viewModel.openEditExamDialog(it) },
                                        onToggleIgnoreTask = { task -> viewModel.setTaskIgnored(task, !task.isIgnored) },
                                        onSync = { viewModel.syncTasks(course.name) },
                                        isManualCourse = state.isManualCourse
                                    )
                                }
                                3 -> {
                                    CourseInfoTabContent(
                                        course = course,
                                        buildingName = state.buildingName,
                                        isManualCourse = state.isManualCourse,
                                        slots = state.courseSlots,
                                        onDeleteCourse = { viewModel.deleteCourse() }
                                    )
                                }
                            }
                        }
                    }
                }

                // 公告詳情 Sheet
                state.selectedAnnouncementForDetail?.let { announcement ->
                    val subtitle = buildList {
                        if (announcement.courseName.isNotBlank()) add(announcement.courseName)
                        if (announcement.date.isNotBlank()) add(announcement.date)
                        if (announcement.author.isNotBlank()) add("發布者：${announcement.author}")
                    }.joinToString(" · ")

                    ItemDetailSheet(
                        title = announcement.title,
                        subtitle = subtitle,
                        content = announcement.content.ifBlank { announcement.contentSummary },
                        attachments = state.selectedAnnouncementAttachments,
                        isLoading = state.isLoadingAnnouncementDetail,
                        externalUrl = announcement.url.ifBlank {
                            if (!state.isManualCourse) "${NttuHttpClient.BASE_URL}/bulletin" else null
                        },
                        onDismiss = { viewModel.selectAnnouncementForDetail(null) },
                        onOpenUrl = { url ->
                            val error = safeOpenUrl(context, url, baseUrl = NttuHttpClient.BASE_URL)
                            if (error != null) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(error)
                                }
                            }
                        }
                    )
                }

                // 作業/測驗/考試/問卷詳情 Sheet
                state.selectedTaskForDetail?.let { task ->
                    val typeName = when (task.type) {
                        TaskType.ASSIGNMENT -> "作業"
                        TaskType.QUIZ -> "測驗"
                        TaskType.EXAM -> "考試"
                        TaskType.QUESTIONNAIRE -> "問卷"
                    }
                    val statusText = when {
                        task.isIgnored -> "已忽略"
                        task.type == TaskType.EXAM && task.isPastExam -> "已結束"
                        task.type == TaskType.EXAM -> "即將考試"
                        task.isSubmitted -> "已繳交"
                        task.status == TaskStatus.OVERDUE -> "未繳交 (已逾期)"
                        else -> "未繳交"
                    }
                    val timeDisplay = task.formatExamTimeDisplay()
                    val subtitle = buildList {
                        add(typeName)
                        if (task.dueDateTime.isNotBlank()) {
                            add(if (task.type == TaskType.EXAM) "日期：${task.dueDateTime}" else "截止：${task.dueDateTime}")
                        } else {
                            add("無具體期限")
                        }
                        if (timeDisplay.isNotBlank()) add("時間：$timeDisplay")
                        if (task.location.isNotBlank()) add("地點：${task.location}")
                        add(statusText)
                        task.score?.takeIf { it.isNotBlank() }?.let { add("成績：$it") }
                    }.joinToString(" · ")

                    val detailContent = if (task.isManual) {
                        buildString {
                            if (task.content.isNotBlank()) {
                                append(task.content)
                                append("\n\n")
                            }
                            append("考前提醒：${formatReminderOffsetsSummary(task.reminderOffsetsMinutes)}")
                        }
                    } else {
                        task.content.ifBlank { "無詳細說明。" }
                    }

                    val path = when (task.type) {
                        TaskType.ASSIGNMENT -> "homeworkList"
                        TaskType.QUESTIONNAIRE -> "questionnaireList"
                        TaskType.QUIZ, TaskType.EXAM -> "examList"
                    }
                    val externalUrl = if (task.isManual) {
                        null
                    } else {
                        task.url.ifBlank {
                            if (!state.isManualCourse) {
                                "${NttuHttpClient.BASE_URL}/course/$path/${course.id}"
                            } else {
                                null
                            }
                        }
                    }

                    ItemDetailSheet(
                        title = task.title,
                        subtitle = subtitle,
                        content = detailContent,
                        attachments = state.selectedTaskAttachments,
                        isLoading = state.isLoadingTaskDetail,
                        externalUrl = externalUrl,
                        onDismiss = { viewModel.selectTaskForDetail(null) },
                        onOpenUrl = { url ->
                            val error = safeOpenUrl(context, url, baseUrl = NttuHttpClient.BASE_URL)
                            if (error != null) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(error)
                                }
                            }
                        },
                        secondaryActionLabel = when {
                            task.isManual -> "編輯考試"
                            task.isIgnored -> "取消忽略"
                            else -> "忽略此項目"
                        },
                        secondaryActionIcon = when {
                            task.isManual -> Icons.Default.Edit
                            task.isIgnored -> Icons.Default.Visibility
                            else -> Icons.Default.VisibilityOff
                        },
                        onSecondaryAction = {
                            if (task.isManual) {
                                viewModel.openEditExamDialog(task)
                            } else {
                                viewModel.setTaskIgnored(task, !task.isIgnored)
                                viewModel.selectTaskForDetail(null)
                            }
                        }
                    )
                }

                // 手動新增/編輯課程考試對話框
                if (state.showExamDialog) {
                    AddEditExamDialog(
                        initialExam = state.editingExam,
                        preselectedCourse = course,
                        courses = kotlinx.collections.immutable.persistentListOf(course),
                        onSave = viewModel::saveManualExam,
                        onDelete = viewModel::deleteManualExam,
                        onDismiss = viewModel::dismissExamDialog
                    )
                }

                // 手動新增自訂教材對話框
                if (state.showAddMaterialDialog) {
                    AddCustomMaterialDialog(
                        courseId = course.id,
                        onDismiss = { viewModel.setShowAddMaterialDialog(false) },
                        onSave = { newMaterial -> viewModel.addCustomMaterial(newMaterial) }
                    )
                }
            }
        }
    }
}

/**
 * 將 downloadProgressFlow 收集範圍限制在教材分頁內，避免下載進度更新觸發整個 CourseDetailScreen 重組
 */
@Composable
private fun CourseMaterialsTabHost(
    groupedMaterials: ImmutableMap<String, ImmutableList<CourseMaterial>>,
    hasAnyMaterials: Boolean,
    searchQuery: String,
    selectedTypeFilter: MaterialType?,
    showOnlyDownloaded: Boolean,
    isManualCourse: Boolean,
    downloadProgressFlow: kotlinx.coroutines.flow.StateFlow<ImmutableMap<String, Float>>,
    onSearchChange: (String) -> Unit,
    onTypeFilterSelect: (MaterialType?) -> Unit,
    onToggleOnlyDownloaded: () -> Unit,
    onDownloadMaterial: (CourseMaterial) -> Unit,
    onOpenMaterial: (CourseMaterial) -> Unit,
    onDeleteLocalFile: (CourseMaterial) -> Unit,
    onDeleteCustomMaterial: (CourseMaterial) -> Unit,
    onSync: () -> Unit
) {
    val downloadProgressMap by downloadProgressFlow.collectAsStateWithLifecycle()

    CourseMaterialsTabContent(
        groupedMaterials = groupedMaterials,
        hasAnyMaterials = hasAnyMaterials,
        searchQuery = searchQuery,
        onSearchChange = onSearchChange,
        selectedTypeFilter = selectedTypeFilter,
        onTypeFilterSelect = onTypeFilterSelect,
        showOnlyDownloaded = showOnlyDownloaded,
        onToggleOnlyDownloaded = onToggleOnlyDownloaded,
        downloadProgressMap = downloadProgressMap,
        onDownloadMaterial = onDownloadMaterial,
        onOpenMaterial = onOpenMaterial,
        onDeleteLocalFile = onDeleteLocalFile,
        onDeleteCustomMaterial = onDeleteCustomMaterial,
        onSync = onSync,
        isManualCourse = isManualCourse
    )
}
