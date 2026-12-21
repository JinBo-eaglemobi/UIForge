package com.uiforge.ui.uistudio.verify

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import com.uiforge.getCurrentTimeMillis
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import uiforge.composeapp.generated.resources.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.assetsheet.NormalizedAssetItem
import com.uiforge.model.ui.UIBlockType
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.VerticalSplitter
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.SmartEdgeSnapper
import com.uiforge.utils.Toast
import com.uiforge.utils.toImageBitmap
import com.uiforge.ui.uistudio.verify.model.MattingStepItem
import com.uiforge.ui.uistudio.verify.model.MattingStepStatus
import com.uiforge.ui.uistudio.verify.component.MattingTaskProgressCard
import org.jetbrains.compose.resources.stringResource

/**
 * 图集切图前交互式可视化预审与微调弹窗
 *
 * 遵循一文件一 Composable 铁律与五阶设计 Tokens。
 */
@Composable
fun AssetSliceVerifyDialog(
    visible: Boolean = true,
    imagePath: String,
    initialItems: List<NormalizedAssetItem>,
    autoRemoveBg: Boolean = true,
    onToggleAutoRemoveBg: ((Boolean) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirmSlice: (List<NormalizedAssetItem>) -> Unit,
    onSaveDraft: ((List<NormalizedAssetItem>) -> Unit)? = null,
    mattingSourceImage: (suspend (ByteArray, (String) -> Unit) -> ByteArray?)? = null,
    targetFolderDisplayName: String = "根目录",
    onSelectTargetFolder: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val spacing = LocalAppSpacing.current
    val coroutineScope = rememberCoroutineScope()

    // 1. 图像字节与 ImageBitmap 加载状态
    var imageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var imageBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var isLoadingImage by remember { mutableStateOf(true) }

    // 1.1 原图前置去背透明状态与底图三元收敛
    var transparentBytes by remember { mutableStateOf<ByteArray?>(null) }
    var transparentBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var isMattingSource by remember { mutableStateOf(false) }
    var mattingElapsedSeconds by remember { mutableStateOf(0f) }
    var mattingProgressRatio by remember { mutableStateOf<Float?>(null) }

    val initialMattingSteps = remember {
        listOf(
            MattingStepItem(stepIndex = 1, title = "读取并解析待处理原图"),
            MattingStepItem(stepIndex = 2, title = "载入 Rembg 深度学习模型 (u2net)"),
            MattingStepItem(stepIndex = 3, title = "雪碧图图元独立解耦去背推理"),
            MattingStepItem(stepIndex = 4, title = "合成与编码保存高品质透明底图")
        )
    }
    val mattingSteps = remember { mutableStateListOf<MattingStepItem>().apply { addAll(initialMattingSteps) } }

    val effectiveBytes = if (autoRemoveBg) (transparentBytes ?: if (isMattingSource) null else imageBytes) else imageBytes
    val effectiveBitmap = if (autoRemoveBg) (transparentBitmap ?: if (isMattingSource) null else imageBitmap) else imageBitmap

    // 2. 可编辑的图元集合与历史快照
    val editableItems = remember(initialItems) {
        mutableStateListOf<EditableSliceItem>().apply {
            addAll(initialItems.map { EditableSliceItem.fromNormalizedItem(it) })
        }
    }
    val snapshotOriginal = remember(initialItems) {
        initialItems.map { EditableSliceItem.fromNormalizedItem(it) }
    }

    // 自动暂存草稿闭包
    fun autoPersistDraft() {
        if (editableItems.isNotEmpty()) {
            onSaveDraft?.invoke(editableItems.map { it.toNormalizedItem() })
        }
    }

    // 安全关闭并持久化草稿
    fun handleDismissWithDraft() {
        autoPersistDraft()
        onDismiss()
    }

    // 3. 选中项与交互模式
    var selectedItemId by remember { mutableStateOf<String?>(null) }
    val currentSelectedItem = editableItems.find { it.id == selectedItemId }
    var toolMode by remember { mutableStateOf(VerifyToolMode.SELECT) }
    var isSnapping by remember { mutableStateOf(false) }

    // 左右边栏动态可调节宽度比例（遵循 column-resizer 规范）
    val density = LocalDensity.current
    var leftPanelWidthRatio by remember { mutableStateOf(0.22f) }
    var rightPanelWidthRatio by remember { mutableStateOf(0.24f) }

    // 撤销与重做历史快照栈（最大深度 50 步）
    val undoStack = remember { mutableStateListOf<List<EditableSliceItem>>() }
    val redoStack = remember { mutableStateListOf<List<EditableSliceItem>>() }

    // 记录操作快照
    fun recordSnapshot() {
        undoStack.add(editableItems.map { it.copy() })
        if (undoStack.size > 50) {
            undoStack.removeAt(0)
        }
        redoStack.clear()
    }

    // 撤销上一步
    fun undo() {
        if (undoStack.isNotEmpty()) {
            redoStack.add(editableItems.map { it.copy() })
            val previous = undoStack.removeAt(undoStack.lastIndex)
            editableItems.clear()
            editableItems.addAll(previous)
            if (selectedItemId != null && editableItems.none { it.id == selectedItemId }) {
                selectedItemId = null
            }
            Toast.show("已撤销上一步操作", ToastType.INFO)
        }
    }

    // 重做恢复下一步
    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(editableItems.map { it.copy() })
            val next = redoStack.removeAt(redoStack.lastIndex)
            editableItems.clear()
            editableItems.addAll(next)
            if (selectedItemId != null && editableItems.none { it.id == selectedItemId }) {
                selectedItemId = null
            }
            Toast.show("已恢复下一步操作", ToastType.INFO)
        }
    }

    // 焦点请求器用于捕获键盘快捷键
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    // 4. 画布视口缩放与平移
    var scale by remember { mutableStateOf(1.0f) }
    var panOffset by remember { mutableStateOf(Offset(32f, 32f)) }
    var canvasViewportSize by remember { mutableStateOf(IntSize.Zero) }

    // 首次进入预览自动执行吸附按钮标记 (生命周期跟随弹窗，每次打开均重置)
    var hasAutoTriggeredSnap by remember { mutableStateOf(false) }

    // 单个图元自适应吸附图片边缘与宽高 (针对选中的特定图元)
    fun snapSingleItem(targetItem: EditableSliceItem) {
        if (isSnapping) return
        val bytes = effectiveBytes ?: return
        val imgW = effectiveBitmap?.width?.toFloat() ?: 1280f
        val imgH = effectiveBitmap?.height?.toFloat() ?: 720f

        coroutineScope.launch(Dispatchers.Default) {
            val taskId = "slice_smart_snap"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "智能边缘吸附",
                detail = "正在吸附图元「${targetItem.name}」...",
                category = BackgroundTaskCategory.ASSET
            )
            recordSnapshot()
            isSnapping = true
            try {
                val result = SmartEdgeSnapper.snapBounds(
                    imageBytes = bytes,
                    logicalBounds = targetItem.bounds,
                    canvasWidth = imgW,
                    canvasHeight = imgH,
                    searchRadius = 64,
                    maxExpansionRatio = 1.85f
                )
                if (result != null) {
                    val idx = editableItems.indexOfFirst { it.id == targetItem.id }
                    if (idx != -1) {
                        editableItems[idx] = targetItem.copy(bounds = result.logicalRect)
                        autoPersistDraft()
                        Toast.show("已自适应贴合图元「${targetItem.name}」边缘与宽高", ToastType.SUCCESS)
                    }
                    BackgroundTaskManager.completeTask(taskId, "已贴合「${targetItem.name}」")
                } else {
                    Toast.show("当前图元轮廓已完全贴合，无需调整", ToastType.INFO)
                    BackgroundTaskManager.completeTask(taskId, "轮廓已贴合，无需调整")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消智能吸附")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask(taskId, e.message ?: "吸附失败")
            } finally {
                isSnapping = false
            }
        }
    }

    // 触发一键智能吸附校准 (顶栏吸附按钮绑定的标准流程，快捷键: Alt+A 或自动调用)
    fun triggerSmartSnap() {
        if (isSnapping || editableItems.isEmpty()) return
        val bytes = effectiveBytes ?: return
        val imgW = effectiveBitmap?.width?.toFloat() ?: 1280f
        val imgH = effectiveBitmap?.height?.toFloat() ?: 720f

        coroutineScope.launch(Dispatchers.Default) {
            val taskId = "slice_smart_snap"
            val total = editableItems.size.coerceAtLeast(1)
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "批量智能边缘吸附",
                detail = "正在校对 $total 个图元边缘 (0/$total)...",
                category = BackgroundTaskCategory.ASSET,
                progress = 0f
            )
            recordSnapshot()
            isSnapping = true
            var snappedCount = 0
            var processedCount = 0

            try {
                val currentSelectedId = selectedItemId
                if (currentSelectedId != null) {
                    val targetIdx = editableItems.indexOfFirst { it.id == currentSelectedId }
                    if (targetIdx >= 0) {
                        val item = editableItems[targetIdx]
                        val result = SmartEdgeSnapper.snapBounds(
                            imageBytes = bytes,
                            logicalBounds = item.bounds,
                            canvasWidth = imgW,
                            canvasHeight = imgH,
                            searchRadius = 64,
                            maxExpansionRatio = 1.85f
                        )
                        if (result != null) {
                            editableItems[targetIdx] = item.copy(bounds = result.logicalRect)
                            snappedCount++
                        }
                        processedCount++
                        BackgroundTaskManager.updateTask(
                            id = taskId,
                            detail = "正在校对图元 ($processedCount/$total): ${item.name}",
                            progress = processedCount.toFloat() / total
                        )
                    }
                }

                editableItems.indices.forEach { idx ->
                    val item = editableItems[idx]
                    if (item.id != currentSelectedId) {
                        val result = SmartEdgeSnapper.snapBounds(
                            imageBytes = bytes,
                            logicalBounds = item.bounds,
                            canvasWidth = imgW,
                            canvasHeight = imgH,
                            maxExpansionRatio = 1.65f
                        )
                        if (result != null) {
                            editableItems[idx] = item.copy(bounds = result.logicalRect)
                            snappedCount++
                        }
                        processedCount++
                        BackgroundTaskManager.updateTask(
                            id = taskId,
                            detail = "正在校对图元 ($processedCount/$total): ${item.name}",
                            progress = processedCount.toFloat() / total
                        )
                    }
                }

                autoPersistDraft()
                if (currentSelectedId != null && snappedCount > 0) {
                    Toast.show("智能吸附完成，已自适应贴合选中图元及关联项 (共 $snappedCount 项)", ToastType.SUCCESS)
                } else if (snappedCount > 0) {
                    Toast.show("边缘微观吸附完成，已智能校对 $snappedCount 个图元", ToastType.SUCCESS)
                } else {
                    Toast.show("所有图元轮廓均已贴合，无需调整", ToastType.INFO)
                }
                BackgroundTaskManager.completeTask(
                    taskId,
                    if (snappedCount > 0) "已智能校对 $snappedCount 个图元" else "所有图元均已贴合"
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消智能吸附")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask(taskId, e.message ?: "智能吸附失败")
            } finally {
                isSnapping = false
            }
        }
    }

    // 重置全部图元及视口坐标至初始状态 (快捷键: Ctrl+R)
    fun triggerResetAll() {
        recordSnapshot()
        editableItems.clear()
        editableItems.addAll(snapshotOriginal.map { it.copy() })
        selectedItemId = null
        scale = 1.0f
        panOffset = Offset(32f, 32f)
        autoPersistDraft()
        Toast.show("已重置回初始解析状态与视口坐标", ToastType.INFO)
    }

    // 异步加载原图与前置整图去背生命周期收敛
    LaunchedEffect(imagePath, autoRemoveBg) {
        if (imagePath.isBlank()) {
            imageBytes = null
            imageBitmap = null
            transparentBytes = null
            transparentBitmap = null
            isLoadingImage = false
            return@LaunchedEffect
        }

        // 1. 读取原始大图
        if (imageBytes == null) {
            isLoadingImage = true
            val bytes = withContext(Dispatchers.Default) {
                try {
                    com.uiforge.utils.readLocalFileBytes(imagePath)
                } catch (_: Exception) {
                    null
                }
            }
            imageBytes = bytes
            imageBitmap = bytes?.toImageBitmap()
            isLoadingImage = false
        }

        val original = imageBytes ?: return@LaunchedEffect

        // 2. 检查自动去背：若开启且尚未生成透明源，进入等待覆层并执行去背
        if (autoRemoveBg && mattingSourceImage != null && transparentBytes == null && !isMattingSource) {
            isMattingSource = true
            mattingSteps.clear()
            mattingSteps.addAll(initialMattingSteps)
            mattingSteps[0] = mattingSteps[0].copy(status = MattingStepStatus.RUNNING)
            mattingElapsedSeconds = 0f
            mattingProgressRatio = null
            val mattingTaskId = "slice_source_matting"
            BackgroundTaskManager.startTask(
                id = mattingTaskId,
                title = "整图 AI 去背",
                detail = "正在准备原图数据...",
                category = BackgroundTaskCategory.ASSET,
                progress = null
            )

            val startTotalTime = getCurrentTimeMillis()
            var curStepIndex = 1
            var curStepStartTime = startTotalTime

            val timerJob = coroutineScope.launch {
                while (isMattingSource) {
                    delay(100L)
                    val now = getCurrentTimeMillis()
                    mattingElapsedSeconds = (now - startTotalTime) / 1000f
                    val stepIdx = curStepIndex - 1
                    if (stepIdx in mattingSteps.indices && mattingSteps[stepIdx].status == MattingStepStatus.RUNNING) {
                        val stepDuration = (now - curStepStartTime) / 1000f
                        mattingSteps[stepIdx] = mattingSteps[stepIdx].copy(durationSeconds = stepDuration)
                    }
                }
            }

            fun advanceStep(targetIndex: Int, newStepDetail: String = "") {
                if (targetIndex <= curStepIndex) return
                val now = getCurrentTimeMillis()
                val prevIdx = curStepIndex - 1
                if (prevIdx in mattingSteps.indices) {
                    val prevDuration = (now - curStepStartTime) / 1000f
                    mattingSteps[prevIdx] = mattingSteps[prevIdx].copy(
                        status = MattingStepStatus.COMPLETED,
                        durationSeconds = prevDuration
                    )
                }
                curStepIndex = targetIndex
                curStepStartTime = now
                val newIdx = targetIndex - 1
                if (newIdx in mattingSteps.indices) {
                    mattingSteps[newIdx] = mattingSteps[newIdx].copy(
                        status = MattingStepStatus.RUNNING,
                        detail = newStepDetail
                    )
                }
            }

            val result = try {
                withContext(Dispatchers.Default) {
                    mattingSourceImage(original) { log ->
                        val clean = log.removePrefix("[LocalRembg]").removePrefix("[BatchRembg]").trim()
                        if (clean.isNotBlank()) {
                            when {
                                clean.contains("正在读取", ignoreCase = true) || clean.contains("原图分辨率", ignoreCase = true) -> {
                                    mattingSteps[0] = mattingSteps[0].copy(detail = clean)
                                    BackgroundTaskManager.updateTask(mattingTaskId, detail = clean)
                                }
                                clean.contains("正在加载 Rembg", ignoreCase = true) || clean.contains("深度学习模型", ignoreCase = true) -> {
                                    advanceStep(2, clean)
                                    BackgroundTaskManager.updateTask(mattingTaskId, detail = clean)
                                }
                                clean.contains("识别到雪碧图模式", ignoreCase = true) || clean.contains("正在高精度去背推理", ignoreCase = true) || clean.contains("单主体", ignoreCase = true) -> {
                                    advanceStep(3, clean)
                                    val match = Regex("""\[(\d+)/(\d+)\]""").find(clean)
                                    if (match != null) {
                                        val cur = match.groupValues[1].toFloatOrNull()
                                        val total = match.groupValues[2].toFloatOrNull()
                                        if (cur != null && total != null && total > 0f) {
                                            val ratio = (cur / total).coerceIn(0f, 1f)
                                            mattingProgressRatio = ratio
                                            mattingSteps[2] = mattingSteps[2].copy(
                                                detail = clean,
                                                progressRatio = ratio
                                            )
                                            BackgroundTaskManager.updateTask(
                                                id = mattingTaskId,
                                                detail = clean,
                                                progress = ratio
                                            )
                                        } else {
                                            BackgroundTaskManager.updateTask(mattingTaskId, detail = clean)
                                        }
                                    } else {
                                        BackgroundTaskManager.updateTask(mattingTaskId, detail = clean)
                                    }
                                }
                                clean.contains("正在编码保存", ignoreCase = true) || clean.contains("原图去背完成", ignoreCase = true) || clean.contains("Success", ignoreCase = true) -> {
                                    advanceStep(4, clean)
                                    BackgroundTaskManager.updateTask(mattingTaskId, detail = clean, progress = 0.98f)
                                }
                            }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                timerJob.cancel()
                isMattingSource = false
                BackgroundTaskManager.cancelTask(mattingTaskId, "已取消整图去背")
                throw e
            }

            val finalNow = getCurrentTimeMillis()
            if (curStepIndex == 4 && mattingSteps.size >= 4) {
                val step4Duration = (finalNow - curStepStartTime) / 1000f
                mattingSteps[3] = mattingSteps[3].copy(
                    status = MattingStepStatus.COMPLETED,
                    durationSeconds = step4Duration
                )
            }
            timerJob.cancel()
            if (result != null) {
                transparentBytes = result
                transparentBitmap = result.toImageBitmap()
                BackgroundTaskManager.completeTask(mattingTaskId, "原图整体去背完成")
            } else {
                // 去背失败兜底：使用原始图，防止卡死
                transparentBytes = original
                transparentBitmap = imageBitmap
                BackgroundTaskManager.failTask(mattingTaskId, "原图去背失败，已回退原图")
            }
            isMattingSource = false
        }
    }

    // 当底图准备就绪（无论透明底图还是原图），且不在加载和去背状态时，触发首次吸附
    LaunchedEffect(effectiveBytes, isLoadingImage, isMattingSource) {
        if (effectiveBytes != null && !isLoadingImage && !isMattingSource && editableItems.isNotEmpty() && !hasAutoTriggeredSnap) {
            hasAutoTriggeredSnap = true
            triggerSmartSnap()
        }
    }

    Dialog(
        onDismissRequest = { handleDismissWithDraft() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(spacing.medium),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            val isCtrlOrCmd = event.isCtrlPressed || event.isMetaPressed
                            val isShift = event.isShiftPressed
                            if (isCtrlOrCmd && event.key == Key.Z) {
                                if (isShift) {
                                    redo()
                                } else {
                                    undo()
                                }
                                true
                            } else if (isCtrlOrCmd && event.key == Key.Y) {
                                redo()
                                true
                            } else if (isCtrlOrCmd && isShift && (event.key == Key.A || event.utf16CodePoint == 'a'.code || event.utf16CodePoint == 'A'.code)) {
                                triggerSmartSnap()
                                true
                            } else if (isCtrlOrCmd && (event.key == Key.R || event.utf16CodePoint == 'r'.code || event.utf16CodePoint == 'R'.code)) {
                                triggerResetAll()
                                true
                            } else if (event.key == Key.Delete || event.key == Key.Backspace) {
                                selectedItemId?.let { id ->
                                    recordSnapshot()
                                    editableItems.removeAll { it.id == id }
                                    selectedItemId = null
                                    autoPersistDraft()
                                    Toast.show("已删除图元", ToastType.INFO)
                                }
                                true
                            } else false
                        } else false
                    },
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 顶部操作栏
                    AssetSliceVerifyTopBar(
                        imageName = imagePath.substringAfterLast('\\').substringAfterLast('/'),
                        totalCount = editableItems.size,
                        selectedItem = currentSelectedItem,
                        zoomScale = scale,
                        toolMode = toolMode,
                        isSnapping = isSnapping,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        onToolModeChange = { toolMode = it },
                        onResetZoom = {
                            scale = 1.0f
                            panOffset = Offset(32f, 32f)
                        },
                        onUndo = { undo() },
                        onRedo = { redo() },
                        onSmartSnap = { triggerSmartSnap() },
                        onDeleteSelected = {
                            selectedItemId?.let { id ->
                                recordSnapshot()
                                editableItems.removeAll { it.id == id }
                                selectedItemId = null
                                autoPersistDraft()
                            }
                        },
                        onResetAll = { triggerResetAll() },
                        onClose = { handleDismissWithDraft() },
                        onConfirm = {
                            onConfirmSlice(editableItems.map { it.toNormalizedItem() })
                        },
                        targetFolderDisplayName = targetFolderDisplayName,
                        onSelectTargetFolder = onSelectTargetFolder
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // 三栏工作台主体：左侧元件清单 | 中间交互画布 | 右侧固定属性面板
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val leftPanelWidth = (this.maxWidth * leftPanelWidthRatio).coerceIn(160.dp, 500.dp)
                        val rightPanelWidth = (this.maxWidth * rightPanelWidthRatio).coerceIn(180.dp, 560.dp)

                        Row(modifier = Modifier.fillMaxSize()) {
                            // 1. 左侧元件清单面板 (动态宽度，支持拖拽调整)
                            AssetSliceListPanel(
                                items = editableItems,
                                selectedItemId = selectedItemId,
                                modifier = Modifier.width(leftPanelWidth),
                                onSelectItem = { id ->
                                    selectedItemId = id
                                    if (id != null) {
                                        val target = editableItems.find { it.id == id }
                                        if (target != null) {
                                            val b = target.bounds
                                            val centerX = (b.left + b.right) / 2f
                                            val centerY = (b.top + b.bottom) / 2f
                                            val vpW = if (canvasViewportSize.width > 0) canvasViewportSize.width.toFloat() else 800f
                                            val vpH = if (canvasViewportSize.height > 0) canvasViewportSize.height.toFloat() else 600f
                                            panOffset = Offset(
                                                x = vpW / 2f - centerX * scale,
                                                y = vpH / 2f - centerY * scale
                                            )
                                        }
                                    }
                                },
                                onDeleteItem = { id ->
                                    recordSnapshot()
                                    editableItems.removeAll { it.id == id }
                                    if (selectedItemId == id) selectedItemId = null
                                    autoPersistDraft()
                                }
                            )

                            // 左侧拖拽调宽手柄
                            VerticalSplitter(onDrag = { delta ->
                                val deltaDp = with(density) { delta.toDp() }
                                val newWidth = (leftPanelWidth + deltaDp).coerceIn(160.dp, 500.dp)
                                if (this@BoxWithConstraints.maxWidth > 0.dp) {
                                    leftPanelWidthRatio = (newWidth / this@BoxWithConstraints.maxWidth).coerceIn(0.12f, 0.42f)
                                }
                            })

                            // 2. 中间交互画布区域 (自适应撑满剩余宽度，强制 clipToBounds 防止溢出遮盖侧栏)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clipToBounds()
                                    .onSizeChanged { canvasViewportSize = it }
                            ) {
                                if (isLoadingImage) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                } else {
                                    AssetSliceCanvas(
                                        imageBitmap = effectiveBitmap,
                                        items = editableItems,
                                        selectedItemId = selectedItemId,
                                        toolMode = toolMode,
                                        scale = scale,
                                        panOffset = panOffset,
                                        onScaleChange = { scale = it },
                                        onPanChange = { panOffset = it },
                                        onSelectItem = { selectedItemId = it },
                                        onUpdateItemBounds = { id, newRect ->
                                            val idx = editableItems.indexOfFirst { it.id == id }
                                            if (idx != -1) {
                                                editableItems[idx] = editableItems[idx].copy(bounds = newRect)
                                            }
                                        },
                                        onBeforeTransform = { recordSnapshot() },
                                        onAddNewItem = { newRect ->
                                            recordSnapshot()
                                            val newId = "asset_${editableItems.size + 1}"
                                            val newItem = EditableSliceItem(
                                                id = newId,
                                                name = "新图元 ${editableItems.size + 1}",
                                                category = "自定义",
                                                blockType = UIBlockType.IMAGE,
                                                bounds = newRect
                                            )
                                            editableItems.add(newItem)
                                            selectedItemId = newId
                                            autoPersistDraft()
                                            Toast.show("已补录新图元: ${newItem.name} (可继续画框)", ToastType.SUCCESS)
                                        }
                                    )
                                }

                                if (isMattingSource) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.65f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        MattingTaskProgressCard(
                                            steps = mattingSteps,
                                            totalElapsedSeconds = mattingElapsedSeconds,
                                            overallProgressRatio = mattingProgressRatio
                                        )
                                    }
                                }
                            }

                            // 右侧拖拽调宽手柄
                            VerticalSplitter(onDrag = { delta ->
                                val deltaDp = with(density) { delta.toDp() }
                                val newWidth = (rightPanelWidth - deltaDp).coerceIn(180.dp, 560.dp)
                                if (this@BoxWithConstraints.maxWidth > 0.dp) {
                                    rightPanelWidthRatio = (newWidth / this@BoxWithConstraints.maxWidth).coerceIn(0.12f, 0.42f)
                                }
                            })

                            // 3. 右侧固定属性面板 (Inspector, 动态宽度，支持拖拽调整)
                            val currentSelectedItem = editableItems.find { it.id == selectedItemId }
                            AssetSlicePropertyPanel(
                                selectedItem = currentSelectedItem,
                                modifier = Modifier.width(rightPanelWidth),
                                onDeselect = { selectedItemId = null },
                                onSnapItem = { snapSingleItem(it) },
                                onUpdateItem = { updated ->
                                    recordSnapshot()
                                    val idx = editableItems.indexOfFirst { it.id == updated.id }
                                    if (idx != -1) {
                                        editableItems[idx] = updated
                                        autoPersistDraft()
                                    }
                                },
                                onDeleteItem = { id ->
                                    recordSnapshot()
                                    editableItems.removeAll { it.id == id }
                                    if (selectedItemId == id) selectedItemId = null
                                    autoPersistDraft()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
