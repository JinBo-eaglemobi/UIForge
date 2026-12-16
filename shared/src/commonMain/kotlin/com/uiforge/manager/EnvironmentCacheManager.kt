package com.uiforge.manager

import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.app.CachedEnvironmentItem
import com.uiforge.model.app.CachedEnvironmentSnapshot
import com.uiforge.model.app.EnvironmentItemStatus
import com.uiforge.model.app.FullEnvironmentStatus
import com.uiforge.model.app.PipPackageInfo
import com.uiforge.model.gameproject.NodeEnvStatus
import com.uiforge.service.EnvironmentCheckService
import com.uiforge.service.NodeEnvService
import com.uiforge.service.createEnvironmentCheckService
import com.uiforge.service.createNodeEnvService
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.looseJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.env_item_onnxruntime
import uiforge.composeapp.generated.resources.env_item_pillow
import uiforge.composeapp.generated.resources.env_item_python
import uiforge.composeapp.generated.resources.env_item_rembg

/**
 * 全局唯一的运行环境集中缓存与验证中心。
 *
 * 职责：
 * 1. 启动时校验设备唯一码（DeviceIdManager），命中则秒级恢复 Python/Pip/Node 环境快照，零外部 CLI 子进程风暴；
 * 2. 程序正式进入主界面后，在后台集中错峰异步验证；
 * 3. 仅当环境状态发生实际变化时才刷新内存状态并原子落盘缓存，无变更则保持现状。
 */
object EnvironmentCacheManager {
    private const val TAG = "EnvironmentCacheManager"
    private const val CACHE_FILE = "cache/environment_cache.json"

    private val mutex = Mutex()

    private val _pythonStatus = MutableStateFlow(FullEnvironmentStatus())
    val pythonStatus: StateFlow<FullEnvironmentStatus> = _pythonStatus.asStateFlow()

    private val _pipPackages = MutableStateFlow<List<PipPackageInfo>>(emptyList())
    val pipPackages: StateFlow<List<PipPackageInfo>> = _pipPackages.asStateFlow()

    private val _nodeEnvStatus = MutableStateFlow(NodeEnvStatus())
    val nodeEnvStatus: StateFlow<NodeEnvStatus> = _nodeEnvStatus.asStateFlow()

    private val _cacheHit = MutableStateFlow(false)
    val cacheHit: StateFlow<Boolean> = _cacheHit.asStateFlow()

    private var snapshotCache: CachedEnvironmentSnapshot? = null

    private var backgroundVerifiedThisSession = false

    /**
     * 启动阶段调用：校验设备唯一码并从本地缓存快速恢复全量环境状态（零外部进程）。
     */
    suspend fun loadBoundCache(storage: LocalFileStorage): Boolean = withContext(Dispatchers.Default) {
        val identity = DeviceIdManager.ensureInitialized()
        val deviceId = identity.deviceId
        if (deviceId.isBlank()) {
            AppLogger.w(TAG, "设备唯一码为空，跳过环境缓存读取")
            return@withContext false
        }

        val raw = runCatching { storage.readFromFile(CACHE_FILE) }.getOrNull()
        if (raw.isNullOrBlank()) {
            AppLogger.i(TAG, "本地环境缓存不存在，待进入主界面后执行首次后台检测")
            return@withContext false
        }

        val parsed = runCatching {
            looseJson.decodeFromString<CachedEnvironmentSnapshot>(raw)
        }.onFailure { e ->
            AppLogger.w(TAG, "环境缓存解析失败，将重新检测: ${e.message}")
        }.getOrNull() ?: return@withContext false

        if (parsed.boundDeviceId != deviceId) {
            AppLogger.i(
                TAG,
                "设备唯一码不匹配（cache=${parsed.boundDeviceId.take(8)}, current=${deviceId.take(8)}），忽略旧缓存"
            )
            return@withContext false
        }

        mutex.withLock {
            snapshotCache = parsed
            if (parsed.pythonItems.isNotEmpty()) {
                _pythonStatus.value = FullEnvironmentStatus(
                    items = parsed.pythonItems.map { it.toUiItem() },
                    isChecking = false
                )
            }
            if (parsed.pipPackages.isNotEmpty()) {
                _pipPackages.value = parsed.pipPackages
            }
            parsed.nodeEnvStatus?.let { _nodeEnvStatus.value = it }
            _cacheHit.value = true
        }

        AppLogger.i(
            TAG,
            "命中设备绑定环境缓存: device=${deviceId.take(8)}, pythonItems=${parsed.pythonItems.size}, pip=${parsed.pipPackages.size}, hasNode=${parsed.nodeEnvStatus != null}"
        )
        true
    }

    /**
     * 程序正式进入主界面后集中调用：后台错峰静默验证全部运行环境，有变化才更新状态与缓存。
     */
    suspend fun verifyAllInBackground(
        storage: LocalFileStorage,
        envService: EnvironmentCheckService = createEnvironmentCheckService(),
        nodeEnvService: NodeEnvService = createNodeEnvService()
    ) = withContext(Dispatchers.Default) {
        val shouldRun = mutex.withLock {
            if (backgroundVerifiedThisSession) false
            else {
                backgroundVerifiedThisSession = true
                true
            }
        }
        if (!shouldRun) return@withContext

        val deviceId = DeviceIdManager.ensureInitialized().deviceId
        AppLogger.i(TAG, "开始后台集中静默验证运行环境...")

        val taskId = "env_verify_bg"
        BackgroundTaskManager.startTask(
            id = taskId,
            title = "校验运行环境",
            detail = "正在检查 Python 与 Pip...",
            category = BackgroundTaskCategory.ENVIRONMENT,
            progress = 0.15f
        )

        try {
            // 1. 验证 Python 核心环境 + Pip 列表
            val freshPython = runCatching { envService.checkAll() }.getOrNull()
            val freshLocalPip = runCatching { envService.getInstalledPipPackages() }.getOrNull()
            val outdatedMap = if (!freshLocalPip.isNullOrEmpty()) {
                runCatching { envService.fetchOutdatedPipPackages() }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }

            val mergedPythonItems = freshPython?.items?.map { item ->
                val latest = outdatedMap[item.name] ?: item.latestVersion
                item.copy(latestVersion = latest)
            }
            val mergedPip = freshLocalPip?.map { pkg ->
                val latest = outdatedMap[pkg.name] ?: pkg.latestVersion
                pkg.copy(latestVersion = latest)
            }

            // 错峰短暂让出资源，避免与 Python/Pip 检查重叠峰值
            delay(300)

            // 2. 验证 Node / Git / Java / Gradle 工具链
            BackgroundTaskManager.updateTask(
                id = taskId,
                detail = "正在检查 Node.js / pnpm...",
                progress = 0.65f
            )
            val freshNode = runCatching { nodeEnvService.checkNodeEnv() }.getOrNull()

            BackgroundTaskManager.updateTask(
                id = taskId,
                detail = "比对缓存...",
                progress = 0.90f
            )
            persistIfChanged(
                storage = storage,
                deviceId = deviceId,
                newPythonItems = mergedPythonItems,
                newPipPackages = mergedPip,
                newNodeStatus = freshNode
            )
            BackgroundTaskManager.completeTask(taskId, "运行环境校验完成")
        } catch (e: CancellationException) {
            BackgroundTaskManager.cancelTask(taskId, "已取消")
            throw e
        } catch (e: Exception) {
            BackgroundTaskManager.failTask(taskId, e.message ?: "校验失败")
            throw e
        }
    }

    /** 手动检测 Python/Pip 完成后同步刷新缓存 */
    suspend fun updatePythonAndPip(
        storage: LocalFileStorage?,
        items: List<EnvironmentItemStatus>,
        pipPackages: List<PipPackageInfo>
    ) {
        val deviceId = DeviceIdManager.ensureInitialized().deviceId
        persistIfChanged(
            storage = storage,
            deviceId = deviceId,
            newPythonItems = items,
            newPipPackages = pipPackages,
            newNodeStatus = null
        )
    }

    /** 手动检测 Node 工具链完成后同步刷新缓存 */
    suspend fun updateNodeEnv(
        storage: LocalFileStorage?,
        status: NodeEnvStatus
    ) {
        val deviceId = DeviceIdManager.ensureInitialized().deviceId
        persistIfChanged(
            storage = storage,
            deviceId = deviceId,
            newPythonItems = null,
            newPipPackages = null,
            newNodeStatus = status
        )
    }

    private suspend fun persistIfChanged(
        storage: LocalFileStorage?,
        deviceId: String,
        newPythonItems: List<EnvironmentItemStatus>?,
        newPipPackages: List<PipPackageInfo>?,
        newNodeStatus: NodeEnvStatus?
    ) {
        var changed = false
        var snapshotToSave: CachedEnvironmentSnapshot? = null

        mutex.withLock {
            val prev = snapshotCache ?: CachedEnvironmentSnapshot(boundDeviceId = deviceId)

            val candidatePython = newPythonItems?.map { it.toCachedItem() } ?: prev.pythonItems
            val pythonChanged = newPythonItems != null && candidatePython != prev.pythonItems
            if (pythonChanged && newPythonItems != null) {
                val currentUi = _pythonStatus.value.items
                val mergedUi = newPythonItems.map { item ->
                    val existing = currentUi.find { it.name == item.name }
                    if (existing != null) {
                        item.copy(
                            installLogs = existing.installLogs,
                            lastError = existing.lastError,
                            isSuccess = existing.isSuccess,
                            isUninstallAction = existing.isUninstallAction
                        )
                    } else {
                        item
                    }
                }
                _pythonStatus.value = FullEnvironmentStatus(items = mergedUi, isChecking = false)
            }

            val candidatePip = newPipPackages ?: prev.pipPackages
            val pipChanged = newPipPackages != null && candidatePip != prev.pipPackages
            if (pipChanged && newPipPackages != null) {
                _pipPackages.value = newPipPackages
            }

            val candidateNode = newNodeStatus ?: prev.nodeEnvStatus
            val nodeChanged = newNodeStatus != null && candidateNode != prev.nodeEnvStatus
            if (nodeChanged && newNodeStatus != null) {
                _nodeEnvStatus.value = newNodeStatus
            }

            changed = pythonChanged || pipChanged || nodeChanged || prev.boundDeviceId != deviceId
            if (changed) {
                val updated = CachedEnvironmentSnapshot(
                    boundDeviceId = deviceId,
                    updatedAtEpochMs = getCurrentTimeMillis(),
                    pythonItems = candidatePython,
                    pipPackages = candidatePip,
                    nodeEnvStatus = candidateNode
                )
                snapshotCache = updated
                snapshotToSave = updated
            }
        }

        if (changed && storage != null && snapshotToSave != null && deviceId.isNotBlank()) {
            runCatching {
                val json = looseJson.encodeToString(snapshotToSave)
                storage.saveToFileAtomic(CACHE_FILE, json)
                AppLogger.i(TAG, "环境状态有更新，已原子写入设备绑定缓存 (${deviceId.take(8)})")
            }.onFailure { e ->
                AppLogger.w(TAG, "写入环境缓存失败: ${e.message}")
            }
        } else {
            AppLogger.i(TAG, "后台环境验证完成：无变化，保持现状")
        }
    }

    private fun CachedEnvironmentItem.toUiItem(): EnvironmentItemStatus =
        EnvironmentItemStatus(
            name = name,
            labelRes = resolveLabelRes(name),
            isInstalled = isInstalled,
            version = version,
            latestVersion = latestVersion,
            officialUrl = officialUrl
        )

    private fun EnvironmentItemStatus.toCachedItem(): CachedEnvironmentItem =
        CachedEnvironmentItem(
            name = name,
            isInstalled = isInstalled,
            version = version,
            latestVersion = latestVersion,
            officialUrl = officialUrl
        )

    private fun resolveLabelRes(name: String): StringResource = when (name) {
        "python" -> Res.string.env_item_python
        "rembg" -> Res.string.env_item_rembg
        "pillow" -> Res.string.env_item_pillow
        "onnxruntime" -> Res.string.env_item_onnxruntime
        else -> Res.string.env_item_python
    }
}
