package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.CursorMenuAnchor
import com.uiforge.ui.component.LocalAppFocusCoordinator
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.ui.uistudio.dialog.UIStudioRenameDialog
import com.uiforge.ui.uistudio.model.UIAssetFolder
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.uistudio.model.UIAssetTreeNode
import com.uiforge.ui.uistudio.model.UIStudioFocusArea
import com.uiforge.ui.uistudio.model.compareNaturalAssetName
import com.uiforge.ui.component.ToastType
import com.uiforge.utils.SUPPORTED_IMAGE_EXTENSIONS
import com.uiforge.utils.Toast
import com.uiforge.utils.rememberFilePicker
import com.uiforge.utils.rememberMultiFilePicker
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 左侧三段置顶手风琴面板（视图 / 资源 / 源码）
 *
 * 支持：
 * 1. 「+」下拉菜单：新建空白页面 / 新建视图文件夹 / 添加内置模板 / 素材导入分组；
 * 2. 树状逻辑文件夹与素材文件夹管理（展开/折叠、全部展开/折叠、重命名、删除、在资源管理器中显示）；
 * 3. 三根各自独立滚动进度记忆与右键菜单。
 */
@Composable
fun UIStudioViewsPanel(
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val state = viewModel.state
    val allPages = state.project?.studioPages ?: emptyList()
    val allFolders = state.project?.studioViewFolders ?: emptyList()

    val folderBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    var rootDropBounds by remember { mutableStateOf<Rect?>(null) }
    var lastActiveDragId by remember { mutableStateOf<String?>(null) }
    var lastActiveDragIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lastDropTargetFolderId by remember { mutableStateOf<String?>(null) }
    var isHoveringRootDrop by remember { mutableStateOf(false) }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    var renamingAssetTarget by remember { mutableStateOf<UIAssetItem?>(null) }
    var deletingAssetTarget by remember { mutableStateOf<UIAssetItem?>(null) }
    var showNewAssetFolderDialog by remember { mutableStateOf(false) }
    var newAssetFolderParentId by remember { mutableStateOf<String?>(null) }
    var renamingAssetFolderTarget by remember { mutableStateOf<UIAssetFolder?>(null) }
    var deletingAssetFolderTarget by remember { mutableStateOf<UIAssetFolder?>(null) }

    // 持久化三段列表与搜索列表各自独立的滚动进度，切换根段时不丢失位置
    val viewListState = rememberLazyListState()
    val resListState = rememberLazyListState()
    val srcListState = rememberLazyListState()
    val searchListState = rememberLazyListState()

    val launchMultiFilePicker = rememberMultiFilePicker(
        title = stringResource(Res.string.uistudio_import_files_mixed),
        extensions = SUPPORTED_IMAGE_EXTENSIONS.toList()
    ) { paths ->
        if (paths.isNotEmpty()) {
            viewModel.assetLibrary.importExternalPaths(paths, targetFolderId = null)
        }
    }
    val launchFolderPicker = rememberFilePicker(
        title = stringResource(Res.string.uistudio_import_folder),
        isFolder = true
    ) { path ->
        path?.let {
            viewModel.assetLibrary.importExternalPaths(listOf(it), targetFolderId = null)
        }
    }

    val boundGamePath = state.project?.gameProjectPath
    LaunchedEffect(state.project?.projectId, boundGamePath) {
        if (!boundGamePath.isNullOrBlank()) {
            viewModel.gameExport.refreshExportSrcTree(
                promptActivationIfUnconfigured = false,
                expandSystemSrcFolder = false
            )
        }
    }

    LaunchedEffect(state.draggedPageId, state.draggedPageIds, state.dragCursorPosition) {
        val currentDragId = state.draggedPageId
        val currentDragIds = state.draggedPageIds
        val pos = state.dragCursorPosition
        if (currentDragId != null) {
            lastActiveDragId = currentDragId
            lastActiveDragIds = currentDragIds
            if (pos != null) {
                val matchedFolder = folderBoundsMap.entries.firstOrNull { it.value.contains(pos) }?.key
                if (matchedFolder != null) {
                    lastDropTargetFolderId = matchedFolder
                    isHoveringRootDrop = false
                    viewModel.pageManager.setHoveredViewFolderId(matchedFolder)
                } else if (rootDropBounds?.contains(pos) == true) {
                    lastDropTargetFolderId = null
                    isHoveringRootDrop = true
                    viewModel.pageManager.setHoveredViewFolderId(null)
                } else {
                    isHoveringRootDrop = false
                    viewModel.pageManager.setHoveredViewFolderId(null)
                }
            }
        } else if (lastActiveDragId != null) {
            val droppedPageId = lastActiveDragId!!
            val droppedPageIds = if (currentDragIds.isNotEmpty()) currentDragIds else lastActiveDragIds
            val targetFolder = lastDropTargetFolderId
            val shouldMoveToRoot = isHoveringRootDrop
            lastActiveDragId = null
            lastActiveDragIds = emptySet()
            lastDropTargetFolderId = null
            isHoveringRootDrop = false
            viewModel.pageManager.setHoveredViewFolderId(null)
            if (targetFolder != null) {
                if (droppedPageIds.size > 1) {
                    viewModel.pageManager.moveViewsToFolder(droppedPageIds, targetFolder, templateRepo)
                } else {
                    viewModel.pageManager.moveViewToFolder(droppedPageId, targetFolder, templateRepo)
                }
            } else if (shouldMoveToRoot) {
                if (droppedPageIds.size > 1) {
                    viewModel.pageManager.moveViewsToFolder(droppedPageIds, null, templateRepo)
                } else {
                    viewModel.pageManager.moveViewToFolder(droppedPageId, null, templateRepo)
                }
            }
            viewModel.pageManager.setDraggedPages(null)
        }
    }

    val allAssets = state.assetLibrary.items
    val allAssetFolders = state.assetLibrary.folders
    val allSrcEntries = state.srcEntries
    val density = LocalDensity.current.density

    val viewTreeNodes = remember(
        allPages,
        allFolders,
        state.expandedViewFolderIds
    ) {
        val folderIdSet = allFolders.map { it.id }.toSet()
        val result = mutableListOf<ViewTreeNode>()

        fun countRecursive(folderId: String): Int {
            val direct = allPages.count { it.folderId == folderId }
            val sub = allFolders.filter { it.parentId == folderId }.sumOf { countRecursive(it.id) }
            return direct + sub
        }

        fun appendFolderTree(parentId: String?, depth: Int) {
            allFolders
                .filter { it.parentId == parentId }
                .sortedBy { it.name.lowercase() }
                .forEach { folder ->
                    val count = countRecursive(folder.id)
                    result.add(ViewTreeNode.FolderNode(folder, depth, count))
                    if (state.expandedViewFolderIds.contains(folder.id)) {
                        appendFolderTree(folder.id, depth + 1)
                        allPages
                            .filter { it.folderId == folder.id }
                            .sortedBy { it.id.lowercase() }
                            .forEach { page ->
                                result.add(ViewTreeNode.PageNode(page, depth + 1))
                            }
                    }
                }
        }

        appendFolderTree(null, 1)
        allPages
            .filter { it.folderId == null || !folderIdSet.contains(it.folderId) }
            .sortedBy { it.id.lowercase() }
            .forEach { page ->
                result.add(ViewTreeNode.PageNode(page, depth = 1))
            }
        result
    }

    val resTreeNodes = remember(
        allAssets,
        allAssetFolders,
        state.expandedFolderIds
    ) {
        state.assetLibrary.buildVisibleTreeNodes(state.expandedFolderIds).map { node ->
            when (node) {
                is UIAssetTreeNode.Folder -> ViewTreeNode.AssetFolderNode(
                    folder = node.folder,
                    depth = node.depth + 1,
                    count = node.recursiveItemCount
                )
                is UIAssetTreeNode.Asset -> ViewTreeNode.AssetItemNode(
                    item = node.item,
                    depth = node.depth + 1
                )
            }
        }
    }

    LaunchedEffect(state.locateAssetRequest, resTreeNodes, state.expandedViewFolderIds) {
        val request = state.locateAssetRequest ?: return@LaunchedEffect
        if (!state.expandedViewFolderIds.contains(SYSTEM_ASSETS_FOLDER_ID)) return@LaunchedEffect
        val targetHash = request.first
        val targetIndex = resTreeNodes.indexOfFirst { node ->
            node is ViewTreeNode.AssetItemNode && (
                node.item.hash.equals(targetHash, ignoreCase = true) ||
                    node.item.hash.startsWith(targetHash, ignoreCase = true) ||
                    targetHash.startsWith(node.item.hash, ignoreCase = true)
                )
        }
        if (targetIndex >= 0) {
            resListState.animateScrollToItem(targetIndex)
        }
        viewModel.assetLibrary.clearLocateAssetRequest()
    }

    val srcTreeNodes = remember(
        allSrcEntries,
        state.srcDirectoryLabel,
        state.expandedSrcFolderPaths
    ) {
        if (state.srcDirectoryLabel == null) return@remember emptyList<ViewTreeNode>()
        val result = mutableListOf<ViewTreeNode>()
        fun appendSrcTree(parentPath: String, depth: Int) {
            val children = allSrcEntries.filter { it.parentRelativePath == parentPath }
            children.forEach { entry ->
                result.add(ViewTreeNode.SrcEntryNode(entry, depth))
                if (entry.isDirectory && state.expandedSrcFolderPaths.contains(entry.relativePath)) {
                    appendSrcTree(entry.relativePath, depth + 1)
                }
            }
        }
        appendSrcTree("", depth = 1)
        result
    }

    val searchNodes = remember(
        allPages,
        allAssets,
        allSrcEntries,
        state.viewSearchQuery
    ) {
        if (state.viewSearchQuery.isBlank()) {
            emptyList()
        } else {
            val query = state.viewSearchQuery.trim()
            val matchedPages = allPages
                .filter { it.id.contains(query, ignoreCase = true) }
                .sortedBy { it.id.lowercase() }
                .map { ViewTreeNode.PageNode(it, depth = 0) }
            val matchedAssets = allAssets
                .filter { it.name.contains(query, ignoreCase = true) || it.relativePath.contains(query, ignoreCase = true) }
                .sortedWith { a, b -> compareNaturalAssetName(a.name, b.name) }
                .map { ViewTreeNode.AssetItemNode(it, depth = 0) }
            val matchedSrc = allSrcEntries
                .filter { !it.isDirectory && (it.name.contains(query, ignoreCase = true) || it.relativePath.contains(query, ignoreCase = true)) }
                .sortedBy { it.name.lowercase() }
                .map { ViewTreeNode.SrcEntryNode(it, depth = 0) }
            matchedPages + matchedAssets + matchedSrc
        }
    }

    val allVisibleAssetHashes = remember(resTreeNodes, searchNodes, state.viewSearchQuery) {
        val source = if (state.viewSearchQuery.isNotBlank()) searchNodes else resTreeNodes
        source.filterIsInstance<ViewTreeNode.AssetItemNode>().map { it.item.hash }
    }

    val visibleViewIds = remember(viewTreeNodes, searchNodes, state.viewSearchQuery) {
        val source = if (state.viewSearchQuery.isNotBlank()) searchNodes else viewTreeNodes
        source.filterIsInstance<ViewTreeNode.PageNode>().map { it.page.id }
    }
    val visibleViewTreeKeys = remember(viewTreeNodes, searchNodes, state.viewSearchQuery) {
        val source = if (state.viewSearchQuery.isNotBlank()) searchNodes else viewTreeNodes
        source.mapNotNull { node ->
            when (node) {
                is ViewTreeNode.FolderNode -> "folder:${node.folder.id}"
                is ViewTreeNode.PageNode -> "page:${node.page.id}"
                else -> null
            }
        }
    }
    val totalSelectedCount = state.selectedViewIds.size + state.selectedViewFolderIds.size
    val focusCoordinator = LocalAppFocusCoordinator.current
    val scope = rememberCoroutineScope()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .onKeyEvent { keyEvent ->
                val isSafeForViewShortcuts = keyEvent.type == KeyEventType.KeyDown &&
                    focusCoordinator?.isTextInputActive != true &&
                    state.renamingBlockId == null &&
                    state.renamingView == null &&
                    state.renamingViewFolder == null &&
                    state.deletingView == null &&
                    state.deletingViewIds.isEmpty() &&
                    state.deletingViewFolder == null &&
                    state.deletingViewFolderIds.isEmpty() &&
                    !state.isAiChatDialogVisible
                if (isSafeForViewShortcuts) {
                    val hasModifier = keyEvent.isCtrlPressed || keyEvent.isMetaPressed || keyEvent.isShiftPressed || keyEvent.isAltPressed
                    when (keyEvent.key) {
                        Key.Escape -> {
                            if (!hasModifier && totalSelectedCount > 0) {
                                viewModel.pageManager.clearViewSelection()
                                true
                            } else false
                        }
                        Key.A -> {
                            if ((keyEvent.isCtrlPressed || keyEvent.isMetaPressed) && !keyEvent.isShiftPressed && !keyEvent.isAltPressed) {
                                viewModel.pageManager.selectAllViewTreeItems(visibleViewTreeKeys)
                                true
                            } else false
                        }
                        Key.F2 -> {
                            if (!hasModifier) {
                                if (totalSelectedCount == 1 && state.selectedViewFolderIds.size == 1) {
                                    val targetFolderId = state.selectedViewFolderIds.single()
                                    val folder = allFolders.find { it.id == targetFolderId }
                                    if (folder != null) {
                                        viewModel.pageManager.startRenameViewFolder(folder)
                                        true
                                    } else false
                                } else {
                                    val targetId = state.selectedViewIds.singleOrNull() ?: state.currentViewId
                                    val currentPage = allPages.find { it.id == targetId }
                                    if (currentPage != null) {
                                        viewModel.canvasEditor.startRenameView(currentPage)
                                        true
                                    } else false
                                }
                            } else false
                        }
                        Key.Delete -> {
                            if (!hasModifier) {
                                val isViewsRootActive = state.expandedViewFolderIds.contains(SYSTEM_VIEWS_FOLDER_ID)
                                if (isViewsRootActive && totalSelectedCount > 0) {
                                    viewModel.pageManager.requestDeleteViewSelection(state.selectedViewIds, state.selectedViewFolderIds)
                                    true
                                } else false
                            } else false
                        }
                        else -> false
                    }
                } else false
            },
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            if (totalSelectedCount > 1) {
                UIStudioViewsBatchBar(
                    selectedCount = totalSelectedCount,
                    onOpenTabs = { viewModel.pageManager.openViewTabs(state.selectedViewIds) },
                    onMoveToFolder = { showBatchMoveDialog = true },
                    onSelectAll = { viewModel.pageManager.selectAllViewTreeItems(visibleViewTreeKeys) },
                    onClearSelection = { viewModel.pageManager.clearViewSelection() },
                    onDeleteSelected = { viewModel.pageManager.requestDeleteViewSelection(state.selectedViewIds, state.selectedViewFolderIds) }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    UIStudioSearchField(
                        value = state.viewSearchQuery,
                        onValueChange = { viewModel.pageManager.updateViewSearchQuery(it) },
                        placeholder = stringResource(Res.string.uistudio_search_views_placeholder),
                        modifier = Modifier.weight(1f)
                    )
                    UIStudioViewsNewMenu(
                        viewModel = viewModel,
                        templateRepo = templateRepo,
                        compactIconOnly = true
                    )
                }
            }

            if (state.draggedPageId != null) {
                Surface(
                    shape = RoundedCornerShape(spacing.small),
                    color = if (isHoveringRootDrop) MaterialTheme.colorScheme.selectedBackground else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (isHoveringRootDrop) MaterialTheme.colorScheme.selectedBorder else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { rootDropBounds = it.boundsInWindow() }
                ) {
                    Text(
                        text = stringResource(Res.string.view_drop_root_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHoveringRootDrop) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                    )
                }
            } else {
                rootDropBounds = null
            }

            // 注册当前面板的非文本持焦令牌，确保空面板与列表面板点击时均不会误触发全局根容器抢焦
            val focusRequester = remember { FocusRequester() }
            val focusOwnerToken = remember { Any() }
            DisposableEffect(focusCoordinator) {
                onDispose {
                    if (focusCoordinator?.activeNonTextFocusOwner === focusOwnerToken) {
                        focusCoordinator.activeNonTextFocusOwner = null
                    }
                }
            }

            fun toggleAccordionRoot(targetId: String) {
                val allRoots = listOf(SYSTEM_VIEWS_FOLDER_ID, SYSTEM_ASSETS_FOLDER_ID, SYSTEM_SRC_FOLDER_ID)
                val currentlyExpanded = state.expandedViewFolderIds.contains(targetId)
                if (currentlyExpanded) {
                    viewModel.pageManager.toggleViewFolderExpand(targetId)
                } else {
                    allRoots.forEach { rootId ->
                        val isOpen = state.expandedViewFolderIds.contains(rootId)
                        if (rootId == targetId && !isOpen) {
                            viewModel.pageManager.toggleViewFolderExpand(rootId)
                        } else if (rootId != targetId && isOpen) {
                            viewModel.pageManager.toggleViewFolderExpand(rootId)
                        }
                    }
                }
            }

            val srcReadOnlyHint = stringResource(Res.string.uistudio_src_folder_title_new_unsupported)

            @Composable
            fun RootScopeContextMenu(
                rootScope: String,
                expanded: Boolean,
                anchorOffset: Offset,
                onDismiss: () -> Unit
            ) {
                CursorMenuAnchor(anchorOffset = anchorOffset) {
                    AppMenu(
                        expanded = expanded,
                        onDismissRequest = onDismiss,
                        tier = AppMenuTier.COMPACT
                    ) {
                        when (rootScope) {
                            SYSTEM_VIEWS_FOLDER_ID -> {
                                AppMenuItemRow(
                                    title = stringResource(Res.string.view_menu_new_blank),
                                    icon = Icons.Default.Add,
                                    onClick = {
                                        onDismiss()
                                        viewModel.pageManager.openNewViewDialog()
                                    }
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = spacing.extraSmall))
                                AppMenuItemRow(
                                    title = stringResource(Res.string.view_folder_new_title),
                                    icon = Icons.Default.CreateNewFolder,
                                    onClick = {
                                        onDismiss()
                                        viewModel.pageManager.openNewViewFolderDialog(null)
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_expand_all),
                                    icon = Icons.Default.UnfoldMore,
                                    onClick = {
                                        onDismiss()
                                        viewModel.pageManager.expandAllViewFolders()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_collapse_all),
                                    icon = Icons.Default.UnfoldLess,
                                    onClick = {
                                        onDismiss()
                                        viewModel.pageManager.collapseAllViewFolders()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.view_folder_reveal_explorer),
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    onClick = {
                                        onDismiss()
                                        viewModel.pageManager.revealViewFolderInExplorer("")
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_refresh),
                                    icon = Icons.Default.Refresh,
                                    onClick = {
                                        onDismiss()
                                        viewModel.pageManager.refreshViewsFromDisk(templateRepo)
                                    }
                                )
                            }
                            SYSTEM_ASSETS_FOLDER_ID -> {
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_import_sheet_slices),
                                    icon = Icons.Default.GridOn,
                                    onClick = {
                                        onDismiss()
                                        viewModel.sliceImport.openImportSheetDialog()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_import_files_mixed),
                                    icon = Icons.Default.FileUpload,
                                    onClick = {
                                        onDismiss()
                                        launchMultiFilePicker()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_import_folder),
                                    icon = Icons.Default.FolderOpen,
                                    onClick = {
                                        onDismiss()
                                        launchFolderPicker()
                                    }
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = spacing.extraSmall))
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_asset_folder_new),
                                    icon = Icons.Default.CreateNewFolder,
                                    onClick = {
                                        onDismiss()
                                        newAssetFolderParentId = null
                                        showNewAssetFolderDialog = true
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_expand_all),
                                    icon = Icons.Default.UnfoldMore,
                                    onClick = {
                                        onDismiss()
                                        viewModel.assetLibrary.expandAllFolders()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_collapse_all),
                                    icon = Icons.Default.UnfoldLess,
                                    onClick = {
                                        onDismiss()
                                        viewModel.assetLibrary.collapseAllFolders()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.view_folder_reveal_explorer),
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    onClick = {
                                        onDismiss()
                                        viewModel.assetLibrary.revealFolderInExplorer(null)
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_refresh),
                                    icon = Icons.Default.Refresh,
                                    onClick = {
                                        onDismiss()
                                        viewModel.assetLibrary.refreshAssetLibrary()
                                    }
                                )
                            }
                            SYSTEM_SRC_FOLDER_ID -> {
                                AppMenuItemRow(
                                    title = stringResource(Res.string.view_folder_new_title),
                                    icon = Icons.Default.CreateNewFolder,
                                    onClick = {
                                        onDismiss()
                                        Toast.show(srcReadOnlyHint, ToastType.INFO)
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_expand_all),
                                    icon = Icons.Default.UnfoldMore,
                                    onClick = {
                                        onDismiss()
                                        viewModel.gameExport.expandAllSrcFolders()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_collapse_all),
                                    icon = Icons.Default.UnfoldLess,
                                    onClick = {
                                        onDismiss()
                                        viewModel.gameExport.collapseAllSrcFolders()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.view_folder_reveal_explorer),
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    onClick = {
                                        onDismiss()
                                        viewModel.gameExport.revealExportSrcInExplorer()
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_context_refresh),
                                    icon = Icons.Default.Refresh,
                                    onClick = {
                                        onDismiss()
                                        viewModel.gameExport.refreshExportSrcTree(
                                            promptActivationIfUnconfigured = false,
                                            expandSystemSrcFolder = true
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            @Composable
            fun RenderRootHeaderWithMenu(
                rootScope: String,
                content: @Composable () -> Unit
            ) {
                var showHeaderMenu by remember(rootScope) { mutableStateOf(false) }
                var headerMenuAnchor by remember(rootScope) { mutableStateOf(Offset.Zero) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(rootScope) {
                            awaitPointerEventScope {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    if (ev.type == PointerEventType.Press && ev.buttons.isSecondaryPressed) {
                                        headerMenuAnchor = ev.changes.firstOrNull()?.position ?: Offset.Zero
                                        showHeaderMenu = true
                                    }
                                }
                            }
                        }
                ) {
                    content()
                    RootScopeContextMenu(
                        rootScope = rootScope,
                        expanded = showHeaderMenu,
                        anchorOffset = headerMenuAnchor,
                        onDismiss = { showHeaderMenu = false }
                    )
                }
            }

            @Composable
            fun RenderNodeList(
                nodes: List<ViewTreeNode>,
                listState: LazyListState,
                rootScope: String?,
                emptyText: String,
                modifier: Modifier = Modifier
            ) {
                var showBlankMenu by remember(rootScope) { mutableStateOf(false) }
                var blankMenuAnchor by remember(rootScope) { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .focusable()
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                focusCoordinator?.activeNonTextFocusOwner = focusOwnerToken
                            } else if (focusCoordinator?.activeNonTextFocusOwner === focusOwnerToken) {
                                focusCoordinator.activeNonTextFocusOwner = null
                            }
                        }
                        .pointerInput(rootScope, nodes.size) {
                            awaitPointerEventScope {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    if (ev.type == PointerEventType.Press) {
                                        viewModel.pageManager.setFocusArea(UIStudioFocusArea.VIEWS_PANEL)
                                        focusCoordinator?.activeNonTextFocusOwner = focusOwnerToken
                                        runCatching { focusRequester.requestFocus() }
                                        if (ev.buttons.isSecondaryPressed && rootScope != null) {
                                            val pos = ev.changes.firstOrNull()?.position ?: Offset.Zero
                                            val lastItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()
                                            val isBlankSpace = nodes.isEmpty() ||
                                                lastItem == null ||
                                                pos.y > (lastItem.offset + lastItem.size)
                                            if (isBlankSpace) {
                                                blankMenuAnchor = pos
                                                showBlankMenu = true
                                            }
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    if (nodes.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = emptyText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = spacing.small),
                            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                        ) {
                            items(
                                items = nodes,
                                key = { node ->
                                    when (node) {
                                        is ViewTreeNode.SystemAssetsFolderNode -> "sys_assets"
                                        is ViewTreeNode.SystemSrcFolderNode -> "sys_src"
                                        is ViewTreeNode.FolderNode -> "folder_${node.folder.id}"
                                        is ViewTreeNode.PageNode -> "page_${node.page.id}"
                                        is ViewTreeNode.AssetFolderNode -> "asset_folder_${node.folder.id}"
                                        is ViewTreeNode.AssetItemNode -> "asset_item_${node.item.hash}_${node.item.relativePath}"
                                        is ViewTreeNode.SrcEntryNode -> "src_entry_${node.entry.relativePath}"
                                    }
                                }
                            ) { node ->
                                when (node) {
                                    is ViewTreeNode.SystemAssetsFolderNode,
                                    is ViewTreeNode.SystemSrcFolderNode -> Unit
                                    is ViewTreeNode.AssetFolderNode -> {
                                        UIStudioViewFolderRow(
                                            folder = UIViewFolder(id = node.folder.id, name = node.folder.name),
                                            depth = node.depth,
                                            itemCount = node.count,
                                            isExpanded = state.expandedFolderIds.contains(node.folder.id),
                                            isDragHovered = false,
                                            isSystemFolder = false,
                                            onToggleExpand = { viewModel.assetLibrary.toggleFolderExpanded(node.folder.id) },
                                            onNewSubFolder = {
                                                newAssetFolderParentId = node.folder.id
                                                showNewAssetFolderDialog = true
                                            },
                                            onRename = { renamingAssetFolderTarget = node.folder },
                                            onDelete = { deletingAssetFolderTarget = node.folder },
                                            onBoundsChanged = {},
                                            onRevealInExplorer = { viewModel.assetLibrary.revealFolderInExplorer(node.folder.id) }
                                        )
                                    }
                                    is ViewTreeNode.AssetItemNode -> {
                                        UIStudioAssetTreeLeafItem(
                                            item = node.item,
                                            isSelected = state.selectedAssetHashes.contains(node.item.hash),
                                            indentPadding = 0.dp,
                                            contentIndentPadding = spacing.medium * node.depth + spacing.iconCompactSize + spacing.extraSmall + spacing.extraSmall,
                                            viewModel = viewModel,
                                            templateRepo = templateRepo,
                                            allVisibleHashes = allVisibleAssetHashes,
                                            onRename = { renamingAssetTarget = it },
                                            onDelete = { deletingAssetTarget = it },
                                            onSelect = { isCtrl, isShift ->
                                                viewModel.gameExport.clearSrcFileSelection()
                                                viewModel.assetLibrary.selectAsset(
                                                    assetHash = node.item.hash,
                                                    isCtrlOrCmd = isCtrl,
                                                    isShift = isShift,
                                                    visibleAssetHashes = allVisibleAssetHashes
                                                )
                                                viewModel.viewport.ensureLeftPreviewVisible()
                                            },
                                            onDragHover = { rootPos ->
                                                val liveState = viewModel.state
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
                                                if (isOverCanvas && liveState.draggedAssetHash != null) {
                                                    val currentScale = liveState.scale.coerceAtLeast(0.01f)
                                                    val logicalX = (((lastPos.x - canvasRect.left) - liveState.panOffset.x) / currentScale) / density
                                                    val logicalY = (((lastPos.y - canvasRect.top) - liveState.panOffset.y) / currentScale) / density
                                                    viewModel.assetLibrary.addAssetToCanvas(
                                                        node.item,
                                                        logicalX,
                                                        logicalY,
                                                        templateRepo
                                                    )
                                                }
                                                viewModel.assetLibrary.setDraggedAssetHash(null)
                                                viewModel.viewport.setCanvasDragHovered(false)
                                            }
                                        )
                                    }
                                    is ViewTreeNode.SrcEntryNode -> {
                                        UIStudioSrcEntryRow(
                                            entry = node.entry,
                                            depth = node.depth,
                                            isExpanded = state.expandedSrcFolderPaths.contains(node.entry.relativePath),
                                            isSelected = state.selectedSrcFilePath == node.entry.relativePath,
                                            onClick = {
                                                if (node.entry.isDirectory) {
                                                    viewModel.gameExport.toggleSrcFolderExpanded(node.entry.relativePath)
                                                } else {
                                                    viewModel.gameExport.selectSrcFile(node.entry.relativePath)
                                                }
                                            }
                                        )
                                    }
                                    is ViewTreeNode.FolderNode -> {
                                        UIStudioViewFolderRow(
                                            folder = node.folder,
                                            depth = node.depth,
                                            itemCount = node.count,
                                            isExpanded = state.expandedViewFolderIds.contains(node.folder.id),
                                            isDragHovered = state.hoveredViewFolderId == node.folder.id,
                                            isSelected = node.folder.id in state.selectedViewFolderIds,
                                            onSelect = { isCtrlOrCmd, isShift ->
                                                viewModel.gameExport.clearSrcFileSelection()
                                                viewModel.pageManager.selectViewFolderWithModifiers(
                                                    folderId = node.folder.id,
                                                    isCtrlOrCmd = isCtrlOrCmd,
                                                    isShift = isShift,
                                                    visibleTreeKeys = visibleViewTreeKeys
                                                )
                                            },
                                            onPrepareContextMenu = {
                                                viewModel.pageManager.ensureViewFolderSelectedForContextMenu(node.folder.id)
                                            },
                                            isBatchContext = totalSelectedCount > 1 && node.folder.id in state.selectedViewFolderIds,
                                            selectedCount = totalSelectedCount,
                                            onBatchMoveToFolder = { showBatchMoveDialog = true },
                                            onSelectAll = { viewModel.pageManager.selectAllViewTreeItems(visibleViewTreeKeys) },
                                            onClearSelection = { viewModel.pageManager.clearViewSelection() },
                                            onBatchDelete = { viewModel.pageManager.requestDeleteViewSelection(state.selectedViewIds, state.selectedViewFolderIds) },
                                            onToggleExpand = { viewModel.pageManager.toggleViewFolderExpand(node.folder.id) },
                                            onNewSubFolder = { viewModel.pageManager.openNewViewFolderDialog(node.folder.id) },
                                            onRename = { viewModel.pageManager.startRenameViewFolder(node.folder) },
                                            onDelete = { viewModel.pageManager.requestDeleteViewFolder(node.folder) },
                                            onBoundsChanged = { rect -> folderBoundsMap[node.folder.id] = rect },
                                            onRevealInExplorer = { viewModel.pageManager.revealViewFolderInExplorer(node.folder.id) }
                                        )
                                    }
                                    is ViewTreeNode.PageNode -> {
                                        UIStudioViewRowItem(
                                            page = node.page,
                                            isSelected = node.page.id in state.selectedViewIds ||
                                                (totalSelectedCount == 0 && node.page.id == state.currentViewId),
                                            canDelete = true,
                                            viewModel = viewModel,
                                            templateRepo = templateRepo,
                                            depth = node.depth,
                                            selectedCount = totalSelectedCount,
                                            isBatchContext = totalSelectedCount > 1 && node.page.id in state.selectedViewIds,
                                            onSelect = { isCtrlOrCmd, isShift ->
                                                viewModel.gameExport.clearSrcFileSelection()
                                                viewModel.pageManager.selectViewWithModifiers(
                                                    viewId = node.page.id,
                                                    isCtrlOrCmd = isCtrlOrCmd,
                                                    isShift = isShift,
                                                    visibleTreeKeys = visibleViewTreeKeys
                                                )
                                            },
                                            onPrepareContextMenu = {
                                                viewModel.pageManager.ensureViewSelectedForContextMenu(node.page.id)
                                            },
                                            onBatchMoveToFolder = { showBatchMoveDialog = true },
                                            onSelectAll = { viewModel.pageManager.selectAllViewTreeItems(visibleViewTreeKeys) },
                                            onClearSelection = { viewModel.pageManager.clearViewSelection() },
                                            onBatchDelete = { viewModel.pageManager.requestDeleteViewSelection(state.selectedViewIds, state.selectedViewFolderIds) },
                                            isActiveView = node.page.id == state.currentViewId
                                        )
                                    }
                                }
                            }
                        }

                        VerticalScrollbarAdapter(
                            scrollState = listState,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                        )
                    }

                    if (rootScope != null) {
                        RootScopeContextMenu(
                            rootScope = rootScope,
                            expanded = showBlankMenu,
                            anchorOffset = blankMenuAnchor,
                            onDismiss = { showBlankMenu = false }
                        )
                    }
                }
            }

            if (state.viewSearchQuery.isNotBlank()) {
                RenderNodeList(
                    nodes = searchNodes,
                    listState = searchListState,
                    rootScope = null,
                    emptyText = stringResource(Res.string.uistudio_views_no_match),
                    modifier = Modifier.weight(1f)
                )
            } else {
                val isViewsExpanded = state.expandedViewFolderIds.contains(SYSTEM_VIEWS_FOLDER_ID)
                val isResExpanded = state.expandedViewFolderIds.contains(SYSTEM_ASSETS_FOLDER_ID)
                val isSrcExpanded = state.expandedViewFolderIds.contains(SYSTEM_SRC_FOLDER_ID) && state.srcDirectoryLabel != null

                val baseOrder = listOf(SYSTEM_VIEWS_FOLDER_ID, SYSTEM_ASSETS_FOLDER_ID, SYSTEM_SRC_FOLDER_ID)
                val activeRootId = when {
                    isViewsExpanded -> SYSTEM_VIEWS_FOLDER_ID
                    isResExpanded -> SYSTEM_ASSETS_FOLDER_ID
                    isSrcExpanded -> SYSTEM_SRC_FOLDER_ID
                    else -> null
                }
                val orderedRoots = if (activeRootId != null) {
                    listOf(activeRootId) + baseOrder.filter { it != activeRootId }
                } else {
                    baseOrder
                }

                orderedRoots.forEach { rootId ->
                    when (rootId) {
                        SYSTEM_VIEWS_FOLDER_ID -> {
                            RenderRootHeaderWithMenu(rootScope = SYSTEM_VIEWS_FOLDER_ID) {
                                UIStudioViewFolderRow(
                                    folder = UIViewFolder(
                                        id = SYSTEM_VIEWS_FOLDER_ID,
                                        name = stringResource(Res.string.uistudio_root_view_title)
                                    ),
                                    depth = 0,
                                    itemCount = allPages.size,
                                    isExpanded = isViewsExpanded,
                                    isDragHovered = false,
                                    isSystemFolder = true,
                                    leadingIcon = Icons.Default.Layers,
                                    onToggleExpand = { toggleAccordionRoot(SYSTEM_VIEWS_FOLDER_ID) },
                                    onNewSubFolder = {},
                                    onRename = {},
                                    onDelete = {},
                                    onBoundsChanged = {}
                                )
                            }
                            if (isViewsExpanded) {
                                RenderNodeList(
                                    nodes = viewTreeNodes,
                                    listState = viewListState,
                                    rootScope = SYSTEM_VIEWS_FOLDER_ID,
                                    emptyText = stringResource(Res.string.uistudio_views_empty),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        SYSTEM_ASSETS_FOLDER_ID -> {
                            RenderRootHeaderWithMenu(rootScope = SYSTEM_ASSETS_FOLDER_ID) {
                                UIStudioViewFolderRow(
                                    folder = UIViewFolder(
                                        id = SYSTEM_ASSETS_FOLDER_ID,
                                        name = stringResource(Res.string.uistudio_root_res_title)
                                    ),
                                    depth = 0,
                                    itemCount = allAssets.size,
                                    isExpanded = isResExpanded,
                                    isDragHovered = false,
                                    isSystemFolder = true,
                                    leadingIcon = Icons.Default.Inventory2,
                                    onToggleExpand = { toggleAccordionRoot(SYSTEM_ASSETS_FOLDER_ID) },
                                    onNewSubFolder = {},
                                    onRename = {},
                                    onDelete = {},
                                    onBoundsChanged = {}
                                )
                            }
                            if (isResExpanded) {
                                RenderNodeList(
                                    nodes = resTreeNodes,
                                    listState = resListState,
                                    rootScope = SYSTEM_ASSETS_FOLDER_ID,
                                    emptyText = stringResource(Res.string.uistudio_views_no_match),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        SYSTEM_SRC_FOLDER_ID -> {
                            RenderRootHeaderWithMenu(rootScope = SYSTEM_SRC_FOLDER_ID) {
                                UIStudioViewFolderRow(
                                    folder = UIViewFolder(
                                        id = SYSTEM_SRC_FOLDER_ID,
                                        name = stringResource(Res.string.uistudio_root_src_title)
                                    ),
                                    depth = 0,
                                    itemCount = allSrcEntries.count { !it.isDirectory },
                                    isExpanded = isSrcExpanded,
                                    isDragHovered = false,
                                    isSystemFolder = true,
                                    leadingIcon = Icons.Default.Code,
                                    isLocked = state.srcDirectoryLabel == null,
                                    onToggleExpand = {
                                        if (state.srcDirectoryLabel == null) {
                                            viewModel.gameExport.refreshExportSrcTree(
                                                promptActivationIfUnconfigured = true,
                                                expandSystemSrcFolder = true
                                            )
                                        } else {
                                            toggleAccordionRoot(SYSTEM_SRC_FOLDER_ID)
                                        }
                                    },
                                    onNewSubFolder = {},
                                    onRename = {},
                                    onDelete = {},
                                    onBoundsChanged = {}
                                )
                            }
                            if (isSrcExpanded) {
                                RenderNodeList(
                                    nodes = srcTreeNodes,
                                    listState = srcListState,
                                    rootScope = SYSTEM_SRC_FOLDER_ID,
                                    emptyText = stringResource(Res.string.uistudio_views_no_match),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (activeRootId == null) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    if (showBatchMoveDialog && totalSelectedCount > 0) {
        val disabledFolderIds = remember(state.selectedViewFolderIds, allFolders) {
            val result = mutableSetOf<String>()
            fun collectDescendants(folderId: String) {
                if (result.add(folderId)) {
                    allFolders.filter { it.parentId == folderId }.forEach { collectDescendants(it.id) }
                }
            }
            state.selectedViewFolderIds.forEach { collectDescendants(it) }
            result
        }
        UIStudioViewsBatchMoveDialog(
            selectedCount = totalSelectedCount,
            folders = allFolders,
            disabledFolderIds = disabledFolderIds,
            onSelectFolder = { targetFolderId ->
                showBatchMoveDialog = false
                viewModel.pageManager.moveViewsAndFoldersToFolder(
                    state.selectedViewIds,
                    state.selectedViewFolderIds,
                    targetFolderId,
                    templateRepo
                )
            },
            onDismiss = { showBatchMoveDialog = false }
        )
    }

    if (renamingAssetTarget != null) {
        val target = renamingAssetTarget!!
        UIStudioRenameDialog(
            title = "重命名素材",
            initialName = target.name,
            onDismiss = { renamingAssetTarget = null },
            onConfirm = { newName ->
                scope.launch {
                    viewModel.assetLibrary.commitRenameAsset(target.hash, newName)
                }
                renamingAssetTarget = null
            }
        )
    }

    if (deletingAssetTarget != null) {
        val target = deletingAssetTarget!!
        AppConfirmDialog(
            title = "删除素材",
            message = "确定删除素材 \"${target.name}\" 吗？",
            isDestructive = true,
            onConfirm = {
                viewModel.assetLibrary.deleteAsset(target.hash)
                deletingAssetTarget = null
            },
            onDismiss = { deletingAssetTarget = null }
        )
    }

    if (showNewAssetFolderDialog) {
        UIStudioRenameDialog(
            title = if (newAssetFolderParentId != null) {
                stringResource(Res.string.uistudio_asset_folder_new_sub)
            } else {
                stringResource(Res.string.uistudio_asset_folder_new)
            },
            initialName = "",
            onDismiss = {
                showNewAssetFolderDialog = false
                newAssetFolderParentId = null
            },
            onConfirm = { name ->
                viewModel.assetLibrary.createAssetFolder(name, newAssetFolderParentId)
                showNewAssetFolderDialog = false
                newAssetFolderParentId = null
            }
        )
    }

    renamingAssetFolderTarget?.let { folder ->
        UIStudioRenameDialog(
            title = stringResource(Res.string.uistudio_asset_folder_rename),
            initialName = folder.name,
            onDismiss = { renamingAssetFolderTarget = null },
            onConfirm = { newName ->
                viewModel.assetLibrary.commitRenameFolder(folder.id, newName)
                renamingAssetFolderTarget = null
            }
        )
    }

    deletingAssetFolderTarget?.let { folder ->
        AppConfirmDialog(
            title = stringResource(Res.string.uistudio_asset_folder_delete_title),
            message = stringResource(Res.string.uistudio_asset_folder_delete_msg, folder.name),
            confirmText = stringResource(Res.string.action_delete),
            isDestructive = true,
            onConfirm = {
                viewModel.assetLibrary.deleteAssetFolder(folder.id)
                deletingAssetFolderTarget = null
            },
            onDismiss = { deletingAssetFolderTarget = null }
        )
    }

    UIStudioViewsPanelDialogs(
        viewModel = viewModel,
        templateRepo = templateRepo
    )
}
