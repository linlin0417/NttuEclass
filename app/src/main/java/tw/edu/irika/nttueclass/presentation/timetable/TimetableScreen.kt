package tw.edu.irika.nttueclass.presentation.timetable

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarViewMonth
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import tw.edu.irika.nttueclass.domain.model.Period
import tw.edu.irika.nttueclass.domain.model.StandardPeriods
import tw.edu.irika.nttueclass.domain.model.TimetableSlot
import tw.edu.irika.nttueclass.presentation.common.safeOpenUrl
import tw.edu.irika.nttueclass.ui.motion.MotionStateContent
import tw.edu.irika.nttueclass.ui.motion.MotionTabContent
import tw.edu.irika.nttueclass.ui.motion.TimetableSkeleton
import tw.edu.irika.nttueclass.ui.motion.pressScaleFeedback

private val WEEKDAY_LONG_LABELS: ImmutableList<String> = persistentListOf(
    "週一", "週二", "週三", "週四", "週五", "週六", "週日"
)

private val WEEKDAY_SHORT_LABELS: ImmutableList<String> = persistentListOf(
    "一", "二", "三", "四", "五", "六", "日"
)

private val ALL_PERIODS: ImmutableList<Period> = StandardPeriods.allPeriods.toImmutableList()

private val FAB_SHAPE = RoundedCornerShape(16.dp)
private val BUTTON_SHAPE = RoundedCornerShape(10.dp)
private val PERIOD_BADGE_SHAPE = RoundedCornerShape(6.dp)
private val DAY_CARD_SHAPE = RoundedCornerShape(10.dp)
private val STATUS_TAG_SHAPE = RoundedCornerShape(4.dp)
private val WEEK_HEADER_SHAPE = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
private val WEEK_CELL_SHAPE = RoundedCornerShape(4.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    onNavigateToCourseDetail: (courseId: String) -> Unit,
    isSyncing: Boolean = false,
    onSync: () -> Unit = {},
    onShowMessage: ((String) -> Unit)? = null,
    viewModel: TimetableViewModel = hiltViewModel()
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

    MotionStateContent(
        targetState = uiState,
        contentKey = { it::class },
        label = "TimetableStateContent"
    ) { state ->
        when (state) {
            is TimetableUiState.Loading -> {
                TimetableSkeleton()
            }

            is TimetableUiState.Error -> {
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
                        Icon(
                            imageVector = Icons.Default.EventBusy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        if (state.canRetry) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = onSync) {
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

            is TimetableUiState.Success -> {
                val refreshing = isSyncing || state.isSyncing

                Box(modifier = Modifier.fillMaxSize()) {
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = onSync,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                        ) {
                            TimetableControlsBar(
                                visibleDays = state.visibleDays,
                                selectedDay = state.selectedDay,
                                showWeekend = state.showWeekend,
                                isWeekView = state.isWeekView,
                                onSelectDay = viewModel::selectDay,
                                onToggleWeekend = viewModel::toggleWeekend,
                                onToggleView = viewModel::toggleViewMode,
                                onBackToToday = viewModel::backToToday
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            if (state.slots.isEmpty()) {
                                EmptyTimetableState(
                                    onAddSlot = { viewModel.openAddDialog() },
                                    onSync = onSync,
                                    onOpenPortal = {
                                        safeOpenUrl(context, "https://infosys.nttu.edu.tw/")?.let(showMessage)
                                    }
                                )
                            } else {
                                MotionTabContent(
                                    selectedTab = if (state.isWeekView) 1 else 0,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    label = "TimetableViewMode"
                                ) { tab ->
                                    if (tab == 1) {
                                        WeekTableView(
                                            visibleDays = state.visibleDays,
                                            weekSlotsByDay = state.weekSlotsByDay,
                                            currentDayOfWeek = state.currentDayOfWeek,
                                            activePeriodNumber = state.activePeriodNumber,
                                            nextPeriodNumber = state.nextPeriodNumber,
                                            isDark = isDark,
                                            onSlotClick = viewModel::selectSlotForDetail
                                        )
                                    } else {
                                        DayTimelineView(
                                            daySlotsByPeriod = state.daySlotsByPeriod,
                                            isToday = state.selectedDay == state.currentDayOfWeek,
                                            activePeriodNumber = state.activePeriodNumber,
                                            nextPeriodNumber = state.nextPeriodNumber,
                                            isDark = isDark,
                                            onSlotClick = viewModel::selectSlotForDetail
                                        )
                                    }
                                }
                            }
                        }
                    }

                    FloatingActionButton(
                        onClick = { viewModel.openAddDialog() },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = FAB_SHAPE,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(20.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "新增課表節次")
                    }
                }

                // 課程節次詳細資訊彈窗 (支援前往課程專區、編輯與刪除)
                state.selectedSlotForDetail?.let { slot ->
                    TimetableSlotDetailDialog(
                        slot = slot,
                        buildingName = state.selectedSlotBuildingName,
                        onNavigateToCourseDetail = { courseId ->
                            viewModel.selectSlotForDetail(null)
                            onNavigateToCourseDetail(courseId)
                        },
                        onEdit = {
                            viewModel.openAddDialog(slot)
                            viewModel.selectSlotForDetail(null)
                        },
                        onDelete = {
                            viewModel.deleteSlot(slot.dayOfWeek, slot.periodNumber)
                            Toast.makeText(context, "已刪除「${slot.courseName}」該節次", Toast.LENGTH_SHORT).show()
                        },
                        onDismiss = { viewModel.selectSlotForDetail(null) }
                    )
                }

                // 單一 Add/Edit 彈窗狀態機，杜絕雙層疊加彈窗
                when (val dialog = state.slotDialogState) {
                    SlotDialogState.Hidden -> Unit
                    SlotDialogState.Add -> {
                        AddEditSlotDialog(
                            initialSlot = null,
                            defaultDayOfWeek = state.selectedDay,
                            onSave = { newSlot ->
                                viewModel.addOrUpdateSlot(newSlot)
                                Toast.makeText(context, "已新增「${newSlot.courseName}」課表節次", Toast.LENGTH_SHORT).show()
                            },
                            onDismiss = viewModel::dismissAddDialog
                        )
                    }
                    is SlotDialogState.Edit -> {
                        key(dialog.slot.dayOfWeek, dialog.slot.periodNumber, dialog.slot.courseId) {
                            AddEditSlotDialog(
                                initialSlot = dialog.slot,
                                defaultDayOfWeek = dialog.slot.dayOfWeek,
                                onSave = { updatedSlot ->
                                    viewModel.updateSlot(dialog.slot, updatedSlot)
                                    Toast.makeText(context, "已更新「${updatedSlot.courseName}」課表節次", Toast.LENGTH_SHORT).show()
                                },
                                onDismiss = viewModel::dismissAddDialog
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyTimetableState(
    onAddSlot: () -> Unit,
    onSync: () -> Unit,
    onOpenPortal: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.EventBusy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "目前尚無課表資料",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "您可直接點擊「手動新增課程節次」自訂排課，或下拉重新整理從學校伺服器同步。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(0.9f)
            ) {
                Button(
                    onClick = onAddSlot,
                    shape = BUTTON_SHAPE,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("手動新增課程節次", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onSync,
                    shape = BUTTON_SHAPE,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("立即同步學校課表", fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onOpenPortal) {
                    Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("開啟臺東大學校務系統 (查詢課表)", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun TimetableControlsBar(
    visibleDays: ImmutableList<Int>,
    selectedDay: Int,
    showWeekend: Boolean,
    isWeekView: Boolean,
    onSelectDay: (Int) -> Unit,
    onToggleWeekend: () -> Unit,
    onToggleView: () -> Unit,
    onBackToToday: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (!isWeekView) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    items = visibleDays,
                    key = { it },
                    contentType = { "day_chip" }
                ) { dayNum ->
                    val isSelected = selectedDay == dayNum
                    val label = WEEKDAY_LONG_LABELS.getOrElse(dayNum - 1) { "週$dayNum" }
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectDay(dayNum) },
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
        } else {
            Text(
                text = if (showWeekend) "全週總覽 (週一 ~ 週日)" else "全週總覽 (週一 ~ 週五)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(modifier = Modifier.width(4.dp))
            FilterChip(
                selected = showWeekend,
                onClick = onToggleWeekend,
                label = {
                    Text(
                        text = if (showWeekend) "7天" else "5天",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
            IconButton(onClick = onBackToToday) {
                Icon(
                    imageVector = Icons.Default.Today,
                    contentDescription = "回到今日",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onToggleView) {
                Icon(
                    imageVector = if (isWeekView) Icons.Default.CalendarViewWeek else Icons.Default.CalendarViewMonth,
                    contentDescription = if (isWeekView) "切換為單日課表" else "切換為全週課表",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun DayTimelineView(
    daySlotsByPeriod: ImmutableMap<Int, TimetableSlot>,
    isToday: Boolean,
    activePeriodNumber: Int?,
    nextPeriodNumber: Int?,
    isDark: Boolean,
    onSlotClick: (TimetableSlot) -> Unit
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(
            items = ALL_PERIODS,
            key = { it.periodNumber },
            contentType = { "period_row" }
        ) { period ->
            val isActive = isToday && activePeriodNumber == period.periodNumber
            val isNext = isToday && !isActive && nextPeriodNumber == period.periodNumber
            PeriodRow(
                period = period,
                slot = daySlotsByPeriod[period.periodNumber],
                isActive = isActive,
                isNext = isNext,
                isDark = isDark,
                onSlotClick = onSlotClick
            )
        }
        item(key = "day_bottom_spacer", contentType = "spacer") {
            Spacer(modifier = Modifier.height(84.dp))
        }
    }
}

@Composable
private fun PeriodRow(
    period: Period,
    slot: TimetableSlot?,
    isActive: Boolean,
    isNext: Boolean,
    isDark: Boolean,
    onSlotClick: (TimetableSlot) -> Unit
) {
    val isHighlighted = isActive || isNext
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(76.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左側節次與時間
        Column(
            modifier = Modifier.width(68.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = when {
                    isActive -> MaterialTheme.colorScheme.primary
                    isNext -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                shape = PERIOD_BADGE_SHAPE
            ) {
                Text(
                    text = period.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isActive -> MaterialTheme.colorScheme.onPrimary
                        isNext -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = period.startTime,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal,
                fontSize = 10.sp
            )
            Text(
                text = period.endTime,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                fontSize = 10.sp
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (slot != null) {
            val colorStyle = remember(slot.courseName, isDark) {
                TimetableColors.getColorStyle(slot.courseName, isDark)
            }
            val interactionSource = remember { MutableInteractionSource() }
            val borderColor = when {
                isActive -> MaterialTheme.colorScheme.primary
                isNext -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                else -> colorStyle.borderColor
            }
            val borderWidth = if (isActive) 2.dp else if (isNext) 1.5.dp else 1.dp
            Card(
                onClick = { onSlotClick(slot) },
                interactionSource = interactionSource,
                modifier = Modifier
                    .fillMaxSize()
                    .pressScaleFeedback(interactionSource)
                    .border(
                        width = borderWidth,
                        color = borderColor,
                        shape = DAY_CARD_SHAPE
                    ),
                shape = DAY_CARD_SHAPE,
                colors = CardDefaults.cardColors(
                    containerColor = colorStyle.backgroundColor
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(if (isActive) 6.dp else 5.dp)
                            .background(
                                if (isActive) MaterialTheme.colorScheme.primary else colorStyle.indicatorColor
                            )
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = slot.courseName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = colorStyle.textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isActive || isNext) {
                                Surface(
                                    color = if (isActive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    shape = STATUS_TAG_SHAPE
                                ) {
                                    Text(
                                        text = if (isActive) "上課中" else "下一節",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (slot.classroom.isNotBlank()) {
                                Text(
                                    text = slot.classroom,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorStyle.secondaryTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            if (slot.instructor.isNotBlank()) {
                                if (slot.classroom.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "·",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorStyle.secondaryTextColor
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = slot.instructor,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorStyle.secondaryTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = if (isActive) 1.5.dp else 0.5.dp,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        },
                        shape = DAY_CARD_SHAPE
                    )
                    .background(
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                        },
                        shape = DAY_CARD_SHAPE
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (isActive) "無排課 · 目前時段" else "無排課",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.padding(start = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun WeekTableView(
    visibleDays: ImmutableList<Int>,
    weekSlotsByDay: ImmutableMap<Int, ImmutableMap<Int, TimetableSlot>>,
    currentDayOfWeek: Int,
    activePeriodNumber: Int?,
    nextPeriodNumber: Int?,
    isDark: Boolean,
    onSlotClick: (TimetableSlot) -> Unit
) {
    val isSevenDays = visibleDays.size > 5
    val cellFontSize = if (isSevenDays) 9.sp else 10.sp
    val cellLineHeight = if (isSevenDays) 11.sp else 12.sp
    val highlightedPeriodNumber = activePeriodNumber ?: nextPeriodNumber
    val listState = rememberLazyListState()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    shape = WEEK_HEADER_SHAPE
                )
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "節次",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(34.dp),
                textAlign = TextAlign.Center
            )
            visibleDays.forEach { dayNum ->
                val isToday = dayNum == currentDayOfWeek
                val label = WEEKDAY_SHORT_LABELS.getOrElse(dayNum - 1) { "$dayNum" }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    if (isToday) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = PERIOD_BADGE_SHAPE
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            items(
                items = ALL_PERIODS,
                key = { it.periodNumber },
                contentType = { "week_period_row" }
            ) { period ->
                val isActiveRow = activePeriodNumber == period.periodNumber
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .border(
                            0.5.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .fillMaxHeight()
                            .background(
                                if (isActiveRow) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = period.periodCode,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isActiveRow) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    visibleDays.forEach { dayNum ->
                        val slot = weekSlotsByDay[dayNum]?.get(period.periodNumber)
                        val isToday = dayNum == currentDayOfWeek
                        val isHighlightedCell = isToday && highlightedPeriodNumber == period.periodNumber
                        val isActiveCell = isToday && activePeriodNumber == period.periodNumber
                        val cellBgColor = when {
                            isActiveCell && slot == null ->
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            isToday && slot == null ->
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.08f)
                            else -> Color.Unspecified
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(
                                    if (cellBgColor != Color.Unspecified) {
                                        Modifier.background(cellBgColor)
                                    } else {
                                        Modifier
                                    }
                                )
                                .border(
                                    width = if (isHighlightedCell) 1.5.dp else 0.25.dp,
                                    color = if (isHighlightedCell) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                                    }
                                )
                                .padding(1.dp)
                        ) {
                            if (slot != null) {
                                val colorStyle = remember(slot.courseName, isDark) {
                                    TimetableColors.getColorStyle(slot.courseName, isDark)
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(colorStyle.backgroundColor, shape = WEEK_CELL_SHAPE)
                                        .clickable { onSlotClick(slot) }
                                        .padding(1.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = slot.courseName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = cellFontSize,
                                        lineHeight = cellLineHeight,
                                        fontWeight = if (isHighlightedCell) FontWeight.Bold else FontWeight.SemiBold,
                                        color = colorStyle.textColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item(key = "week_bottom_spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.height(84.dp))
            }
        }
    }
}

@Composable
private fun TimetableSlotDetailDialog(
    slot: TimetableSlot,
    buildingName: String,
    onNavigateToCourseDetail: (courseId: String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val period = StandardPeriods.getByPeriodNumber(slot.periodNumber)
    val dayStr = WEEKDAY_LONG_LABELS.getOrElse(slot.dayOfWeek - 1) { "週${slot.dayOfWeek}" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = slot.courseName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(20.dp)
                            .padding(top = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "上課教室：${slot.classroom.ifBlank { "未指定" }}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (slot.classroomCode.isNotBlank() && slot.classroomCode != slot.classroom) {
                            val codeDesc = if (buildingName.isNotBlank()) {
                                "教室代碼：${slot.classroomCode} · $buildingName"
                            } else {
                                "教室代碼：${slot.classroomCode}"
                            }
                            Text(
                                text = codeDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "授課教師：${slot.instructor.ifBlank { "未指定" }}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "上課時間：$dayStr ${period?.label.orEmpty()} (${period?.timeRange.orEmpty()})",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (slot.courseId.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = { onNavigateToCourseDetail(slot.courseId) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("前往課程專區", fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("刪除")
                }
                Row {
                    TextButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("編輯")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    TextButton(onClick = onDismiss) {
                        Text("關閉")
                    }
                }
            }
        }
    )
}

@Composable
private fun AddEditSlotDialog(
    initialSlot: TimetableSlot?,
    defaultDayOfWeek: Int,
    onSave: (TimetableSlot) -> Unit,
    onDismiss: () -> Unit
) {
    var courseName by remember { mutableStateOf(initialSlot?.courseName.orEmpty()) }
    var dayOfWeek by remember { mutableIntStateOf(initialSlot?.dayOfWeek ?: defaultDayOfWeek.coerceIn(1, 7)) }
    var periodNumber by remember { mutableIntStateOf(initialSlot?.periodNumber ?: 1) }
    var classroom by remember { mutableStateOf(initialSlot?.classroom.orEmpty()) }
    var instructor by remember { mutableStateOf(initialSlot?.instructor.orEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialSlot == null) "新增課表節次" else "編輯課表節次",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                OutlinedTextField(
                    value = courseName,
                    onValueChange = {
                        courseName = it
                        if (it.isNotBlank()) errorMessage = null
                    },
                    label = { Text("課程名稱 *") },
                    placeholder = { Text("例如：演算法、計算機網路") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column {
                    Text("上課星期", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(
                            items = TimetableUiState.ALL_DAYS,
                            key = { it },
                            contentType = { "weekday_picker_chip" }
                        ) { d ->
                            val isSelected = dayOfWeek == d
                            FilterChip(
                                selected = isSelected,
                                onClick = { dayOfWeek = d },
                                label = { Text(WEEKDAY_LONG_LABELS[d - 1], fontSize = 12.sp) }
                            )
                        }
                    }
                }

                Column {
                    val currentPeriod = StandardPeriods.getByPeriodNumber(periodNumber)
                    Text(
                        text = "上課節次：${currentPeriod?.label.orEmpty()} (${currentPeriod?.timeRange.orEmpty()})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(
                            items = ALL_PERIODS,
                            key = { it.periodNumber },
                            contentType = { "period_picker_chip" }
                        ) { p ->
                            val isSelected = periodNumber == p.periodNumber
                            FilterChip(
                                selected = isSelected,
                                onClick = { periodNumber = p.periodNumber },
                                label = {
                                    Text(
                                        text = p.periodCode,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = classroom,
                    onValueChange = { classroom = it },
                    label = { Text("上課教室 (選填)") },
                    placeholder = { Text("例如：知本校區 師範大樓 A302") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = instructor,
                    onValueChange = { instructor = it },
                    label = { Text("授課教師 (選填)") },
                    placeholder = { Text("例如：陳教授") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = courseName.trim()
                    if (trimmedName.isBlank()) {
                        errorMessage = "請填寫課程名稱"
                        return@Button
                    }
                    val courseId = initialSlot?.courseId ?: "c_${trimmedName.hashCode()}"
                    val slot = TimetableSlot(
                        dayOfWeek = dayOfWeek,
                        periodNumber = periodNumber,
                        courseId = courseId,
                        courseName = trimmedName,
                        classroom = classroom.trim(),
                        instructor = instructor.trim(),
                        isManual = true
                    )
                    onSave(slot)
                }
            ) {
                Text("儲存節次")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
