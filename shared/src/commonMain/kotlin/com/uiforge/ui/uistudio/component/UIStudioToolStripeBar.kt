package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.uiforge.manager.NotificationManager
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.ToolWindowDragState
import com.uiforge.ui.uistudio.ToolWindowDropTarget
import com.uiforge.ui.uistudio.ToolWindowSide
import com.uiforge.ui.uistudio.ToolWindowSlot
import com.uiforge.ui.uistudio.UIStudioToolWindow
import com.uiforge.ui.uistudio.icon
import com.uiforge.ui.uistudio.titleRes
import kotlin.coroutines.cancellation.CancellationException
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.ui_studio_tool_drag_hint

/**
 * IDEA 风格的 UI Studio 侧边工具条组件（左栏 / 右栏通用）。
 *
 * - 内部划分 TOP 与 BOTTOM 两个独立停靠区，中间由弹性空白分隔。
 * - 支持单击快速切换工具面板展开/折叠，以及按下移动超过阈值后立即拖起并跨栏/跨区重排。
 * - 实时采集分区及按钮在 Root 坐标系下的包围盒，向父容器注册 N + 1 个插入落点。
 */
@Composable
fun UIStudioToolStripeBar(
    side: ToolWindowSide,
    topIcons: List<UIStudioToolWindow>,
    bottomIcons: List<UIStudioToolWindow>,
    activeTop: UIStudioToolWindow?,
    activeBottom: UIStudioToolWindow?,
    activeTools: Set<UIStudioToolWindow> = emptySet(),
    dragEnabled: Boolean = true,
    dragState: ToolWindowDragState?,
    onToggleTool: (UIStudioToolWindow) -> Unit,
    onStartDrag: (UIStudioToolWindow, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onEndDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    onRegisterDropTargets: (side: ToolWindowSide, slot: ToolWindowSlot, targets: List<ToolWindowDropTarget>) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val density = LocalDensity.current
    val dragThresholdPx = with(density) { 4.dp.toPx() }
    val currentOnToggleTool by rememberUpdatedState(onToggleTool)
    val currentOnStartDrag by rememberUpdatedState(onStartDrag)
    val currentOnDragMove by rememberUpdatedState(onDragMove)
    val currentOnEndDrag by rememberUpdatedState(onEndDrag)
    val currentOnCancelDrag by rememberUpdatedState(onCancelDrag)
    val currentOnRegisterDropTargets by rememberUpdatedState(onRegisterDropTargets)

    val dragHintText = stringResource(Res.string.ui_studio_tool_drag_hint)
    val unreadNotificationsCount by NotificationManager.unreadCount.collectAsState()

    Row(
        modifier = modifier
            .fillMaxHeight()
            .width(spacing.toolStripeWidth)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        if (side == ToolWindowSide.RIGHT) {
            VerticalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(vertical = spacing.small),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val slots = listOf(
                Triple(ToolWindowSlot.TOP, topIcons, activeTop),
                Triple(ToolWindowSlot.BOTTOM, bottomIcons, activeBottom)
            )

            slots.forEachIndexed { slotIdx, (slot, icons, activeTool) ->
                if (slotIdx > 0) {
                    Spacer(modifier = Modifier.weight(1f))
                }

                var slotBounds by remember(side, slot) { mutableStateOf<Rect?>(null) }
                val itemBoundsMap = remember(side, slot) { mutableStateMapOf<UIStudioToolWindow, Rect>() }
                var lastRegisteredTargets by remember(side, slot) {
                    mutableStateOf<List<ToolWindowDropTarget>>(emptyList())
                }

                fun publishTargets() {
                    val containerBounds = slotBounds
                    val newTargets = if (icons.isEmpty()) {
                        if (containerBounds != null && !containerBounds.isEmpty) {
                            listOf(
                                ToolWindowDropTarget(
                                    side = side,
                                    slot = slot,
                                    insertIndex = 0,
                                    boundsInRoot = containerBounds
                                )
                            )
                        } else {
                            emptyList()
                        }
                    } else {
                        val rects = icons.mapNotNull { itemBoundsMap[it] }
                        if (rects.size == icons.size) {
                            val leftEdge = containerBounds?.left ?: rects.minOf { it.left }
                            val rightEdge = containerBounds?.right ?: rects.maxOf { it.right }
                            buildList(icons.size + 1) {
                                add(
                                    ToolWindowDropTarget(
                                        side = side,
                                        slot = slot,
                                        insertIndex = 0,
                                        boundsInRoot = Rect(
                                            left = leftEdge,
                                            top = rects.first().top,
                                            right = rightEdge,
                                            bottom = rects.first().center.y
                                        )
                                    )
                                )
                                for (i in 1 until rects.size) {
                                    add(
                                        ToolWindowDropTarget(
                                            side = side,
                                            slot = slot,
                                            insertIndex = i,
                                            boundsInRoot = Rect(
                                                left = leftEdge,
                                                top = rects[i - 1].center.y,
                                                right = rightEdge,
                                                bottom = rects[i].center.y
                                            )
                                        )
                                    )
                                }
                                add(
                                    ToolWindowDropTarget(
                                        side = side,
                                        slot = slot,
                                        insertIndex = rects.size,
                                        boundsInRoot = Rect(
                                            left = leftEdge,
                                            top = rects.last().center.y,
                                            right = rightEdge,
                                            bottom = rects.last().bottom
                                        )
                                    )
                                )
                            }
                        } else {
                            emptyList()
                        }
                    }

                    if (newTargets != lastRegisteredTargets) {
                        lastRegisteredTargets = newTargets
                        currentOnRegisterDropTargets(side, slot, newTargets)
                    }
                }

                LaunchedEffect(icons, dragState != null) {
                    val iconSet = icons.toSet()
                    val staleKeys = itemBoundsMap.keys.filter { it !in iconSet }
                    staleKeys.forEach { itemBoundsMap.remove(it) }
                    publishTargets()
                }

                DisposableEffect(side, slot) {
                    onDispose {
                        currentOnRegisterDropTargets(side, slot, emptyList())
                    }
                }

                val activeDropTarget = dragState?.activeDropTarget?.takeIf {
                    it.side == side && it.slot == slot
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            slotBounds = coords.boundsInRoot()
                            publishTargets()
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    if (icons.isEmpty()) {
                        if (dragState != null) {
                            val isEmptyTargeted = activeDropTarget?.insertIndex == 0
                            val slotShape = RoundedCornerShape(spacing.toolStripeButtonRadius)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.extraSmall)
                                    .height(spacing.toolStripeButtonSize)
                                    .clip(slotShape)
                                    .then(
                                        if (isEmptyTargeted) {
                                            Modifier
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                                .border(
                                                    width = 1.5.dp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    shape = slotShape
                                                )
                                        } else {
                                            Modifier.border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                                shape = slotShape
                                            )
                                        }
                                    )
                            )
                        }
                    } else {
                        icons.forEachIndexed { index, tool ->
                            key(tool) {
                                val isActive = if (activeTools.isNotEmpty()) {
                                    tool in activeTools
                                } else {
                                    tool == activeTool
                                }
                                val isDraggingThis = dragState?.draggingTool == tool
                                val interactionSource = remember { MutableInteractionSource() }
                                val isHovered by interactionSource.collectIsHoveredAsState()
                                val toolTitle = stringResource(tool.titleRes)
                                var itemRect by remember { mutableStateOf(Rect.Zero) }
                                var buttonCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

                                val containerColor = when {
                                    isActive -> MaterialTheme.colorScheme.secondaryContainer
                                    isHovered -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    else -> Color.Transparent
                                }
                                val iconTint = if (isActive) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }

                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(spacing.toolStripeButtonSize)
                                            .alpha(if (isDraggingThis) 0.35f else 1f)
                                            .clip(RoundedCornerShape(spacing.toolStripeButtonRadius))
                                            .background(containerColor)
                                            .hoverable(interactionSource)
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .semantics {
                                                role = Role.Button
                                                contentDescription = toolTitle
                                                onClick(label = toolTitle) {
                                                    currentOnToggleTool(tool)
                                                    true
                                                }
                                            }
                                            .tip("$toolTitle ($dragHintText)")
                                            .onGloballyPositioned { coords ->
                                                buttonCoords = coords
                                                val rect = coords.boundsInRoot()
                                                itemRect = rect
                                                itemBoundsMap[tool] = rect
                                                publishTargets()
                                            }
                                            .pointerInput(tool) {
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(requireUnconsumed = false)
                                                    if (currentEvent.buttons.isSecondaryPressed) {
                                                        return@awaitEachGesture
                                                    }
                                                    val downPos = down.position
                                                    var isDragging = false

                                                    fun toRootPos(localPos: Offset): Offset {
                                                        val coords = buttonCoords
                                                        return if (coords != null && coords.isAttached) {
                                                            coords.localToRoot(localPos)
                                                        } else {
                                                            itemRect.topLeft + localPos
                                                        }
                                                    }

                                                    try {
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                            if (change == null) {
                                                                if (isDragging) {
                                                                    currentOnCancelDrag()
                                                                }
                                                                break
                                                            }

                                                            if (change.changedToUpIgnoreConsumed()) {
                                                                change.consume()
                                                                if (isDragging) {
                                                                    currentOnEndDrag()
                                                                } else {
                                                                    currentOnToggleTool(tool)
                                                                }
                                                                break
                                                            }

                                                            if (!change.pressed) {
                                                                if (isDragging) {
                                                                    currentOnCancelDrag()
                                                                }
                                                                break
                                                            }

                                                            val currentPos = change.position
                                                            if (!isDragging) {
                                                                if (dragEnabled && (currentPos - downPos).getDistance() > dragThresholdPx) {
                                                                    isDragging = true
                                                                    change.consume()
                                                                    currentOnStartDrag(tool, toRootPos(currentPos))
                                                                }
                                                            } else {
                                                                change.consume()
                                                                currentOnDragMove(toRootPos(currentPos))
                                                            }
                                                        }
                                                    } catch (e: CancellationException) {
                                                        if (isDragging) {
                                                            currentOnCancelDrag()
                                                        }
                                                        throw e
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = tool.icon,
                                            contentDescription = stringResource(tool.titleRes),
                                            tint = iconTint,
                                            modifier = Modifier.size(spacing.toolStripeIconSize)
                                        )
                                        if (tool == UIStudioToolWindow.NOTIFICATIONS && unreadNotificationsCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = (-3).dp, y = 3.dp)
                                                    .size(if (unreadNotificationsCount > 9) 14.dp else 12.dp)
                                                    .background(
                                                        color = MaterialTheme.colorScheme.error,
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = if (unreadNotificationsCount > 99) "99" else unreadNotificationsCount.toString(),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = androidx.compose.ui.unit.TextUnit(
                                                            8f,
                                                            androidx.compose.ui.unit.TextUnitType.Sp
                                                        ),
                                                        lineHeight = androidx.compose.ui.unit.TextUnit(
                                                            8f,
                                                            androidx.compose.ui.unit.TextUnitType.Sp
                                                        )
                                                    ),
                                                    color = MaterialTheme.colorScheme.onError,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }

                                    if (activeDropTarget?.insertIndex == index) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .offset(y = -(spacing.extraSmall / 2) - 1.dp)
                                                .fillMaxWidth(0.75f)
                                                .height(2.dp)
                                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                        )
                                    }

                                    if (index == icons.lastIndex && activeDropTarget?.insertIndex == icons.size) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .offset(y = (spacing.extraSmall / 2) + 1.dp)
                                                .fillMaxWidth(0.75f)
                                                .height(2.dp)
                                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (side == ToolWindowSide.LEFT) {
            VerticalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
        }
    }
}
