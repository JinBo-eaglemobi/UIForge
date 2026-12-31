package com.uiforge.ui.projectmanager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getPlatform
import com.uiforge.model.app.UIModule
import com.uiforge.model.gameproject.GameProjectInfo
import com.uiforge.service.archive.ProjectArchiveService
import com.uiforge.service.mcp.UiRoadmapRegistry
import com.uiforge.state.ui.ProjectState
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppSearchField
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.component.tip
import com.uiforge.ui.dialog.archive.ProjectExportDialog
import com.uiforge.ui.dialog.archive.ProjectImportDialog
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import com.uiforge.utils.rememberFilePicker
import com.uiforge.viewmodel.AppViewModel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.archive_import_pick_dialog_title
import uiforge.composeapp.generated.resources.archive_not_supported
import uiforge.composeapp.generated.resources.dialog_action_delete
import uiforge.composeapp.generated.resources.dialog_delete_failed
import uiforge.composeapp.generated.resources.dialog_delete_message
import uiforge.composeapp.generated.resources.dialog_delete_queued
import uiforge.composeapp.generated.resources.dialog_delete_title
import uiforge.composeapp.generated.resources.gp_card_delete
import uiforge.composeapp.generated.resources.gp_clone_cancel
import uiforge.composeapp.generated.resources.gp_delete_confirm_message
import uiforge.composeapp.generated.resources.gp_delete_confirm_title
import uiforge.composeapp.generated.resources.gp_delete_delete_files
import uiforge.composeapp.generated.resources.home_refresh_success
import uiforge.composeapp.generated.resources.pm_action_import
import uiforge.composeapp.generated.resources.pm_action_new_game
import uiforge.composeapp.generated.resources.pm_action_refresh
import uiforge.composeapp.generated.resources.pm_empty_desc
import uiforge.composeapp.generated.resources.pm_empty_title
import uiforge.composeapp.generated.resources.pm_filter_all
import uiforge.composeapp.generated.resources.pm_filter_game
import uiforge.composeapp.generated.resources.pm_filter_ui
import uiforge.composeapp.generated.resources.pm_nav_cloud
import uiforge.composeapp.generated.resources.pm_nav_projects
import uiforge.composeapp.generated.resources.pm_nav_settings
import uiforge.composeapp.generated.resources.pm_search_empty_desc
import uiforge.composeapp.generated.resources.pm_search_empty_title
import uiforge.composeapp.generated.resources.pm_search_placeholder
import uiforge.composeapp.generated.resources.pm_window_title

/**
 * IDEA 风格项目管理主界面（替代原大厅 HomeScreen）。
 * - 宽屏（>= 640dp，典型 PC 桌面项目管理窗口）：左侧导航栏 + 右侧搜索/筛选/垂直项目列表；
 * - 窄屏（< 640dp，移动端/小窗 Web）：紧凑单栏顶部栏 + 搜索/筛选/垂直项目列表。
 *
 * 注意：原位于 HomeScreen 内的 `PendingDeletionService.resumePendingDeletions()`
 * 已提升至进程级 [com.uiforge.service.app.AppBootstrapCoordinator]，不随界面显示/隐藏启停。
 */
@Composable
fun ProjectManagerScreen(
    appViewModel: AppViewModel,
    templateRepo: TemplateRepository,
    gameProjects: List<GameProjectInfo>,
    onRefreshGameProjects: () -> Unit,
    onOpenUiModule: (projectName: String, projectState: ProjectState) -> Unit,
    onOpenGameProject: (GameProjectInfo) -> Unit,
    onCreateGameProject: () -> Unit,
    onDeleteGameProject: (String, Boolean) -> Unit,
    onOpenCloudAssets: () -> Unit,
    onOpenMcpDialog: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit
) {
    var activeTab by remember { mutableStateOf(ProjectManagerTab.PROJECTS) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ProjectManagerFilter.ALL) }

    var templatesList by remember { mutableStateOf(emptyList<Pair<String, ProjectState>>()) }
    val coroutineScope = rememberCoroutineScope()
    var moduleToDelete by remember { mutableStateOf<UIModule?>(null) }
    var projectToDelete by remember { mutableStateOf<GameProjectInfo?>(null) }
    var moduleToExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var importArchivePath by remember { mutableStateOf<String?>(null) }

    val generatingProjects by UiRoadmapRegistry.generatingProjects.collectAsState()

    val refreshSuccessMsg = stringResource(Res.string.home_refresh_success)
    val notSupportedMsg = stringResource(Res.string.archive_not_supported)
    val deleteQueuedMsg = stringResource(Res.string.dialog_delete_queued)
    val deleteFailedMsg = stringResource(Res.string.dialog_delete_failed)

    val pickImportArchive = rememberFilePicker(
        title = stringResource(Res.string.archive_import_pick_dialog_title),
        isFolder = false,
        extensions = listOf("zip", "uiforge")
    ) { path ->
        if (!path.isNullOrBlank()) {
            importArchivePath = path
        }
    }

    val triggerImport: () -> Unit = {
        if (!ProjectArchiveService.isSupported) {
            Toast.show(notSupportedMsg, ToastType.INFO)
        } else {
            pickImportArchive()
        }
    }

    val triggerRefresh: () -> Unit = {
        coroutineScope.launch {
            templatesList = templateRepo.getTemplates()
            onRefreshGameProjects()
            Toast.show(refreshSuccessMsg, ToastType.SUCCESS)
        }
    }

    // 界面显示时扫描最新物理磁盘模板与游戏项目列表
    LaunchedEffect(Unit) {
        templatesList = templateRepo.getTemplates()
        onRefreshGameProjects()
    }

    // 监听外部手动刷新事件
    LaunchedEffect(Unit) {
        appViewModel.refreshHomeEvent.collect {
            templatesList = templateRepo.getTemplates()
            onRefreshGameProjects()
            Toast.show(refreshSuccessMsg, ToastType.SUCCESS)
        }
    }

    // 监听外部导入工程压缩包事件
    LaunchedEffect(Unit) {
        appViewModel.importProjectEvent.collect {
            triggerImport()
        }
    }

    val allEntries = remember(templatesList, gameProjects) {
        val gameEntries = gameProjects.map { ProjectManagerEntry.GameProjectEntry(it) }
        val uiEntries = templatesList.map { (name, state) ->
            ProjectManagerEntry.UiModuleEntry(UIModule(id = name, nameStr = name, projectState = state))
        }
        gameEntries + uiEntries
    }

    val uiModuleCount = remember(allEntries) { allEntries.count { !it.isGameProject } }
    val gameProjectCount = remember(allEntries) { allEntries.count { it.isGameProject } }

    val filteredEntries = remember(allEntries, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase()
        allEntries.filter { entry ->
            val passFilter = when (activeFilter) {
                ProjectManagerFilter.ALL -> true
                ProjectManagerFilter.UI_MODULE -> !entry.isGameProject
                ProjectManagerFilter.GAME_PROJECT -> entry.isGameProject
            }
            val passQuery = q.isEmpty() ||
                entry.title.lowercase().contains(q) ||
                entry.subtitle.lowercase().contains(q)
            passFilter && passQuery
        }
    }

    val spacing = LocalAppSpacing.current
    val extensionRegistry = com.uiforge.extension.LocalAppExtensionRegistry.current
    val chromeWrappers = remember(extensionRegistry) {
        extensionRegistry.getWrappers(com.uiforge.extension.AppExtensionSlots.TOP_BAR_CONTAINER)
    }
    val chromeRightItems = remember(extensionRegistry) {
        extensionRegistry.mergeOrdered(
            slot = com.uiforge.extension.AppExtensionSlots.TOP_BAR_RIGHT_ITEMS,
            baseItems = emptyList()
        ).filter { it.id == "desktop_window_controls" }
    }
    val hasDesktopChrome = chromeWrappers.isNotEmpty() || chromeRightItems.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (hasDesktopChrome) {
            val chromeBarContent: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(Modifier.width(spacing.medium))
                    Text(
                        text = stringResource(Res.string.pm_window_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    chromeRightItems.forEach { item ->
                        item.content()
                    }
                }
            }
            val wrappedChrome = chromeWrappers.fold(chromeBarContent) { acc, wrapper ->
                { wrapper.Wrap(acc) }
            }
            wrappedChrome()
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val isWide = maxWidth >= 640.dp

        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                ProjectManagerSidebar(
                    activeTab = activeTab,
                    onSelectTab = { activeTab = it },
                    onOpenCloudAssets = onOpenCloudAssets,
                    onOpenMcpDialog = onOpenMcpDialog,
                    onOpenSettings = onOpenSettings,
                    onOpenHelp = onOpenHelp
                )
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (activeTab) {
                        ProjectManagerTab.PROJECTS -> ProjectsListPane(
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            activeFilter = activeFilter,
                            onFilterChange = { activeFilter = it },
                            totalCount = allEntries.size,
                            uiCount = uiModuleCount,
                            gameCount = gameProjectCount,
                            entries = filteredEntries,
                            generatingProjects = generatingProjects,
                            onNewGameProject = onCreateGameProject,
                            onImportArchive = triggerImport,
                            onRefresh = triggerRefresh,
                            onOpenEntry = { entry ->
                                when (entry) {
                                    is ProjectManagerEntry.GameProjectEntry -> onOpenGameProject(entry.info)
                                    is ProjectManagerEntry.UiModuleEntry -> {
                                        coroutineScope.launch {
                                            val diskTemplates = templateRepo.getTemplates()
                                            val targetName = entry.module.nameStr ?: entry.module.id
                                            val freshState = diskTemplates.find { it.first == targetName }?.second
                                                ?: entry.module.projectState!!
                                            onOpenUiModule(targetName, freshState)
                                        }
                                    }
                                }
                            },
                            onOpenDir = { entry ->
                                when (entry) {
                                    is ProjectManagerEntry.GameProjectEntry -> getPlatform().openInFileExplorer(entry.info.localPath)
                                    is ProjectManagerEntry.UiModuleEntry -> {
                                        coroutineScope.launch { templateRepo.openFileDir(entry.module) }
                                    }
                                }
                            },
                            onExportUiModule = { module ->
                                coroutineScope.launch {
                                    val resolvedDir = templateRepo.resolveProjectPhysicalDir(module.id)
                                    moduleToExport = (module.nameStr ?: module.id) to resolvedDir
                                }
                            },
                            onDeleteEntry = { entry ->
                                when (entry) {
                                    is ProjectManagerEntry.GameProjectEntry -> projectToDelete = entry.info
                                    is ProjectManagerEntry.UiModuleEntry -> moduleToDelete = entry.module
                                }
                            },
                            isCompactHeader = false
                        )
                    }
                }
            }
        } else {
            // 移动端 / 窄屏单栏模式
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = spacing.medium, vertical = spacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    CompactTabChip(
                        label = stringResource(Res.string.pm_nav_projects),
                        selected = true,
                        onClick = { activeTab = ProjectManagerTab.PROJECTS }
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    AppIconButton(
                        onClick = onCreateGameProject,
                        modifier = Modifier.tip(stringResource(Res.string.pm_action_new_game))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(Res.string.pm_action_new_game),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AppIconButton(
                        onClick = triggerImport,
                        modifier = Modifier.tip(stringResource(Res.string.pm_action_import))
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileUpload,
                            contentDescription = stringResource(Res.string.pm_action_import),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AppIconButton(
                        onClick = onOpenCloudAssets,
                        modifier = Modifier.tip(stringResource(Res.string.pm_nav_cloud))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cloud,
                            contentDescription = stringResource(Res.string.pm_nav_cloud),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AppIconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.tip(stringResource(Res.string.pm_nav_settings))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(Res.string.pm_nav_settings),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (activeTab) {
                        ProjectManagerTab.PROJECTS -> ProjectsListPane(
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            activeFilter = activeFilter,
                            onFilterChange = { activeFilter = it },
                            totalCount = allEntries.size,
                            uiCount = uiModuleCount,
                            gameCount = gameProjectCount,
                            entries = filteredEntries,
                            generatingProjects = generatingProjects,
                            onNewGameProject = onCreateGameProject,
                            onImportArchive = triggerImport,
                            onRefresh = triggerRefresh,
                            onOpenEntry = { entry ->
                                when (entry) {
                                    is ProjectManagerEntry.GameProjectEntry -> onOpenGameProject(entry.info)
                                    is ProjectManagerEntry.UiModuleEntry -> {
                                        coroutineScope.launch {
                                            val diskTemplates = templateRepo.getTemplates()
                                            val targetName = entry.module.nameStr ?: entry.module.id
                                            val freshState = diskTemplates.find { it.first == targetName }?.second
                                                ?: entry.module.projectState!!
                                            onOpenUiModule(targetName, freshState)
                                        }
                                    }
                                }
                            },
                            onOpenDir = { entry ->
                                when (entry) {
                                    is ProjectManagerEntry.GameProjectEntry -> getPlatform().openInFileExplorer(entry.info.localPath)
                                    is ProjectManagerEntry.UiModuleEntry -> {
                                        coroutineScope.launch { templateRepo.openFileDir(entry.module) }
                                    }
                                }
                            },
                            onExportUiModule = { module ->
                                coroutineScope.launch {
                                    val resolvedDir = templateRepo.resolveProjectPhysicalDir(module.id)
                                    moduleToExport = (module.nameStr ?: module.id) to resolvedDir
                                }
                            },
                            onDeleteEntry = { entry ->
                                when (entry) {
                                    is ProjectManagerEntry.GameProjectEntry -> projectToDelete = entry.info
                                    is ProjectManagerEntry.UiModuleEntry -> moduleToDelete = entry.module
                                }
                            },
                            isCompactHeader = true
                        )
                    }
                }
            }
        }
        }
    }

    // 模板删除确认对话框
    moduleToDelete?.let { module ->
        val title = if (module.nameRes != null) stringResource(module.nameRes) else module.nameStr ?: "Unknown"
        AppConfirmDialog(
            title = stringResource(Res.string.dialog_delete_title),
            message = "${stringResource(Res.string.dialog_delete_message)}\n($title)",
            confirmText = stringResource(Res.string.dialog_action_delete),
            isDestructive = true,
            onConfirm = {
                val targetId = module.id
                moduleToDelete = null
                coroutineScope.launch {
                    val enqueued = templateRepo.deleteTemplate(targetId)
                    if (enqueued) {
                        templatesList = templatesList.filterNot { it.first == targetId }
                        Toast.show(deleteQueuedMsg, ToastType.SUCCESS)
                    } else {
                        Toast.show(deleteFailedMsg, ToastType.ERROR)
                    }
                }
            },
            onDismiss = { moduleToDelete = null }
        )
    }

    // 游戏项目移除确认对话框（默认仅移除注册记录；可勾选同时删除磁盘目录）
    projectToDelete?.let { info ->
        val deleteFilesOnDisk = remember(info.id) { mutableStateOf(false) }
        AppDraggableAlertDialog(
            onDismissRequest = { projectToDelete = null },
            modifier = Modifier.width(LocalAppSpacing.current.dialogConfirmWidth),
            title = { Text(stringResource(Res.string.gp_delete_confirm_title)) },
            text = {
                Column {
                    Text(stringResource(Res.string.gp_delete_confirm_message, info.name))
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { deleteFilesOnDisk.value = !deleteFilesOnDisk.value }
                    ) {
                        Checkbox(
                            checked = deleteFilesOnDisk.value,
                            onCheckedChange = { deleteFilesOnDisk.value = it }
                        )
                        Text(
                            stringResource(Res.string.gp_delete_delete_files),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteGameProject(info.id, deleteFilesOnDisk.value)
                        projectToDelete = null
                    },
                    shape = AppShapes.medium
                ) {
                    Text(stringResource(Res.string.gp_card_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { projectToDelete = null }, shape = AppShapes.medium) {
                    Text(stringResource(Res.string.gp_clone_cancel))
                }
            }
        )
    }

    // 工程压缩包导出弹窗
    moduleToExport?.let { (name, dir) ->
        ProjectExportDialog(
            projectName = name,
            projectDir = dir,
            templateRepo = templateRepo,
            onDismiss = { moduleToExport = null }
        )
    }

    // 工程压缩包导入弹窗
    importArchivePath?.let { path ->
        ProjectImportDialog(
            archivePath = path,
            templateRepo = templateRepo,
            onDismiss = { importArchivePath = null },
            onImportSuccess = { _, _ ->
                coroutineScope.launch {
                    templatesList = templateRepo.getTemplates()
                }
            }
        )
    }
}

@Composable
private fun ProjectsListPane(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    activeFilter: ProjectManagerFilter,
    onFilterChange: (ProjectManagerFilter) -> Unit,
    totalCount: Int,
    uiCount: Int,
    gameCount: Int,
    entries: List<ProjectManagerEntry>,
    generatingProjects: Map<String, String>,
    onNewGameProject: () -> Unit,
    onImportArchive: () -> Unit,
    onRefresh: () -> Unit,
    onOpenEntry: (ProjectManagerEntry) -> Unit,
    onOpenDir: (ProjectManagerEntry) -> Unit,
    onExportUiModule: (UIModule) -> Unit,
    onDeleteEntry: (ProjectManagerEntry) -> Unit,
    isCompactHeader: Boolean
) {
    val spacing = LocalAppSpacing.current
    val listState = rememberLazyListState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.large, vertical = spacing.medium),
        verticalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        // 顶部搜索与操作工具栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            AppSearchField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = stringResource(Res.string.pm_search_placeholder),
                modifier = Modifier.weight(1f)
            )
            if (!isCompactHeader) {
                AppButton(
                    onClick = onNewGameProject,
                    text = stringResource(Res.string.pm_action_new_game),
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.OUTLINED,
                    icon = Icons.Default.Add
                )
                AppButton(
                    onClick = onImportArchive,
                    text = stringResource(Res.string.pm_action_import),
                    tier = AppButtonTier.COMPACT,
                    variant = AppButtonVariant.OUTLINED,
                    icon = Icons.Default.FileUpload
                )
            }
            AppIconButton(
                onClick = onRefresh,
                modifier = Modifier.tip(stringResource(Res.string.pm_action_refresh))
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(Res.string.pm_action_refresh),
                    modifier = Modifier.size(spacing.iconStandardSize)
                )
            }
        }

        // 类型筛选条（带数量统计）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)
        ) {
            CompactTabChip(
                label = "${stringResource(Res.string.pm_filter_all)} ($totalCount)",
                selected = activeFilter == ProjectManagerFilter.ALL,
                onClick = { onFilterChange(ProjectManagerFilter.ALL) }
            )
            CompactTabChip(
                label = "${stringResource(Res.string.pm_filter_ui)} ($uiCount)",
                selected = activeFilter == ProjectManagerFilter.UI_MODULE,
                onClick = { onFilterChange(ProjectManagerFilter.UI_MODULE) }
            )
            CompactTabChip(
                label = "${stringResource(Res.string.pm_filter_game)} ($gameCount)",
                selected = activeFilter == ProjectManagerFilter.GAME_PROJECT,
                onClick = { onFilterChange(ProjectManagerFilter.GAME_PROJECT) }
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // 项目垂直列表区
        if (entries.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOff,
                        contentDescription = null,
                        modifier = Modifier.size(spacing.iconHeroSize),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                    Text(
                        text = stringResource(
                            if (totalCount == 0) Res.string.pm_empty_title else Res.string.pm_search_empty_title
                        ),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            if (totalCount == 0) Res.string.pm_empty_desc else Res.string.pm_search_empty_desc
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(end = spacing.small),
                    contentPadding = PaddingValues(vertical = spacing.extraSmall),
                    verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)
                ) {
                    items(entries, key = { it.key }) { entry ->
                        val generatingStatus = if (entry is ProjectManagerEntry.UiModuleEntry) {
                            val normalized = entry.title.trim().replace(" ", "_")
                            generatingProjects.entries.firstOrNull { (k, _) ->
                                k == entry.title || k.trim().replace(" ", "_").equals(normalized, ignoreCase = true)
                            }?.value
                        } else null

                        Column(modifier = Modifier.fillMaxWidth()) {
                            ProjectManagerListRow(
                                entry = entry,
                                generatingStatus = generatingStatus,
                                onOpen = { onOpenEntry(entry) },
                                onOpenDir = { onOpenDir(entry) },
                                onExport = if (entry is ProjectManagerEntry.UiModuleEntry) {
                                    { onExportUiModule(entry.module) }
                                } else null,
                                onDelete = { onDeleteEntry(entry) }
                            )
                            if (entry.key != entries.lastOrNull()?.key) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = spacing.medium),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                                )
                            }
                        }
                    }
                }
                VerticalScrollbarAdapter(
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    scrollState = listState
                )
            }
        }
    }
}

@Composable
private fun CompactTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.35f)
        },
        border = if (selected) {
            androidx.compose.foundation.BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
            )
        } else null
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            maxLines = 1
        )
    }
}
