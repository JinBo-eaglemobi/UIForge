package com.uiforge.ui.feature

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.launch
import com.uiforge.model.app.UIModule
import com.uiforge.model.app.AppScreen
import com.uiforge.model.gameproject.GameProjectInfo
import com.uiforge.ui.feature.gameproject.GameProjectCard
import com.uiforge.ui.feature.gameproject.NewGameProjectCard
import com.uiforge.ui.feature.ModuleCard
import com.uiforge.ui.theme.AppShapes
import com.uiforge.viewmodel.AppViewModel
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.state.ui.ProjectState
import com.uiforge.getPlatform
import com.uiforge.service.archive.ProjectArchiveService
import com.uiforge.service.template.PendingDeletionService
import com.uiforge.ui.dialog.archive.ProjectExportDialog
import com.uiforge.ui.dialog.archive.ProjectImportDialog
import com.uiforge.utils.Toast
import com.uiforge.utils.rememberFilePicker
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.dialog.system.AppConfirmDialog
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 应用主界面（首页）。
 * 单一卡片展示模块：新建游戏项目入口卡片、已纳管的游戏项目卡片与
 * UI 模块模板卡片混排在同一条卡片带中，仅通过卡片风格区分类型
 * （游戏项目卡片为 secondaryContainer 色调 + "游戏项目"角标）。
 *
 * @param appViewModel 全局基础 ViewModel。
 * @param templateRepo 模板数据存储库。
 * @param gameProjects 已纳管的游戏项目列表（轻量加载，不提前初始化重型 ViewModel）。
 * @param onRefreshGameProjects 刷新游戏项目列表回调。
 * @param onOpenGameProject 打开游戏项目回调（按需懒初始化 GameProjectViewModel）。
 * @param onDeleteGameProject 删除游戏项目回调。
 */
@Composable
fun HomeScreen(
    appViewModel: AppViewModel,
    templateRepo: TemplateRepository,
    gameProjects: List<GameProjectInfo>,
    onRefreshGameProjects: () -> Unit,
    onOpenGameProject: (GameProjectInfo) -> Unit,
    onDeleteGameProject: (String, Boolean) -> Unit
) {
    var templatesList by remember { mutableStateOf(emptyList<Pair<String, ProjectState>>()) }
    val coroutineScope = rememberCoroutineScope()
    var moduleToDelete by remember { mutableStateOf<UIModule?>(null) }
    var projectToDelete by remember { mutableStateOf<GameProjectInfo?>(null) }
    var moduleToExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var importArchivePath by remember { mutableStateOf<String?>(null) }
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

    // 每次进入大厅时，重新从本地物理磁盘扫描加载最新的模板数据，杜绝脏内存复用
    LaunchedEffect(Unit) {
        PendingDeletionService.resumePendingDeletions()
        templatesList = templateRepo.getTemplates()
        onRefreshGameProjects()
    }

    // 监听顶部导航栏手动刷新大厅事件，重新全量读取模板与项目并提示
    LaunchedEffect(Unit) {
        appViewModel.refreshHomeEvent.collect {
            templatesList = templateRepo.getTemplates()
            onRefreshGameProjects()
            Toast.show(refreshSuccessMsg, ToastType.SUCCESS)
        }
    }

    // 监听导入工程压缩包事件
    LaunchedEffect(Unit) {
        appViewModel.importProjectEvent.collect {
            if (!ProjectArchiveService.isSupported) {
                Toast.show(notSupportedMsg, ToastType.INFO)
            } else {
                pickImportArchive()
            }
        }
    }

    val modules = remember(templatesList) {
        templatesList.map { (name, projectState) ->
            UIModule(id = name, nameStr = name, projectState = projectState)
        }
    }

    // 外层先量取视口尺寸：verticalScroll 内部的 fillMaxSize 高度分量不生效（无限高度约束），
    // 因此必须在滚动容器外获取真实视口高度，用于计算内容区的最小高度
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // 内容区最小高度 = max(保底 440dp, 视口高)：窗口足够高时卡片带整体垂直居中，
        // 窗口过矮时保持 440dp 保底高度，配合垂直滚动保证内容完整可访问
        val contentMinHeight = maxOf(440.dp, maxHeight)

        // 整页垂直可滚动：小窗口下卡片带仍可完整访问
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        ) {
            // 统一卡片展示区：单条卡片带垂直居中
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = contentMinHeight),
                contentAlignment = Alignment.Center
            ) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
                ) {
                    // 新建游戏项目入口（恒显，虚线边框风格）
                    item(key = "new_game_project") {
                        NewGameProjectCard(
                            onCreate = { appViewModel.navigateTo(AppScreen.GAME_PROJECT_MANAGER) }
                        )
                    }

                    // 已纳管游戏项目卡片（secondaryContainer 色调 + 角标区分）
                    items(gameProjects, key = { it.id }) { info ->
                        GameProjectCard(
                            info = info,
                            onOpen = {
                                onOpenGameProject(info)
                                appViewModel.navigateTo(AppScreen.GAME_PROJECT_WORKSPACE)
                            },
                            onOpenFileDir = { getPlatform().openInFileExplorer(info.localPath) },
                            onDelete = { projectToDelete = info }
                        )
                    }

                    // UI 模块模板卡片（原有风格不变）
                    items(modules, key = { it.id }) { module ->
                        ModuleCard(
                            module = module,
                            onOpenWorkspace = {
                                coroutineScope.launch {
                                    // 重新从磁盘读取新鲜的纯净模板数据，避免内存脏数据残留
                                    val diskTemplates = templateRepo.getTemplates()
                                    val targetName = module.nameStr ?: module.id
                                    val freshState = diskTemplates.find { it.first == targetName }?.second ?: module.projectState!!
                                    appViewModel.loadProject(
                                        targetName,
                                        freshState
                                    )
                                    appViewModel.navigateTo(AppScreen.UI_STUDIO)
                                }
                            },
                            onOpenFileDir = {
                                coroutineScope.launch {
                                    templateRepo.openFileDir(module)
                                }
                            },
                            onExport = {
                                coroutineScope.launch {
                                    val resolvedDir = templateRepo.resolveProjectPhysicalDir(module.id)
                                    moduleToExport = (module.nameStr ?: module.id) to resolvedDir
                                }
                            },
                            onDelete = { moduleToDelete = module }
                        )
                    }
                }
            }
        }
    }

    // 模板删除确认对话框：原子移入待删除队列后立即移除 UI 卡片并后台清理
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

    // 游戏项目移除确认对话框（默认仅移除注册记录；可勾选同时删除磁盘上的项目目录）
    projectToDelete?.let { info ->
        // 磁盘删除选项状态：每次弹窗（不同项目）重新打开时重置为不选中，避免误删
        val deleteFilesOnDisk = remember(info.id) { mutableStateOf(false) }
        AppDraggableAlertDialog(
            onDismissRequest = { projectToDelete = null },
            modifier = Modifier.width(LocalAppSpacing.current.dialogConfirmWidth),
            title = { Text(stringResource(Res.string.gp_delete_confirm_title)) },
            text = {
                Column {
                    Text(stringResource(Res.string.gp_delete_confirm_message, info.name))
                    Spacer(Modifier.height(8.dp))
                    // 可选项：同时删除磁盘文件（默认不选中）
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { deleteFilesOnDisk.value = !deleteFilesOnDisk.value }
                    ) {
                        Checkbox(
                            checked = deleteFilesOnDisk.value,
                            onCheckedChange = { deleteFilesOnDisk.value = it }
                        )
                        Text(stringResource(Res.string.gp_delete_delete_files), style = MaterialTheme.typography.bodyMedium)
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
