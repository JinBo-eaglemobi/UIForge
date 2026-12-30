package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.uiforge.extend.contextMenuClickableAt
import com.uiforge.model.export.EmbeddedPreviewPresentation
import com.uiforge.ui.component.AppDropdownMenu
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuSectionHeader
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.CursorMenuAnchor
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.warning
import com.uiforge.ui.uistudio.UIStudioViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_tab_close
import uiforge.composeapp.generated.resources.uistudio_tab_close_all
import uiforge.composeapp.generated.resources.uistudio_tab_close_cd
import uiforge.composeapp.generated.resources.uistudio_tab_close_others
import uiforge.composeapp.generated.resources.uistudio_tab_deleted_badge
import uiforge.composeapp.generated.resources.uistudio_tab_deleted_tip
import uiforge.composeapp.generated.resources.uistudio_tab_overflow_cd
import uiforge.composeapp.generated.resources.uistudio_tab_overflow_empty
import uiforge.composeapp.generated.resources.uistudio_tab_overflow_hidden_section
import uiforge.composeapp.generated.resources.uistudio_tab_overflow_tip
import uiforge.composeapp.generated.resources.uistudio_tab_overflow_visible_section
import uiforge.composeapp.generated.resources.uistudio_tab_unsaved_tip

/**
 * UI Studio 中间视图工作区顶部多页面标签栏组件 (Page Tab Bar)。
 *
 * 遵循一文件一 Composable 铁律。
 * 支持隐藏式水平滚轮滚动、边缘渐变可滚动提示、溢出下拉分页导航、光标跟随右键菜单以及快捷关闭。
 *
 * @param viewModel UI Studio 核心 ViewModel
 * @param modifier 外部修饰符
 */
@Composable
fun UIStudioPageTabBar(
    viewModel: UIStudioViewModel,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val dynamicTabStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    val state = viewModel.state
    val allPages = state.project?.studioPages ?: emptyList()
    val openIds = state.openViewIds
    val currentActiveId = state.currentViewId
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    val hasEmbeddedPreviewTab = state.embeddedPreviewUrl != null &&
        state.embeddedPreviewPresentation == EmbeddedPreviewPresentation.PAGE
    val isPreviewTabActive = hasEmbeddedPreviewTab && state.isEmbeddedPreviewTabActive

    var viewportWidthPx by remember { mutableStateOf(0f) }
    val tabBoundsMap = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    var showOverflowMenu by remember { mutableStateOf(false) }

    // 清理已关闭标签页的残留测量边界
    LaunchedEffect(openIds) {
        val openSet = openIds.toSet()
        tabBoundsMap.keys.toList().forEach { key ->
            if (key !in openSet) {
                tabBoundsMap.remove(key)
            }
        }
    }

    val hasOverflow by remember {
        derivedStateOf { scrollState.maxValue > 0 }
    }

    LaunchedEffect(hasOverflow) {
        if (!hasOverflow) {
            showOverflowMenu = false
        }
    }

    val hiddenViewIds by remember(openIds) {
        derivedStateOf {
            if (!hasOverflow || viewportWidthPx <= 0f) {
                emptyList()
            } else {
                val scrollOffset = scrollState.value.toFloat()
                openIds.filter { id ->
                    val bounds = tabBoundsMap[id] ?: return@filter false
                    bounds.first < scrollOffset - 2f || bounds.second > scrollOffset + viewportWidthPx + 2f
                }
            }
        }
    }

    val visibleViewIds by remember(openIds) {
        derivedStateOf {
            if (!hasOverflow) {
                openIds
            } else {
                val hiddenSet = hiddenViewIds.toSet()
                openIds.filter { it !in hiddenSet }
            }
        }
    }

    // 激活标签变化（来自 ViewsPanel、新建或溢出菜单）时自动平滑滚动至可视区域
    LaunchedEffect(currentActiveId, openIds) {
        val targetId = currentActiveId ?: return@LaunchedEffect
        if (targetId !in openIds) return@LaunchedEffect
        val bounds = tabBoundsMap[targetId] ?: snapshotFlow { tabBoundsMap[targetId] }.filterNotNull().first()
        if (viewportWidthPx <= 0f) {
            snapshotFlow { viewportWidthPx }.first { it > 0f }
        }
        val (left, right) = bounds
        val currentScroll = scrollState.value.toFloat()
        val targetScroll = when {
            left < currentScroll -> left
            right > currentScroll + viewportWidthPx -> right - viewportWidthPx
            else -> null
        }
        if (targetScroll != null) {
            scrollState.animateScrollTo(targetScroll.toInt().coerceIn(0, scrollState.maxValue))
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(spacing.sidebarTabBarHeight)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = spacing.extraSmall)
        ) {
            // 水平滚动的标签容器（隐藏滚动条 + 鼠标滚轮横向滚动 + 左右渐变提示）
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onSizeChanged { viewportWidthPx = it.width.toFloat() }
                    .pointerInput(scrollState) {
                        val wheelStepPx = (spacing.extraLarge * 2).toPx()
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                if (event.type == PointerEventType.Scroll) {
                                    val change = event.changes.firstOrNull()
                                    if (change != null && !change.isConsumed) {
                                        val delta = if (change.scrollDelta.x != 0f) {
                                            change.scrollDelta.x
                                        } else {
                                            change.scrollDelta.y
                                        }
                                        if (delta != 0f) {
                                            change.consume()
                                            coroutineScope.launch {
                                                scrollState.scrollBy(delta * wheelStepPx)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(scrollState)
                ) {
                    openIds.forEach { viewId ->
                        key(viewId) {
                            val page = allPages.find { it.id == viewId }
                            val isDeleted = page == null
                            val isActive = viewId == currentActiveId && !isPreviewTabActive
                            val isDirty = state.dirtyPageIds.contains(viewId) && !isDeleted
                            var showTabMenu by remember(viewId) { mutableStateOf(false) }
                            var menuAnchorOffset by remember(viewId) { mutableStateOf(Offset.Zero) }

                            val tabBgColor = if (isActive) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                Color.Transparent
                            }
                            val contentColor = when {
                                isDeleted -> MaterialTheme.colorScheme.error
                                isActive -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }

                            Box(
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    val left = coords.positionInParent().x
                                    tabBoundsMap[viewId] = left to (left + coords.size.width)
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .padding(top = spacing.extraSmall / 2)
                                        .clip(RoundedCornerShape(topStart = spacing.small, topEnd = spacing.small))
                                        .background(tabBgColor)
                                        .then(
                                            if (isDeleted) Modifier.tip(stringResource(Res.string.uistudio_tab_deleted_tip, viewId))
                                            else Modifier
                                        )
                                        .contextMenuClickableAt(
                                            onClick = { viewModel.pageManager.selectViewTab(viewId) },
                                            onContextMenu = { pos ->
                                                menuAnchorOffset = pos
                                                showTabMenu = true
                                            }
                                        )
                                        .padding(horizontal = spacing.medium)
                                ) {
                                    Icon(
                                        imageVector = if (isDeleted) Icons.Default.ErrorOutline else Icons.AutoMirrored.Filled.ViewQuilt,
                                        contentDescription = null,
                                        tint = contentColor,
                                        modifier = Modifier.size(spacing.inspectorInlineIconSize)
                                    )
                                    Text(
                                        text = page?.displayName ?: viewId.substringAfterLast('/'),
                                        style = dynamicTabStyle.copy(
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                            textDecoration = if (isDeleted) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = contentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isDirty) {
                                        Box(
                                            modifier = Modifier
                                                .size(spacing.small)
                                                .background(MaterialTheme.colorScheme.warning, CircleShape)
                                                .tip(stringResource(Res.string.uistudio_tab_unsaved_tip))
                                        )
                                    }
                                    if (isDeleted) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            shape = AppShapes.extraSmall
                                        ) {
                                            Text(
                                                text = stringResource(Res.string.uistudio_tab_deleted_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(horizontal = spacing.extraSmall, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(spacing.extraSmall))
                                    // 关闭标签按钮
                                    AppIconButton(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(Res.string.uistudio_tab_close),
                                        onClick = { viewModel.pageManager.closeViewTab(viewId) },
                                        tier = AppIconButtonTier.MICRO,
                                        tooltip = stringResource(Res.string.uistudio_tab_close),
                                        tint = MaterialTheme.colorScheme.outline
                                    )
                                }

                                // 光标跟随标签页右键菜单
                                CursorMenuAnchor(anchorOffset = menuAnchorOffset) {
                                    AppMenu(
                                        expanded = showTabMenu,
                                        onDismissRequest = { showTabMenu = false },
                                        tier = AppMenuTier.COMPACT,
                                        offset = DpOffset(0.dp, 0.dp)
                                    ) {
                                        AppMenuItemRow(
                                            title = stringResource(Res.string.uistudio_tab_close),
                                            icon = Icons.Default.Close,
                                            onClick = {
                                                showTabMenu = false
                                                viewModel.pageManager.closeViewTab(viewId)
                                            }
                                        )
                                        AppMenuItemRow(
                                            title = stringResource(Res.string.uistudio_tab_close_others),
                                            icon = Icons.Default.Clear,
                                            isEnabled = openIds.size > 1,
                                            onClick = {
                                                showTabMenu = false
                                                viewModel.pageManager.closeOtherViewTabs(viewId)
                                            }
                                        )
                                        HorizontalDivider(modifier = Modifier.padding(vertical = spacing.extraSmall, horizontal = spacing.small))
                                        AppMenuItemRow(
                                            title = stringResource(Res.string.uistudio_tab_close_all),
                                            icon = Icons.Default.Close,
                                            iconTint = MaterialTheme.colorScheme.error,
                                            textColor = MaterialTheme.colorScheme.error,
                                            onClick = {
                                                showTabMenu = false
                                                viewModel.pageManager.closeAllViewTabs()
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(spacing.extraSmall))
                        }
                    }

                    if (hasEmbeddedPreviewTab) {
                        val previewTabBgColor = if (isPreviewTabActive) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            Color.Transparent
                        }
                        val previewContentColor = if (isPreviewTabActive) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Box {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(top = spacing.extraSmall / 2)
                                    .clip(RoundedCornerShape(topStart = spacing.small, topEnd = spacing.small))
                                    .background(previewTabBgColor)
                                    .clickable { viewModel.gameExport.activateEmbeddedPreviewTab(true) }
                                    .padding(horizontal = spacing.medium)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = null,
                                    tint = previewContentColor,
                                    modifier = Modifier.size(spacing.inspectorInlineIconSize)
                                )
                                Text(
                                    text = state.embeddedPreviewTitle.ifBlank { "内置预览" },
                                    style = dynamicTabStyle.copy(
                                        fontWeight = if (isPreviewTabActive) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = previewContentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(spacing.extraSmall))
                                AppIconButton(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(Res.string.uistudio_tab_close),
                                    onClick = { viewModel.gameExport.dismissEmbeddedPreview() },
                                    tier = AppIconButtonTier.MICRO,
                                    tooltip = stringResource(Res.string.uistudio_tab_close),
                                    tint = MaterialTheme.colorScheme.outline
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(spacing.extraSmall))
                    }
                }

                // 左侧可回滚边缘渐变提示（纯视觉层，不拦截点击与滚轮）
                if (scrollState.canScrollBackward) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(spacing.large)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.surface,
                                        Color.Transparent
                                    )
                                )
                            )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(spacing.inspectorInlineIconSize)
                        )
                    }
                }

                // 右侧可前滚边缘渐变提示（纯视觉层，不拦截点击与滚轮）
                if (scrollState.canScrollForward) {
                    Box(
                        contentAlignment = Alignment.CenterEnd,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(spacing.large)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(spacing.inspectorInlineIconSize)
                        )
                    }
                }
            }

            // 溢出页面下拉菜单入口（仅当标签溢出可视区时展示）
            if (hasOverflow) {
                AppDropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false },
                    onExpandRequest = { showOverflowMenu = true },
                    matchAnchorWidth = false,
                    contentWidthDp = 280.dp,
                    tier = AppMenuTier.WIDE,
                    trigger = { _, toggle ->
                        AppIconButton(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = stringResource(Res.string.uistudio_tab_overflow_cd),
                            onClick = toggle,
                            tier = AppIconButtonTier.COMPACT,
                            tooltip = stringResource(Res.string.uistudio_tab_overflow_tip, hiddenViewIds.size)
                        )
                    },
                    menuContent = { dismiss ->
                        val overflowSections = buildList {
                            if (hiddenViewIds.isNotEmpty()) {
                                add(stringResource(Res.string.uistudio_tab_overflow_hidden_section, hiddenViewIds.size) to hiddenViewIds)
                            }
                            if (visibleViewIds.isNotEmpty()) {
                                add(stringResource(Res.string.uistudio_tab_overflow_visible_section, visibleViewIds.size) to visibleViewIds)
                            }
                        }

                        if (overflowSections.isEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = spacing.medium)
                            ) {
                                Text(
                                    text = stringResource(Res.string.uistudio_tab_overflow_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            overflowSections.forEachIndexed { sectionIndex, (sectionTitle, sectionViewIds) ->
                                if (sectionIndex > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(
                                            vertical = spacing.extraSmall,
                                            horizontal = spacing.small
                                        )
                                    )
                                }
                                AppMenuSectionHeader(title = sectionTitle)
                                sectionViewIds.forEach { viewId ->
                                    val page = allPages.find { it.id == viewId }
                                    val isDeleted = page == null
                                    val isActive = viewId == currentActiveId
                                    val isDirty = state.dirtyPageIds.contains(viewId) && !isDeleted

                                    AppMenuItemRow(
                                        title = page?.displayName ?: viewId.substringAfterLast('/'),
                                        icon = if (isDeleted) Icons.Default.ErrorOutline else Icons.AutoMirrored.Filled.ViewQuilt,
                                        iconTint = if (isDeleted) MaterialTheme.colorScheme.error else null,
                                        textColor = if (isDeleted) MaterialTheme.colorScheme.error else null,
                                        trailingBadge = if (isDeleted) stringResource(Res.string.uistudio_tab_deleted_badge) else null,
                                        isSelected = isActive,
                                        onClick = {
                                            viewModel.pageManager.selectViewTab(viewId)
                                            dismiss()
                                            tabBoundsMap[viewId]?.let { (left, right) ->
                                                if (viewportWidthPx > 0f) {
                                                    val currentScroll = scrollState.value.toFloat()
                                                    val targetScroll = when {
                                                        left < currentScroll -> left
                                                        right > currentScroll + viewportWidthPx -> right - viewportWidthPx
                                                        else -> null
                                                    }
                                                    if (targetScroll != null) {
                                                        coroutineScope.launch {
                                                            scrollState.animateScrollTo(
                                                                targetScroll.toInt().coerceIn(0, scrollState.maxValue)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        trailingAction = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                                            ) {
                                                if (isDirty) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(spacing.small)
                                                            .background(MaterialTheme.colorScheme.warning, CircleShape)
                                                            .tip(stringResource(Res.string.uistudio_tab_unsaved_tip))
                                                    )
                                                }
                                                AppIconButton(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = stringResource(Res.string.uistudio_tab_close_cd),
                                                    onClick = { viewModel.pageManager.closeViewTab(viewId) },
                                                    tier = AppIconButtonTier.MICRO,
                                                    tooltip = stringResource(Res.string.uistudio_tab_close_cd),
                                                    tint = MaterialTheme.colorScheme.outline
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }

            // 右侧一键关闭全部标签入口
            if (openIds.isNotEmpty()) {
                AppIconButton(
                    imageVector = Icons.Default.Clear,
                    onClick = { viewModel.pageManager.closeAllViewTabs() },
                    tier = AppIconButtonTier.COMPACT,
                    tooltip = stringResource(Res.string.uistudio_tab_close_all)
                )
            }
        }
    }
}
