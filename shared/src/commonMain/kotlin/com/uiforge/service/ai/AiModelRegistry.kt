package com.uiforge.service.ai

import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.ai.AiModelCatalog
import com.uiforge.model.ai.AiModelDefaults
import com.uiforge.model.ai.AiModelDefaultsConfig
import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.ai.AiModelResolver
import com.uiforge.model.ai.AiModelRole
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import uiforge.composeapp.generated.resources.Res

/**
 * 全局通用 AI 模型注册与外部缓存管理中心。
 *
 * 核心职责：
 * 1. **内置权威默认映射**：程序运行时默认角色映射 ([defaultsFlow]) 始终以内置打包资源 `files/default_ai_models.json` 为权威来源；
 * 2. **外部缓存动态模型列表**：模型列表 ([modelsFlow]) 优先从外部缓存 `models/ai_models.json` 读取，缺失时回退内置列表并落盘；
 * 3. **手动在线刷新与响应式广播**：支持在设置页或对话界面手动触发远端拉取，成功后覆盖更新外部缓存并
 *    通过 [modelsFlow] 实时刷新所有订阅界面。
 */
object AiModelRegistry {
    private const val TAG = "AiModelRegistry"
    private const val EXTERNAL_MODELS_PATH = "models/ai_models.json"
    private const val BUNDLED_DEFAULT_RESOURCE = "files/default_ai_models.json"

    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val initMutex = Mutex()
    private val refreshMutex = Mutex()

    private val _modelsFlow = MutableStateFlow<List<AiModelInfo>>(emptyList())
    val modelsFlow: StateFlow<List<AiModelInfo>> = _modelsFlow.asStateFlow()

    private val _defaultsFlow = MutableStateFlow(AiModelDefaultsConfig())
    val defaultsFlow: StateFlow<AiModelDefaultsConfig> = _defaultsFlow.asStateFlow()

    private val _updatedAtEpochMsFlow = MutableStateFlow(0L)
    val updatedAtEpochMsFlow: StateFlow<Long> = _updatedAtEpochMsFlow.asStateFlow()

    private val _isRefreshingFlow = MutableStateFlow(false)
    val isRefreshingFlow: StateFlow<Boolean> = _isRefreshingFlow.asStateFlow()

    private var isInitialized = false

    /**
     * 幂等初始化：内置资源提供权威默认角色映射 (`defaults`)，外部缓存提供动态模型列表 (`models`)。
     * 若外部缓存缺失或损坏，则使用内置模型列表并落盘到外部文件。
     */
    suspend fun initialize(forceReloadFromDisk: Boolean = false) {
        if (isInitialized && !forceReloadFromDisk && _modelsFlow.value.isNotEmpty()) return
        initMutex.withLock {
            if (isInitialized && !forceReloadFromDisk && _modelsFlow.value.isNotEmpty()) return

            // 1. 先读取内置默认资源，始终将其 defaults 作为 _defaultsFlow 的权威来源
            val bundledCatalog = tryReadBundledDefaultCatalog()
            if (bundledCatalog != null) {
                _defaultsFlow.value = bundledCatalog.defaults
            }

            val storage = LocalFileStorage()
            val externalCatalog = tryReadExternalCatalog(storage)
            // 2. 外部缓存存在且 models 非空时优先使用外部 models 与 updatedAtEpochMs
            if (externalCatalog != null && externalCatalog.models.isNotEmpty()) {
                _modelsFlow.value = externalCatalog.models
                _updatedAtEpochMsFlow.value = externalCatalog.updatedAtEpochMs
                isInitialized = true
                AppLogger.i(TAG, "✅ 已从外部缓存加载 ${externalCatalog.models.size} 个模型（defaults 采用内置权威配置）: $EXTERNAL_MODELS_PATH")
                return
            }

            // 3. 外部缓存缺失/为空/损坏：使用内置 models 并原子写入外部缓存 models/ai_models.json（不覆盖 _defaultsFlow）
            if (bundledCatalog != null && bundledCatalog.models.isNotEmpty()) {
                _modelsFlow.value = bundledCatalog.models
                _updatedAtEpochMsFlow.value = bundledCatalog.updatedAtEpochMs
                isInitialized = true
                try {
                    val initialCatalog = AiModelCatalog(
                        schemaVersion = bundledCatalog.schemaVersion,
                        updatedAtEpochMs = bundledCatalog.updatedAtEpochMs,
                        defaults = _defaultsFlow.value,
                        models = bundledCatalog.models
                    )
                    val jsonText = jsonCodec.encodeToString(AiModelCatalog.serializer(), initialCatalog)
                    storage.saveToFileAtomic(EXTERNAL_MODELS_PATH, jsonText)
                    AppLogger.i(TAG, "📦 已从内置默认资源初始化并写入外部模型缓存 (${bundledCatalog.models.size} 个): $EXTERNAL_MODELS_PATH")
                } catch (e: Exception) {
                    AppLogger.w(TAG, "写入外部默认模型缓存失败（仅使用内存副本）: ${e.message}")
                }
            } else {
                AppLogger.w(TAG, "⚠️ 内置默认模型资源加载为空，当前模型列表为空")
                isInitialized = true
            }
        }
    }

    /**
     * 从远端接口手动拉取最新模型列表，并原子更新外部缓存文件 `models/ai_models.json`。
     */
    suspend fun refreshFromRemote(explicitApiKey: String? = null): Result<List<AiModelInfo>> {
        if (!isInitialized) {
            initialize()
        }
        return refreshMutex.withLock {
            _isRefreshingFlow.value = true
            try {
                val fetchResult = AiModelSyncService().fetchModels(explicitApiKey = explicitApiKey)
                fetchResult.fold(
                    onSuccess = { freshModels ->
                        val now = getCurrentTimeMillis()
                        val catalog = AiModelCatalog(
                            schemaVersion = 1,
                            updatedAtEpochMs = now,
                            defaults = _defaultsFlow.value,
                            models = freshModels
                        )
                        val jsonText = jsonCodec.encodeToString(AiModelCatalog.serializer(), catalog)
                        LocalFileStorage().saveToFileAtomic(EXTERNAL_MODELS_PATH, jsonText)
                        _modelsFlow.value = freshModels
                        _updatedAtEpochMsFlow.value = now
                        isInitialized = true
                        AppLogger.i(TAG, "🔄 模型列表已更新并保存到外部缓存 (${freshModels.size} 个)")
                        Result.success(freshModels)
                    },
                    onFailure = { error ->
                        Result.failure(error)
                    }
                )
            } catch (e: Exception) {
                AppLogger.w(TAG, "更新模型列表并写入外部缓存失败: ${e.message}")
                Result.failure(e)
            } finally {
                _isRefreshingFlow.value = false
            }
        }
    }

    /**
     * 获取当前已加载的模型列表快照。
     */
    fun getModels(): List<AiModelInfo> = _modelsFlow.value

    /**
     * 按模型名称（忽略大小写）精确查找模型元数据。
     */
    fun findByName(name: String?): AiModelInfo? {
        if (name.isNullOrBlank()) return null
        val target = name.trim()
        return _modelsFlow.value.firstOrNull { it.modelName.equals(target, ignoreCase = true) }
    }

    /**
     * 获取指定角色的默认模型实体。
     *
     * 优先读取由内置配置决定的权威 [defaultsFlow] 映射；
     * 若未配置或对应模型已下线，则由 [AiModelResolver.resolveDefaultModel] 按能力规则动态推导。
     */
    fun getDefaultModel(role: AiModelRole = AiModelRole.CHAT): AiModelInfo {
        val configuredId = _defaultsFlow.value.getModelId(role)
        if (configuredId.isNotBlank()) {
            findByName(configuredId)?.let { return it }
        }
        AiModelResolver.resolveDefaultModel(role, _modelsFlow.value)?.let { return it }
        return AiModelDefaults.fallbackModel(configuredId)
    }

    /**
     * 获取指定角色的默认模型 ID（无任何代码硬编码，均来自外置配置或动态规则）。
     */
    fun getDefaultModelId(role: AiModelRole = AiModelRole.CHAT): String {
        return getDefaultModel(role).modelName.ifBlank { _defaultsFlow.value.getModelId(role) }
    }

    /**
     * 按首选名称解析模型，未命中时尝试回退名称，仍未命中时按角色规则取默认模型。
     */
    fun resolveOrFallback(
        name: String?,
        fallbackName: String? = null,
        fallbackRole: AiModelRole = AiModelRole.CHAT
    ): AiModelInfo {
        findByName(name)?.let { return it }
        findByName(fallbackName)?.let { return it }
        if (_modelsFlow.value.isNotEmpty()) {
            return getDefaultModel(fallbackRole)
        }
        val candidateName = name?.trim()?.ifBlank { null }
            ?: fallbackName?.trim()?.ifBlank { null }
            ?: _defaultsFlow.value.getModelId(fallbackRole)
        return AiModelDefaults.fallbackModel(candidateName)
    }

    private suspend fun tryReadExternalCatalog(storage: LocalFileStorage): AiModelCatalog? {
        return try {
            if (!storage.exists(EXTERNAL_MODELS_PATH)) return null
            val content = storage.readFromFile(EXTERNAL_MODELS_PATH)?.trim()
            if (content.isNullOrEmpty()) return null
            jsonCodec.decodeFromString(AiModelCatalog.serializer(), content)
        } catch (e: Exception) {
            AppLogger.w(TAG, "读取外部模型缓存失败，将回退内置默认资源: ${e.message}")
            null
        }
    }

    private suspend fun tryReadBundledDefaultCatalog(): AiModelCatalog? {
        return try {
            val bytes = Res.readBytes(BUNDLED_DEFAULT_RESOURCE)
            val content = bytes.decodeToString()
            jsonCodec.decodeFromString(AiModelCatalog.serializer(), content)
        } catch (e: Exception) {
            AppLogger.e(TAG, "读取内置默认模型资源失败: ${e.message}", e)
            null
        }
    }
}
