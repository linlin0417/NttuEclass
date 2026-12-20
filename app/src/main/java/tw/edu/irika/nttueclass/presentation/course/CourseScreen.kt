package tw.edu.irika.nttueclass.presentation.course

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Class
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tw.edu.irika.nttueclass.data.remote.client.NttuHttpClient
import tw.edu.irika.nttueclass.presentation.common.ItemDetailSheet
import tw.edu.irika.nttueclass.ui.motion.CourseListSkeleton
import tw.edu.irika.nttueclass.ui.motion.MotionStateContent
import tw.edu.irika.nttueclass.ui.motion.MotionTabContent

/**
 * 課程主畫面 (包含本學期課程清單與最新公告分頁)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseScreen(
    initialTab: Int = 0,
    onNavigateToCourseDetail: (courseId: String, initialTab: Int) -> Unit,
    isSyncing: Boolean = false,
    onSync: () -> Unit = {},
    viewModel: CourseViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()

    LaunchedEffect(initialTab) {
        viewModel.onTabSelect(initialTab)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is CourseEvent.ShowMessage -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    MotionStateContent(
        targetState = uiState,
        contentKey = { it::class },
        label = "CourseScreenState",
        modifier = Modifier.fillMaxSize()
    ) { state ->
        when (state) {
            is CourseUiState.Loading -> {
                CourseListSkeleton(modifier = Modifier.fillMaxSize())
            }
            is CourseUiState.Error -> {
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
                            imageVector = Icons.Default.Class,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(56.dp)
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
            is CourseUiState.Success -> {
                val effectiveSyncing = isSyncing || state.isSyncing

                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    ) {
                        // 搜尋框 (綁定即時輸入值，實際篩選在 ViewModel debounce 200ms)
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { viewModel.onSearchQueryChange(it) },
                            placeholder = { Text("搜尋課程名稱、教師或公告內容") },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Search, contentDescription = null)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "清除搜尋"
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            ),
                            singleLine = true
                        )

                        // 分頁標籤 (本學期課程 / 課程公告)
                        PrimaryTabRow(
                            selectedTabIndex = state.selectedTab,
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary
                        ) {
                            Tab(
                                selected = state.selectedTab == 0,
                                onClick = { viewModel.onTabSelect(0) },
                                text = { Text("本學期課程 (${state.filteredCoursesCount})") }
                            )
                            Tab(
                                selected = state.selectedTab == 1,
                                onClick = { viewModel.onTabSelect(1) },
                                text = { Text("課程公告 (${state.filteredAnnouncementsCount})") }
                            )
                        }

                        if (state.selectedTab == 0 && state.availableSemesters.size > 1) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(
                                    items = state.availableSemesters,
                                    key = { it },
                                    contentType = { "semester_chip" }
                                ) { sem ->
                                    FilterChip(
                                        selected = state.selectedSemester == sem,
                                        onClick = { viewModel.onSemesterSelect(sem) },
                                        label = { Text(sem) },
                                        modifier = Modifier.animateItem()
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        MotionTabContent(
                            selectedTab = state.selectedTab,
                            label = "CourseTabContent",
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) { tab ->
                            PullToRefreshBox(
                                isRefreshing = effectiveSyncing,
                                onRefresh = onSync,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                if (tab == 0) {
                                    CourseListTab(
                                        filteredCourses = state.filteredCourses,
                                        searchQuery = state.searchQuery,
                                        onCourseClick = { course ->
                                            onNavigateToCourseDetail(course.id, 0)
                                        },
                                        onOpenMaterials = { course ->
                                            onNavigateToCourseDetail(course.id, 0)
                                        },
                                        onAddCourseClick = { viewModel.showAddCourseDialog(true) },
                                        onSync = onSync
                                    )
                                } else {
                                    AnnouncementListTab(
                                        filteredAnnouncements = state.filteredAnnouncements,
                                        searchQuery = state.searchQuery,
                                        onSelectAnnouncement = { viewModel.openAnnouncementDetail(it) },
                                        onSync = onSync
                                    )
                                }
                            }
                        }
                    }

                    // 浮動新增課程按鈕 (FAB)
                    if (state.selectedTab == 0) {
                        FloatingActionButton(
                            onClick = { viewModel.showAddCourseDialog(true) },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(20.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = "手動新增課程")
                        }
                    }
                }

                // 新增自訂課程對話框
                if (state.showAddCourseDialog) {
                    AddCourseDialog(
                        onSave = { newCourse -> viewModel.addCourse(newCourse) },
                        onDismiss = { viewModel.showAddCourseDialog(false) }
                    )
                }

                // 公告詳情 Sheet
                state.selectedAnnouncementForDetail?.let { announcement ->
                    val subtitle = buildList {
                        if (announcement.courseName.isNotBlank()) add(announcement.courseName)
                        if (announcement.date.isNotBlank()) add(announcement.date)
                        if (announcement.author.isNotBlank()) add("發布者：${announcement.author}")
                    }.joinToString(" · ")

                    val canNavigateToCourse = announcement.courseId.isNotBlank() &&
                        !announcement.courseId.startsWith("c_")

                    ItemDetailSheet(
                        title = announcement.title,
                        subtitle = subtitle,
                        content = announcement.content.ifBlank { announcement.contentSummary },
                        attachments = state.selectedAnnouncementAttachments,
                        isLoading = state.isLoadingAnnouncementDetail,
                        externalUrl = announcement.url.ifBlank { "${NttuHttpClient.BASE_URL}/bulletin" },
                        onDismiss = { viewModel.selectAnnouncementForDetail(null) },
                        onOpenUrl = { url -> openExternalUrl(context, url) },
                        onNavigateToCourse = if (canNavigateToCourse) {
                            {
                                viewModel.selectAnnouncementForDetail(null)
                                onNavigateToCourseDetail(announcement.courseId, 1)
                            }
                        } else {
                            null
                        },
                        courseButtonLabel = "前往課程專區"
                    )
                }
            }
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "無法開啟瀏覽器", Toast.LENGTH_SHORT).show()
    }
}
