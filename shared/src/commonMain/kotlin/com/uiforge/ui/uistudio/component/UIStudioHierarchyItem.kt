package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.ui.DropPosition
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.ui.component.*
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.dialog.ReplaceBlockDialog

/**
 * UI Studio 单个组件/图层树节点行项组件 (Hierarchy Item)。
 *
 * 遵循一文件一 Composable 铁律。
 * 支持树形缩进、选中高亮、可见性眼睛切换、锁定切换、拖拽手柄以及解耦的专业右键/更多菜单操作。
 *
 * @param block 当前图层组件
 * @param depth 嵌套缩进深度 (0 为根级)
 * @param isAncestorHidden 祖先节点是否处于隐藏变暗状态
 * @param viewModel UI Studio 核心 ViewModel
 * @param templateRepo 模板工程仓储
 * @param parentBlock 直接父级组件 (用于嵌套判定与移出操作)
 * @param draggedBlockId 正在被拖拽的图层 ID
 * @param hoveredBlockId 拖拽悬浮命中的目标图层 ID
 * @param dropPosition 拖拽插入相对位置 (BEFORE / AFTER / INSIDE)
 * @param onPositioned 位置坐标回调
 * @param assetPathResolver 哈希→素材相对路径解析器（素材库唯一账本）
 * @param modifier 外部修饰符
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun UIStudioHierarchyItem(
    block: UIStudioBlock,
    depth: Int,
    isAncestorHidden: Boolean,
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository,
    parentBlock: UIStudioBlock? = null,
    draggedBlockId: String? = null,
    hoveredBlockId: String? = null,
    dropPosition: DropPosition = DropPosition.INSIDE,
    onPositioned: (String, Rect) -> Unit = { _, _ -> },
    onStartDrag: (String, Offset) -> Unit = { _, _ -> },
    onDrag: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
    assetPathResolver: (String?) -> String? = { null },
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    val state = viewModel.state
    val isSelected = state.selectedBlockId == block.id
    var showContextMenu by remember { mutableStateOf(false) }
    var showReplaceDialog by remember { mutableStateOf(false) }
    var menuAnchorOffset by remember { mutableStateOf(Offset.Zero) }
    var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var moreBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val hasChildren = block.children.isNotEmpty()
    val isEffectiveHidden = isAncestorHidden || !block.isVisible
    val isDragged = draggedBlockId == block.id
    val isHovered = hoveredBlockId == block.id

    var rowCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val contentAlpha = when {
        isDragged -> 0.3f
        isEffectiveHidden -> 0.4f
        else -> 1.0f
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().onGloballyPositioned { containerCoords = it }) {
            val itemBorder = when {
                isHovered && dropPosition == DropPosition.INSIDE -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.selectedBorder)
                isSelected -> BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder)
                else -> null
            }

            Surface(
                color = when {
                    isHovered && dropPosition == DropPosition.INSIDE -> MaterialTheme.colorScheme.selectedBackground.copy(alpha = 0.5f)
                    isSelected -> MaterialTheme.colorScheme.selectedBackground
                    else -> Color.Transparent
                },
                shape = RoundedCornerShape(6.dp),
                border = itemBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 1.dp)
                    .onGloballyPositioned { coordinates ->
                        rowCoordinates = coordinates
                        onPositioned(block.id, coordinates.boundsInWindow())
                    }
                    // 1. 鼠标右键菜单 (PointerEventPass.Initial 优先快速捕获)
                    .pointerInput(block.id) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                    val localPos = event.changes.firstOrNull()?.position ?: Offset.Zero
                                    val boxC = containerCoords
                                    val rowC = rowCoordinates
                                    menuAnchorOffset = if (boxC != null && boxC.isAttached && rowC != null && rowC.isAttached) {
                                        boxC.localPositionOf(rowC, localPos)
                                    } else {
                                        localPos
                                    }
                                    showContextMenu = true
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
                    // 2. 整行整块即刻拖拽与单击/双击融合手势 (无需对准细小手柄或长按，任意位置按下移动 >6px 即拖动)
                    .pointerInput(block.id, hasChildren, block.type, block.targetPageId) {
                        var lastClickTime = 0L
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!down.pressed) return@awaitEachGesture
                            if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture

                            var isDragging = false
                            var totalDistance = 0f

                            drag(down.id) { change ->
                                val dragAmount = change.positionChange()
                                totalDistance += dragAmount.getDistance()
                                if (!isDragging && totalDistance > 6f) {
                                    isDragging = true
                                    val windowPos = rowCoordinates?.localToWindow(change.position) ?: change.position
                                    onStartDrag(block.id, windowPos)
                                }
                                if (isDragging) {
                                    change.consume()
                                    val windowPos = rowCoordinates?.localToWindow(change.position) ?: change.position
                                    onDrag(windowPos)
                                }
                            }

                            if (isDragging) {
                                onDragEnd()
                            } else if (totalDistance <= 6f) {
                                val currentTime = getCurrentTimeMillis()
                                if (currentTime - lastClickTime < 300L) {
                                    handleUIBlockDoubleClick(block, viewModel, viewModel.state)
                                    lastClickTime = 0L
                                } else {
                                    lastClickTime = currentTime
                                    viewModel.canvasEditor.selectBlock(block.id)
                                }
                            }
                        }
                    }
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // BEFORE 拖拽插入提示指示线
                    if (isHovered && dropPosition == DropPosition.BEFORE) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(MaterialTheme.colorScheme.selectedBorder)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (depth * 14 + 4).dp, end = 4.dp, top = 3.dp, bottom = 3.dp)
                            .clickable {
                                viewModel.canvasEditor.selectBlock(block.id)
                            }
                            .semantics {
                                onClick {
                                    viewModel.canvasEditor.selectBlock(block.id)
                                    true
                                }
                            }
                    ) {
                        // 统一显示组件类型图标，确保 IMAGE 与 LOADER 等类型在图层树中一目了然
                        Icon(
                            imageVector = block.type.getIcon(),
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                            modifier = Modifier.size(16.dp)
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        // 组件名称
                        Text(
                            text = block.id,
                            style = dynamicBodyStyle.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        // 锁定开关
                        IconButton(
                            onClick = { viewModel.canvasEditor.toggleBlockLock(block.id, templateRepo) },
                            modifier = Modifier
                                .size(20.dp)
                                .tip(if (block.isLocked) "解除锁定" else "锁定组件 (禁止画布移动)")
                        ) {
                            Icon(
                                imageVector = if (block.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "锁定",
                                tint = if (block.isLocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(13.dp)
                            )
                        }

                        // 眼睛可见性开关
                        IconButton(
                            onClick = { viewModel.canvasEditor.toggleBlockVisibility(block.id, templateRepo) },
                            modifier = Modifier
                                .size(20.dp)
                                .tip(if (block.isVisible) "隐藏组件" else "显示组件")
                        ) {
                            Icon(
                                imageVector = if (block.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "可见性",
                                tint = if (block.isVisible) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f) else MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp)
                            )
                        }

                        // 更多操作按钮 (解耦移动端手势冲突)
                        IconButton(
                            onClick = {
                                val boxC = containerCoords
                                val btnC = moreBtnCoords
                                menuAnchorOffset = if (boxC != null && boxC.isAttached && btnC != null && btnC.isAttached) {
                                    boxC.localPositionOf(btnC, Offset(0f, btnC.size.height.toFloat()))
                                } else {
                                    Offset.Zero
                                }
                                showContextMenu = true
                            },
                            modifier = Modifier
                                .size(20.dp)
                                .onGloballyPositioned { moreBtnCoords = it }
                                .tip("更多操作")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "更多",
                                tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    // AFTER 拖拽插入提示指示线
                    if (isHovered && dropPosition == DropPosition.AFTER) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(MaterialTheme.colorScheme.selectedBorder)
                        )
                    }
                }
            }

            // 右键 / 更多操作上下文菜单 (纯中文)
            CursorMenuAnchor(anchorOffset = menuAnchorOffset) {
                AppMenu(
                    expanded = showContextMenu,
                    onDismissRequest = {
                        showContextMenu = false
                    },
                    tier = AppMenuTier.COMPACT,
                    offset = DpOffset(0.dp, 0.dp)
                ) {
                    UIBlockContextMenuContent(
                        block = block,
                        viewModel = viewModel,
                        templateRepo = templateRepo,
                        onOpenReplaceDialog = { showReplaceDialog = true },
                        onDismiss = { showContextMenu = false }
                    )
                }
            }
        }
    }

    if (showReplaceDialog) {
        ReplaceBlockDialog(
            block = block,
            pages = state.project?.studioPages.orEmpty(),
            currentViewId = state.currentViewId,
            assets = state.assetLibrary.items,
            onSelectPage = { targetPage ->
                viewModel.canvasEditor.replaceBlockWithPage(block.id, targetPage.id, templateRepo)
                showReplaceDialog = false
            },
            onSelectAsset = { asset ->
                viewModel.canvasEditor.replaceBlockWithAsset(block.id, asset.hash, templateRepo)
                showReplaceDialog = false
            },
            onSelectBuiltInType = { targetType ->
                viewModel.canvasEditor.replaceBlockWithBuiltInType(block.id, targetType, templateRepo)
                showReplaceDialog = false
            },
            onDismiss = { showReplaceDialog = false }
        )
    }
}
