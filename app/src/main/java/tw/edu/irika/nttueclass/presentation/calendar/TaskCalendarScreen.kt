package tw.edu.irika.nttueclass.presentation.calendar

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.presentation.common.ItemDetailSheet
import tw.edu.irika.nttueclass.presentation.common.safeOpenUrl
import tw.edu.irika.nttueclass.ui.motion.TaskListSkeleton
import tw.edu.irika.nttueclass.ui.theme.CalendarAssignmentDark
import tw.edu.irika.nttueclass.ui.theme.CalendarAssignmentLight
import tw.edu.irika.nttueclass.ui.theme.CalendarExamDark
import tw.edu.irika.nttueclass.ui.theme.CalendarExamLight
import tw.edu.irika.nttueclass.ui.theme.CalendarQuizDark
import tw.edu.irika.nttueclass.ui.theme.CalendarQuizLight
import tw.edu.irika.nttueclass.ui.theme.StatusSuccess
import tw.edu.irika.nttueclass.ui.theme.StatusUrgent
import tw.edu.irika.nttueclass.ui.theme.StatusWarning
import java.time.YearMonth

private val CALENDAR_CARD_SHAPE = RoundedCornerShape(16.dp)
private val TASK_CARD_SHAPE = RoundedCornerShape(14.dp)
private val TAG_SHAPE = RoundedCornerShape(6.dp)
private val BUTTON_SHAPE = RoundedCornerShape(10.dp)
private val WEEKDAY_HEADERS = listOf("一", "二", "三", "四", "五", "六", "日")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskCalendarScreen(
    onNavigateBack: () -> Unit,
    onNavigateToCourseDetail: (courseId: String) -> Unit,
    viewModel: TaskCalendarViewModel = hiltViewModel()
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is TaskCalendarEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Short
                    )
                }
                is TaskCalendarEvent.TaskIgnoredChanged -> {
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
                        snackbarHostState.showSnackbar(
                            message = "已還原「${event.task.title}」",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                is TaskCalendarEvent.ExamDeleted -> {
                    val action = snackbarHostState.showSnackbar(
                        message = "已刪除考試「${event.exam.title}」",
                        actionLabel = "復原",
                        duration = SnackbarDuration.Long
                    )
                    if (action == SnackbarResult.ActionPerformed) {
                        viewModel.restoreExam(event.exam)
                    }
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "作業・測驗・考試",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::jumpToToday) {
                        Icon(
                            imageVector = Icons.Default.Today,
                            contentDescription = "回到今天",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        TaskCalendarContent(
            onNavigateToCourseDetail = onNavigateToCourseDetail,
            onShowMessage = null,
            collectEvents = false,
            viewModel = viewModel,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        )
    }
}

/**
 * 獨立無 TopAppBar 的日曆主內容，供主分頁與次級頁共用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskCalendarContent(
    onNavigateToCourseDetail: (courseId: String) -> Unit,
    isSyncing: Boolean = false,
    onSync: () -> Unit = {},
    onShowMessage: ((String) -> Unit)? = null,
    onShowActionMessage: ((message: String, actionLabel: String, onAction: () -> Unit) -> Unit)? = null,
    collectEvents: Boolean = true,
    viewModel: TaskCalendarViewModel = hiltViewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = remember(bgColor) { bgColor.luminance() <= 0.5f }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val showMessage: (String) -> Unit = remember(context, onShowMessage) {
        { msg ->
            if (onShowMessage != null) {
                onShowMessage(msg)
            } else {
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (collectEvents) {
        LaunchedEffect(viewModel) {
            viewModel.events.collect { event ->
                when (event) {
                    is TaskCalendarEvent.ShowMessage -> {
                        showMessage(event.message)
                    }
                    is TaskCalendarEvent.TaskIgnoredChanged -> {
                        if (event.ignored) {
                            val msg = "已忽略「${event.task.title}」"
                            if (onShowActionMessage != null) {
                                onShowActionMessage(msg, "復原") {
                                    viewModel.setTaskIgnored(event.task, false)
                                }
                            } else {
                                showMessage(msg)
                            }
                        } else {
                            showMessage("已還原「${event.task.title}」")
                        }
                    }
                    is TaskCalendarEvent.ExamDeleted -> {
                        val msg = "已刪除考試「${event.exam.title}」"
                        if (onShowActionMessage != null) {
                            onShowActionMessage(msg, "復原") {
                                viewModel.restoreExam(event.exam)
                            }
                        } else {
                            showMessage(msg)
                        }
                    }
                }
            }
        }
    }

    val onClickTask = remember(viewModel) { viewModel::openTaskDetail }
    val onEditExam = remember(viewModel) { viewModel::openEditExamDialog }
    val onIgnoreTask = remember(viewModel) { { task: TaskItem -> viewModel.setTaskIgnored(task, true) } }
    val onSelectEpochDay = remember(viewModel) { viewModel::selectEpochDay }
    val onPreviousMonth = remember(viewModel) { viewModel::previousMonth }
    val onNextMonth = remember(viewModel) { viewModel::nextMonth }
    val onJumpToday = remember(viewModel) { viewModel::jumpToToday }
    val onSelectViewMode = remember(viewModel) { viewModel::setViewMode }
    val onTypeFilterSelect = remember(viewModel) { viewModel::onTypeFilterSelect }
    val onTogglePast = remember(viewModel) { viewModel::togglePastTimelineExpanded }
    val onToggleUndated = remember(viewModel) { viewModel::toggleUndatedExpanded }

    when (val state = uiState) {
        is TaskCalendarUiState.Loading -> {
            TaskListSkeleton(modifier = modifier.fillMaxSize())
        }
        is TaskCalendarUiState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = state.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    if (state.canRetry) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = viewModel::retry, shape = BUTTON_SHAPE) {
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
        is TaskCalendarUiState.Success -> {
            val isViewingToday = state.selectedDate == state.today &&
                state.displayedMonth == YearMonth.from(state.today)
            val listState = rememberLazyListState()

            Box(modifier = modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Fixed lightweight header outside LazyColumn to avoid IntrinsicSize/AnimatedVisibility overhead
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CalendarViewModeToggle(
                            viewMode = state.viewMode,
                            onSelectViewMode = onSelectViewMode
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            state.typeFilterOptions.forEachIndexed { index, label ->
                                key(index) {
                                    val isSelected = state.selectedTypeFilter == index
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { onTypeFilterSelect(index) },
                                        label = {
                                            Text(
                                                text = label,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    )
                                }
                            }
                        }
                    }

                    PullToRefreshBox(
                        isRefreshing = isSyncing,
                        onRefresh = onSync,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 92.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (state.viewMode == CalendarViewMode.MONTH) {
                                item(key = "calendar_card", contentType = "calendar") {
                                    MonthCalendarCard(
                                        displayedMonth = state.displayedMonth,
                                        selectedEpochDay = state.selectedEpochDay,
                                        monthTaskCount = state.monthTaskCount,
                                        monthCells = state.monthCells,
                                        showJumpToday = !isViewingToday,
                                        isDark = isDark,
                                        onPreviousMonth = onPreviousMonth,
                                        onNextMonth = onNextMonth,
                                        onJumpToday = onJumpToday,
                                        onSelectEpochDay = onSelectEpochDay
                                    )
                                }

                                item(key = "selected_day_header", contentType = "section_header") {
                                    val weekday = WEEKDAY_HEADERS.getOrElse(state.selectedDate.dayOfWeek.value - 1) { "" }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${state.selectedDate.monthValue} 月 ${state.selectedDate.dayOfMonth} 日（週$weekday）",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${state.selectedDateTasks.size} 項",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (state.selectedDateTasks.isEmpty()) {
                                    item(key = "selected_day_empty", contentType = "empty") {
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = TASK_CARD_SHAPE,
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.surface
                                            ),
                                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(16.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "這一天沒有作業、測驗或考試。",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TextButton(onClick = viewModel::openAddExamDialog) {
                                                    Text("新增考試")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    items(
                                        items = state.selectedDateTasks,
                                        key = { "day_${it.id}" },
                                        contentType = { "calendar_task" }
                                    ) { task ->
                                        CalendarTaskCard(
                                            task = task,
                                            countdownLabel = state.taskCountdownLabels[task.id],
                                            isDark = isDark,
                                            onClick = { onClickTask(task) },
                                            onEdit = if (task.isManual) { { onEditExam(task) } } else null,
                                            onIgnore = if (!task.isManual) { { onIgnoreTask(task) } } else null
                                        )
                                    }
                                }
                            } else {
                                // TIMELINE (Agenda) view
                                if (state.timelineGroups.isEmpty()) {
                                    item(key = "timeline_empty", contentType = "empty") {
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = TASK_CARD_SHAPE,
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.surface
                                            ),
                                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(20.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(
                                                    text = "接下來沒有已排程的作業、測驗或考試。",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center
                                                )
                                                Spacer(modifier = Modifier.height(8.dp))
                                                TextButton(onClick = viewModel::openAddExamDialog) {
                                                    Text("手動新增考試日期")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    state.timelineGroups.forEach { group ->
                                        val weekday = WEEKDAY_HEADERS.getOrElse(group.date.dayOfWeek.value - 1) { "" }
                                        item(key = "tl_header_${group.date}", contentType = "timeline_header") {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 6.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${group.date.monthValue} 月 ${group.date.dayOfMonth} 日（週$weekday）",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Surface(
                                                    color = if (group.date == state.today) {
                                                        MaterialTheme.colorScheme.primaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceVariant
                                                    },
                                                    shape = TAG_SHAPE
                                                ) {
                                                    Text(
                                                        text = group.relativeLabel,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (group.date == state.today) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        items(
                                            items = group.tasks,
                                            key = { "tl_${group.date}_${it.id}" },
                                            contentType = { "calendar_task" }
                                        ) { task ->
                                            CalendarTaskCard(
                                                task = task,
                                                countdownLabel = state.taskCountdownLabels[task.id],
                                                isDark = isDark,
                                                onClick = { onClickTask(task) },
                                                onEdit = if (task.isManual) { { onEditExam(task) } } else null,
                                                onIgnore = if (!task.isManual) { { onIgnoreTask(task) } } else null
                                            )
                                        }
                                    }
                                }

                                if (state.pastTimelineTasks.isNotEmpty()) {
                                    item(key = "past_header", contentType = "expandable_header") {
                                        ExpandableSectionHeader(
                                            title = "已結束 / 過去項目 (${state.pastTimelineTasks.size})",
                                            expanded = state.isPastTimelineExpanded,
                                            onToggle = onTogglePast
                                        )
                                    }
                                    if (state.isPastTimelineExpanded) {
                                        items(
                                            items = state.pastTimelineTasks,
                                            key = { "past_${it.id}" },
                                            contentType = { "calendar_task" }
                                        ) { task ->
                                            CalendarTaskCard(
                                                task = task,
                                                countdownLabel = state.taskCountdownLabels[task.id],
                                                isDark = isDark,
                                                onClick = { onClickTask(task) },
                                                onEdit = if (task.isManual) { { onEditExam(task) } } else null,
                                                onIgnore = if (!task.isManual) { { onIgnoreTask(task) } } else null
                                            )
                                        }
                                    }
                                }
                            }

                            if (state.undatedTasks.isNotEmpty()) {
                                item(key = "undated_header", contentType = "expandable_header") {
                                    ExpandableSectionHeader(
                                        title = "無期限項目 (${state.undatedTasks.size})",
                                        expanded = state.isUndatedExpanded,
                                        onToggle = onToggleUndated
                                    )
                                }
                                if (state.isUndatedExpanded) {
                                    items(
                                        items = state.undatedTasks,
                                        key = { "undated_${it.id}" },
                                        contentType = { "calendar_task" }
                                    ) { task ->
                                        CalendarTaskCard(
                                            task = task,
                                            countdownLabel = state.taskCountdownLabels[task.id],
                                            isDark = isDark,
                                            onClick = { onClickTask(task) },
                                            onEdit = if (task.isManual) { { onEditExam(task) } } else null,
                                            onIgnore = if (!task.isManual) { { onIgnoreTask(task) } } else null
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                ExtendedFloatingActionButton(
                    onClick = viewModel::openAddExamDialog,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null
                        )
                    },
                    text = { Text("新增考試", fontWeight = FontWeight.Bold) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                )
            }

            // Detail Sheet
            state.selectedTaskForDetail?.let { task ->
                val typeName = taskTypeLabel(task.type)
                val statusText = when {
                    task.type == TaskType.EXAM && task.isPastExam -> "已結束"
                    task.type == TaskType.EXAM -> "即將考試"
                    task.isSubmitted -> "已繳交"
                    task.status == TaskStatus.OVERDUE -> "未繳交 (已逾期)"
                    else -> "未繳交"
                }
                val timeDisplay = task.formatExamTimeDisplay()
                val subtitle = buildList {
                    add(typeName)
                    if (task.courseName.isNotBlank()) add(task.courseName)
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
                val targetUrl = if (task.isManual) {
                    null
                } else {
                    when {
                        task.url.isNotBlank() -> task.url
                        task.courseId.isNotBlank() && !task.courseId.startsWith("c_") -> {
                            "${NttuHttpClient.BASE_URL}/course/$path/${task.courseId}"
                        }
                        else -> "${NttuHttpClient.BASE_URL}/course"
                    }
                }

                ItemDetailSheet(
                    title = task.title,
                    subtitle = subtitle,
                    content = detailContent,
                    attachments = state.selectedTaskAttachments,
                    isLoading = state.isLoadingTaskDetail,
                    externalUrl = targetUrl,
                    onDismiss = { viewModel.selectTaskForDetail(null) },
                    onOpenUrl = { url ->
                        safeOpenUrl(context, url, baseUrl = NttuHttpClient.BASE_URL)?.let(showMessage)
                    },
                    onNavigateToCourse = if (task.courseId.isNotBlank()) {
                        {
                            viewModel.selectTaskForDetail(null)
                            onNavigateToCourseDetail(task.courseId)
                        }
                    } else {
                        null
                    },
                    courseButtonLabel = "前往課程專區",
                    secondaryActionLabel = if (task.isManual) "編輯考試" else "忽略此項目",
                    secondaryActionIcon = if (task.isManual) Icons.Default.Edit else Icons.Default.VisibilityOff,
                    onSecondaryAction = {
                        if (task.isManual) {
                            viewModel.openEditExamDialog(task)
                        } else {
                            viewModel.setTaskIgnored(task, true)
                            viewModel.selectTaskForDetail(null)
                        }
                    }
                )
            }

            if (state.showExamDialog) {
                AddEditExamDialog(
                    initialExam = state.editingExam,
                    initialDate = state.selectedDate,
                    courses = state.courses,
                    onSave = viewModel::saveManualExam,
                    onDelete = viewModel::deleteManualExam,
                    onDismiss = viewModel::dismissExamDialog
                )
            }
        }
    }
}

@Composable
private fun CalendarViewModeToggle(
    viewMode: CalendarViewMode,
    onSelectViewMode: (CalendarViewMode) -> Unit
) {
    val isMonth = viewMode == CalendarViewMode.MONTH
    val selectedBg = MaterialTheme.colorScheme.secondaryContainer
    val selectedContent = MaterialTheme.colorScheme.onSecondaryContainer
    val unselectedContent = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp),
        shape = BUTTON_SHAPE,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, outlineColor)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (isMonth) selectedBg else Color.Transparent)
                    .semantics { selected = isMonth }
                    .clickable(role = Role.Tab) { onSelectViewMode(CalendarViewMode.MONTH) },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = if (isMonth) selectedContent else unselectedContent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "月曆",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isMonth) FontWeight.Bold else FontWeight.Medium,
                        color = if (isMonth) selectedContent else unselectedContent
                    )
                }
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(outlineColor)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (!isMonth) selectedBg else Color.Transparent)
                    .semantics { selected = !isMonth }
                    .clickable(role = Role.Tab) { onSelectViewMode(CalendarViewMode.TIMELINE) },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ViewAgenda,
                        contentDescription = null,
                        tint = if (!isMonth) selectedContent else unselectedContent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "時間軸",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (!isMonth) FontWeight.Bold else FontWeight.Medium,
                        color = if (!isMonth) selectedContent else unselectedContent
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandableSectionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        onClick = onToggle,
        shape = TASK_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "收合" else "展開",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MonthCalendarCard(
    displayedMonth: YearMonth,
    selectedEpochDay: Long,
    monthTaskCount: Int,
    monthCells: ImmutableList<CalendarGridCell>,
    showJumpToday: Boolean,
    isDark: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToday: () -> Unit,
    onSelectEpochDay: (Long) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = CALENDAR_CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPreviousMonth) {
                    Icon(
                        imageVector = Icons.Default.ChevronLeft,
                        contentDescription = "上個月"
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${displayedMonth.year} 年 ${displayedMonth.monthValue} 月",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "本月 $monthTaskCount 項",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showJumpToday) {
                        TextButton(onClick = onJumpToday) {
                            Text("今天", fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = onNextMonth) {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "下個月"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                WEEKDAY_HEADERS.forEach { dayLabel ->
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            CalendarMonthGrid(
                monthCells = monthCells,
                selectedEpochDay = selectedEpochDay,
                isDark = isDark,
                onSelectEpochDay = onSelectEpochDay
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TypeLegendItem(color = eventTypeColor(CalendarEventTypeMarker.EXAM, isDark), label = "考試")
                Spacer(modifier = Modifier.width(12.dp))
                TypeLegendItem(color = eventTypeColor(CalendarEventTypeMarker.QUIZ, isDark), label = "測驗")
                Spacer(modifier = Modifier.width(12.dp))
                TypeLegendItem(color = eventTypeColor(CalendarEventTypeMarker.ASSIGNMENT, isDark), label = "作業")
                Spacer(modifier = Modifier.width(12.dp))
                TypeLegendItem(color = eventTypeColor(CalendarEventTypeMarker.COMPLETED, isDark), label = "已完成")
            }
        }
    }
}

@Composable
private fun CalendarMonthGrid(
    monthCells: ImmutableList<CalendarGridCell>,
    selectedEpochDay: Long,
    isDark: Boolean,
    onSelectEpochDay: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val weekCount = remember(monthCells) {
        ((monthCells.size + 6) / 7).coerceAtLeast(1)
    }
    val textMeasurer = rememberTextMeasurer()
    val baseStyle = MaterialTheme.typography.bodySmall
    val normalStyle = remember(baseStyle) {
        baseStyle.copy(fontWeight = FontWeight.Normal)
    }
    val boldStyle = remember(baseStyle) {
        baseStyle.copy(fontWeight = FontWeight.Bold)
    }
    val normalLayouts = remember(textMeasurer, normalStyle) {
        Array(32) { day ->
            if (day == 0) null else textMeasurer.measure(day.toString(), style = normalStyle)
        }
    }
    val boldLayouts = remember(textMeasurer, boldStyle) {
        Array(32) { day ->
            if (day == 0) null else textMeasurer.measure(day.toString(), style = boldStyle)
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val examColor = eventTypeColor(CalendarEventTypeMarker.EXAM, isDark)
    val quizColor = eventTypeColor(CalendarEventTypeMarker.QUIZ, isDark)
    val assignmentColor = eventTypeColor(CalendarEventTypeMarker.ASSIGNMENT, isDark)
    val completedColor = eventTypeColor(CalendarEventTypeMarker.COMPLETED, isDark)
    val examBgColor = examColor.copy(alpha = if (isDark) 0.22f else 0.12f)

    val currentOnSelectEpochDay by rememberUpdatedState(onSelectEpochDay)

    val rowHeight = 44.dp
    val rowGap = 4.dp
    val colGap = 2.dp
    val gridHeight = rowHeight * weekCount + rowGap * (weekCount - 1)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(gridHeight)
            .pointerInput(monthCells, weekCount) {
                val rowGapPx = rowGap.toPx()
                val colGapPx = colGap.toPx()
                detectTapGestures { offset ->
                    val cellWidth = (size.width - colGapPx * 6f) / 7f
                    val cellHeight = (size.height - rowGapPx * (weekCount - 1)) / weekCount
                    if (cellWidth <= 0f || cellHeight <= 0f) return@detectTapGestures
                    val col = (offset.x / (cellWidth + colGapPx)).toInt()
                    val row = (offset.y / (cellHeight + rowGapPx)).toInt()
                    if (col in 0..6 && row in 0 until weekCount) {
                        val cellLeft = col * (cellWidth + colGapPx)
                        val cellTop = row * (cellHeight + rowGapPx)
                        if (offset.x <= cellLeft + cellWidth && offset.y <= cellTop + cellHeight) {
                            val index = row * 7 + col
                            if (index in monthCells.indices) {
                                val cell = monthCells[index]
                                if (cell.dayOfMonth > 0) {
                                    currentOnSelectEpochDay(cell.epochDay)
                                }
                            }
                        }
                    }
                }
            }
    ) {
        val colGapPx = colGap.toPx()
        val rowGapPx = rowGap.toPx()
        val cellWidth = (size.width - colGapPx * 6f) / 7f
        val cellHeight = (size.height - rowGapPx * (weekCount - 1)) / weekCount
        if (cellWidth <= 0f || cellHeight <= 0f) return@Canvas

        val cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        val examStroke = Stroke(width = 1.5.dp.toPx())
        val todayStroke = Stroke(width = 1.dp.toPx())
        val examDotRadius = 3.dp.toPx()
        val smallDotRadius = 2.5.dp.toPx()
        val dotGap = 2.dp.toPx()
        val textToDotsGap = 3.dp.toPx()
        val dotsRowHeight = examDotRadius * 2f

        for (index in monthCells.indices) {
            val cell = monthCells[index]
            if (cell.dayOfMonth !in 1..31) continue
            val row = index / 7
            val col = index % 7
            val left = col * (cellWidth + colGapPx)
            val top = row * (cellHeight + rowGapPx)
            val topLeft = Offset(left, top)
            val cellSize = Size(cellWidth, cellHeight)

            val isSelected = cell.epochDay == selectedEpochDay
            val hasExam = cell.hasActiveExam
            val isToday = cell.isToday

            when {
                isSelected -> {
                    drawRoundRect(
                        color = primaryColor,
                        topLeft = topLeft,
                        size = cellSize,
                        cornerRadius = cornerRadius
                    )
                }
                hasExam -> {
                    drawRoundRect(
                        color = examBgColor,
                        topLeft = topLeft,
                        size = cellSize,
                        cornerRadius = cornerRadius
                    )
                    drawRoundRect(
                        color = examColor,
                        topLeft = topLeft,
                        size = cellSize,
                        cornerRadius = cornerRadius,
                        style = examStroke
                    )
                }
                isToday -> {
                    drawRoundRect(
                        color = primaryContainerColor,
                        topLeft = topLeft,
                        size = cellSize,
                        cornerRadius = cornerRadius
                    )
                    drawRoundRect(
                        color = primaryColor,
                        topLeft = topLeft,
                        size = cellSize,
                        cornerRadius = cornerRadius,
                        style = todayStroke
                    )
                }
            }

            val textColor = when {
                isSelected -> onPrimaryColor
                hasExam -> examColor
                isToday -> primaryColor
                else -> onSurfaceColor
            }
            val useBold = isSelected || isToday || hasExam
            val layout = (if (useBold) boldLayouts else normalLayouts)[cell.dayOfMonth]
                ?: continue

            val contentHeight = layout.size.height + textToDotsGap + dotsRowHeight
            val textTop = top + (cellHeight - contentHeight) / 2f
            val textLeft = left + (cellWidth - layout.size.width) / 2f
            drawText(
                textLayoutResult = layout,
                color = textColor,
                topLeft = Offset(textLeft, textTop)
            )

            val dotMask = cell.dotMask
            if (dotMask != 0) {
                var dotCount = 0
                var totalDotsWidth = 0f
                if ((dotMask and CalendarGridCell.DOT_EXAM) != 0) {
                    totalDotsWidth += examDotRadius * 2f
                    dotCount++
                }
                if ((dotMask and CalendarGridCell.DOT_QUIZ) != 0) {
                    totalDotsWidth += smallDotRadius * 2f
                    dotCount++
                }
                if ((dotMask and CalendarGridCell.DOT_ASSIGNMENT) != 0) {
                    totalDotsWidth += smallDotRadius * 2f
                    dotCount++
                }
                if ((dotMask and CalendarGridCell.DOT_COMPLETED) != 0) {
                    totalDotsWidth += smallDotRadius * 2f
                    dotCount++
                }
                if (dotCount > 1) {
                    totalDotsWidth += dotGap * (dotCount - 1)
                }
                val dotCenterY = textTop + layout.size.height + textToDotsGap + examDotRadius
                var cursorX = left + (cellWidth - totalDotsWidth) / 2f

                if ((dotMask and CalendarGridCell.DOT_EXAM) != 0) {
                    drawCircle(
                        color = if (isSelected) onPrimaryColor else examColor,
                        radius = examDotRadius,
                        center = Offset(cursorX + examDotRadius, dotCenterY)
                    )
                    cursorX += examDotRadius * 2f + dotGap
                }
                if ((dotMask and CalendarGridCell.DOT_QUIZ) != 0) {
                    drawCircle(
                        color = if (isSelected) onPrimaryColor else quizColor,
                        radius = smallDotRadius,
                        center = Offset(cursorX + smallDotRadius, dotCenterY)
                    )
                    cursorX += smallDotRadius * 2f + dotGap
                }
                if ((dotMask and CalendarGridCell.DOT_ASSIGNMENT) != 0) {
                    drawCircle(
                        color = if (isSelected) onPrimaryColor else assignmentColor,
                        radius = smallDotRadius,
                        center = Offset(cursorX + smallDotRadius, dotCenterY)
                    )
                    cursorX += smallDotRadius * 2f + dotGap
                }
                if ((dotMask and CalendarGridCell.DOT_COMPLETED) != 0) {
                    drawCircle(
                        color = if (isSelected) onPrimaryColor else completedColor,
                        radius = smallDotRadius,
                        center = Offset(cursorX + smallDotRadius, dotCenterY)
                    )
                }
            }
        }
    }
}

@Composable
private fun TypeLegendItem(
    color: Color,
    label: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CalendarTaskCard(
    task: TaskItem,
    countdownLabel: String?,
    isDark: Boolean,
    onClick: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onIgnore: (() -> Unit)? = null
) {
    val typeAccentColor = when (task.type) {
        TaskType.EXAM -> eventTypeColor(CalendarEventTypeMarker.EXAM, isDark)
        TaskType.QUIZ -> eventTypeColor(CalendarEventTypeMarker.QUIZ, isDark)
        TaskType.ASSIGNMENT, TaskType.QUESTIONNAIRE -> eventTypeColor(CalendarEventTypeMarker.ASSIGNMENT, isDark)
    }

    val statusColor = when {
        task.type == TaskType.EXAM && task.isPastExam -> MaterialTheme.colorScheme.outline
        task.type == TaskType.EXAM -> typeAccentColor
        task.isSubmitted -> if (isDark) Color(0xFF34D399) else StatusSuccess
        task.status == TaskStatus.OVERDUE -> if (isDark) Color(0xFFEF4444) else MaterialTheme.colorScheme.error
        task.status == TaskStatus.URGENT -> if (isDark) Color(0xFFF87171) else StatusUrgent
        task.status == TaskStatus.WARNING -> if (isDark) Color(0xFFFBBF24) else StatusWarning
        else -> MaterialTheme.colorScheme.primary
    }

    val statusLabel = when {
        task.type == TaskType.EXAM && task.isPastExam -> "已結束"
        task.type == TaskType.EXAM -> countdownLabel ?: "即將考試"
        task.isSubmitted -> task.score?.let { "已評分 · $it" } ?: "已繳交"
        task.status == TaskStatus.OVERDUE -> "已逾期"
        task.status == TaskStatus.URGENT -> if (task.remainingHours > 0) "倒數 ${task.remainingHours} 小時" else "即將截止"
        task.status == TaskStatus.WARNING -> if (task.remainingHours > 0) "剩 ${task.remainingHours / 24} 天" else "注意截止"
        else -> "待繳交"
    }

    val timeDisplay = task.formatExamTimeDisplay()

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = TASK_CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            width = if (task.type == TaskType.EXAM && !task.isPastExam) 1.2.dp else 1.dp,
            color = if (task.type == TaskType.EXAM && !task.isPastExam) {
                typeAccentColor.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Box(
                        modifier = Modifier
                            .background(typeAccentColor.copy(alpha = 0.16f), TAG_SHAPE)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = taskTypeLabel(task.type),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = typeAccentColor
                        )
                    }
                    if (task.courseName.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = task.courseName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(statusColor.copy(alpha = 0.15f), TAG_SHAPE)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = task.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        val timeText = buildString {
                            append(task.dueDateTime.ifBlank { "無期限" })
                            if (timeDisplay.isNotBlank() && !task.dueDateTime.contains(timeDisplay)) {
                                append(" · ")
                                append(timeDisplay)
                            }
                        }
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (task.location.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = task.location,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (onEdit != null) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "編輯考試",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else if (onIgnore != null) {
                    IconButton(
                        onClick = onIgnore,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = "忽略此項目",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun eventTypeColor(marker: CalendarEventTypeMarker, isDark: Boolean): Color {
    return when (marker) {
        CalendarEventTypeMarker.EXAM -> if (isDark) CalendarExamDark else CalendarExamLight
        CalendarEventTypeMarker.QUIZ -> if (isDark) CalendarQuizDark else CalendarQuizLight
        CalendarEventTypeMarker.ASSIGNMENT -> if (isDark) CalendarAssignmentDark else CalendarAssignmentLight
        CalendarEventTypeMarker.COMPLETED -> if (isDark) Color(0xFF737373) else Color(0xFF94A3B8)
    }
}

private fun taskTypeLabel(type: TaskType): String = when (type) {
    TaskType.ASSIGNMENT -> "作業"
    TaskType.QUIZ -> "測驗"
    TaskType.EXAM -> "考試"
    TaskType.QUESTIONNAIRE -> "問卷"
}
