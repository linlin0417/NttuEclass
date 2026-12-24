package tw.edu.irika.nttueclass.presentation.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import tw.edu.irika.nttueclass.domain.model.Course
import tw.edu.irika.nttueclass.domain.model.TaskItem
import tw.edu.irika.nttueclass.domain.model.TaskStatus
import tw.edu.irika.nttueclass.domain.model.TaskType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val EXAM_TITLE_TEMPLATES = listOf("期中考", "期末考", "小考", "上機考", "口試")
private val EXAM_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd")
private val REMINDER_OPTIONS = listOf(
    TaskItem.REMINDER_3_DAYS_MINUTES to "前 3 天",
    TaskItem.REMINDER_1_DAY_MINUTES to "前 1 天",
    TaskItem.REMINDER_1_HOUR_MINUTES to "考前 1 小時"
)

/**
 * 新增 / 編輯手動考試共用表單（BottomSheet）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditExamDialog(
    initialExam: TaskItem? = null,
    initialDate: LocalDate = LocalDate.now(),
    preselectedCourse: Course? = null,
    courses: ImmutableList<Course>,
    onSave: (TaskItem) -> Unit,
    onDelete: ((TaskItem) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isEditing = initialExam != null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val resolvedInitialCourse = remember(initialExam, preselectedCourse, courses) {
        when {
            preselectedCourse != null -> preselectedCourse
            initialExam != null && initialExam.courseId.isNotBlank() -> {
                courses.firstOrNull { it.id == initialExam.courseId }
            }
            else -> null
        }
    }

    var title by remember(initialExam) { mutableStateOf(initialExam?.title.orEmpty()) }
    var selectedCourseId by remember(initialExam, resolvedInitialCourse) {
        mutableStateOf(initialExam?.courseId ?: resolvedInitialCourse?.id.orEmpty())
    }
    var courseName by remember(initialExam, resolvedInitialCourse) {
        mutableStateOf(initialExam?.courseName ?: resolvedInitialCourse?.name.orEmpty())
    }
    var examDate by remember(initialExam, initialDate) {
        mutableStateOf(
            initialExam?.let {
                TaskItem.parseDueDate(it.dueDateTime, today = initialDate)
            } ?: initialDate
        )
    }
    var startTime by remember(initialExam) { mutableStateOf(initialExam?.startTime.orEmpty()) }
    var endTime by remember(initialExam) { mutableStateOf(initialExam?.endTime.orEmpty()) }
    var location by remember(initialExam, resolvedInitialCourse) {
        mutableStateOf(
            initialExam?.location?.ifBlank { "" }
                ?: resolvedInitialCourse?.classroom.orEmpty()
        )
    }
    var lastAutoFilledLocation by remember(initialExam, resolvedInitialCourse) {
        mutableStateOf(
            if (initialExam == null) resolvedInitialCourse?.classroom.orEmpty() else ""
        )
    }
    var notes by remember(initialExam) { mutableStateOf(initialExam?.content.orEmpty()) }
    var selectedReminders by remember(initialExam) {
        mutableStateOf(
            if (initialExam != null) {
                initialExam.reminderOffsetsMinutes.toSet()
            } else {
                TaskItem.DEFAULT_EXAM_REMINDER_OFFSETS.toSet()
            }
        )
    }

    var courseDropdownExpanded by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isEditing) "編輯考試" else "新增考試",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "關閉"
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // 考試名稱 + 快速標籤
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (it.isNotBlank()) errorMessage = null
                    },
                    label = { Text("考試名稱 *") },
                    placeholder = { Text("例如：期中考、第三章小考") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    EXAM_TITLE_TEMPLATES.forEach { template ->
                        AssistChip(
                            onClick = {
                                title = template
                                errorMessage = null
                            },
                            label = { Text(template) }
                        )
                    }
                }

                // 關聯課程
                ExposedDropdownMenuBox(
                    expanded = courseDropdownExpanded && courses.isNotEmpty(),
                    onExpandedChange = {
                        if (courses.isNotEmpty()) {
                            courseDropdownExpanded = !courseDropdownExpanded
                        }
                    }
                ) {
                    OutlinedTextField(
                        value = courseName,
                        onValueChange = { input ->
                            courseName = input
                            selectedCourseId = courses.firstOrNull { it.name == input.trim() }?.id.orEmpty()
                        },
                        label = { Text("關聯課程（選填）") },
                        placeholder = { Text("選擇課程或自行輸入科目") },
                        singleLine = true,
                        trailingIcon = {
                            if (courses.isNotEmpty()) {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = courseDropdownExpanded)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryEditable, enabled = true)
                    )

                    if (courses.isNotEmpty()) {
                        ExposedDropdownMenu(
                            expanded = courseDropdownExpanded,
                            onDismissRequest = { courseDropdownExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("不關聯課程 / 自行輸入") },
                                onClick = {
                                    selectedCourseId = ""
                                    courseName = ""
                                    courseDropdownExpanded = false
                                }
                            )
                            courses.forEach { course ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = course.name,
                                                fontWeight = FontWeight.Medium
                                            )
                                            if (course.classroom.isNotBlank()) {
                                                Text(
                                                    text = course.classroom,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        selectedCourseId = course.id
                                        courseName = course.name
                                        if (course.classroom.isNotBlank() &&
                                            (location.isBlank() || location == lastAutoFilledLocation)
                                        ) {
                                            location = course.classroom
                                            lastAutoFilledLocation = course.classroom
                                        }
                                        courseDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // 考試日期
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "考試日期：${examDate.format(EXAM_DATE_FORMATTER)}",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // 考試時間（選填）
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "考試時間（選填）",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (startTime.isNotBlank() || endTime.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    startTime = ""
                                    endTime = ""
                                    errorMessage = null
                                }
                            ) {
                                Text("清除時間")
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showStartTimePicker = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = if (startTime.isNotBlank()) "開始 $startTime" else "開始時間")
                        }
                        OutlinedButton(
                            onClick = { showEndTimePicker = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = if (endTime.isNotBlank()) "結束 $endTime" else "結束時間")
                        }
                    }
                }

                // 地點 / 教室
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("考試地點 / 教室（選填）") },
                    placeholder = { Text("例如：理工學院 C302") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // 考前提醒
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "考前提醒（離線準時推播）",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        REMINDER_OPTIONS.forEach { (offsetMinutes, label) ->
                            val selected = offsetMinutes in selectedReminders
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedReminders = if (selected) {
                                        selectedReminders - offsetMinutes
                                    } else {
                                        selectedReminders + offsetMinutes
                                    }
                                },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                // 考試範圍 / 備註
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("考試範圍 / 備註（選填）") },
                    placeholder = { Text("例如：第 1 至第 4 章，可帶計算機") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isEditing && onDelete != null && initialExam != null) {
                    OutlinedButton(
                        onClick = { onDelete(initialExam) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("刪除", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("取消")
                    }
                }

                Button(
                    onClick = {
                        val trimmedTitle = title.trim()
                        if (trimmedTitle.isBlank()) {
                            errorMessage = "請輸入考試名稱"
                            return@Button
                        }
                        val parsedStart = parseTimeString(startTime)
                        val parsedEnd = parseTimeString(endTime)
                        if (parsedStart != null && parsedEnd != null && parsedEnd.isBefore(parsedStart)) {
                            errorMessage = "結束時間不可早於開始時間"
                            return@Button
                        }

                        val dateStr = examDate.format(EXAM_DATE_FORMATTER)
                        val dueDateTimeStr = when {
                            endTime.isNotBlank() -> "$dateStr $endTime"
                            startTime.isNotBlank() -> "$dateStr $startTime"
                            else -> dateStr
                        }
                        val calcTarget = if (startTime.isNotBlank()) "$dateStr $startTime" else dueDateTimeStr
                        val (remainingHours, status) = TaskItem.calculateRemainingHoursAndStatus(
                            dueDateTimeStr = calcTarget,
                            isSubmitted = false
                        )

                        val examItem = TaskItem(
                            id = initialExam?.id.orEmpty(),
                            courseId = selectedCourseId.trim(),
                            courseName = courseName.trim(),
                            title = trimmedTitle,
                            type = TaskType.EXAM,
                            dueDateTime = dueDateTimeStr,
                            remainingHours = remainingHours,
                            status = if (initialExam?.isSubmitted == true) TaskStatus.COMPLETED else status,
                            score = initialExam?.score,
                            isSubmitted = false,
                            url = "",
                            content = notes.trim(),
                            attachments = emptyList(),
                            isIgnored = initialExam?.isIgnored ?: false,
                            isManual = true,
                            startTime = startTime.trim(),
                            endTime = endTime.trim(),
                            location = location.trim(),
                            reminderOffsetsMinutes = selectedReminders.sortedDescending()
                        )
                        onSave(examItem)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (isEditing) "儲存變更" else "新增考試",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = remember(examDate) {
            examDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            examDate = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("確定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("取消")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showStartTimePicker) {
        val initial = parseTimeString(startTime) ?: LocalTime.of(9, 0)
        ExamTimePickerDialog(
            title = "選擇開始時間",
            initialHour = initial.hour,
            initialMinute = initial.minute,
            onConfirm = { hour, minute ->
                startTime = "%02d:%02d".format(hour, minute)
                errorMessage = null
                showStartTimePicker = false
            },
            onDismiss = { showStartTimePicker = false }
        )
    }

    if (showEndTimePicker) {
        val initial = parseTimeString(endTime)
            ?: parseTimeString(startTime)?.plusHours(1)
            ?: LocalTime.of(10, 30)
        ExamTimePickerDialog(
            title = "選擇結束時間",
            initialHour = initial.hour,
            initialMinute = initial.minute,
            onConfirm = { hour, minute ->
                endTime = "%02d:%02d".format(hour, minute)
                errorMessage = null
                showEndTimePicker = false
            },
            onDismiss = { showEndTimePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            TimePicker(state = state)
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour, state.minute) }) {
                Text("確定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

private fun parseTimeString(raw: String): LocalTime? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val parts = trimmed.split(":")
    if (parts.size < 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return LocalTime.of(hour, minute)
}

fun formatReminderOffsetsSummary(offsets: List<Int>): String {
    if (offsets.isEmpty()) return "無提醒"
    return offsets.sortedDescending().joinToString("、") { offset ->
        when (offset) {
            7 * 24 * 60 -> "前 7 天"
            TaskItem.REMINDER_3_DAYS_MINUTES -> "前 3 天"
            TaskItem.REMINDER_1_DAY_MINUTES -> "前 1 天"
            3 * 60 -> "考前 3 小時"
            TaskItem.REMINDER_1_HOUR_MINUTES -> "考前 1 小時"
            else -> if (offset % 1440 == 0) "前 ${offset / 1440} 天" else if (offset % 60 == 0) "前 ${offset / 60} 小時" else "前 $offset 分鐘"
        }
    }
}
