package com.uiforge.utils

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.uiforge.userHomePath

/**
 * 全应用级别的运行环境配置单例。
 * 用于集中管理如数据根目录、当前选中的模板等全局状态。
 */
object GlobalAppEnv {
    private val _dataRoot = MutableStateFlow("")
    private val _customProjectDirs = MutableStateFlow<Map<String, String>>(emptyMap())

    /** 当前动态的数据存储根目录路径 (绝对路径) */
    val dataRoot: StateFlow<String> = _dataRoot.asStateFlow()

    /**
     * 获取当前的绝对根目录字符串。
     * 业务代码应优先使用 TemplateFile，而非直接操作此字符串。
     */
    val currentRootPath: String get() = _dataRoot.value

    /**
     * 更新全局数据根目录。
     * 当设置中更改了路径或应用初始化加载配置后调用。
     */
    fun updateDataRoot(newPath: String) {
        val normalized = newPath.replace("\\", "/").removeSuffix("/")
        _dataRoot.value = normalized
        AppLogger.i("GlobalAppEnv", "🌍 全局数据根目录已更新: $normalized")
    }

    /**
     * 兼容兜底：确保全局根目录可用。
     *
     * 当 [currentRootPath] 尚未初始化（例如脱离主应用初始化链路单独使用 TemplateFile、
     * 单元测试或外部宿主先行调用）时，自动以项目跨平台属性 [userHomePath]（当前用户主目录，
     * 如 `C:/Users/xxx`）作为默认数据根目录并记录告警日志，
     * 从而保证相对路径始终能够解析出正确的绝对路径。
     *
     * @return 保证非空的当前数据根目录（绝对路径字符串）。
     */
    fun ensureInitialized(): String {
        if (_dataRoot.value.isNotBlank()) return _dataRoot.value

        // 兜底根目录：用户主目录（复用项目 Platform.kt 中的跨平台属性，如 C:/Users/xxx）
        val fallback = try {
            userHomePath.ifBlank { "/" }
                .replace("\\", "/")
                .trimEnd('/')
                .ifBlank { "/" }
        } catch (_: Throwable) {
            "/"
        }

        _dataRoot.value = fallback
        AppLogger.w("GlobalAppEnv", "⚠️ 全局数据根目录尚未初始化，已自动回退为用户主目录: $fallback")
        return fallback
    }

    /**
     * 注册自定义工程物理存储目录映射。
     * 路径统一通过 replace("\\", "/").trimEnd('/') 归一化。
     */
    fun registerCustomProjectDir(projectKey: String, projectDir: String) {
        val normalizedDir = projectDir.replace("\\", "/").trimEnd('/')
        _customProjectDirs.value = _customProjectDirs.value + (projectKey to normalizedDir)
    }

    /**
     * 注销指定工程的自定义物理存储目录映射。
     */
    fun unregisterCustomProjectDir(projectKey: String) {
        _customProjectDirs.value = _customProjectDirs.value - projectKey
    }

    /**
     * 全量替换自定义工程物理存储目录映射表。
     * 所有路径均经由 replace("\\", "/").trimEnd('/') 归一化。
     */
    fun replaceCustomProjectDirs(mapping: Map<String, String>) {
        val normalized = mapping.mapValues { (_, dir) -> dir.replace("\\", "/").trimEnd('/') }
        _customProjectDirs.value = normalized
    }

    /**
     * 获取所有自定义工程目录映射只读快照。
     */
    fun getCustomProjectDirs(): Map<String, String> = _customProjectDirs.value

    /**
     * 获取指定工程标识的自定义物理存储目录（先精确查，找不到再按 ignoreCase = true 匹配）。
     */
    fun getCustomProjectDir(projectKey: String): String? {
        val dirs = _customProjectDirs.value
        dirs[projectKey]?.let { return it }
        return dirs.entries.firstOrNull { it.key.equals(projectKey, ignoreCase = true) }?.value
    }

    /**
     * 解析指定工程的物理根目录。命中 getCustomProjectDir 返回之，
     * 否则返回 "${ensureInitialized().replace("\\", "/").trimEnd('/')}/templates/$projectKey"。
     */
    fun resolveProjectDir(projectKey: String): String {
        return getCustomProjectDir(projectKey) ?: "${ensureInitialized().replace("\\", "/").trimEnd('/')}/templates/$projectKey"
    }

    /**
     * 将 path.replace("\\", "/").trimStart('/') 规范化；
     * 若以 "templates/" 开头，去掉 "templates/" 后按首个 '/' 拆出 projectKey 与 subPath（无 '/' 时 subPath = ""）；
     * 若 getCustomProjectDir(projectKey) 命中 customDir，返回 if (subPath.isEmpty()) customDir else "$customDir/$subPath"，
     * 否则返回 null。
     */
    fun remapTemplatePath(path: String): String? {
        val normalized = path.replace("\\", "/").trimStart('/')
        if (!normalized.startsWith("templates/")) return null
        val afterTemplates = normalized.removePrefix("templates/")
        val slashIndex = afterTemplates.indexOf('/')
        val projectKey = if (slashIndex >= 0) afterTemplates.substring(0, slashIndex) else afterTemplates
        val subPath = if (slashIndex >= 0) afterTemplates.substring(slashIndex + 1) else ""
        val customDir = getCustomProjectDir(projectKey) ?: return null
        return if (subPath.isEmpty()) customDir else "$customDir/$subPath"
    }
}