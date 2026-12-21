package com.uiforge.ui.component.dialog

import com.uiforge.manager.ConfigManager
import com.uiforge.utils.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 弹窗尺寸与相对位移缓存快照。
 * 记录相对宿主视口全景的百分比比例，确保在窗口缩放重开后无缝等比复原。
 *
 * 严格校验规则：
 * 1. 所有字段必须为有限数（!isFinite() 直接非法）；
 * 2. 宽度比例与高度比例必须在 10% ~ 100% 视口范围内 (0.10f..1.0f)；
 * 3. 相对居中点的位移比例必须在 -100% ~ 100% 视口极值范围内 (-1.0f..1.0f)。
 */
@Serializable
data class DialogSizeRatioCache(
    val widthRatio: Float,
    val heightRatio: Float,
    val offsetXRatio: Float,
    val offsetYRatio: Float
) {
    /**
     * 校验当前条目数据是否符合合法物理百分比规范。
     */
    fun isValid(): Boolean {
        return widthRatio.isFinite() &&
                heightRatio.isFinite() &&
                offsetXRatio.isFinite() &&
                offsetYRatio.isFinite() &&
                widthRatio in 0.10f..1.0f &&
                heightRatio in 0.10f..1.0f &&
                offsetXRatio in -1.0f..1.0f &&
                offsetYRatio in -1.0f..1.0f
    }
}

/**
 * 弹窗尺寸与位移百分比比例持久化缓存仓库。
 * 托管内存高速镜像，并在变更时通过 [ConfigManager] 异步防抖落盘至本地存储；
 * 启动时自动异步预加载，并支持挂起式 [ensureLoaded] 确保冷启动数据就绪。
 */
object DialogSizeCacheStore {
    /** 持久化配置键名（规范指定） */
    const val KEY_DIALOG_SIZE_RATIOS = "DIALOG_SIZE_RATIOS_JSON"

    /** 防抖持久化延迟时间 (毫秒) */
    private const val DEBOUNCE_DELAY_MS = 300L

    private val jsonHelper = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val configManager = ConfigManager()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /** 内存级百分比缓存镜像，采用写时复制保证多平台并发读取安全 */
    private var cache: Map<String, DialogSizeRatioCache> = emptyMap()

    @Volatile
    private var isLoaded = false

    private var loadJob: Job? = null
    private var saveJob: Job? = null

    init {
        loadJob = scope.launch {
            loadFromDisk()
        }
    }

    /**
     * 挂起等待首次磁盘加载完成。供需要在弹窗首帧前确保缓存恢复的调用点调用。
     */
    suspend fun ensureLoaded() {
        if (isLoaded) return
        loadJob?.join()
    }

    /**
     * 从本地持久化存储加载并进行严格校验。
     * 若反序列化失败、结构不匹配或包含旧版非法格式，直接丢弃非法条目或整份缓存。
     */
    private suspend fun loadFromDisk() {
        if (isLoaded) return
        try {
            val rawJson = configManager.loadKey(KEY_DIALOG_SIZE_RATIOS)?.trim()
            if (!rawJson.isNullOrBlank()) {
                val decoded = jsonHelper.decodeFromString<Map<String, DialogSizeRatioCache>>(rawJson)
                // 严格过滤：条目 Key 不能为空且各字段必须通过 isValid 校验
                val validEntries = decoded.filter { (key, ratio) ->
                    key.isNotBlank() && ratio.isValid()
                }

                // 合并到内存缓存（不覆盖应用运行初期已经更新的更新值）
                val merged = validEntries.toMutableMap()
                cache.forEach { (k, v) ->
                    if (v.isValid()) {
                        merged[k] = v
                    }
                }
                cache = merged
            }
        } catch (e: Exception) {
            AppLogger.w("DialogSizeCacheStore", "反序列化弹窗尺寸缓存失败，已丢弃非法缓存: ${e.message}")
            // 旧版非百分比数据或非法格式直接抛弃并清除非法持久化键，回退默认
            try {
                configManager.saveKey(KEY_DIALOG_SIZE_RATIOS, "{}")
            } catch (_: Exception) {}
        } finally {
            isLoaded = true
        }
    }

    /**
     * 读取指定弹窗的尺寸与位移比例快照。
     * 若未命中或未通过有效性检验则返回 null（由调用端回退默认尺寸与居中位置）。
     */
    fun get(key: String): DialogSizeRatioCache? {
        val entry = cache[key] ?: return null
        return if (entry.isValid()) entry else null
    }

    /**
     * 存入或更新指定弹窗的尺寸与位移比例快照，触发异步防抖持久化。
     * 若键为空或数据校验不通过，直接丢弃不予存入。
     */
    fun put(key: String, cacheRatio: DialogSizeRatioCache) {
        if (key.isBlank() || !cacheRatio.isValid()) {
            AppLogger.w("DialogSizeCacheStore", "尝试写入非法的弹窗尺寸快照，已丢弃: key=$key, ratio=$cacheRatio")
            return
        }
        val current = cache.toMutableMap()
        current[key] = cacheRatio
        cache = current
        scheduleDebouncedSave()
    }

    /**
     * 移除指定弹窗的尺寸缓存并同步防抖持久化。
     */
    fun remove(key: String) {
        if (!cache.containsKey(key)) return
        val current = cache.toMutableMap()
        current.remove(key)
        cache = current
        scheduleDebouncedSave()
    }

    /**
     * 清空全部缓存并同步防抖持久化。
     */
    fun clear() {
        if (cache.isEmpty()) return
        cache = emptyMap()
        scheduleDebouncedSave()
    }

    /**
     * 触发异步防抖保存
     */
    private fun scheduleDebouncedSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(DEBOUNCE_DELAY_MS)
            persistToDisk()
        }
    }

    /**
     * 将当前有效的缓存写入 ConfigManager 持久化
     */
    private suspend fun persistToDisk() {
        try {
            val validMap = cache.filter { (k, v) -> k.isNotBlank() && v.isValid() }
            val serialized = jsonHelper.encodeToString(validMap)
            configManager.saveKey(KEY_DIALOG_SIZE_RATIOS, serialized)
        } catch (e: Exception) {
            AppLogger.w("DialogSizeCacheStore", "持久化弹窗尺寸比例缓存失败: ${e.message}")
        }
    }
}
