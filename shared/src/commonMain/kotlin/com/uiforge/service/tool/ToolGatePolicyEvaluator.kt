package com.uiforge.service.tool

import com.uiforge.manager.ConfigManager
import com.uiforge.model.ai.AiModelRole
import com.uiforge.model.ai.ToolGateCatalog
import com.uiforge.model.ai.ToolGateRule
import com.uiforge.service.ai.AiModelRegistry
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import uiforge.composeapp.generated.resources.Res

/**
 * 配置化工具门禁策略评估器。
 *
 * 优先从外部配置 `~/.uiforge/models/tool_gates.json` 加载规则；
 * 若外部文件不存在或损坏，则从内置资源 `files/default_tool_gates.json` 初始化并原子写入外置文件。
 */
object ToolGatePolicyEvaluator {
    private const val TAG = "ToolGatePolicyEvaluator"
    private const val EXTERNAL_TOOL_GATES_PATH = "models/tool_gates.json"
    private const val BUNDLED_DEFAULT_RESOURCE = "files/default_tool_gates.json"

    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val initMutex = Mutex()

    @kotlin.concurrent.Volatile
    private var cachedCatalog: ToolGateCatalog? = null

    /**
     * 冷启动同步兜底规则（当尚未执行异步初始化时使用，避免同步声明过滤漏防）
     */
    private val fallbackCatalog = ToolGateCatalog(
        version = 1,
        rules = listOf(
            ToolGateRule(
                id = "nano_banana_3_native_cut_edit",
                targetModelScope = "image",
                modelNamePattern = ".*nano-banana-3.*",
                disabledTools = listOf("remove_background", "process_image_skia"),
                reason = "当前生图模型为 Nano Banana 3，已原生支持高保真参考图切割、编辑与透明通道生成，禁止调用本地后处理/抠图工具，请直接通过 generate_image 传入 referenceImagePaths 与 editMode 完成。",
                enabled = true
            )
        )
    )

    /**
     * 幂等加载外置工具门禁配置；若不存在则由内置默认资源初始化落盘。
     */
    suspend fun initialize(forceReloadFromDisk: Boolean = false) {
        if (cachedCatalog != null && !forceReloadFromDisk) return
        initMutex.withLock {
            if (cachedCatalog != null && !forceReloadFromDisk) return

            val storage = LocalFileStorage()
            val externalCatalog = tryReadExternalCatalog(storage)
            if (externalCatalog != null) {
                cachedCatalog = externalCatalog
                AppLogger.i(TAG, "✅ 已从外部配置加载 ${externalCatalog.rules.size} 条工具门禁规则: $EXTERNAL_TOOL_GATES_PATH")
                return
            }

            val bundledCatalog = tryReadBundledDefaultCatalog()
            if (bundledCatalog != null) {
                cachedCatalog = bundledCatalog
                try {
                    val jsonText = jsonCodec.encodeToString(ToolGateCatalog.serializer(), bundledCatalog)
                    storage.saveToFileAtomic(EXTERNAL_TOOL_GATES_PATH, jsonText)
                    AppLogger.i(TAG, "📦 已从内置默认资源初始化工具门禁配置 (${bundledCatalog.rules.size} 条): $EXTERNAL_TOOL_GATES_PATH")
                } catch (e: Exception) {
                    AppLogger.w(TAG, "写入外部默认工具门禁配置失败（仅使用内存副本）: ${e.message}")
                }
            } else {
                cachedCatalog = fallbackCatalog
                AppLogger.w(TAG, "⚠️ 内置默认工具门禁资源加载失败，已使用内存兜底规则")
            }
        }
    }

    /**
     * 确保在挂起上下文中已完成外置配置加载。
     */
    suspend fun ensureLoaded() {
        if (cachedCatalog == null) {
            initialize()
        }
    }

    /**
     * 解析当前生效的生图模型名（用户预设优先，回退到 IMAGE 角色默认模型），作为声明层与执行层共用的模型名来源。
     */
    suspend fun resolveActiveImageModelName(): String? =
        ConfigManager().loadKey("DEFAULT_IMAGE_GEN_MODEL")?.ifBlank { null }
            ?: AiModelRegistry.getDefaultModelId(AiModelRole.IMAGE)

    /**
     * 根据当前激活的对话模型与生图模型，评估被门禁阻断的工具集合。
     *
     * @return Map<工具名, 阻断原因>
     */
    fun evaluateBlockedTools(
        activeChatModel: String?,
        activeImageModel: String?
    ): Map<String, String> {
        val catalog = cachedCatalog ?: fallbackCatalog
        if (catalog.rules.isEmpty()) return emptyMap()

        val chatModel = activeChatModel?.trim().orEmpty()
        val imageModel = activeImageModel?.trim().orEmpty()
        val blocked = linkedMapOf<String, String>()

        for (rule in catalog.rules) {
            if (!rule.enabled || rule.disabledTools.isEmpty() || rule.modelNamePattern.isBlank()) {
                continue
            }
            val regex = runCatching {
                Regex(rule.modelNamePattern, RegexOption.IGNORE_CASE)
            }.onFailure { err ->
                AppLogger.w(TAG, "工具门禁规则 [${rule.id}] 正则解析失败 (${rule.modelNamePattern}): ${err.message}")
            }.getOrNull() ?: continue

            val matched = when (rule.targetModelScope.trim().lowercase()) {
                "image" -> imageModel.isNotEmpty() && regex.containsMatchIn(imageModel)
                "chat" -> chatModel.isNotEmpty() && regex.containsMatchIn(chatModel)
                "any" -> (imageModel.isNotEmpty() && regex.containsMatchIn(imageModel)) ||
                    (chatModel.isNotEmpty() && regex.containsMatchIn(chatModel))
                else -> false
            }

            if (matched) {
                val reasonText = rule.reason.ifBlank {
                    "当前模型策略 (${rule.id}) 已禁用该工具"
                }
                for (toolName in rule.disabledTools) {
                    val trimmedName = toolName.trim()
                    if (trimmedName.isNotEmpty() && trimmedName !in blocked) {
                        blocked[trimmedName] = reasonText
                    }
                }
            }
        }

        return blocked
    }

    private suspend fun tryReadExternalCatalog(storage: LocalFileStorage): ToolGateCatalog? {
        return try {
            if (!storage.exists(EXTERNAL_TOOL_GATES_PATH)) return null
            val content = storage.readFromFile(EXTERNAL_TOOL_GATES_PATH)?.trim()
            if (content.isNullOrEmpty()) return null
            jsonCodec.decodeFromString(ToolGateCatalog.serializer(), content)
        } catch (e: Exception) {
            AppLogger.w(TAG, "读取外部工具门禁配置失败，将回退内置默认资源: ${e.message}")
            null
        }
    }

    private suspend fun tryReadBundledDefaultCatalog(): ToolGateCatalog? {
        return try {
            val bytes = Res.readBytes(BUNDLED_DEFAULT_RESOURCE)
            val content = bytes.decodeToString()
            jsonCodec.decodeFromString(ToolGateCatalog.serializer(), content)
        } catch (e: Exception) {
            AppLogger.w(TAG, "读取内置默认工具门禁资源失败: ${e.message}")
            null
        }
    }
}
