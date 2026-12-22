package tw.edu.irika.nttueclass.presentation.calendar

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.presentation.common.ItemDetailSheet
import tw.edu.irika.nttueclass.presentation.common.safeOpenUrl
import tw.edu.irika.nttueclass.ui.motion.MotionExpandable
import tw.edu.irika.nttueclass.ui.motion.TaskListSkeleton
import tw.edu.irika.nttueclass.ui.theme.StatusSuccess
import tw.edu.irika.nttueclass.ui.theme.StatusUrgent
import tw.edu.irika.nttueclass.ui.theme.StatusWarning
import java.time.LocalDate
import java.time.YearMonth

private val CALENDAR_CARD_SHAPE = RoundedCornerShape(16.dp)
private val TASK_CARD_SHAPE = RoundedCornerShape(14.dp)
private val TAG_SHAPE = RoundedCornerShape(6.dp)
private val BUTTON_SHAPE = RoundedCornerShape(10.dp)
private val DAY_CELL_SHAPE = RoundedCornerShape(10.dp)
private val WEEKDAY_HEADERS = listOf("一", "二", "三", "四", "五", "六", "日")

/**
 * 次級路由外殼：未來搬移至底部導覽列正中央時，可直接嵌入 [TaskCalendarContent]。
 */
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
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "功課繳交日曆",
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
 * 獨立無 TopAppBar 的日曆主內容，供次級頁或未來主分頁共用。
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
                }
            }
        }
    }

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

            PullToRefreshBox(
                isRefreshing = isSyncing,
                onRefresh = onSync,
                modifier = modifier.fillMaxSize()
            ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "type_filters", contentType = "filters") {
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
                                    onClick = { viewModel.onTypeFilterSelect(index) },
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

                item(key = "calendar_card", contentType = "calendar") {
                    MonthCalendarCard(
                        displayedMonth = state.displayedMonth,
                        selectedDate = state.selectedDate,
                        today = state.today,
                        monthTaskCount = state.monthTaskCount,
                        dayMarkers = state.dayMarkers,
                        showJumpToday = !isViewingToday,
                        isDark = isDark,
                        onPreviousMonth = viewModel::previousMonth,
                        onNextMonth = viewModel::nextMonth,
                        onJumpToday = viewModel::jumpToToday,
                        onSelectDate = viewModel::selectDate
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
                            Text(
                                text = "這一天沒有截止項目。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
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
                            isDark = isDark,
                            onClick = { viewModel.openTaskDetail(task) },
                            onIgnore = { viewModel.setTaskIgnored(task, true) }
                        )
                    }
                }

                if (state.undatedTasks.isNotEmpty()) {
                    item(key = "undated_section", contentType = "undated") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                onClick = viewModel::toggleUndatedExpanded,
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
                                        text = "無期限項目 (${state.undatedTasks.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = if (state.isUndatedExpanded) {
                                            Icons.Default.ExpandLess
                                        } else {
                                            Icons.Default.ExpandMore
                                        },
                                        contentDescription = if (state.isUndatedExpanded) "收合" else "展開",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            MotionExpandable(visible = state.isUndatedExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    state.undatedTasks.forEach { task ->
                                        key("undated_${task.id}") {
                                            CalendarTaskCard(
                                                task = task,
                                                isDark = isDark,
                                                onClick = { viewModel.openTaskDetail(task) },
                                                onIgnore = { viewModel.setTaskIgnored(task, true) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }

            state.selectedTaskForDetail?.let { task ->
                val typeName = taskTypeLabel(task.type)
                val statusText = when {
                    task.isSubmitted -> "已繳交"
                    task.status == TaskStatus.OVERDUE -> "未繳交 (已逾期)"
                    else -> "未繳交"
                }
                val subtitle = buildList {
                    add(typeName)
                    if (task.courseName.isNotBlank()) add(task.courseName)
                    add(if (task.dueDateTime.isNotBlank()) "截止：${task.dueDateTime}" else "無具體期限")
                    add(statusText)
                    task.score?.takeIf { it.isNotBlank() }?.let { add("成績：$it") }
                }.joinToString(" · ")

                val path = when (task.type) {
                    TaskType.ASSIGNMENT -> "homeworkList"
                    TaskType.QUESTIONNAIRE -> "questionnaireList"
                    TaskType.QUIZ, TaskType.EXAM -> "examList"
                }
                val targetUrl = when {
                    task.url.isNotBlank() -> task.url
                    task.courseId.isNotBlank() && !task.courseId.startsWith("c_") -> {
                        "${NttuHttpClient.BASE_URL}/course/$path/${task.courseId}"
                    }
                    else -> "${NttuHttpClient.BASE_URL}/course"
                }

                ItemDetailSheet(
                    title = task.title,
                    subtitle = subtitle,
                    content = task.content.ifBlank { "無詳細說明。" },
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
                    secondaryActionLabel = "忽略此項目",
                    secondaryActionIcon = Icons.Default.VisibilityOff,
                    onSecondaryAction = {
                        viewModel.setTaskIgnored(task, true)
                        viewModel.selectTaskForDetail(null)
                    }
                )
            }
        }
    }
}

@Composable
private fun MonthCalendarCard(
    displayedMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    monthTaskCount: Int,
    dayMarkers: ImmutableMap<LocalDate, ImmutableList<CalendarDotSeverity>>,
    showJumpToday: Boolean,
    isDark: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToday: () -> Unit,
    onSelectDate: (LocalDate) -> Unit
) {
    val firstOfMonth = remember(displayedMonth) { displayedMonth.atDay(1) }
    val leadingEmptyCells = remember(firstOfMonth) { firstOfMonth.dayOfWeek.value - 1 }
    val daysInMonth = remember(displayedMonth) { displayedMonth.lengthOfMonth() }
    val totalCells = remember(leadingEmptyCells, daysInMonth) {
        ((leadingEmptyCells + daysInMonth + 6) / 7) * 7
    }
    val weekCount = totalCells / 7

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

            for (week in 0 until weekCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (dayOfWeekIndex in 0 until 7) {
                        val cellIndex = week * 7 + dayOfWeekIndex
                        val dayOfMonth = cellIndex - leadingEmptyCells + 1
                        if (dayOfMonth in 1..daysInMonth) {
                            val date = displayedMonth.atDay(dayOfMonth)
                            val isSelected = date == selectedDate
                            val isToday = date == today
                            val markers = dayMarkers[date]
                            DayCell(
                                dayOfMonth = dayOfMonth,
                                isSelected = isSelected,
                                isToday = isToday,
                                markers = markers,
                                isDark = isDark,
                                onClick = { onSelectDate(date) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                            )
                        }
                    }
                }
                if (week < weekCount - 1) {
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SeverityLegendItem(color = dotColor(CalendarDotSeverity.OVERDUE, isDark), label = "逾期")
                Spacer(modifier = Modifier.width(12.dp))
                SeverityLegendItem(color = dotColor(CalendarDotSeverity.URGENT, isDark), label = "即將截止")
                Spacer(modifier = Modifier.width(12.dp))
                SeverityLegendItem(color = dotColor(CalendarDotSeverity.PENDING, isDark), label = "待繳")
                Spacer(modifier = Modifier.width(12.dp))
                SeverityLegendItem(color = dotColor(CalendarDotSeverity.COMPLETED, isDark), label = "已完成")
            }
        }
    }
}

@Composable
private fun DayCell(
    dayOfMonth: Int,
    isSelected: Boolean,
    isToday: Boolean,
    markers: ImmutableList<CalendarDotSeverity>?,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        isToday -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderModifier = if (isToday && !isSelected) {
        Modifier.border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary,
            shape = DAY_CELL_SHAPE
        )
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .aspectRatio(1f)
            .clip(DAY_CELL_SHAPE)
            .background(bgColor)
            .then(borderModifier)
            .semantics { selected = isSelected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = dayOfMonth.toString(),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
            color = textColor
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(6.dp)
        ) {
            markers?.take(4)?.forEach { severity ->
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                dotColor(severity, isDark)
                            }
                        )
                )
            }
        }
    }
}

@Composable
private fun SeverityLegendItem(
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
    isDark: Boolean,
    onClick: () -> Unit,
    onIgnore: () -> Unit
) {
    val statusColor = when {
        task.isSubmitted -> if (isDark) Color(0xFF34D399) else StatusSuccess
        task.status == TaskStatus.OVERDUE -> if (isDark) Color(0xFFEF4444) else MaterialTheme.colorScheme.error
        task.status == TaskStatus.URGENT -> if (isDark) Color(0xFFF87171) else StatusUrgent
        task.status == TaskStatus.WARNING -> if (isDark) Color(0xFFFBBF24) else StatusWarning
        else -> MaterialTheme.colorScheme.primary
    }

    val statusLabel = when {
        task.isSubmitted -> task.score?.let { "已評分 · $it" } ?: "已繳交"
        task.status == TaskStatus.OVERDUE -> "已逾期"
        task.status == TaskStatus.URGENT -> if (task.remainingHours > 0) "倒數 ${task.remainingHours} 小時" else "即將截止"
        task.status == TaskStatus.WARNING -> if (task.remainingHours > 0) "剩 ${task.remainingHours / 24} 天" else "注意截止"
        else -> "待繳交"
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = TASK_CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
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
                            .background(MaterialTheme.colorScheme.primaryContainer, TAG_SHAPE)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = taskTypeLabel(task.type),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (task.dueDateTime.isNotBlank()) task.dueDateTime else "無期限",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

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

@Composable
private fun dotColor(severity: CalendarDotSeverity, isDark: Boolean): Color {
    return when (severity) {
        CalendarDotSeverity.OVERDUE -> if (isDark) Color(0xFFEF4444) else MaterialTheme.colorScheme.error
        CalendarDotSeverity.URGENT -> if (isDark) Color(0xFFFBBF24) else StatusWarning
        CalendarDotSeverity.PENDING -> MaterialTheme.colorScheme.primary
        CalendarDotSeverity.COMPLETED -> if (isDark) Color(0xFF34D399) else StatusSuccess
    }
}

private fun taskTypeLabel(type: TaskType): String = when (type) {
    TaskType.ASSIGNMENT -> "作業"
    TaskType.QUESTIONNAIRE -> "問卷"
    TaskType.QUIZ, TaskType.EXAM -> "測驗"
}
