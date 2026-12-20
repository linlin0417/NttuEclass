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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import tw.edu.irika.nttueclass.domain.model.CourseMaterial
import tw.edu.irika.nttueclass.domain.model.MaterialDownloadStatus
import tw.edu.irika.nttueclass.domain.model.MaterialType
import tw.edu.irika.nttueclass.ui.motion.SmoothLinearProgressIndicator
import tw.edu.irika.nttueclass.ui.theme.StatusSuccess

private val ALL_MATERIAL_TYPES: List<MaterialType> = MaterialType.entries

private val MATERIAL_CARD_SHAPE = RoundedCornerShape(14.dp)
private val BADGE_SHAPE = RoundedCornerShape(10.dp)
private val DOWNLOADED_TAG_SHAPE = RoundedCornerShape(4.dp)
private val PROGRESS_SHAPE = RoundedCornerShape(3.dp)
private val ACTION_BUTTON_SHAPE = RoundedCornerShape(8.dp)
private val SEARCH_FIELD_SHAPE = RoundedCornerShape(12.dp)
private val BUTTON_SHAPE = RoundedCornerShape(10.dp)

@Immutable
private data class FileBadgeStyle(
    val bgColor: Color,
    val iconColor: Color,
    val icon: ImageVector
)

private val BADGE_PDF = FileBadgeStyle(Color(0xFFFFEBEE), Color(0xFFD32F2F), Icons.Default.PictureAsPdf)
private val BADGE_SLIDES = FileBadgeStyle(Color(0xFFFFF3E0), Color(0xFFE65100), Icons.Default.Slideshow)
private val BADGE_DOCUMENT = FileBadgeStyle(Color(0xFFE3F2FD), Color(0xFF1976D2), Icons.Default.Description)
private val BADGE_SPREADSHEET = FileBadgeStyle(Color(0xFFE8F5E9), Color(0xFF2E7D32), Icons.Default.TableChart)
private val BADGE_ARCHIVE = FileBadgeStyle(Color(0xFFF3E5F5), Color(0xFF7B1FA2), Icons.Default.FolderZip)
private val BADGE_VIDEO = FileBadgeStyle(Color(0xFFE0F2F1), Color(0xFF00796B), Icons.Default.VideoFile)
private val BADGE_AUDIO = FileBadgeStyle(Color(0xFFEDE7F6), Color(0xFF512DA8), Icons.Default.AudioFile)
private val BADGE_IMAGE = FileBadgeStyle(Color(0xFFFBE9E7), Color(0xFFD84315), Icons.Default.Image)
private val BADGE_LINK = FileBadgeStyle(Color(0xFFE0F7FA), Color(0xFF00838F), Icons.Default.Link)
private val BADGE_OTHER = FileBadgeStyle(Color(0xFFF5F5F5), Color(0xFF616161), Icons.Default.Description)

private fun getFileBadgeStyle(type: MaterialType): FileBadgeStyle = when (type) {
    MaterialType.PDF -> BADGE_PDF
    MaterialType.SLIDES -> BADGE_SLIDES
    MaterialType.DOCUMENT -> BADGE_DOCUMENT
    MaterialType.SPREADSHEET -> BADGE_SPREADSHEET
    MaterialType.ARCHIVE -> BADGE_ARCHIVE
    MaterialType.VIDEO -> BADGE_VIDEO
    MaterialType.AUDIO -> BADGE_AUDIO
    MaterialType.IMAGE -> BADGE_IMAGE
    MaterialType.LINK -> BADGE_LINK
    MaterialType.OTHER -> BADGE_OTHER
}

/**
 * 檔案類型識別圖示與色彩徽章
 */
@Composable
fun FileTypeBadge(
    type: MaterialType,
    extension: String,
    modifier: Modifier = Modifier
) {
    val style = getFileBadgeStyle(type)

    Surface(
        color = style.bgColor,
        shape = BADGE_SHAPE,
        modifier = modifier.size(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = style.icon,
                contentDescription = extension.ifBlank { type.displayName },
                tint = style.iconColor,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * 章節標題
 */
@Composable
fun ChapterSectionHeader(
    title: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "$count 項資源",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * 個別教材卡片 (色彩識別、平滑進度條、一鍵開啟)
 */
@Composable
fun MaterialItemCard(
    material: CourseMaterial,
    downloadProgress: Float?,
    onDownload: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onDeleteCustom: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val isDownloaded = material.isFilePresentOnDisk
    val isDownloading = downloadProgress != null || material.downloadStatus == MaterialDownloadStatus.DOWNLOADING

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MATERIAL_CARD_SHAPE,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FileTypeBadge(type = material.type, extension = material.fileExtension)

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = material.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (material.formattedSize.isNotBlank()) {
                            Text(
                                text = material.formattedSize,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (material.uploadDate.isNotBlank()) {
                            Text(
                                text = "·  ${material.uploadDate}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isDownloaded) {
                            Surface(
                                color = StatusSuccess.copy(alpha = 0.15f),
                                shape = DOWNLOADED_TAG_SHAPE
                            ) {
                                Text(
                                    text = "已下載",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StatusSuccess,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                if (isDownloaded || material.id.startsWith("custom_")) {
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            if (isDownloaded) {
                                DropdownMenuItem(
                                    text = { Text("重新下載") },
                                    onClick = {
                                        showMenu = false
                                        onDownload()
                                    },
                                    leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("刪除本機檔案", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showMenu = false
                                        onDelete()
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                )
                            }
                            if (material.id.startsWith("custom_")) {
                                DropdownMenuItem(
                                    text = { Text("刪除此自訂項目", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showMenu = false
                                        onDeleteCustom?.invoke() ?: onDelete()
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (isDownloading) {
                Spacer(modifier = Modifier.height(10.dp))
                val progress = (downloadProgress ?: 0f).coerceIn(0f, 1f)
                SmoothLinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(PROGRESS_SHAPE)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "正在下載...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isDownloaded) {
                        Button(
                            onClick = onOpen,
                            shape = ACTION_BUTTON_SHAPE,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("開啟檔案", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onDownload,
                            shape = ACTION_BUTTON_SHAPE,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (material.formattedSize.isNotBlank()) "下載 (${material.formattedSize})" else "下載教材",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 核心教材專區清單內容 (章節分組由 ViewModel 預先計算，此處僅負責渲染)
 */
@Composable
fun CourseMaterialsTabContent(
    groupedMaterials: ImmutableMap<String, ImmutableList<CourseMaterial>>,
    hasAnyMaterials: Boolean,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    selectedTypeFilter: MaterialType?,
    onTypeFilterSelect: (MaterialType?) -> Unit,
    showOnlyDownloaded: Boolean,
    onToggleOnlyDownloaded: () -> Unit,
    downloadProgressMap: ImmutableMap<String, Float>,
    onDownloadMaterial: (CourseMaterial) -> Unit,
    onOpenMaterial: (CourseMaterial) -> Unit,
    onDeleteLocalFile: (CourseMaterial) -> Unit,
    onDeleteCustomMaterial: ((CourseMaterial) -> Unit)? = null,
    onSync: () -> Unit,
    isManualCourse: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("搜尋教材標題、章節或副檔名") },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null)
            },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "清除搜尋")
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            shape = SEARCH_FIELD_SHAPE,
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            )
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            item(key = "filter_all", contentType = "filter_chip") {
                FilterChip(
                    selected = selectedTypeFilter == null && !showOnlyDownloaded,
                    onClick = {
                        onTypeFilterSelect(null)
                        if (showOnlyDownloaded) onToggleOnlyDownloaded()
                    },
                    label = { Text("全部") }
                )
            }
            item(key = "filter_downloaded", contentType = "filter_chip") {
                FilterChip(
                    selected = showOnlyDownloaded,
                    onClick = onToggleOnlyDownloaded,
                    leadingIcon = {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("已下載") }
                )
            }
            items(
                items = ALL_MATERIAL_TYPES,
                key = { "type_${it.name}" },
                contentType = { "filter_chip" }
            ) { type ->
                FilterChip(
                    selected = selectedTypeFilter == type,
                    onClick = {
                        onTypeFilterSelect(if (selectedTypeFilter == type) null else type)
                    },
                    label = { Text(type.displayName) }
                )
            }
        }

        if (groupedMaterials.isEmpty()) {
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
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (hasAnyMaterials) "查無符合條件之教材" else "目前尚無教材檔案",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = when {
                            hasAnyMaterials -> "請嘗試更換關鍵字或取消類型篩選。"
                            isManualCourse -> "可點擊右下角按鈕手動新增教材或筆記連結。"
                            else -> "學校 eClass 伺服器可能尚未上傳本門課教材，或可點擊下方同步刷新。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (!isManualCourse) {
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = onSync,
                            shape = BUTTON_SHAPE
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("立即從 eClass 同步教材", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                groupedMaterials.forEach { (chapterTitle, chapterMaterials) ->
                    item(key = "chapter_$chapterTitle", contentType = "chapter_header") {
                        ChapterSectionHeader(
                            title = chapterTitle,
                            count = chapterMaterials.size,
                            modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                        )
                    }
                    items(
                        items = chapterMaterials,
                        key = { it.id },
                        contentType = { "material" }
                    ) { material ->
                        MaterialItemCard(
                            material = material,
                            downloadProgress = downloadProgressMap[material.id],
                            onDownload = { onDownloadMaterial(material) },
                            onOpen = { onOpenMaterial(material) },
                            onDelete = { onDeleteLocalFile(material) },
                            onDeleteCustom = { onDeleteCustomMaterial?.invoke(material) },
                            modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                        )
                    }
                }
            }
        }
    }
}
