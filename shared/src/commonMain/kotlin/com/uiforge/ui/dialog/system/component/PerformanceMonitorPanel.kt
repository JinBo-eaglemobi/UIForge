package com.uiforge.ui.dialog.system.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.manager.ConfigManager
import com.uiforge.model.FrameDropEvent
import com.uiforge.model.FrameDropSeverity
import com.uiforge.model.FrameDropThresholdConfig
import com.uiforge.service.PerformanceMonitor
import com.uiforge.service.SystemPerformanceMonitor
import com.uiforge.ui.common.ScrollEdgeNavConfig
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.*
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import com.uiforge.utils.getPlatformLogDirectory
import com.uiforge.utils.openFileOrParentInExplorer
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*
import kotlin.math.round

/**
 * 性能与掉帧监控主面板
 * 作为独立桌面窗体与模态拖拽弹窗的共享实现，包含实时监控条、阈值配置、调用栈检索与历史记录。
 */
@Composable
fun PerformanceMonitorPanel(
    modifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    isStandaloneWindow: Boolean = false,
    canSwitchWindowMode: Boolean = false,
    onToggleWindowMode: (() -> Unit)? = null,
    onClose: () -> Unit,
    windowControls: (@Composable RowScope.() -> Unit)? = null
) {
    val spacing = LocalAppSpacing.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val configMgr = remember { ConfigManager() }

    // 监控与数据订阅
    val perfSummary by PerformanceMonitor.summary.collectAsState()
    val livePerfDrops by PerformanceMonitor.frameDrops.collectAsState()
    val perfSystemSample by PerformanceMonitor.latestSystemSample.collectAsState()
    val thresholdConfig by PerformanceMonitor.thresholdConfig.collectAsState()

    // 磁盘历史记录
    val diskPerfEvents = remember { mutableStateListOf<FrameDropEvent>() }
    var isLoading by remember { mutableStateOf(false) }

    // 过滤与排序状态
    var isDescending by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedSeverity by remember { mutableStateOf<FrameDropSeverity?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    // 阈值输入框状态（改动时自动联动换算）
    var fpsInput by remember(thresholdConfig) { mutableStateOf(thresholdConfig.minFpsThreshold.toString()) }
    var msInput by remember(thresholdConfig) { mutableStateOf(thresholdConfig.maxFrameMsThreshold.toString()) }
    var stackInput by remember(thresholdConfig) { mutableStateOf(thresholdConfig.stackSampleThresholdMs.toString()) }

    fun reloadLogs() {
        coroutineScope.launch {
            isLoading = true
            try {
                diskPerfEvents.clear()
                val lines = PerformanceMonitor.readPerfLogTail(200)
                lines.forEach { line ->
                    PerformanceMonitor.parsePerfLogLine(line)?.let { event ->
                        diskPerfEvents.add(event)
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        reloadLogs()
    }

    // 派生展示的性能掉帧事件列表（合并内存与磁盘历史，按 id 去重并支持搜索与正/倒序）
    val displayPerfEvents by remember(
        isDescending,
        searchQuery,
        selectedSeverity,
        livePerfDrops,
        diskPerfEvents.toList()
    ) {
        derivedStateOf {
            val combined = (livePerfDrops + diskPerfEvents).distinctBy { it.id }
            val severityFiltered = if (selectedSeverity == null) {
                combined
            } else {
                combined.filter { it.severity == selectedSeverity }
            }

            val filtered = if (searchQuery.isBlank()) {
                severityFiltered
            } else {
                val q = searchQuery.trim().lowercase()
                severityFiltered.filter { event ->
                    event.summary.lowercase().contains(q) ||
                    event.screen.lowercase().contains(q) ||
                    (event.projectName?.lowercase()?.contains(q) == true) ||
                    (event.activeViewId?.lowercase()?.contains(q) == true) ||
                    (event.selectedBlockId?.lowercase()?.contains(q) == true) ||
                    event.attributionTags.any { it.lowercase().contains(q) } ||
                    event.recentActions.any { it.lowercase().contains(q) } ||
                    event.runningTasks.any { it.lowercase().contains(q) } ||
                    event.formattedTime.contains(q) ||
                    event.stackTrace.any { it.lowercase().contains(q) } ||
                    (event.stackThreadName?.lowercase()?.contains(q) == true)
                }
            }

            if (isDescending) {
                filtered.sortedByDescending { it.timestampMs }
            } else {
                filtered.sortedBy { it.timestampMs }
            }
        }
    }

    val totalItemCount = displayPerfEvents.size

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

    LaunchedEffect(totalItemCount, isDescending) {
        if (isAtLatestEdge && totalItemCount > 0) {
            val targetIndex = if (isDescending) 0 else totalItemCount - 1
            listState.scrollToItem(targetIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(spacing.medium)
    ) {
        // 1. 顶部标题与控制操作栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(headerDragModifier),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(Res.string.perf_window_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
            ) {
                // 窗口形态切换（独立窗口 / 嵌入弹窗）
                if (canSwitchWindowMode && onToggleWindowMode != null) {
                    val switchTooltip = if (isStandaloneWindow) {
                        stringResource(Res.string.perf_window_attach)
                    } else {
                        stringResource(Res.string.perf_window_detach)
                    }
                    val switchIcon = if (isStandaloneWindow) {
                        Icons.Default.PictureInPictureAlt
                    } else {
                        Icons.AutoMirrored.Filled.OpenInNew
                    }
                    AppIconButton(
                        onClick = onToggleWindowMode,
                        imageVector = switchIcon,
                        contentDescription = switchTooltip,
                        tooltip = switchTooltip,
                        tier = AppIconButtonTier.STANDARD,
                        variant = AppIconButtonVariant.GHOST
                    )
                }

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

                // 清空记录
                val clearBtnText = stringResource(Res.string.perf_clear_btn)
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
                    onClick = { reloadLogs() },
                    imageVector = Icons.Default.Refresh,
                    contentDescription = refreshText,
                    tooltip = refreshText,
                    tier = AppIconButtonTier.STANDARD,
                    variant = AppIconButtonVariant.GHOST
                )

                // 窗口控件或默认关闭按钮
                if (windowControls != null) {
                    windowControls()
                } else {
                    val closeText = stringResource(Res.string.action_close)
                    AppIconButton(
                        onClick = onClose,
                        imageVector = Icons.Default.Close,
                        contentDescription = closeText,
                        tooltip = closeText,
                        tier = AppIconButtonTier.STANDARD,
                        variant = AppIconButtonVariant.GHOST
                    )
                }
            }
        }

        Spacer(Modifier.height(spacing.small))

        // 2. 实时性能概览条
        PerformanceOverviewStrip(
            summary = perfSummary,
            systemSample = perfSystemSample,
            onTriggerGc = { SystemPerformanceMonitor.triggerGc() }
        )

        Spacer(Modifier.height(spacing.small))

        // 3. 掉帧监听与堆栈采样阈值配置条
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.medium, vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    // FPS 阈值
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.perf_threshold_fps_label),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        NumberOutlinedTextField(
                            value = fpsInput,
                            onValueChange = { newVal ->
                                fpsInput = newVal
                                val fpsVal = newVal.toIntOrNull()
                                if (fpsVal != null && fpsVal in 5..120) {
                                    msInput = FrameDropThresholdConfig.fpsToFrameMs(fpsVal).toString()
                                }
                            },
                            modifier = Modifier.width(82.dp),
                            isFloat = false,
                            minVal = 5f,
                            maxVal = 120f
                        )
                    }

                    // 单帧耗时阈值
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.perf_threshold_ms_label),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        NumberOutlinedTextField(
                            value = msInput,
                            onValueChange = { newVal ->
                                msInput = newVal
                                val msVal = newVal.toDoubleOrNull()
                                if (msVal != null && msVal in 8.3..1000.0) {
                                    fpsInput = FrameDropThresholdConfig.frameMsToFps(msVal).toString()
                                }
                            },
                            modifier = Modifier.width(96.dp),
                            isFloat = true,
                            minVal = 8.3f,
                            maxVal = 1000f
                        )
                    }

                    // 堆栈采样阈值
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.perf_threshold_stack_label),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        NumberOutlinedTextField(
                            value = stackInput,
                            onValueChange = { newVal -> stackInput = newVal },
                            modifier = Modifier.width(96.dp),
                            isFloat = true,
                            minVal = 10f,
                            maxVal = 500f
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    // 应用按钮
                    AppButton(
                        text = stringResource(Res.string.perf_threshold_apply),
                        onClick = {
                            val parsedFps = fpsInput.toIntOrNull()?.coerceIn(5, 120) ?: thresholdConfig.minFpsThreshold
                            val parsedStack = stackInput.toDoubleOrNull()?.coerceIn(10.0, 500.0) ?: thresholdConfig.stackSampleThresholdMs
                            val updatedConfig = FrameDropThresholdConfig.fromMinFps(parsedFps, parsedStack)

                            PerformanceMonitor.updateThresholdConfig(updatedConfig)
                            coroutineScope.launch {
                                configMgr.saveKey(FrameDropThresholdConfig.KEY_FRAME_DROP_MIN_FPS, updatedConfig.minFpsThreshold.toString())
                                configMgr.saveKey(FrameDropThresholdConfig.KEY_FRAME_DROP_MAX_MS, updatedConfig.maxFrameMsThreshold.toString())
                                configMgr.saveKey(FrameDropThresholdConfig.KEY_STACK_SAMPLE_THRESHOLD_MS, updatedConfig.stackSampleThresholdMs.toString())
                                val appliedToast = getString(
                                    Res.string.perf_threshold_applied_toast,
                                    updatedConfig.minFpsThreshold,
                                    round(updatedConfig.maxFrameMsThreshold * 10) / 10.0
                                )
                                Toast.show(appliedToast, ToastType.SUCCESS)
                            }
                        },
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.PRIMARY
                    )

                    // 重置按钮
                    AppButton(
                        text = stringResource(Res.string.perf_threshold_reset),
                        onClick = {
                            PerformanceMonitor.resetThresholdConfig()
                            val defaultConfig = FrameDropThresholdConfig()
                            coroutineScope.launch {
                                configMgr.saveKey(FrameDropThresholdConfig.KEY_FRAME_DROP_MIN_FPS, defaultConfig.minFpsThreshold.toString())
                                configMgr.saveKey(FrameDropThresholdConfig.KEY_FRAME_DROP_MAX_MS, defaultConfig.maxFrameMsThreshold.toString())
                                configMgr.saveKey(FrameDropThresholdConfig.KEY_STACK_SAMPLE_THRESHOLD_MS, defaultConfig.stackSampleThresholdMs.toString())
                            }
                        },
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.OUTLINED
                    )
                }

                Text(
                    text = stringResource(Res.string.perf_threshold_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(spacing.small))

        // 4. 过滤与搜索工具栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 严重度过滤 Chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedSeverity == null,
                    onClick = { selectedSeverity = null },
                    label = { Text("全部") }
                )
                FilterChip(
                    selected = selectedSeverity == FrameDropSeverity.MODERATE,
                    onClick = { selectedSeverity = if (selectedSeverity == FrameDropSeverity.MODERATE) null else FrameDropSeverity.MODERATE },
                    label = { Text(stringResource(Res.string.perf_severity_moderate)) }
                )
                FilterChip(
                    selected = selectedSeverity == FrameDropSeverity.SEVERE,
                    onClick = { selectedSeverity = if (selectedSeverity == FrameDropSeverity.SEVERE) null else FrameDropSeverity.SEVERE },
                    label = { Text(stringResource(Res.string.perf_severity_severe)) }
                )
                FilterChip(
                    selected = selectedSeverity == FrameDropSeverity.CRITICAL,
                    onClick = { selectedSeverity = if (selectedSeverity == FrameDropSeverity.CRITICAL) null else FrameDropSeverity.CRITICAL },
                    label = { Text(stringResource(Res.string.perf_severity_critical)) }
                )
            }

            // 搜索与排序
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                AppSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = stringResource(Res.string.log_viewer_search_placeholder),
                    modifier = Modifier.widthIn(min = 180.dp, max = 320.dp)
                )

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

        // 5. 核心记录列表区域
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest, AppShapes.medium)
        ) {
            if (displayPerfEvents.isEmpty()) {
                Text(
                    text = stringResource(Res.string.perf_window_empty),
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
    }

    // 6. 清空确认二次弹窗
    if (showClearConfirm) {
        AppConfirmDialog(
            title = stringResource(Res.string.perf_clear_confirm_title),
            message = stringResource(Res.string.perf_clear_confirm_msg),
            confirmText = stringResource(Res.string.perf_clear_btn),
            isDestructive = true,
            onConfirm = {
                showClearConfirm = false
                coroutineScope.launch {
                    val success = PerformanceMonitor.clearPerfLogs()
                    if (success) {
                        Toast.show(getString(Res.string.perf_cleared_toast), ToastType.SUCCESS)
                        reloadLogs()
                    } else {
                        Toast.show("清空失败", ToastType.ERROR)
                    }
                }
            },
            onDismiss = { showClearConfirm = false }
        )
    }
}
