package com.uiforge.ui.dialog.system

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.model.FrameDropEvent
import com.uiforge.service.PerformanceMonitor
import com.uiforge.service.SystemPerformanceMonitor
import com.uiforge.ui.common.ScrollEdgeNavConfig
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.*
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.dialog.system.component.PerformanceLogItemCard
import com.uiforge.ui.dialog.system.component.PerformanceOverviewStrip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LogFilterType
import com.uiforge.utils.Toast
import com.uiforge.utils.getPlatformLogDirectory
import com.uiforge.utils.openFileOrParentInExplorer
import com.uiforge.utils.streamLocalFileLines
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 系统日志与性能掉帧查看器对话框
 * 用于展示应用运行期间产生的本地日志文件与掉帧性能事件，支持实时刷新、分级过滤、全文搜索、正序/倒序切换与清空操作。
 *
 * @param onDismiss 关闭对话框的回调
 */
@Composable
fun LogViewerDialog(
    onDismiss: () -> Unit
) {
    // 订阅全局当前激活的日志/性能标签
    val activeTab by AppLogger.activeLogTab.collectAsState()
    // 默认倒序显示（最新日志/事件在最顶部），支持一键切换正序/倒序
    var isDescending by remember { mutableStateOf(true) }
    // 搜索关键词
    var searchQuery by remember { mutableStateOf("") }
    // 是否展示清空二次确认弹窗
    var showClearConfirm by remember { mutableStateOf(false) }

    // 缓存原始按时间正序聚合的常规日志条目（每条包含首行及紧随的堆栈续行）
    val rawEntries = remember { mutableStateListOf<List<String>>() }
    // 缓存从磁盘解析的历史掉帧事件
    val diskPerfEvents = remember { mutableStateListOf<FrameDropEvent>() }

    // 标识是否正在读取日志文件
    var isLoading by remember { mutableStateOf(false) }
    // 加载日志过程中的错误信息，为 null 表示正常
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // 性能监控状态流订阅
    val perfSummary by PerformanceMonitor.summary.collectAsState()
    val livePerfDrops by PerformanceMonitor.frameDrops.collectAsState()
    val perfSystemSample by PerformanceMonitor.latestSystemSample.collectAsState()

    // 派生展示的普通文本行列表（支持倒序与搜索过滤）
    val displayLines by remember(isDescending, searchQuery, rawEntries.toList()) {
        derivedStateOf {
            val flattened = if (isDescending) {
                rawEntries.asReversed().flatten()
            } else {
                rawEntries.flatten()
            }
            if (searchQuery.isBlank()) {
                flattened
            } else {
                val q = searchQuery.trim().lowercase()
                flattened.filter { it.lowercase().contains(q) }
            }
        }
    }

    // 派生展示的性能掉帧事件列表（合并内存与磁盘历史，按 id 去重并支持搜索与正/倒序）
    val displayPerfEvents by remember(isDescending, searchQuery, livePerfDrops, diskPerfEvents.toList()) {
        derivedStateOf {
            val combined = (livePerfDrops + diskPerfEvents).distinctBy { it.id }
            val filtered = if (searchQuery.isBlank()) {
                combined
            } else {
                val q = searchQuery.trim().lowercase()
                combined.filter { event ->
                    event.summary.lowercase().contains(q) ||
                    event.screen.lowercase().contains(q) ||
                    (event.projectName?.lowercase()?.contains(q) == true) ||
                    (event.activeViewId?.lowercase()?.contains(q) == true) ||
                    (event.selectedBlockId?.lowercase()?.contains(q) == true) ||
                    event.attributionTags.any { it.lowercase().contains(q) } ||
                    event.recentActions.any { it.lowercase().contains(q) } ||
                    event.runningTasks.any { it.lowercase().contains(q) } ||
                    event.formattedTime.contains(q)
                }
            }
            if (isDescending) {
                filtered.sortedByDescending { it.timestampMs }
            } else {
                filtered.sortedBy { it.timestampMs }
            }
        }
    }

    val totalItemCount = if (activeTab == LogFilterType.PERF) displayPerfEvents.size else displayLines.size

    // 智能锁定逻辑：判断用户是否位于最新端
    val isAtLatestEdge by remember(isDescending, totalItemCount) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            if (total == 0) {
                true
            } else if (isDescending) {
                listState.firstVisibleItemIndex <= 1
            } else {
                val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
                lastVisibleItem != null && lastVisibleItem.index >= total - 2
            }
        }
    }

    // 核心自动滚动触发器：当行数变化且用户位于最新端时保持在最新处
    LaunchedEffect(totalItemCount, isDescending) {
        if (isAtLatestEdge && totalItemCount > 0) {
            val targetIndex = if (isDescending) 0 else totalItemCount - 1
            listState.scrollToItem(targetIndex)
        }
    }

    // 切换排序方向时主动跳转至对应最新一端
    LaunchedEffect(isDescending) {
        if (totalItemCount > 0) {
            val targetIndex = if (isDescending) 0 else totalItemCount - 1
            listState.scrollToItem(targetIndex)
        }
    }

    /**
     * 加载当前 Tab 对应的数据源
     */
    fun loadCurrentLogs() {
        coroutineScope.launch {
            isLoading = true
            errorMessage = null
            try {
                if (activeTab == LogFilterType.PERF) {
                    diskPerfEvents.clear()
                    val lines = PerformanceMonitor.readPerfLogTail(200)
                    lines.forEach { line ->
                        PerformanceMonitor.parsePerfLogLine(line)?.let { event ->
                            diskPerfEvents.add(event)
                        }
                    }
                } else {
                    rawEntries.clear()
                    val logDir = getPlatformLogDirectory()
                    val fileName = when (activeTab) {
                        LogFilterType.ERROR -> "app_error.log"
                        LogFilterType.INFO -> "app_info.log"
                        LogFilterType.COMMAND -> "app_command.log"
                        else -> "app_debug.log"
                    }

                    val currentEntry = mutableListOf<String>()
                    var isCurrentEntryMatched = false
                    fun flushEntry() {
                        if (currentEntry.isNotEmpty() && isCurrentEntryMatched) {
                            rawEntries.add(currentEntry.toList())
                        }
                        currentEntry.clear()
                        isCurrentEntryMatched = false
                    }

                    streamLocalFileLines("$logDir/$fileName") { chunk ->
                        chunk.forEach { line ->
                            val isNewEntryStart = line.startsWith("[") || line.startsWith("---")
                            if (isNewEntryStart) {
                                flushEntry()
                                isCurrentEntryMatched = activeTab == LogFilterType.ALL ||
                                        line.contains("[${activeTab.name}]") ||
                                        line.startsWith("---")
                                currentEntry.add(line)
                            } else {
                                if (currentEntry.isEmpty()) {
                                    isCurrentEntryMatched = activeTab == LogFilterType.ALL || line.contains("[${activeTab.name}]")
                                }
                                currentEntry.add(line)
                            }
                        }
                    }
                    flushEntry()

                    if (rawEntries.isEmpty()) {
                        errorMessage = getString(Res.string.log_viewer_empty)
                    }
                }
            } catch (e: Exception) {
                errorMessage = getString(Res.string.log_viewer_load_failed, e.message ?: "")
            } finally {
                isLoading = false
            }
        }
    }

    // 当 Tab 切换时重新加载
    LaunchedEffect(activeTab) {
        loadCurrentLogs()
    }

    val spacing = LocalAppSpacing.current
    val draggableState = rememberDraggableDialogState()

    AppDraggableDialog(onDismissRequest = onDismiss, state = draggableState) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.85f).fillMaxHeight(0.85f),
            shape = AppShapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = spacing.small
        ) {
            Column(Modifier.fillMaxSize().padding(spacing.medium)) {
                // 1. 顶部标题与控制操作栏
                Row(
                    modifier = Modifier.fillMaxWidth().draggableDialogHandle(draggableState),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.medium)
                    ) {
                        Text(
                            text = stringResource(Res.string.log_viewer_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(Res.string.log_viewer_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                    ) {
                        // 打开日志目录
                        val openDirText = stringResource(Res.string.log_viewer_open_dir)
                        AppIconButton(
                            onClick = {
                                coroutineScope.launch {
                                    openFileOrParentInExplorer(getPlatformLogDirectory())
                                }
                            },
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = openDirText,
                            tooltip = openDirText,
                            tier = AppIconButtonTier.STANDARD,
                            variant = AppIconButtonVariant.GHOST
                        )

                        // 清空当前日志
                        val clearBtnText = stringResource(Res.string.log_viewer_clear_btn)
                        AppIconButton(
                            onClick = { showClearConfirm = true },
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = clearBtnText,
                            tooltip = clearBtnText,
                            tier = AppIconButtonTier.STANDARD,
                            variant = AppIconButtonVariant.GHOST
                        )

                        // 刷新按钮
                        val refreshText = stringResource(Res.string.log_viewer_refresh)
                        AppIconButton(
                            onClick = { loadCurrentLogs() },
                            imageVector = Icons.Default.Refresh,
                            contentDescription = refreshText,
                            tooltip = refreshText,
                            tier = AppIconButtonTier.STANDARD,
                            variant = AppIconButtonVariant.GHOST
                        )

                        // 关闭按钮
                        val closeText = stringResource(Res.string.action_close)
                        AppIconButton(
                            onClick = onDismiss,
                            imageVector = Icons.Default.Close,
                            contentDescription = closeText,
                            tooltip = closeText,
                            tier = AppIconButtonTier.STANDARD,
                            variant = AppIconButtonVariant.GHOST
                        )
                    }
                }

                Spacer(Modifier.height(spacing.small))

                // 2. 次级工具栏：左侧 Tab Chip，中间关键词搜索框，右侧正序/倒序按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 左侧 Tab 过滤 Chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LogFilterType.entries.forEach { tab ->
                            val labelText = if (tab == LogFilterType.PERF) {
                                stringResource(Res.string.log_viewer_tab_perf)
                            } else {
                                tab.name
                            }
                            FilterChip(
                                selected = activeTab == tab,
                                onClick = { AppLogger.setActiveLogTab(tab) },
                                label = { Text(labelText) }
                            )
                        }
                    }

                    // 中间与右侧控制区
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        // 关键词过滤输入框
                        AppSearchField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = stringResource(Res.string.log_viewer_search_placeholder),
                            modifier = Modifier.widthIn(min = 160.dp, max = 280.dp)
                        )

                        // 正序/倒序切换按钮
                        AppButton(
                            text = stringResource(if (isDescending) Res.string.traffic_sort_time_desc else Res.string.traffic_sort_time_asc),
                            onClick = { isDescending = !isDescending },
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.OUTLINED,
                            icon = if (isDescending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                            tooltip = stringResource(if (isDescending) Res.string.traffic_sort_time_asc else Res.string.traffic_sort_time_desc)
                        )
                    }
                }

                Spacer(Modifier.height(spacing.small))

                // 3. 核心显示区域
                if (activeTab == LogFilterType.PERF) {
                    // (A) 性能与掉帧 Tab: 顶部常驻 PerformanceOverviewStrip
                    PerformanceOverviewStrip(
                        summary = perfSummary,
                        systemSample = perfSystemSample,
                        onTriggerGc = { SystemPerformanceMonitor.triggerGc() }
                    )

                    Spacer(Modifier.height(spacing.small))

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, AppShapes.medium)
                    ) {
                        if (displayPerfEvents.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.log_viewer_empty_perf),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(spacing.medium).align(Alignment.Center)
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(spacing.small)
                                    .padding(end = spacing.medium),
                                verticalArrangement = Arrangement.spacedBy(spacing.small)
                            ) {
                                items(
                                    count = displayPerfEvents.size,
                                    key = { displayPerfEvents[it].id }
                                ) { idx ->
                                    PerformanceLogItemCard(displayPerfEvents[idx])
                                }
                            }

                            VerticalScrollbarAdapter(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .padding(end = spacing.extraSmall, top = spacing.extraSmall, bottom = spacing.extraSmall),
                                scrollState = listState,
                                edgeNav = ScrollEdgeNavConfig(
                                    alignment = Alignment.BottomEnd,
                                    modifier = Modifier.padding(end = spacing.medium, bottom = spacing.medium)
                                )
                            )
                        }
                    }
                } else {
                    // (B) 普通日志 Tab: 代码风格展示
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, AppShapes.medium)
                    ) {
                        if (errorMessage != null) {
                            Text(
                                text = errorMessage!!,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(spacing.medium).align(Alignment.Center)
                            )
                        } else {
                            SelectionContainer(Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(spacing.small)
                                        .padding(end = spacing.medium)
                                ) {
                                    items(displayLines.size) { index ->
                                        val line = displayLines[index]
                                        val color = when {
                                            line.contains("[ERROR]") -> MaterialTheme.colorScheme.error
                                            line.contains("[INFO]") -> MaterialTheme.colorScheme.onSurface
                                            line.contains("[COMMAND]") -> MaterialTheme.colorScheme.tertiary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        Text(
                                            text = line,
                                            color = color,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            modifier = Modifier.padding(vertical = 1.dp)
                                        )
                                    }
                                }
                            }

                            VerticalScrollbarAdapter(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .padding(end = spacing.extraSmall, top = spacing.extraSmall, bottom = spacing.extraSmall),
                                scrollState = listState,
                                edgeNav = ScrollEdgeNavConfig(
                                    alignment = Alignment.BottomEnd,
                                    modifier = Modifier.padding(end = spacing.medium, bottom = spacing.medium)
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    // 4. 清空日志二次确认弹窗
    if (showClearConfirm) {
        AppConfirmDialog(
            title = stringResource(Res.string.log_viewer_clear_confirm_title),
            message = stringResource(Res.string.log_viewer_clear_confirm_msg),
            confirmText = stringResource(Res.string.log_viewer_clear_btn),
            isDestructive = true,
            onConfirm = {
                showClearConfirm = false
                coroutineScope.launch {
                    val success = AppLogger.clearLogFile(activeTab)
                    if (success) {
                        Toast.show(getString(Res.string.log_viewer_cleared_toast), ToastType.SUCCESS)
                        loadCurrentLogs()
                    } else {
                        Toast.show("清空失败", ToastType.ERROR)
                    }
                }
            },
            onDismiss = { showClearConfirm = false }
        )
    }
}
