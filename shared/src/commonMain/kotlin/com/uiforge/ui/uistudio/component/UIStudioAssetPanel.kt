package com.uiforge.ui.uistudio.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.uiforge.ui.component.LocalAppFocusCoordinator
import com.uiforge.ui.uistudio.model.UIStudioFocusArea
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.uistudio_asset_panel_title
import uiforge.composeapp.generated.resources.uistudio_drop_hint
import uiforge.composeapp.generated.resources.uistudio_import_files_mixed
import uiforge.composeapp.generated.resources.uistudio_import_folder
import uiforge.composeapp.generated.resources.uistudio_import_sheet_slices
import org.jetbrains.compose.resources.stringResource
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.extend.contextMenuClickableAt
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.common.ScrollEdgeNavConfig
import com.uiforge.ui.component.AppDropdownMenu
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.CursorMenuAnchor
import com.uiforge.ui.component.chat.drop.onFileDrop
import com.uiforge.ui.sandbox.component.LocalSandboxDropRouter
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.component.tip
import com.uiforge.utils.SUPPORTED_IMAGE_EXTENSIONS
import com.uiforge.utils.isLocalDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.dialog.system.AppImportConflictDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.dialog.UIStudioRenameDialog
import com.uiforge.ui.uistudio.model.ImportConflictStrategy
import com.uiforge.ui.uistudio.model.UIAssetFolder
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.uistudio.model.UIAssetTreeNode
import com.uiforge.utils.rememberFilePicker
import com.uiforge.utils.rememberMultiFilePicker

/**
 * UI Studio 素材库树形视图面板 (Tree View)。
 *
 * 支持文件夹分层展开/折叠、微缩图、右键上下文菜单（去背、添加至画布、重命名、本地磁盘定位、复制路径、删除）。
 *
 * @param viewModel UI Studio 核心 ViewModel
 * @param templateRepo 模板工程仓储
 * @param modifier 外部修饰符
 */
@Composable
fun UIStudioAssetPanel(
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val state = viewModel.state
    val library = state.assetLibrary
    val copy = rememberClipboardAction()
    val density = LocalDensity.current.density.coerceAtLeast(0.1f)
    val coroutineScope = rememberCoroutineScope()
    val sandboxDropRouter = LocalSandboxDropRouter.current

    var renamingFolderTarget by remember { mutableStateOf<UIAssetFolder?>(null) }
    var renamingAssetTarget by remember { mutableStateOf<UIAssetItem?>(null) }
    var deletingFolderTarget by remember { mutableStateOf<UIAssetFolder?>(null) }
    var deletingAssetTarget by remember { mutableStateOf<UIAssetItem?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    val folderBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val listState = rememberLazyListState()
    var skipNextScrollToSelected by remember { mutableStateOf(false) }

    val visibleTreeNodes = remember(library.folders, library.items, state.expandedFolderIds) {
        library.buildVisibleTreeNodes(state.expandedFolderIds)
    }
    val allVisibleHashes = remember(visibleTreeNodes) {
        visibleTreeNodes.mapNotNull { (it as? UIAssetTreeNode.Asset)?.item?.hash }
    }

    // 监听选中的素材变化（如从 AI 聊天存入素材库），自动平滑展开并精准滚动聚焦呈现
    LaunchedEffect(state.selectedAssetHash, visibleTreeNodes) {
        if (skipNextScrollToSelected) {
            skipNextScrollToSelected = false
            return@LaunchedEffect
        }
        val selectedHash = state.selectedAssetHash ?: return@LaunchedEffect
        val targetIndex = visibleTreeNodes.indexOfFirst {
            it is UIAssetTreeNode.Asset && it.item.hash == selectedHash
        }.takeIf { it >= 0 }

        if (targetIndex != null) {
            // 严格防跳动守恒：若目标素材已经在当前可视区域内（如用户在列表中直接点选），坚决不滚动，彻底根除视野剧烈跳动缺陷
            val isAlreadyVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }
            if (!isAlreadyVisible) {
                listState.animateScrollToItem(targetIndex)
            }
        }
    }

    // 导入菜单展开状态与外部拖放悬停高亮状态
    var showImportMenu by remember { mutableStateOf(false) }
    var isExternalDragHovered by remember { mutableStateOf(false) }

    // 进入多选模式切换为批量操作条时自动收起导入菜单，防止菜单状态残留
    LaunchedEffect(state.selectedAssetHashes.size > 1) {
        if (state.selectedAssetHashes.size > 1) {
            showImportMenu = false
        }
    }

    // 三通道导入启动器：多选混合（文件+文件夹）、目录浏览、图集切片走原弹窗流程
    val launchMultiFilePicker = rememberMultiFilePicker(
        title = stringResource(Res.string.uistudio_import_files_mixed),
        extensions = SUPPORTED_IMAGE_EXTENSIONS.toList()
    ) { paths ->
        if (paths.isNotEmpty()) viewModel.assetLibrary.importExternalPaths(paths)
    }
    val launchFolderPicker = rememberFilePicker(
        title = stringResource(Res.string.uistudio_import_folder),
        isFolder = true
    ) { path ->
        path?.let { viewModel.assetLibrary.importExternalPaths(listOf(it)) }
    }

    // 键盘焦点请求器与监听：多选时支持按物理键盘 Delete 键直接唤起批量删除二次确认
    val focusRequester = remember { FocusRequester() }

    // 选中项变化且非空时，自动将物理焦点请求至素材面板，确保敲击物理 Delete 键时能立即命中
    LaunchedEffect(state.selectedAssetHashes) {
        if (state.selectedAssetHashes.isNotEmpty()) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {}
        }
    }

    // 注册素材面板的非文本持焦令牌，防止点击面板时全局根容器误抢焦点
    val focusCoordinator = LocalAppFocusCoordinator.current
    val focusOwnerToken = remember { Any() }
    DisposableEffect(focusCoordinator) {
        onDispose {
            if (focusCoordinator?.activeNonTextFocusOwner === focusOwnerToken) {
                focusCoordinator.activeNonTextFocusOwner = null
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .focusable()
            .onFocusChanged { focusState ->
                // 同步素材面板焦点状态至全局焦点协调器
                if (focusState.isFocused) {
                    focusCoordinator?.activeNonTextFocusOwner = focusOwnerToken
                } else if (focusCoordinator?.activeNonTextFocusOwner === focusOwnerToken) {
                    focusCoordinator.activeNonTextFocusOwner = null
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.type == PointerEventType.Press) {
                            // 任意按压优先声明非文本持焦并激活面板焦点
                            viewModel.pageManager.setFocusArea(UIStudioFocusArea.ASSET_PANEL)
                            focusCoordinator?.activeNonTextFocusOwner = focusOwnerToken
                            runCatching { focusRequester.requestFocus() }
                        }
                    }
                }
            }
            .onKeyEvent { keyEvent ->
                when {
                    // Delete 键批量删除素材（仅在 KeyDown、无修饰键、非文本输入态且无阻塞弹窗时生效）
                    keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.key == Key.Delete &&
                        !keyEvent.isCtrlPressed &&
                        !keyEvent.isMetaPressed &&
                        !keyEvent.isAltPressed &&
                        focusCoordinator?.isTextInputActive != true &&
                        renamingFolderTarget == null &&
                        renamingAssetTarget == null &&
                        deletingFolderTarget == null &&
                        deletingAssetTarget == null &&
                        !showBatchDeleteConfirm &&
                        !state.isAiChatDialogVisible -> {
                        if (state.selectedAssetHashes.isNotEmpty()) {
                            showBatchDeleteConfirm = true
                            true
                        } else false
                    }
                    // Esc 键清空素材多选（仅在无修饰键、无文本输入及无阻塞弹窗时生效）
                    keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.key == Key.Escape &&
                        !keyEvent.isCtrlPressed &&
                        !keyEvent.isMetaPressed &&
                        !keyEvent.isShiftPressed &&
                        !keyEvent.isAltPressed &&
                        focusCoordinator?.isTextInputActive != true &&
                        renamingFolderTarget == null &&
                        renamingAssetTarget == null &&
                        deletingFolderTarget == null &&
                        deletingAssetTarget == null &&
                        !showBatchDeleteConfirm &&
                        !state.isAiChatDialogVisible &&
                        state.selectedAssetHashes.isNotEmpty() -> {
                        viewModel.assetLibrary.clearAssetSelection()
                        true
                    }
                    else -> false
                }
            }
            // 外部系统拖放导入：图片/目录由素材库导入，非图片单文件透传转交根级沙盒预览
            .onFileDrop(
                onDragStateChanged = { isDragging -> isExternalDragHovered = isDragging },
                onFilesDropped = { paths ->
                    isExternalDragHovered = false
                    if (paths.isEmpty()) return@onFileDrop
                    val router = sandboxDropRouter
                    if (router == null) {
                        viewModel.assetLibrary.importExternalPaths(paths)
                    } else {
                        coroutineScope.launch {
                            val assetPaths = mutableListOf<String>()
                            val sandboxPaths = mutableListOf<String>()
                            withContext(Dispatchers.Default) {
                                paths.forEach { raw ->
                                    val clean = raw.trim()
                                    val ext = clean.substringAfterLast('.', "").lowercase()
                                    val isImg = ext in SUPPORTED_IMAGE_EXTENSIONS
                                    val isDir = isLocalDirectory(clean)
                                    if (isImg || isDir) {
                                        assetPaths += clean
                                    } else {
                                        sandboxPaths += clean
                                    }
                                }
                            }
                            if (assetPaths.isNotEmpty()) {
                                viewModel.assetLibrary.importExternalPaths(assetPaths)
                            }
                            if (sandboxPaths.isNotEmpty()) {
                                router(sandboxPaths)
                            }
                        }
                    }
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            // 顶部 Header 栏：标题 + 按钮组
            val dynamicTitleStyle = if (spacing.isCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium
            val dynamicChipStyle = if (spacing.isCompact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
            val dynamicBodyStyle = if (spacing.isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    Icon(
                        imageVector = Icons.Default.Collections,
                        contentDescription = "Assets",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(spacing.iconStandardSize)
                    )
                    Text(
                        text = stringResource(Res.string.uistudio_asset_panel_title),
                        style = dynamicTitleStyle,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "${library.items.size}",
                            style = dynamicChipStyle,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = spacing.small, vertical = 2.dp),
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                if (state.selectedAssetHashes.size > 1) {
                    UIStudioAssetBatchBar(
                        selectedCount = state.selectedAssetHashes.size,
                        onSelectAll = { viewModel.assetLibrary.selectAllAssets(allVisibleHashes) },
                        onClearSelection = { viewModel.assetLibrary.clearAssetSelection() },
                        onDeleteRequested = { showBatchDeleteConfirm = true }
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // 一键展开/折叠全部素材文件夹
                        if (library.folders.isNotEmpty()) {
                            val allFoldersExpanded = library.folders.all { state.expandedFolderIds.contains(it.id) }
                            AppIconButton(
                                imageVector = if (allFoldersExpanded) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore,
                                onClick = { viewModel.assetLibrary.toggleAllFoldersExpanded() },
                                tier = AppIconButtonTier.COMPACT,
                                tooltip = if (allFoldersExpanded) "折叠全部文件夹" else "展开全部文件夹"
                            )
                        }

                        // 刷新素材库（扫描物理磁盘，校验清理失效项并同步新增）
                        AppIconButton(
                            imageVector = Icons.Default.Refresh,
                            onClick = { viewModel.assetLibrary.refreshAssetLibrary() },
                            enabled = !state.isRefreshingAssetLibrary,
                            isLoading = state.isRefreshingAssetLibrary,
                            tier = AppIconButtonTier.COMPACT,
                            tooltip = "刷新素材库 (扫描物理磁盘，校验清理失效项并同步新增)",
                            tint = if (state.isRefreshingAssetLibrary) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        AppIconButton(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            onClick = { viewModel.assetLibrary.revealFolderInExplorer(null) },
                            tier = AppIconButtonTier.COMPACT,
                            tooltip = "在本地文件管理器中打开素材目录"
                        )

                        AppIconButton(
                            imageVector = Icons.Default.CreateNewFolder,
                            onClick = { viewModel.assetLibrary.openNewFolderDialog() },
                            tier = AppIconButtonTier.COMPACT,
                            tooltip = "新建素材分类文件夹"
                        )

                        // 导入三通道菜单：图集切片 / 多选混合文件 / 目录浏览
                        AppDropdownMenu(
                            expanded = showImportMenu,
                            onDismissRequest = { showImportMenu = false },
                            matchAnchorWidth = false,
                            contentWidthDp = 240.dp,
                            tier = AppMenuTier.COMPACT,
                            trigger = { _, _ ->
                                FilledTonalButton(
                                    onClick = { showImportMenu = true },
                                    contentPadding = PaddingValues(horizontal = spacing.small, vertical = spacing.inspectorFieldPaddingVertical),
                                    shape = RoundedCornerShape(spacing.inspectorFieldCornerRadius),
                                    modifier = Modifier
                                        .height(spacing.inspectorFieldHeight)
                                        .tip("导入外部图集并切片 / 导入图片文件或文件夹")
                                ) {
                                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Import", modifier = Modifier.size(spacing.inspectorInlineIconSize))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text("导入", style = dynamicChipStyle)
                                }
                            },
                            menuContent = { dismiss ->
                                AppMenuItemRow(
                                    title = "导入图集切片",
                                    icon = Icons.Default.Collections,
                                    onClick = {
                                        dismiss()
                                        viewModel.sliceImport.openImportSheetDialog()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_import_files_mixed),
                                    icon = Icons.Default.AddPhotoAlternate,
                                    onClick = {
                                        dismiss()
                                        launchMultiFilePicker()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_import_folder),
                                    icon = Icons.Default.FolderOpen,
                                    onClick = {
                                        dismiss()
                                        launchFolderPicker()
                                    }
                                )
                            }
                        )
                    }
                }
            }

            // 树形列表内容展示区域
            if (library.items.isEmpty() && library.folders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Collections,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "暂无素材，点击右上角「导入」切片",
                            style = dynamicBodyStyle,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = spacing.small),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(
                            items = visibleTreeNodes,
                            key = { node ->
                                when (node) {
                                    is UIAssetTreeNode.Folder -> "folder_${node.folder.id}"
                                    is UIAssetTreeNode.Asset -> "item_${node.item.hash}_${node.item.relativePath}"
                                }
                            }
                        ) { node ->
                            when (node) {
                                is UIAssetTreeNode.Folder -> {
                                    val folder = node.folder
                                    val isExpanded = state.expandedFolderIds.contains(folder.id)
                                    val isHovered = state.hoveredFolderId == folder.id

                                    var showFolderMenu by remember { mutableStateOf(false) }
                                    var menuAnchorOffset by remember { mutableStateOf(Offset.Zero) }
                                    var folderBoxCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                    var folderSurfaceCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                    var moreBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = (node.depth * 14).dp)
                                            .onGloballyPositioned { folderBoxCoords = it }
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isHovered) {
                                                MaterialTheme.colorScheme.selectedBackground
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                            },
                                            border = if (isHovered) {
                                                BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder)
                                            } else null,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .onGloballyPositioned { coords ->
                                                    folderSurfaceCoords = coords
                                                    folderBoundsMap[folder.id] = coords.boundsInWindow()
                                                }
                                                .contextMenuClickableAt(
                                                    onClick = { viewModel.assetLibrary.toggleFolderExpanded(folder.id) },
                                                    onContextMenu = { pos ->
                                                        menuAnchorOffset = if (pos == Offset.Zero) {
                                                            Offset.Zero
                                                        } else {
                                                            val boxC = folderBoxCoords
                                                            val surfC = folderSurfaceCoords
                                                            if (boxC != null && boxC.isAttached && surfC != null && surfC.isAttached) {
                                                                boxC.localPositionOf(surfC, pos)
                                                            } else {
                                                                pos
                                                            }
                                                        }
                                                        showFolderMenu = true
                                                    }
                                                )
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = folder.name,
                                                    style = dynamicBodyStyle.copy(fontWeight = FontWeight.Medium),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = "${node.recursiveItemCount}",
                                                    style = dynamicChipStyle,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                AppIconButton(
                                                    imageVector = Icons.Default.MoreVert,
                                                    onClick = {
                                                        val boxC = folderBoxCoords
                                                        val btnC = moreBtnCoords
                                                        menuAnchorOffset = if (boxC != null && boxC.isAttached && btnC != null && btnC.isAttached) {
                                                            boxC.localPositionOf(btnC, Offset(0f, btnC.size.height.toFloat()))
                                                        } else {
                                                            Offset.Zero
                                                        }
                                                        showFolderMenu = true
                                                    },
                                                    tier = AppIconButtonTier.MICRO,
                                                    tooltip = "更多操作",
                                                    modifier = Modifier.onGloballyPositioned { moreBtnCoords = it }
                                                )
                                            }
                                        }

                                        CursorMenuAnchor(anchorOffset = menuAnchorOffset) {
                                            AppMenu(
                                                expanded = showFolderMenu,
                                                onDismissRequest = { showFolderMenu = false },
                                                tier = AppMenuTier.COMPACT,
                                                offset = DpOffset(0.dp, 0.dp)
                                            ) {
                                                AppMenuItemRow(
                                                    title = "在本地资源管理器中打开",
                                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                                    onClick = {
                                                        showFolderMenu = false
                                                        viewModel.assetLibrary.revealFolderInExplorer(folder.id)
                                                    }
                                                )
                                                AppMenuItemRow(
                                                    title = "重命名文件夹",
                                                    icon = Icons.Default.Edit,
                                                    onClick = {
                                                        showFolderMenu = false
                                                        renamingFolderTarget = folder
                                                    }
                                                )
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp),
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                                )
                                                AppMenuItemRow(
                                                    title = "删除文件夹",
                                                    icon = Icons.Default.DeleteOutline,
                                                    iconTint = MaterialTheme.colorScheme.error,
                                                    textColor = MaterialTheme.colorScheme.error,
                                                    onClick = {
                                                        showFolderMenu = false
                                                        deletingFolderTarget = folder
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                                is UIAssetTreeNode.Asset -> {
                                    val item = node.item
                                    val indentPadding = if (node.depth == 0) 4.dp else 4.dp + 14.dp * (node.depth - 1) + 20.dp
                                    UIStudioAssetTreeLeafItem(
                                        item = item,
                                        isSelected = state.selectedAssetHashes.contains(item.hash),
                                        indentPadding = indentPadding,
                                        viewModel = viewModel,
                                        templateRepo = templateRepo,
                                        allVisibleHashes = allVisibleHashes,
                                        onRename = { renamingAssetTarget = it },
                                        onDelete = { deletingAssetTarget = it },
                                        onBatchDeleteRequested = { showBatchDeleteConfirm = true },
                                        onSelect = { isCtrl, isShift ->
                                            skipNextScrollToSelected = true
                                            viewModel.assetLibrary.selectAsset(
                                                assetHash = item.hash,
                                                isCtrlOrCmd = isCtrl,
                                                isShift = isShift,
                                                visibleAssetHashes = allVisibleHashes
                                            )
                                        },
                                        onDragHover = { rootPos ->
                                            val liveState = viewModel.state
                                            val hitFolderId = folderBoundsMap.entries.firstOrNull { it.value.contains(rootPos) }?.key
                                            viewModel.assetLibrary.setHoveredFolderId(hitFolderId)

                                            val canvasRect = liveState.canvasWindowBounds
                                            val isOverCanvas = canvasRect != null &&
                                                rootPos.x >= canvasRect.left && rootPos.x <= canvasRect.right &&
                                                rootPos.y >= canvasRect.top && rootPos.y <= canvasRect.bottom
                                            viewModel.viewport.setCanvasDragHovered(isOverCanvas)
                                            viewModel.viewport.updateLastDragHoverPos(Offset(rootPos.x, rootPos.y))
                                        },
                                        onDragEnd = {
                                            val liveState = viewModel.state
                                            val canvasRect = liveState.canvasWindowBounds
                                            val lastPos = liveState.lastDragHoverPos
                                            val isOverCanvas = canvasRect != null && lastPos != null &&
                                                lastPos.x >= canvasRect.left && lastPos.x <= canvasRect.right &&
                                                lastPos.y >= canvasRect.top && lastPos.y <= canvasRect.bottom

                                            if (isOverCanvas) {
                                                val currentScale = liveState.scale.coerceAtLeast(0.01f)
                                                val logicalX = (((lastPos.x - canvasRect.left) - liveState.panOffset.x) / currentScale) / density
                                                val logicalY = (((lastPos.y - canvasRect.top) - liveState.panOffset.y) / currentScale) / density
                                                viewModel.assetLibrary.addAssetToCanvas(item, logicalX, logicalY, templateRepo)
                                            } else {
                                                val targetFolderId = liveState.hoveredFolderId
                                                val draggedHash = liveState.draggedAssetHash ?: item.hash
                                                viewModel.assetLibrary.moveAssetToFolder(draggedHash, targetFolderId, templateRepo)
                                            }
                                            viewModel.assetLibrary.setDraggedAssetHash(null)
                                            viewModel.assetLibrary.setHoveredFolderId(null)
                                            viewModel.viewport.setCanvasDragHovered(false)
                                            viewModel.viewport.updateLastDragHoverPos(null)
                                        }
                                    )
                                }
                            }
                        }
                    }

                VerticalScrollbarAdapter(
                    scrollState = listState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(),
                    edgeNav = ScrollEdgeNavConfig(
                        alignment = Alignment.BottomEnd,
                        modifier = Modifier.padding(end = 12.dp, bottom = 12.dp)
                    )
                )
            }
        }

        // 外部拖放悬停高亮遮罩（拖入图片或文件夹即可导入提示）
            if (isExternalDragHovered) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                        .border(1.5.dp, MaterialTheme.colorScheme.selectedBorder, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddPhotoAlternate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(Res.string.uistudio_drop_hint),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 重命名文件夹弹窗
    renamingFolderTarget?.let { folder ->
        UIStudioRenameDialog(
            title = "重命名文件夹",
            initialName = folder.name,
            onConfirm = {
                viewModel.assetLibrary.commitRenameFolder(folder.id, it)
                renamingFolderTarget = null
            },
            onDismiss = { renamingFolderTarget = null }
        )
    }

    // 重命名素材弹窗
    renamingAssetTarget?.let { asset ->
        UIStudioRenameDialog(
            title = "重命名素材",
            initialName = asset.name,
            onConfirm = { newName ->
                coroutineScope.launch {
                    if (viewModel.assetLibrary.commitRenameAsset(asset.hash, newName)) {
                        renamingAssetTarget = null
                    }
                }
            },
            onDismiss = { renamingAssetTarget = null }
        )
    }

    // 外部素材导入重名冲突决策弹窗
    viewModel.state.importConflictState?.let { conflict ->
        AppImportConflictDialog(
            conflictNames = conflict.conflicts.map { it.desiredFileName },
            onResolve = { strategy -> viewModel.assetLibrary.resolveImportConflicts(strategy) },
            onDismiss = { viewModel.assetLibrary.resolveImportConflicts(ImportConflictStrategy.SKIP) }
        )
    }

    // 删除文件夹确认弹窗
    deletingFolderTarget?.let { folder ->
        AppConfirmDialog(
            title = "确认彻底删除文件夹",
            message = "是否确认彻底删除文件夹「${folder.name}」及其包含的全部素材切片？该操作将从磁盘永久物理删除，不可撤销。",
            confirmText = "彻底删除",
            isDestructive = true,
            onConfirm = {
                viewModel.assetLibrary.deleteAssetFolder(folder.id)
                deletingFolderTarget = null
            },
            onDismiss = { deletingFolderTarget = null }
        )
    }

    // 删除素材确认弹窗
    deletingAssetTarget?.let { asset ->
        AppConfirmDialog(
            title = "确认删除素材",
            message = "是否确认从磁盘彻底删除素材「${asset.name} (${asset.hash.take(8)})」？该操作不可撤销。",
            confirmText = "彻底删除",
            isDestructive = true,
            onConfirm = {
                viewModel.assetLibrary.deleteAsset(asset.hash)
                deletingAssetTarget = null
            },
            onDismiss = { deletingAssetTarget = null }
        )
    }

    // 批量删除素材二次确认弹窗
    if (showBatchDeleteConfirm) {
        val selectedCount = state.selectedAssetHashes.size
        AppConfirmDialog(
            title = "确认批量删除素材",
            message = "是否确认从磁盘彻底删除选中的 $selectedCount 个素材？此操作将永久物理删除文件，不可撤销。",
            confirmText = "彻底删除 ($selectedCount)",
            isDestructive = true,
            onConfirm = {
                viewModel.assetLibrary.deleteAssets(state.selectedAssetHashes)
                showBatchDeleteConfirm = false
            },
            onDismiss = { showBatchDeleteConfirm = false }
        )
    }
}

}
