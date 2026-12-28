package com.uiforge.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.uiforge.getPlatform
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.manager.EnvironmentCacheManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.app.FullEnvironmentStatus
import com.uiforge.service.EnvironmentCheckService
import com.uiforge.service.createEnvironmentCheckService
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage

/**
 * 专门负责 Python 运行环境检测与维护的独立 ViewModel
 */
class AppEnvViewModel(
    private val envService: EnvironmentCheckService = createEnvironmentCheckService(),
    private val storage: LocalFileStorage? = null
) : ViewModel() {

    private val _status = MutableStateFlow(FullEnvironmentStatus())
    val status: StateFlow<FullEnvironmentStatus> = _status.asStateFlow()

    private val _pipPackages = MutableStateFlow<List<com.uiforge.model.app.PipPackageInfo>>(emptyList())
    val pipPackages: StateFlow<List<com.uiforge.model.app.PipPackageInfo>> = _pipPackages.asStateFlow()

    private val _isPipLoading = MutableStateFlow(false)
    val isPipLoading: StateFlow<Boolean> = _isPipLoading.asStateFlow()

    private val _searchResult = MutableStateFlow<com.uiforge.model.app.PipPackageInfo?>(null)
    val searchResult: StateFlow<com.uiforge.model.app.PipPackageInfo?> = _searchResult.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _pipLogs = MutableStateFlow<List<String>>(emptyList())
    val pipLogs: StateFlow<List<String>> = _pipLogs.asStateFlow()

    private val _isPipActionInProgress = MutableStateFlow(false)
    val isPipActionInProgress: StateFlow<Boolean> = _isPipActionInProgress.asStateFlow()

    // Top Packages 分页缓存
    private var allTopPackages = emptyList<String>()
    private val _topMarketPackages = MutableStateFlow<List<com.uiforge.model.app.PipPackageInfo>>(emptyList())
    val topMarketPackages: StateFlow<List<com.uiforge.model.app.PipPackageInfo>> = _topMarketPackages.asStateFlow()
    private val _marketPage = MutableStateFlow(0)
    val marketPage: StateFlow<Int> = _marketPage.asStateFlow()
    private val _isMarketLoading = MutableStateFlow(false)
    val isMarketLoading: StateFlow<Boolean> = _isMarketLoading.asStateFlow()

    init {
        // 订阅集中环境缓存中心：启动时秒级接收绑定缓存，程序进入后接收后台静默验证的增量更新
        viewModelScope.launch {
            EnvironmentCacheManager.pythonStatus.collect { cachedStatus ->
                if (cachedStatus.items.isNotEmpty() && !_status.value.isChecking) {
                    val currentItems = _status.value.items
                    val mergedItems = cachedStatus.items.map { newItem ->
                        val existing = currentItems.find { it.name == newItem.name }
                        if (existing != null) {
                            newItem.copy(
                                installLogs = existing.installLogs,
                                lastError = existing.lastError,
                                isSuccess = existing.isSuccess,
                                isUninstallAction = existing.isUninstallAction
                            )
                        } else {
                            newItem
                        }
                    }
                    _status.update { cachedStatus.copy(items = mergedItems, isChecking = false) }
                }
            }
        }
        viewModelScope.launch {
            EnvironmentCacheManager.pipPackages.collect { cachedPip ->
                if (cachedPip.isNotEmpty() && !_isPipLoading.value) {
                    _pipPackages.value = cachedPip
                }
            }
        }
    }

    /** 执行全量环境检查 */
    fun checkEnvironment() {
        AppLogger.d("AppEnvViewModel", "[环境检测] 开始全量检测 Python 运行环境与核心组件")
        viewModelScope.launch {
            val taskId = "env_check_all"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "检测运行环境",
                detail = "正在检测 Python 与核心依赖...",
                category = BackgroundTaskCategory.ENVIRONMENT
            )
            _status.update { it.copy(isChecking = true) }
            try {
                val currentItems = _status.value.items
                val result = envService.checkAll()
                // 守恒合并：保留当前已存在的安装/卸载留痕日志与结果状态，防止全量刷新导致错误信息闪烁消失
                val mergedItems = result.items.map { newItem ->
                    val existing = currentItems.find { it.name == newItem.name }
                    if (existing != null) {
                        newItem.copy(
                            installLogs = existing.installLogs,
                            lastError = existing.lastError,
                            isSuccess = existing.isSuccess,
                            isUninstallAction = existing.isUninstallAction
                        )
                    } else {
                        newItem
                    }
                }
                _status.update { result.copy(items = mergedItems, isChecking = false) }
                EnvironmentCacheManager.updatePythonAndPip(storage, mergedItems, _pipPackages.value)
                BackgroundTaskManager.completeTask(taskId, "环境检测完成")
                
                // 顺便加载 pip 列表
                loadPipPackages()
            } catch (e: CancellationException) {
                _status.update { it.copy(isChecking = false) }
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                _status.update { it.copy(isChecking = false) }
                BackgroundTaskManager.failTask(taskId, e.message ?: "环境检测失败")
            }
        }
    }

    /**
     * 加载本地已安装的 Pip 依赖包列表并异步查询可用更新
     */
    fun loadPipPackages() {
        AppLogger.d("AppEnvViewModel", "[加载依赖] 开始加载已安装 Pip 依赖包列表并检索更新")
        viewModelScope.launch {
            val taskId = "env_pip_load"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "加载 Pip 依赖列表",
                detail = "正在读取本地已安装依赖...",
                category = BackgroundTaskCategory.ENVIRONMENT,
                progress = 0.2f
            )
            _isPipLoading.value = true
            try {
                // 1. 快速读取本地包列表
                val localPackages = envService.getInstalledPipPackages()
                _pipPackages.value = localPackages
                
                // 2. 异步联网查询过期包
                BackgroundTaskManager.updateTask(
                    id = taskId,
                    detail = "正在查询可用更新...",
                    progress = 0.6f
                )
                val outdatedMap = envService.fetchOutdatedPipPackages()
                if (outdatedMap.isNotEmpty()) {
                    // 更新 Pip 面板数据
                    val updatedPackages = _pipPackages.value.map {
                        if (outdatedMap.containsKey(it.name)) {
                            it.copy(latestVersion = outdatedMap[it.name])
                        } else it
                    }
                    _pipPackages.value = updatedPackages
                    
                    // 顺带更新“核心依赖”面板中的过期状态
                    _status.update { s ->
                        val updatedItems = s.items.map { coreItem ->
                            if (outdatedMap.containsKey(coreItem.name)) {
                                coreItem.copy(latestVersion = outdatedMap[coreItem.name])
                            } else coreItem
                        }
                        s.copy(items = updatedItems)
                    }
                }
                EnvironmentCacheManager.updatePythonAndPip(storage, _status.value.items, _pipPackages.value)
                BackgroundTaskManager.completeTask(taskId, "已加载 ${localPackages.size} 个依赖包")
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask(taskId, e.message ?: "加载 Pip 依赖失败")
                throw e
            } finally {
                _isPipLoading.value = false
            }
        }
    }

    /**
     * 分页加载 PyPI 热门扩展包市场列表（支持骨架屏秒开与并发渐进式获取）
     */
    fun loadMarketPage(pageIndex: Int = 0) {
        viewModelScope.launch {
            val taskId = "env_market_load"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "加载 PyPI 扩展市场",
                detail = "正在拉取第 ${pageIndex + 1} 页...",
                category = BackgroundTaskCategory.ENVIRONMENT
            )
            _isMarketLoading.value = true
            _marketPage.value = pageIndex
            AppLogger.i("AppEnvViewModel", "🌐 开始加载探索市场页面: $pageIndex")
            try {
                if (allTopPackages.isEmpty()) {
                    AppLogger.d("AppEnvViewModel", "⏳ 正在从云端拉取 Top 5000 排行榜缓存...")
                    allTopPackages = envService.fetchTopPackages()
                    AppLogger.d("AppEnvViewModel", "✅ Top 排行榜拉取成功, 共 ${allTopPackages.size} 条记录")
                }
                
                if (allTopPackages.isNotEmpty()) {
                    val pageSize = 20
                    val startIndex = pageIndex * pageSize
                    val endIndex = minOf(startIndex + pageSize, allTopPackages.size)
                    if (startIndex < allTopPackages.size) {
                        val pageNames = allTopPackages.subList(startIndex, endIndex)
                        
                        // 1. 瞬时填充占位卡片 (骨架屏)，秒开 UI
                        val placeholderDetails = pageNames.map { name ->
                            com.uiforge.model.app.PipPackageInfo(
                                name = name, 
                                isInstalled = false, 
                                description = "正在获取包详情..."
                            )
                        }
                        _topMarketPackages.value = placeholderDetails
                        // 取消遮罩 loading，让用户立刻看到列表骨架
                        _isMarketLoading.value = false 
                        
                        AppLogger.d("AppEnvViewModel", "🚀 已渲染占位符，正在后台并行请求 ${pageNames.size} 个扩展包详情...")
                        
                        // 2. 发起非阻塞的并行请求，获取一个就刷新一个 (渐进式更新)
                        pageNames.forEachIndexed { index, name ->
                            launch {
                                try {
                                    val detail = envService.searchPipPackage(name)
                                    if (detail != null) {
                                        // 拿到详情后，无缝替换列表里对应位置的占位符
                                        _topMarketPackages.update { currentList ->
                                            val newList = currentList.toMutableList()
                                            // 防止快速切页导致的越界或数据混乱，通过包名匹配
                                            val targetIndex = newList.indexOfFirst { it.name == name }
                                            if (targetIndex != -1) {
                                                newList[targetIndex] = detail
                                            }
                                            newList
                                        }
                                    } else {
                                        _topMarketPackages.update { currentList ->
                                            val newList = currentList.toMutableList()
                                            val targetIndex = newList.indexOfFirst { it.name == name }
                                            if (targetIndex != -1) {
                                                newList[targetIndex] = newList[targetIndex].copy(description = "无描述信息")
                                            }
                                            newList
                                        }
                                    }
                                } catch (e: Exception) {
                                    // 忽略单个包请求失败
                                }
                            }
                        }
                    } else {
                         _isMarketLoading.value = false 
                    }
                } else {
                     _isMarketLoading.value = false 
                }
                BackgroundTaskManager.completeTask(taskId, "已加载第 ${pageIndex + 1} 页")
            } catch (e: CancellationException) {
                _isMarketLoading.value = false
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                AppLogger.e("AppEnvViewModel", "❌ 加载探索市场失败", e)
                _isMarketLoading.value = false 
                BackgroundTaskManager.failTask(taskId, e.message ?: "加载探索市场失败")
            } finally {
                AppLogger.i("AppEnvViewModel", "🏁 探索市场页面 $pageIndex 初始渲染结束")
            }
        }
    }

    /**
     * 搜索指定的 PyPI 扩展包并拉取最新详情
     */
    fun searchPipPackage(query: String) {
        if (query.isBlank()) {
            _searchResult.value = null
            return
        }
        viewModelScope.launch {
            _isSearching.value = true
            try {
                _searchResult.value = envService.searchPipPackage(query)
            } finally {
                _isSearching.value = false
            }
        }
    }

    /**
     * 清空当前搜索结果状态
     */
    fun clearSearchResult() {
        _searchResult.value = null
    }

    /**
     * 批量安装或升级指定的 Pip 依赖包（流式收集日志）
     */
    fun batchInstallPipPackages(names: List<String>) {
        if (names.isEmpty()) return
        AppLogger.d("AppEnvViewModel", "[批量安装] 开始批量安装/更新 Pip 依赖包: count=${names.size}, packages=${names.joinToString(",")}")
        viewModelScope.launch {
            val taskId = "env_pip_batch"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "批量安装/更新 Pip 依赖",
                detail = names.joinToString(", "),
                category = BackgroundTaskCategory.ENVIRONMENT
            )
            _isPipActionInProgress.value = true
            _pipLogs.value = listOf("正在开始批量安装/更新: ${names.joinToString(", ")}...")
            try {
                envService.batchInstallPipPackages(names).collect { log ->
                    _pipLogs.update { it + log }
                    val trimmed = log.trim()
                    if (trimmed.isNotEmpty()) {
                        BackgroundTaskManager.updateTask(taskId, detail = trimmed.take(80))
                    }
                }
                BackgroundTaskManager.completeTask(taskId, "批量安装/更新完成")
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask(taskId, e.message ?: "批量安装/更新失败")
            } finally {
                _isPipActionInProgress.value = false
            }
            loadPipPackages()
            checkEnvironment()
        }
    }

    /**
     * 批量卸载指定的 Pip 依赖包
     */
    fun batchUninstallPipPackages(names: List<String>) {
        if (names.isEmpty()) return
        AppLogger.d("AppEnvViewModel", "[批量卸载] 开始批量卸载 Pip 依赖包: count=${names.size}, packages=${names.joinToString(",")}")
        viewModelScope.launch {
            val taskId = "env_pip_batch"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "批量卸载 Pip 依赖",
                detail = names.joinToString(", "),
                category = BackgroundTaskCategory.ENVIRONMENT
            )
            _isPipActionInProgress.value = true
            _pipLogs.value = listOf("正在开始批量卸载: ${names.joinToString(", ")}...")
            try {
                envService.batchUninstallPipPackages(names).collect { log ->
                    _pipLogs.update { it + log }
                    val trimmed = log.trim()
                    if (trimmed.isNotEmpty()) {
                        BackgroundTaskManager.updateTask(taskId, detail = trimmed.take(80))
                    }
                }
                BackgroundTaskManager.completeTask(taskId, "批量卸载完成")
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask(taskId, e.message ?: "批量卸载失败")
            } finally {
                _isPipActionInProgress.value = false
            }
            loadPipPackages()
            checkEnvironment()
        }
    }

    /**
     * 在默认系统浏览器中打开扩展包的发布日志 (Release Notes) 页面
     */
    fun openPackageReleaseNotes(packageName: String) {
        viewModelScope.launch {
            val url = envService.fetchPackageUrl(packageName)
            if (url != null) {
                // 如果是 Github 链接，尝试拼接 /releases
                val finalUrl = if (url.contains("github.com")) {
                    if (url.endsWith("/")) "${url}releases" else "$url/releases"
                } else url
                getPlatform().openInBrowser(finalUrl)
            }
        }
    }

    /** 直接跳转到扩展包的 Home 界面 */
    fun openPackageHome(packageName: String) {
        viewModelScope.launch {
            val url = envService.fetchPackageUrl(packageName)
            if (url != null) {
                getPlatform().openInBrowser(url)
            }
        }
    }

    /** 安装特定的环境依赖项并记录实时日志与结果 */
    fun installEnvironmentItem(name: String) {
        AppLogger.d("AppEnvViewModel", "[安装组件] 开始安装指定环境组件: name=$name")
        viewModelScope.launch {
            val taskId = "env_item_$name"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "安装环境组件: $name",
                detail = "正在准备安装...",
                category = BackgroundTaskCategory.ENVIRONMENT
            )
            // 标记正在安装
            _status.update { s ->
                val newItems = s.items.map { 
                    if (it.name == name) it.copy(
                        isInstalling = true,
                        installLogs = emptyList(),
                        lastError = null,
                        isSuccess = null,
                        isUninstallAction = false
                    ) else it 
                }
                s.copy(items = newItems)
            }

            var hasError = false
            var isCancelled = false
            var finalErrorMessage: String? = null

            try {
                envService.installItem(name).collect { log ->
                    val trimmed = log.trimStart()
                    if (trimmed.isNotEmpty()) {
                        BackgroundTaskManager.updateTask(taskId, detail = trimmed.take(80))
                    }
                    if (trimmed.startsWith("❌")) {
                        hasError = true
                        finalErrorMessage = log
                    } else if (trimmed.startsWith("✅") && trimmed.contains(name, ignoreCase = true)) {
                        hasError = false
                        finalErrorMessage = null
                    }
                    _status.update { s ->
                        val newItems = s.items.map { item ->
                            if (item.name == name) {
                                val isProgressLine = log.startsWith("⬇️ 下载进度:") || log.startsWith("⬇️ 已下载:")
                                val updatedLogs = if (isProgressLine && item.installLogs.lastOrNull()?.startsWith("⬇️ ") == true) {
                                    item.installLogs.dropLast(1) + log
                                } else {
                                    item.installLogs + log
                                }
                                item.copy(installLogs = updatedLogs)
                            } else item
                        }
                        s.copy(items = newItems)
                    }
                }
            } catch (e: CancellationException) {
                isCancelled = true
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                hasError = true
                finalErrorMessage = e.message ?: "未知异常"
                _status.update { s ->
                    val newItems = s.items.map { 
                        if (it.name == name) it.copy(installLogs = it.installLogs + "❌ 执行抛出异常: ${e.message}") else it 
                    }
                    s.copy(items = newItems)
                }
            } finally {
                var isFinalSuccess = false
                // 标记安装结束，留痕安装结果与错误
                _status.update { s ->
                    val newItems = s.items.map { 
                        if (it.name == name) {
                            isFinalSuccess = !hasError && (it.installLogs.any { line -> line.contains("✅") } || it.isInstalled)
                            it.copy(
                                isInstalling = false,
                                isSuccess = isFinalSuccess,
                                lastError = if (!isFinalSuccess) (finalErrorMessage ?: "安装未成功完成") else null
                            )
                        } else it 
                    }
                    s.copy(items = newItems)
                }
                if (!isCancelled) {
                    if (isFinalSuccess) {
                        BackgroundTaskManager.completeTask(taskId, "$name 安装完成")
                    } else {
                        BackgroundTaskManager.failTask(taskId, finalErrorMessage ?: "安装未成功完成")
                    }
                }
            }

            // 安装完成后重新扫描状态（保留日志）
            checkEnvironment()
        }
    }

    /** 卸载特定的环境依赖项并记录实时日志与结果 */
    fun uninstallEnvironmentItem(name: String) {
        AppLogger.d("AppEnvViewModel", "[卸载组件] 开始卸载指定环境组件: name=$name")
        viewModelScope.launch {
            val taskId = "env_item_$name"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "卸载环境组件: $name",
                detail = "正在准备卸载...",
                category = BackgroundTaskCategory.ENVIRONMENT
            )
            // 标记正在卸载
            _status.update { s ->
                val newItems = s.items.map {
                    if (it.name == name) it.copy(
                        isInstalling = true,
                        installLogs = listOf("开始卸载..."),
                        lastError = null,
                        isSuccess = null,
                        isUninstallAction = true
                    ) else it
                }
                s.copy(items = newItems)
            }

            var hasError = false
            var isCancelled = false
            var finalErrorMessage: String? = null

            try {
                envService.uninstallItem(name).collect { log ->
                    val trimmed = log.trimStart()
                    if (trimmed.isNotEmpty()) {
                        BackgroundTaskManager.updateTask(taskId, detail = trimmed.take(80))
                    }
                    if (trimmed.startsWith("❌")) {
                        hasError = true
                        finalErrorMessage = log
                    } else if (trimmed.startsWith("✅") && trimmed.contains(name, ignoreCase = true)) {
                        hasError = false
                        finalErrorMessage = null
                    }
                    _status.update { s ->
                        val newItems = s.items.map { item ->
                            if (item.name == name) {
                                val isProgressLine = log.startsWith("⬇️ 下载进度:") || log.startsWith("⬇️ 已下载:")
                                val updatedLogs = if (isProgressLine && item.installLogs.lastOrNull()?.startsWith("⬇️ ") == true) {
                                    item.installLogs.dropLast(1) + log
                                } else {
                                    item.installLogs + log
                                }
                                item.copy(installLogs = updatedLogs)
                            } else item
                        }
                        s.copy(items = newItems)
                    }
                }
            } catch (e: CancellationException) {
                isCancelled = true
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                hasError = true
                finalErrorMessage = e.message ?: "未知异常"
                _status.update { s ->
                    val newItems = s.items.map {
                        if (it.name == name) it.copy(installLogs = it.installLogs + "❌ 执行抛出异常: ${e.message}") else it
                    }
                    s.copy(items = newItems)
                }
            } finally {
                var isFinalSuccess = false
                _status.update { s ->
                    val newItems = s.items.map {
                        if (it.name == name) {
                            isFinalSuccess = !hasError && (it.installLogs.any { line -> line.contains("✅") && line.contains(name, ignoreCase = true) })
                            if (isFinalSuccess) {
                                // 卸载成功后直接清除命令输出框，同步取消折叠状态
                                it.copy(
                                    isInstalling = false,
                                    installLogs = emptyList(),
                                    isSuccess = null,
                                    lastError = null,
                                    isUninstallAction = false
                                )
                            } else {
                                it.copy(
                                    isInstalling = false,
                                    isSuccess = false,
                                    lastError = finalErrorMessage ?: "卸载未成功完成",
                                    isUninstallAction = true
                                )
                            }
                        } else it
                    }
                    s.copy(items = newItems)
                }
                if (!isCancelled) {
                    if (isFinalSuccess) {
                        BackgroundTaskManager.completeTask(taskId, "$name 卸载完成")
                    } else {
                        BackgroundTaskManager.failTask(taskId, finalErrorMessage ?: "卸载未成功完成")
                    }
                }
            }

            // 卸载完成后重新扫描状态（保留日志）
            checkEnvironment()
        }
    }

    /** 清除/收起特定依赖项的安装日志与错误提示 */
    fun clearEnvironmentLogs(name: String) {
        _status.update { s ->
            val newItems = s.items.map {
                if (it.name == name) it.copy(installLogs = emptyList(), lastError = null, isSuccess = null) else it
            }
            s.copy(items = newItems)
        }
    }
}
