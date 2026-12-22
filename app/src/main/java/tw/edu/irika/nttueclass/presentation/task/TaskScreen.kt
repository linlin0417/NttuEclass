package tw.edu.irika.nttueclass.presentation.task

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.presentation.common.ItemDetailSheet
import tw.edu.irika.nttueclass.presentation.common.safeOpenUrl
import tw.edu.irika.nttueclass.ui.motion.TaskListSkeleton
import tw.edu.irika.nttueclass.ui.theme.StatusSuccess
import tw.edu.irika.nttueclass.ui.theme.StatusUrgent
import tw.edu.irika.nttueclass.ui.theme.StatusWarning

private val TASK_CARD_SHAPE = RoundedCornerShape(14.dp)
private val TAG_SHAPE = RoundedCornerShape(6.dp)
private val BUTTON_SHAPE = RoundedCornerShape(10.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskScreen(
    onNavigateToCourseDetail: (courseId: String) -> Unit,
    isSyncing: Boolean = false,
    onSync: () -> Unit = {},
    onShowMessage: ((String) -> Unit)? = null,
    onShowActionMessage: ((message: String, actionLabel: String, onAction: () -> Unit) -> Unit)? = null,
    viewModel: TaskViewModel = hiltViewModel()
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

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is TaskEvent.ShowMessage -> {
                    showMessage(event.message)
                }
                is TaskEvent.TaskIgnoredChanged -> {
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

    when (val state = uiState) {
        is TaskUiState.Loading -> {
            TaskListSkeleton(modifier = Modifier.fillMaxSize())
        }
        is TaskUiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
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
                            shape = BUTTON_SHAPE
                        ) {
                            Icon(
                                Icons.Default.Refresh,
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
        is TaskUiState.Success -> {
            val effectiveSyncing = isSyncing || state.isSyncing

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                // 頂部大分類分頁：作業 / 測驗 / 問卷
                PrimaryTabRow(
                    selectedTabIndex = state.selectedCategory,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    state.categoryTabs.forEachIndexed { index, title ->
                        Tab(
                            selected = state.selectedCategory == index,
                            onClick = { viewModel.onCategorySelect(index) },
                            text = {
                                Text(
                                    text = title,
                                    fontWeight = if (state.selectedCategory == index) FontWeight.Bold else FontWeight.Normal,
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        )
                    }
                }

                // 篩選 Chip 橫列
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.filterOptions.forEachIndexed { index, label ->
                        key(index) {
                            val isSelected = state.selectedFilter == index
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.onFilterSelect(index) },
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

                Spacer(modifier = Modifier.height(6.dp))

                val listState = rememberLazyListState()
                LaunchedEffect(state.selectedCategory, state.selectedFilter) {
                    listState.scrollToItem(0)
                }

                PullToRefreshBox(
                    isRefreshing = effectiveSyncing,
                    onRefresh = onSync,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (state.filteredTasks.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (state.isCurrentCategoryEmpty) {
                                        Icons.Default.EventBusy
                                    } else {
                                        Icons.Default.CheckCircle
                                    },
                                    contentDescription = null,
                                    tint = if (state.isCurrentCategoryEmpty) {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    } else {
                                        StatusSuccess
                                    },
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = if (state.isCurrentCategoryEmpty) {
                                        "目前尚無${state.categoryName}"
                                    } else if (state.selectedFilter == 5) {
                                        "沒有已忽略的${state.categoryName}"
                                    } else {
                                        "目前沒有符合的${state.categoryName}"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (state.isCurrentCategoryEmpty) {
                                    Spacer(modifier = Modifier.height(20.dp))
                                    Button(
                                        onClick = onSync,
                                        shape = BUTTON_SHAPE
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("立即同步", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(
                                items = state.filteredTasks,
                                key = { it.id },
                                contentType = { "task" }
                            ) { task ->
                                TaskCard(
                                    task = task,
                                    isDark = isDark,
                                    onClick = { viewModel.openTaskDetail(task) },
                                    onToggleIgnore = { viewModel.setTaskIgnored(task, !task.isIgnored) }
                                )
                            }
                        }
                    }
                }
            }

            // 任務詳細資訊 Sheet
            state.selectedTaskForDetail?.let { task ->
                val typeName = when (task.type) {
                    TaskType.ASSIGNMENT -> "作業"
                    TaskType.QUESTIONNAIRE -> "問卷"
                    TaskType.QUIZ, TaskType.EXAM -> "測驗"
                }
                val statusText = when {
                    task.isIgnored -> "已忽略"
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
                    secondaryActionLabel = if (task.isIgnored) "取消忽略" else "忽略此項目",
                    secondaryActionIcon = if (task.isIgnored) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    onSecondaryAction = {
                        viewModel.setTaskIgnored(task, !task.isIgnored)
                        viewModel.selectTaskForDetail(null)
                    }
                )
            }
        }
    }
}

@Composable
private fun TaskCard(
    task: TaskItem,
    isDark: Boolean,
    onClick: () -> Unit,
    onToggleIgnore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = when {
        task.isIgnored -> MaterialTheme.colorScheme.outline
        task.status == TaskStatus.OVERDUE -> if (isDark) Color(0xFFEF4444) else MaterialTheme.colorScheme.error
        task.status == TaskStatus.URGENT -> if (isDark) Color(0xFFF87171) else StatusUrgent
        task.status == TaskStatus.WARNING -> if (isDark) Color(0xFFFBBF24) else StatusWarning
        task.status == TaskStatus.COMPLETED -> if (isDark) Color(0xFF34D399) else StatusSuccess
        else -> MaterialTheme.colorScheme.outline
    }

    val statusLabel = when {
        task.isIgnored -> "已忽略"
        task.status == TaskStatus.OVERDUE -> "已逾期"
        task.status == TaskStatus.URGENT -> if (task.remainingHours > 0) "倒數 ${task.remainingHours} 小時" else "即將截止"
        task.status == TaskStatus.WARNING -> if (task.remainingHours > 0) "剩 ${task.remainingHours / 24} 天截止" else "注意截止"
        task.status == TaskStatus.COMPLETED -> task.score?.let { "已評分 · $it" } ?: "已繳交"
        else -> "進行中"
    }

    val typeTag = when (task.type) {
        TaskType.ASSIGNMENT -> "作業"
        TaskType.QUESTIONNAIRE -> "問卷"
        TaskType.QUIZ, TaskType.EXAM -> "測驗"
    }

    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = TASK_CARD_SHAPE,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                            .background(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = TAG_SHAPE
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = typeTag,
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
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .background(
                            color = statusColor.copy(alpha = 0.15f),
                            shape = TAG_SHAPE
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = task.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(10.dp))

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
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (task.dueDateTime.isNotBlank()) "截止時間：${task.dueDateTime}" else "無具體截止時間",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (task.isSubmitted && !task.isIgnored) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = StatusSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "已完成",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusSuccess
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    IconButton(
                        onClick = onToggleIgnore,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (task.isIgnored) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (task.isIgnored) "取消忽略" else "忽略此項目",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
