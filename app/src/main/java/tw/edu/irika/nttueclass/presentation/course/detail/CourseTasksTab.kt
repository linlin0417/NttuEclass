package tw.edu.irika.nttueclass.presentation.course.detail

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import tw.edu.irika.nttueclass.presentation.course.TaskTypeCounts
import tw.edu.irika.nttueclass.ui.theme.StatusSuccess
import tw.edu.irika.nttueclass.ui.theme.StatusUrgent

private val TASK_CARD_SHAPE = RoundedCornerShape(12.dp)
private val TYPE_TAG_SHAPE = RoundedCornerShape(4.dp)
private val STATUS_BADGE_SHAPE = RoundedCornerShape(6.dp)
private val BUTTON_SHAPE = RoundedCornerShape(10.dp)

/**
 * 課程作業與測驗分頁內容 (所有計數與篩選皆由 CourseDetailViewModel 預先計算)
 */
@Composable
fun CourseTasksTabContent(
    filteredTasks: ImmutableList<TaskItem>,
    taskCounts: TaskTypeCounts,
    selectedTypeFilter: Int,
    onTypeFilterSelect: (Int) -> Unit,
    onSelectTask: (TaskItem) -> Unit,
    onToggleIgnoreTask: (TaskItem) -> Unit = {},
    onSync: () -> Unit,
    isManualCourse: Boolean = false,
    modifier: Modifier = Modifier
) {
    val typeFilters = remember(taskCounts) {
        persistentListOf(
            "全部 (${taskCounts.all})",
            "作業 (${taskCounts.assignment})",
            "測驗 (${taskCounts.quiz})",
            "問卷 (${taskCounts.questionnaire})",
            "已忽略 (${taskCounts.ignored})"
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 類型切換 Chip (作業 / 測驗 / 問卷)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(
                items = typeFilters,
                key = { index, _ -> "task_filter_$index" },
                contentType = { _, _ -> "filter_chip" }
            ) { index, label ->
                val isSelected = selectedTypeFilter == index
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

        if (filteredTasks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Assignment,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if ((taskCounts.all + taskCounts.ignored) == 0) {
                            "尚無作業或測驗"
                        } else if (selectedTypeFilter == 4) {
                            "沒有已忽略項目"
                        } else {
                            "本分類目前無項目"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!isManualCourse && (taskCounts.all + taskCounts.ignored) == 0) {
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = onSync,
                            shape = BUTTON_SHAPE
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("立即同步作業", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(
                    items = filteredTasks,
                    key = { it.id },
                    contentType = { "course_task" }
                ) { task ->
                    val statusLabel = when {
                        task.isIgnored -> "已忽略"
                        task.isSubmitted -> task.score?.let { "已評分 · $it" } ?: "已繳交"
                        task.status == TaskStatus.OVERDUE -> "已逾期"
                        task.status == TaskStatus.URGENT -> if (task.remainingHours > 0) "倒數 ${task.remainingHours}h" else "即將截止"
                        task.status == TaskStatus.WARNING -> "剩 ${task.remainingHours / 24} 天"
                        else -> "待繳交"
                    }
                    val statusColor = when {
                        task.isIgnored -> MaterialTheme.colorScheme.outline
                        task.isSubmitted -> StatusSuccess
                        task.status == TaskStatus.OVERDUE -> MaterialTheme.colorScheme.error
                        task.status == TaskStatus.URGENT -> StatusUrgent
                        task.status == TaskStatus.WARNING -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outline
                    }

                    val typeTag = when (task.type) {
                        TaskType.ASSIGNMENT -> "作業"
                        TaskType.QUESTIONNAIRE -> "問卷"
                        TaskType.QUIZ, TaskType.EXAM -> "測驗"
                    }

                    Card(
                        onClick = { onSelectTask(task) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(fadeInSpec = null, fadeOutSpec = null),
                        shape = TASK_CARD_SHAPE,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = TYPE_TAG_SHAPE
                                    ) {
                                        Text(
                                            text = typeTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "截止期限：${task.dueDateTime.ifBlank { "無明確期限" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = statusColor.copy(alpha = 0.15f),
                                    shape = STATUS_BADGE_SHAPE
                                ) {
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = statusColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onToggleIgnoreTask(task) },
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
        }
    }
}
