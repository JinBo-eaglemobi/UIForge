package com.uiforge.manager

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.uiforge.data.TemplateFile
import com.uiforge.ui.component.chat.traffic.TrafficSortOrder
import com.uiforge.utils.AppLogger

/**
 * 通信报文弹窗持久化偏好管理器。
 *
 * 核心职能：
 * 1. 跨弹窗生命周期记忆排序规则 ([TrafficSortOrder]) 与方向筛选 ([filterDirection])；
 * 2. 支持退出应用重新启动后，100% 保持用户的排查习惯；
 * 3. 内存单例高速读取，改用 [ConfigManager] 统一读写全局 `config.conf`；
 * 4. 自动迁移并清理旧版 `preferences/traffic_pref.json`。
 */
object TrafficLogPreferences {
    private const val PREF_PATH = "preferences/traffic_pref.json"
    private const val KEY_TRAFFIC_SORT_ORDER = "TRAFFIC_SORT_ORDER"
    private const val KEY_TRAFFIC_FILTER_DIRECTION = "TRAFFIC_FILTER_DIRECTION"

    private val jsonHelper = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val configManager = ConfigManager()

    @Serializable
    private data class TrafficLogPrefData(
        val sortOrder: TrafficSortOrder = TrafficSortOrder.TIME_ASC,
        val filterDirection: String? = null
    )

    private var currentData = TrafficLogPrefData()
    private var isLoaded = false

    private val scope = CoroutineScope(Dispatchers.Default)

    init {
        scope.launch {
            loadInternal()
        }
    }

    /**
     * 挂起加载本地磁盘持久化偏好数据
     */
    suspend fun loadInternal() {
        if (isLoaded) return
        try {
            var sortOrder = currentData.sortOrder
            var filterDirection = currentData.filterDirection

            val confSort = configManager.loadKey(KEY_TRAFFIC_SORT_ORDER)
            if (confSort != null) {
                sortOrder = try {
                    TrafficSortOrder.valueOf(confSort)
                } catch (e: Exception) {
                    TrafficSortOrder.TIME_ASC
                }
            }
            val confFilter = configManager.loadKey(KEY_TRAFFIC_FILTER_DIRECTION)
            if (confFilter != null) {
                filterDirection = confFilter.ifBlank { null }
            }

            // 检查旧版独立 json 文件是否存在；若存在则一次性反序列化迁移写入 ConfigManager 后删除旧文件
            val oldFile = TemplateFile(PREF_PATH)
            if (oldFile.exists()) {
                try {
                    val bytes = oldFile.readBytes()
                    if (bytes != null && bytes.isNotEmpty()) {
                        val legacy = jsonHelper.decodeFromString(TrafficLogPrefData.serializer(), bytes.decodeToString())
                        if (confSort == null) {
                            sortOrder = legacy.sortOrder
                            configManager.saveKey(KEY_TRAFFIC_SORT_ORDER, legacy.sortOrder.name)
                        }
                        if (confFilter == null) {
                            filterDirection = legacy.filterDirection
                            configManager.saveKey(KEY_TRAFFIC_FILTER_DIRECTION, legacy.filterDirection ?: "")
                        }
                    }
                } catch (e: Exception) {
                    AppLogger.w("TrafficLogPreferences", "迁移旧 traffic_pref.json 失败: ${e.message}")
                } finally {
                    oldFile.delete()
                }
            }

            currentData = TrafficLogPrefData(sortOrder = sortOrder, filterDirection = filterDirection)
        } catch (e: Exception) {
            AppLogger.w("TrafficLogPreferences", "加载通信报文偏好失败，使用默认值: ${e.message}")
        } finally {
            isLoaded = true
        }
    }

    /**
     * 获取当前偏好的报文排序模式
     */
    fun getSortOrder(): TrafficSortOrder = currentData.sortOrder

    /**
     * 获取当前偏好的方向过滤状态（null 为全部，或 "REQ" / "RESP"）
     */
    fun getFilterDirection(): String? = currentData.filterDirection

    /**
     * 更新报文排序与过滤偏好，并在后台异步持久化
     */
    fun updatePreferences(sortOrder: TrafficSortOrder, filterDirection: String?) {
        if (currentData.sortOrder == sortOrder && currentData.filterDirection == filterDirection) return
        currentData = currentData.copy(sortOrder = sortOrder, filterDirection = filterDirection)
        scope.launch {
            try {
                configManager.saveKey(KEY_TRAFFIC_SORT_ORDER, sortOrder.name)
                configManager.saveKey(KEY_TRAFFIC_FILTER_DIRECTION, filterDirection ?: "")
            } catch (e: Exception) {
                AppLogger.e("TrafficLogPreferences", "持久化通信报文偏好失败", e)
            }
        }
    }
}
