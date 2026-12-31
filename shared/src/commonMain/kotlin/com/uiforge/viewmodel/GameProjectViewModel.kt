package com.uiforge.viewmodel

import com.uiforge.getCurrentTimeMillis

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.EnvironmentCacheManager
import com.uiforge.manager.GameProjectManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.gameproject.CloneProgress
import com.uiforge.model.gameproject.DebugBridgeMessage
import com.uiforge.model.gameproject.DebugPropertyRow
import com.uiforge.model.gameproject.DebugTreeNode
import com.uiforge.model.gameproject.CloneStep
import com.uiforge.model.gameproject.GameProjectInfo
import com.uiforge.model.gameproject.GitCredentialInfo
import com.uiforge.model.gameproject.GitCredentialMode
import com.uiforge.model.gameproject.GitCredentialSource
import com.uiforge.model.gameproject.InstallChoice
import com.uiforge.model.gameproject.NodeEnvStatus
import com.uiforge.model.gameproject.PnpmDependencyStatus
import com.uiforge.model.gameproject.ResourceTreeNode
import com.uiforge.service.CloneDirChoice
import com.uiforge.service.CloneRequest
import com.uiforge.service.GameProjectCloneService
import com.uiforge.service.GitRefCatalog
import com.uiforge.service.RefSelection
import com.uiforge.service.GitService
import com.uiforge.service.NodeEnvService
import com.uiforge.service.PnpmDependencyService
import com.uiforge.service.ResourceTreeService
import com.uiforge.service.createGitService
import com.uiforge.service.createNodeEnvService
import com.uiforge.service.createPnpmDependencyService
import com.uiforge.service.createResourceTreeService
import com.uiforge.state.ui.GameProjectFormState
import com.uiforge.ui.component.ToastType
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.Toast
import com.uiforge.utils.looseJson

/**
 * 游戏项目管理模块的 ViewModel。
 * 承载创建向导表单、本机凭据探测、Node 环境检测、连接测试、
 * 按需克隆全流程（含游戏选择挂起交互）、pnpm 依赖检查与安装、
 * 以及已纳管项目列表的增删查。
 */
class GameProjectViewModel(
    private val storage: LocalFileStorage,
    configManager: ConfigManager
) : ViewModel() {

    /** 私有协程域：随 ViewModel 清理自动取消 */
    private val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 项目注册表管理器 */
    private val manager = GameProjectManager(storage, configManager)

    /** git 操作服务（桌面端为 git CLI 实现） */
    private val gitService: GitService = createGitService()

    /** Node 环境检测服务 */
    private val nodeEnvService: NodeEnvService = createNodeEnvService()

    /** pnpm 依赖服务 */
    private val pnpmService: PnpmDependencyService = createPnpmDependencyService()

    /** 按需克隆编排服务 */
    private val cloneService = GameProjectCloneService(gitService)

    /** 项目资源树服务 */
    private val treeService: ResourceTreeService = createResourceTreeService()

    // ---------- 界面状态 ----------

    /** 已纳管项目列表（最近打开优先） */
    var projects by mutableStateOf<List<GameProjectInfo>>(emptyList())
        private set

    /** 创建向导表单 */
    var form by mutableStateOf(GameProjectFormState())
        private set

    /** 本机探测到的全部 git 凭据列表（可包含多条：全局配置、凭据文件逐行、SSH 密钥） */
    var localCredentials by mutableStateOf<List<GitCredentialInfo>>(emptyList())
        private set

    /** 用户从本机凭据列表中选中的凭据；使用本机凭据模式且未选中时回退列表首项 */
    var selectedCredential by mutableStateOf<GitCredentialInfo?>(null)
        private set

    /** Node 环境检测结果快照 */
    var envStatus by mutableStateOf(NodeEnvStatus())
        private set

    /** 环境检测进行中标记 */
    var envChecking by mutableStateOf(false)
        private set

    /** 连接测试进行中标记 */
    var testing by mutableStateOf(false)
        private set

    /** 连接测试结果：null=未测试，true=成功，false=失败 */
    var testSuccess by mutableStateOf<Boolean?>(null)
        private set

    /** 连接测试失败时的错误信息 */
    var testMessage by mutableStateOf<String?>(null)
        private set

    /** 克隆流程弹窗可见性 */
    var cloneDialogVisible by mutableStateOf(false)
        private set

    /** 克隆流程当前进度（步骤 + 附加数据） */
    var cloneProgress by mutableStateOf(CloneProgress())
        private set

    /** 克隆流程实时日志（滚动窗口，最多保留 600 行） */
    var cloneLogs by mutableStateOf<List<String>>(emptyList())
        private set

    /** 待用户选择的游戏列表；非空时弹层显示单选框 */
    var pendingGames by mutableStateOf<List<String>?>(null)
        private set

    /** 依赖检查结果列表 */
    var dependencies by mutableStateOf<List<PnpmDependencyStatus>>(emptyList())
        private set

    /** 依赖安装进行中标记 */
    var depsInstalling by mutableStateOf(false)
        private set

    /** 依赖安装实时日志（独立于克隆日志，供依赖面板展示；限长裁剪） */
    var installLogs by mutableStateOf<List<String>>(emptyList())
        private set

    /** 克隆失败错误信息 */
    var cloneErrorMessage by mutableStateOf<String?>(null)
        private set

    /** 工作台左侧的项目资源树（null 表示未加载或目录不存在） */
    var resourceTree by mutableStateOf<ResourceTreeNode?>(null)
        private set

    /** build 目录下可预览的 HTML 文件绝对路径列表 */
    var htmlFiles by mutableStateOf<List<String>>(emptyList())
        private set

    /** 当前选中的 HTML 文件绝对路径 */
    var selectedHtml by mutableStateOf<String?>(null)
        private set

    /** 调试模式开关（注入 laya.debugtool.js 并建立调试桥） */
    var debugMode by mutableStateOf(false)
        private set

    /** 调试节点树（由调试桥推送的 JSON 解析而来） */
    var debugTree by mutableStateOf<DebugTreeNode?>(null)
        private set

    /** 当前选中调试节点的属性列表（单行一条） */
    var debugProps by mutableStateOf<List<DebugPropertyRow>>(emptyList())
        private set

    /** 当前选中的调试节点 ID */
    var debugSelectedId by mutableStateOf<String?>(null)
        private set

    /** 待查询属性的节点 ID（值变化驱动预览面板执行一次查询） */
    var inspectTarget by mutableStateOf<String?>(null)
        private set

    /** 调试桥日志输出（限 300 行） */
    var debugLogs by mutableStateOf<List<String>>(emptyList())
        private set

    /** 游戏选择挂起句柄（clone 流程与 UI 选择弹层之间的桥） */
    private var gameDeferred: CompletableDeferred<String>? = null

    /** 版本选择挂起等待器：完成值=选中结果；取消=终止克隆流程 */
    private var versionDeferred: CompletableDeferred<RefSelection>? = null

    /** 当前等待用户选择版本的目录对象（非空时弹窗显示版本选择覆盖层） */
    var pendingVersionCatalog by mutableStateOf<GitRefCatalog?>(null)
        private set

    /** 目录冲突选择挂起等待器：完成值=用户选择；取消=终止创建 */
    private var dirChoiceDeferred: CompletableDeferred<CloneDirChoice>? = null

    /** 冲突目录路径（非空时界面显示"目录已存在"确认弹窗） */
    var pendingExistingDir by mutableStateOf<String?>(null)
        private set

    /** 正在创建中的项目信息（流程完成后写入注册表） */
    private var pendingProjectInfo: GameProjectInfo? = null

    init {
        // 仅在打开或创建游戏项目时按需实例化：订阅集中环境缓存中心并探测本机 git 凭据
        vmScope.launch {
            EnvironmentCacheManager.nodeEnvStatus.collect { cached ->
                if (!envChecking) {
                    envStatus = cached
                }
            }
        }
        detectCredential()
        refreshProjects()
    }

    override fun onCleared() {
        vmScope.cancel()
        super.onCleared()
    }

    // ---------- 项目列表 ----------

    /** 刷新已纳管项目列表 */
    fun refreshProjects() {
        AppLogger.d("GameProjectViewModel", "[刷新列表] 刷新已纳管游戏项目")
        vmScope.launch { projects = manager.listProjects() }
    }

    /** 当前窗口正在操作的游戏项目信息（窗口级隔离，支持单进程多窗口并发打开不同游戏工程） */
    var activeProject by mutableStateOf<GameProjectInfo?>(null)
        private set

    /** 打开已纳管项目：写入当前窗口会话、刷新最近打开时间并加载工作台数据 */
    fun openProject(info: GameProjectInfo) {
        AppLogger.d("GameProjectViewModel", "[打开项目] 打开游戏项目: id=${info.id}, name=${info.name}, localPath=${info.localPath}")
        activeProject = info
        loadWorkspace(info)
        vmScope.launch {
            manager.updateLastOpened(info.id)
            refreshProjects()
        }
    }

    /**
     * 删除已纳管项目注册记录。
     * @param deleteFiles 是否同时删除磁盘上的项目目录（默认仅移除注册记录）
     */
    fun deleteProject(id: String, deleteFiles: Boolean = false) {
        AppLogger.d("GameProjectViewModel", "[删除项目] 移除项目记录: id=$id, deleteFiles=$deleteFiles")
        vmScope.launch {
            manager.deleteProject(id, deleteFiles)
            refreshProjects()
        }
    }

    // ---------- 表单与环境 ----------

    /** 更新表单字段；包管理模式变化时自动触发环境重检 */
    fun updateForm(transform: (GameProjectFormState) -> GameProjectFormState) {
        val old = form
        form = transform(form)
        if (old.packageManager != form.packageManager) {
            checkEnv()
        }
    }

    /** 探测本机全部 git 凭据（多凭据列表） */
    fun detectCredential() {
        vmScope.launch { localCredentials = gitService.detectLocalCredentials() }
    }

    /** 记录用户从本机凭据下拉列表中选中的凭据，并联动凭据模式切换 */
    fun selectCredential(credential: GitCredentialInfo) {
        selectedCredential = credential
        if (credential.source == GitCredentialSource.SSH_KEY) {
            // SSH 私钥条目：自动切换到 SSH 模式并回填密钥文件路径
            updateForm { it.copy(credentialMode = GitCredentialMode.SSH_KEY, sshKeyPath = credential.keyFilePath.orEmpty()) }
        } else {
            // 令牌类条目：切回令牌模式
            updateForm { it.copy(credentialMode = GitCredentialMode.GIT_TOKEN) }
        }
    }

    /** 重新执行 Node 环境检测并同步刷新集中缓存 */
    fun checkEnv() {
        AppLogger.d("GameProjectViewModel", "[环境检测] 开始检测 Node / pnpm 环境")
        vmScope.launch {
            envChecking = true
            BackgroundTaskManager.startTask(
                id = "gp_check_env",
                title = "检测 Node 环境",
                detail = "正在检测 Node / pnpm 环境...",
                category = BackgroundTaskCategory.GAME_PROJECT
            )
            try {
                val fresh = nodeEnvService.checkNodeEnv()
                envStatus = fresh
                EnvironmentCacheManager.updateNodeEnv(storage, fresh)
                BackgroundTaskManager.completeTask("gp_check_env", "环境检测完成")
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask("gp_check_env", "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask("gp_check_env", e.message ?: "环境检测失败")
                throw e
            } finally {
                envChecking = false
            }
        }
    }

    /**
     * 组装当前生效的凭据：优先本机凭据模式，其次已输入令牌时。
     * 用户名非必需：留空时由 Git 服务层默认 oauth2 虚拟账户。
     * 两者皆不满足返回 null。
     */
    private fun currentCredential(): GitCredentialInfo? {
        return when (form.credentialMode) {
            GitCredentialMode.SSH_KEY ->
                // SSH 模式：路径为空时交由 git 默认密钥发现；指定了则显式下发私钥路径
                GitCredentialInfo(
                    source = GitCredentialSource.SSH_KEY,
                    keyFilePath = form.sshKeyPath.trim().takeIf { it.isNotBlank() }
                )
            GitCredentialMode.GIT_TOKEN -> when {
                form.useGlobalCredential -> selectedCredential ?: localCredentials.firstOrNull()
                form.gitToken.isNotBlank() -> GitCredentialInfo(
                    source = GitCredentialSource.MANUAL,
                    userName = form.gitUserName.trim().ifBlank { null },
                    token = form.gitToken.trim()
                )
                // 令牌模式允许留空（公开仓库或交由 git 凭据助手自行认证）
                else -> null
            }
        }
    }

    /**
     * 仓库地址是否与当前凭据模式匹配（单一校验来源，供界面提示与创建/测试按钮共用）。
     * 空地址返回 false（等同待填写，由调用方决定展示形态）。
     */
    fun isRepoUrlValid(): Boolean = when {
        form.repoUrl.isBlank() -> false
        // 令牌模式：要求 http(s) 协议地址（令牌经 URL 内嵌或凭据助手下发）
        form.credentialMode == GitCredentialMode.GIT_TOKEN ->
            form.repoUrl.startsWith("http://") || form.repoUrl.startsWith("https://")
        // SSH 模式：ssh:// 协议或 git@host:path 形态
        else ->
            form.repoUrl.startsWith("ssh://") ||
                    (form.repoUrl.contains("@") && form.repoUrl.contains(":"))
    }

    /**
     * 表单是否满足创建条件（node 硬阻断 + 必填校验 + 地址格式校验）。
     * 名称查重等异步校验在提交时执行。
     */
    fun canCreate(): Boolean {
        // 凭据不再是必填项：令牌与 SSH 密钥均可留空（SSH 地址走本机密钥，公开仓库匿名访问）
        return !envStatus.isHardBlocked &&
                form.name.isNotBlank() &&
                isRepoUrlValid()
    }

    /** 解析项目最终保存目录（与 startCreate 的克隆目标逻辑一致），供界面实时预览 */
    suspend fun resolveSaveDir(): String =
        manager.resolveProjectDir(form.savePath.trim(), form.name.trim())

    /** 测试仓库连通性 */
    fun testConnection() {
        val credential = currentCredential() ?: return
        vmScope.launch {
            testing = true
            testSuccess = null
            testMessage = null
            val repoUrl = form.repoUrl.trim()
            BackgroundTaskManager.startTask(
                id = "gp_test_conn",
                title = "测试仓库连通性",
                detail = repoUrl,
                category = BackgroundTaskCategory.GAME_PROJECT
            )
            try {
                val error = gitService.testConnection(repoUrl, credential)
                testSuccess = error == null
                testMessage = error
                if (error == null) {
                    BackgroundTaskManager.completeTask("gp_test_conn", "仓库连接成功")
                } else {
                    BackgroundTaskManager.failTask("gp_test_conn", error)
                }
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask("gp_test_conn", "已取消")
                throw e
            } catch (e: Exception) {
                testSuccess = false
                testMessage = e.message ?: "连接异常"
                BackgroundTaskManager.failTask("gp_test_conn", e.message ?: "连接异常")
            } finally {
                testing = false
            }
        }
    }

    // ---------- 克隆全流程 ----------

    /**
     * 启动创建流程：按需克隆 + 游戏选择 + 依赖检查。
     * 流程结束后（无论成败）通过 [cloneProgress]/[cloneErrorMessage] 暴露状态。
     */
    fun startCreate() {
        if (!canCreate()) return
        val credential = currentCredential() ?: return
        AppLogger.d(
            "GameProjectViewModel",
            "[创建项目] 开始按需克隆与创建流程: name=${form.name.trim()}, repoUrl=${form.repoUrl.trim()}, packageManager=${form.packageManager}"
        )
        vmScope.launch {
            val name = form.name.trim()
            if (manager.isNameExists(name)) {
                Toast.show("项目名字已被占用，请更换", ToastType.INFO)
                return@launch
            }
            // 最终落盘目录 = 基础目录 + 项目名（未填地址时基础目录为默认 gameProjects 根）
            val targetDir = manager.resolveProjectDir(form.savePath.trim(), name)
            // 目标目录已存在（上次克隆残留或手工创建）：挂起等待用户选择覆盖重建 / 继续使用 / 取消
            if (manager.dirExists(targetDir)) {
                when (awaitExistingDirChoice(targetDir)) {
                    CloneDirChoice.OVERWRITE -> {
                        // 覆盖重建：递归删除旧目录，后续全新克隆
                        manager.deleteDirectory(targetDir)
                    }
                    CloneDirChoice.REUSE -> {
                        // 继续使用：保留现有内容；服务层会自动改写已登记的远端并增量拉取
                    }
                    null -> return@launch
                }
            }
            val info = GameProjectInfo(
                id = manager.newProjectId(),
                name = name,
                repoUrl = form.repoUrl.trim(),
                selectedGame = "",
                language = form.language,
                packageManager = form.packageManager,
                localPath = targetDir,
                gitUserName = credential.userName,
                hasGitToken = credential.source == GitCredentialSource.MANUAL,
                useGlobalCredential = credential.source != GitCredentialSource.MANUAL,
                createdAt = getCurrentTimeMillis()
            )
            pendingProjectInfo = info
            // 重置流程状态并打开弹窗
            cloneDialogVisible = true
            cloneProgress = CloneProgress()
            cloneLogs = emptyList()
            dependencies = emptyList()
            depsInstalling = false
            cloneErrorMessage = null

            val request = CloneRequest(
                repoUrl = form.repoUrl.trim(),
                targetDir = targetDir,
                credential = credential
            )
            BackgroundTaskManager.startTask(
                id = "gp_clone_create",
                title = "克隆游戏工程",
                detail = "正在准备克隆 $name...",
                category = BackgroundTaskCategory.GAME_PROJECT,
                progress = 0.05f
            )
            try {
                val error = cloneService.clone(
                    request,
                    ::onCloneProgress,
                    selectVersion = { catalog -> awaitVersionChoice(catalog) },
                    selectGame = { games -> awaitGameChoice(games) }
                )
                if (error != null) {
                    cloneErrorMessage = error
                    BackgroundTaskManager.failTask("gp_clone_create", error)
                    return@launch
                }
                // 克隆成功：执行 pnpm 依赖检查
                updateProgress(CloneProgress(step = CloneStep.CHECK_DEPENDENCIES))
                BackgroundTaskManager.updateTask(
                    id = "gp_clone_create",
                    detail = "正在检查 pnpm 依赖...",
                    progress = 0.9f
                )
                dependencies = pnpmService.checkDependencies(targetDir)
                // 写入注册表与令牌
                manager.saveProject(pendingProjectInfo ?: info)
                if (credential.source == GitCredentialSource.MANUAL) {
                    manager.saveGitToken(info.id, credential.token)
                }
                manager.updateLastOpened(info.id)
                refreshProjects()
                updateProgress(CloneProgress(step = CloneStep.COMPLETE))
                BackgroundTaskManager.completeTask("gp_clone_create", "工程「$name」克隆完成")
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask("gp_clone_create", "已取消")
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "克隆异常"
                cloneErrorMessage = msg
                BackgroundTaskManager.failTask("gp_clone_create", msg)
            }
        }
    }

    /** 克隆进度回调：更新步骤与日志 */
    private fun onCloneProgress(progress: CloneProgress) {
        updateProgress(progress)
        progress.logLine?.let { appendLog(it) }
        val (stageLabel, pct) = when (progress.step) {
            CloneStep.CREATE_FOLDER -> "创建本地项目目录" to 0.1f
            CloneStep.CONNECT_FETCH -> "连接远端并拉取目录树" to 0.25f
            CloneStep.SELECT_VERSION -> "等待选择检出版本" to 0.35f
            CloneStep.SCAN_GAMES -> "扫描游戏列表" to 0.45f
            CloneStep.WAIT_SELECT_GAME -> "等待选择目标游戏" to 0.55f
            CloneStep.APPLY_FILTER -> "应用过滤配置" to 0.65f
            CloneStep.DOWNLOAD_ASSETS -> "下载游戏资源" to 0.8f
            CloneStep.CHECK_DEPENDENCIES -> "检查 pnpm 依赖" to 0.9f
            CloneStep.COMPLETE -> "克隆完成" to 1f
            CloneStep.FAILED -> "克隆失败" to null
        }
        val detail = progress.stepDetail?.takeIf { it.isNotBlank() }?.let { "$stageLabel: $it" } ?: stageLabel
        BackgroundTaskManager.updateTask(
            id = "gp_clone_create",
            detail = detail,
            progress = pct
        )
    }

    /** 更新进度状态（保留日志由 appendLog 管理） */
    private fun updateProgress(progress: CloneProgress) {
        cloneProgress = progress
    }

    /** 追加一行流程日志（限长裁剪） */
    private fun appendLog(line: String) {
        cloneLogs = (cloneLogs + line).takeLast(MAX_LOG_LINES)
        com.uiforge.service.game.GameRuntimeLogBuffer.append(
            message = line,
            source = com.uiforge.service.game.GameRuntimeLogBuffer.SOURCE_BUILD,
            projectPath = pendingProjectInfo?.localPath.orEmpty()
        )
    }

    /**
     * 挂起等待用户在弹层中选择目标游戏。
     * 用户确认返回所选名字；取消流程返回 null。
     */
    private suspend fun awaitGameChoice(games: List<String>): String? {
        val deferred = CompletableDeferred<String>()
        gameDeferred = deferred
        pendingGames = games
        return try {
            deferred.await()
        } catch (e: Exception) {
            null
        } finally {
            pendingGames = null
            gameDeferred = null
        }
    }

    /** 用户在弹层中确认选择游戏 */
    fun confirmGame(name: String) {
        pendingProjectInfo = pendingProjectInfo?.copy(selectedGame = name)
        gameDeferred?.complete(name)
    }

    /**
     * 挂起等待用户在弹层中选择检出版本。
     * 用户确认返回选中结果；取消流程返回 null。
     */
    private suspend fun awaitVersionChoice(catalog: GitRefCatalog): RefSelection? {
        val deferred = CompletableDeferred<RefSelection>()
        versionDeferred = deferred
        pendingVersionCatalog = catalog
        return try {
            deferred.await()
        } catch (e: Exception) {
            null
        } finally {
            pendingVersionCatalog = null
            versionDeferred = null
        }
    }

    /** 用户在弹层中确认检出版本 */
    fun confirmVersion(selection: RefSelection) {
        versionDeferred?.complete(selection)
    }

    /** 用户在弹层中取消版本选择（终止克隆流程） */
    fun cancelVersionChoice() {
        versionDeferred?.cancel()
    }

    /**
     * 挂起等待用户对已存在目录的处理选择。
     * 选择覆盖/继续返回对应枚举；取消创建返回 null。
     */
    private suspend fun awaitExistingDirChoice(dir: String): CloneDirChoice? {
        val deferred = CompletableDeferred<CloneDirChoice>()
        dirChoiceDeferred = deferred
        pendingExistingDir = dir
        return try {
            deferred.await()
        } catch (e: Exception) {
            null
        } finally {
            pendingExistingDir = null
            dirChoiceDeferred = null
        }
    }

    /** 用户在目录冲突弹窗中做出选择 */
    fun confirmExistingDir(choice: CloneDirChoice) {
        dirChoiceDeferred?.complete(choice)
    }

    /** 用户取消目录冲突弹窗（终止创建流程） */
    fun cancelExistingDirChoice() {
        dirChoiceDeferred?.cancel()
    }

    /** 取消克隆流程（关闭弹窗并中止等待） */
    fun cancelClone() {
        AppLogger.d("GameProjectViewModel", "[取消克隆] 用户中止克隆流程")
        gameDeferred?.cancel()
        versionDeferred?.cancel()
        cloneDialogVisible = false
    }

    // ---------- 工作台数据 ----------

    /**
     * 加载工作台数据：构建资源树、扫描 HTML 入口并默认选中第一个。
     * 重复调用安全（幂等重载）。
     */
    fun loadWorkspace(info: GameProjectInfo) {
        AppLogger.d("GameProjectViewModel", "[加载工作台] 构建资源树与扫描入口: id=${info.id}, localPath=${info.localPath}")
        vmScope.launch {
            resourceTree = treeService.buildTree(info.localPath)
            htmlFiles = treeService.listHtmlFiles(info.localPath)
            if (selectedHtml == null || selectedHtml !in htmlFiles) {
                selectedHtml = htmlFiles.firstOrNull()
            }
        }
    }

    /** 重新扫描当前项目的资源树 */
    fun refreshTree() {
        val info = activeProject ?: return
        vmScope.launch {
            resourceTree = treeService.buildTree(info.localPath)
        }
    }

    /** 切换当前预览的 HTML 页面 */
    fun selectHtml(path: String?) {
        AppLogger.d("GameProjectViewModel", "[选择页面] 切换预览 HTML: path=$path")
        selectedHtml = path
    }

    // ---------- 调试桥（阶段 3） ----------

    /** 切换调试模式；关闭时清空调试状态 */
    fun toggleDebugMode(enabled: Boolean) {
        debugMode = enabled
        if (!enabled) {
            debugTree = null
            debugProps = emptyList()
            debugSelectedId = null
            inspectTarget = null
            debugLogs = emptyList()
        }
    }

    /** 调试桥消息入口：解析预览面板回传的 JSON 并分发到对应状态 */
    fun onDebugBridgeMessage(json: String) {
        val message = runCatching { looseJson.decodeFromString<DebugBridgeMessage>(json) }.getOrNull() ?: return
        when (message.type) {
            "tree" -> debugTree = message.tree
            "props" -> debugProps = message.props
            "log" -> appendDebugLog(message.text)
            "close" -> {
                selectedHtml = null
                debugTree = null
                debugProps = emptyList()
            }
            else -> Unit
        }
    }

    /** 选中调试树节点并请求查询其属性 */
    fun selectDebugNode(id: String?) {
        debugSelectedId = id
        debugProps = emptyList()
        inspectTarget = id
    }

    /** 追加调试日志（限制最大行数，避免无限增长） */
    private fun appendDebugLog(line: String) {
        if (line.isBlank()) return
        debugLogs = (debugLogs + line).takeLast(MAX_DEBUG_LOG_LINES)
        com.uiforge.service.game.GameRuntimeLogBuffer.append(
            message = line,
            source = com.uiforge.service.game.GameRuntimeLogBuffer.SOURCE_PREVIEW,
            projectPath = pendingProjectInfo?.localPath.orEmpty()
        )
    }

    /** 清空控制台调试日志 */
    fun clearDebugLogs() {
        debugLogs = emptyList()
    }

    // ---------- 依赖检查与安装 ----------

    /** 更新某个依赖的安装方式选择 */
    fun updateDepChoice(name: String, choice: InstallChoice) {
        dependencies = dependencies.map {
            if (it.name == name) it.copy(installChoice = choice) else it
        }
    }

    /** 重新执行依赖检查 */
    fun recheckDependencies() {
        val dir = pendingProjectInfo?.localPath ?: return
        vmScope.launch { dependencies = pnpmService.checkDependencies(dir) }
    }

    /** 对用户标记为 pnpm 安装的缺失依赖执行安装 */
    fun installSelected() {
        val dir = pendingProjectInfo?.localPath ?: return
        AppLogger.d("GameProjectViewModel", "[安装依赖] 执行依赖包安装: localPath=$dir")
        vmScope.launch {
            depsInstalling = true
            installLogs = emptyList()
            BackgroundTaskManager.startTask(
                id = "gp_pnpm_install",
                title = "安装游戏工程依赖",
                detail = "正在执行 pnpm install...",
                category = BackgroundTaskCategory.GAME_PROJECT
            )
            try {
                val error = pnpmService.installDependencies(
                    projectDir = dir,
                    onLog = { line ->
                        // 安装日志写入独立列表（依赖面板内实时展示），并限长裁剪
                        installLogs = (installLogs + line).takeLast(MAX_INSTALL_LOG_LINES)
                        if (line.isNotBlank()) {
                            BackgroundTaskManager.updateTask("gp_pnpm_install", detail = line.trim())
                        }
                    }
                )
                if (error == null) {
                    installLogs = (installLogs + "—— 依赖安装完成 ——").takeLast(MAX_INSTALL_LOG_LINES)
                    Toast.show("依赖安装完成", ToastType.INFO)
                    dependencies = pnpmService.checkDependencies(dir)
                    BackgroundTaskManager.completeTask("gp_pnpm_install", "依赖安装完成")
                } else {
                    installLogs = (installLogs + "—— 安装失败: $error ——").takeLast(MAX_INSTALL_LOG_LINES)
                    Toast.show(error, ToastType.INFO)
                    BackgroundTaskManager.failTask("gp_pnpm_install", error)
                }
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask("gp_pnpm_install", "已取消")
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "依赖安装异常"
                installLogs = (installLogs + "—— 安装失败: $msg ——").takeLast(MAX_INSTALL_LOG_LINES)
                Toast.show(msg, ToastType.INFO)
                BackgroundTaskManager.failTask("gp_pnpm_install", msg)
            } finally {
                depsInstalling = false
            }
        }
    }

    /**
     * 完成创建流程：写入会话并关闭弹窗。
     * @return 创建完成的项目信息；流程未完成时返回 null
     */
    fun finishProject(): GameProjectInfo? {
        val info = pendingProjectInfo ?: return null
        if (cloneProgress.step != CloneStep.COMPLETE) return null
        AppLogger.d("GameProjectViewModel", "[完成创建] 结束创建向导: id=${info.id}, name=${info.name}, step=${cloneProgress.step}")
        activeProject = info
        cloneDialogVisible = false
        return info
    }

    private companion object {
        /** 流程日志最大保留行数 */
        const val MAX_LOG_LINES = 600

        /** 依赖安装日志最大保留行数 */
        const val MAX_INSTALL_LOG_LINES = 200

        /** 调试桥日志最大保留行数 */
        const val MAX_DEBUG_LOG_LINES = 300
    }
}
