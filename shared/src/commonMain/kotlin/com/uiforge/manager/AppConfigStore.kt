package com.uiforge.manager

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import com.uiforge.data.TemplateFile
import com.uiforge.ui.uistudio.model.AgentPreference
import com.uiforge.utils.AppLogger

/**
 * 统一应用与项目配置状态仓库
 *
 * 核心职能：
 * 1. 维护当前活跃项目 ID 与配置版本时钟（Flow 驱动响应式 UI 刷新）；
 * 2. 区分全局配置与项目私有级配置（[PROJECT_SCOPED_KEYS] 拦截）；
 * 3. 读写 `templates/{projectId}/config.conf`，保障并发互斥安全；
 * 4. 向上提供 loadEffectiveKey / saveEffectiveKey 级联调度；
 * 5. 迁移旧 `agent_pref.json` 偏好数据至 `config.conf`。
 */
object AppConfigStore {

    private val _activeProjectIdFlow = MutableStateFlow<String?>(null)
    val activeProjectIdFlow: StateFlow<String?> = _activeProjectIdFlow.asStateFlow()

    private val _configVersionFlow = MutableStateFlow(0L)
    val configVersionFlow: StateFlow<Long> = _configVersionFlow.asStateFlow()

    val PROJECT_SCOPED_KEYS = setOf(
        "API_FLAVOR",
        "AI_CHAT_MODEL",
        "AI_THINKING_LEVEL",
        "AI_TEMPERATURE",
        "DEFAULT_IMAGE_GEN_MODEL",
        "AUTO_SWITCH_IMAGE_GEN_MODEL",
        "PROMPT_OPTIMIZE_MODEL",
        "PROMPT_LANGUAGE_PREF",
        "IMAGE_GEN_COUNT",
        "AI_AGENT_MAX_TOOL_ROUNDS",
        "ALLOW_AI_SCRIPT_AUTO_EXECUTION",
        "ALLOW_AI_IMAGE_GEN_AUTO_EXECUTION"
    )

    private val projectConfigMutex = Mutex()

    fun setActiveProject(projectId: String?) {
        if (_activeProjectIdFlow.value != projectId) {
            _activeProjectIdFlow.value = projectId
            _configVersionFlow.value = _configVersionFlow.value + 1
        }
    }

    fun notifyConfigChanged() {
        _configVersionFlow.value = _configVersionFlow.value + 1
    }

    fun sanitizeProjectId(projectId: String): String = projectId.trim().replace(" ", "_")

    fun parseConfLines(lines: List<String>): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (rawLine in lines) {
            var line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("export ")) {
                line = line.removePrefix("export ").trim()
            }
            val eqIndex = line.indexOf('=')
            if (eqIndex != -1) {
                val key = line.substring(0, eqIndex).trim()
                val value = line.substring(eqIndex + 1).trim().removeSurrounding("\"")
                if (key.isNotEmpty()) {
                    result[key] = value
                }
            }
        }
        return result
    }

    fun upsertConfLines(lines: List<String>, keyName: String, keyValue: String): List<String> {
        val targetEntry = "$keyName=\"$keyValue\""
        var found = false
        val result = mutableListOf<String>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("$keyName=") || trimmed.startsWith("export $keyName=")) {
                result.add(targetEntry)
                found = true
            } else {
                result.add(line)
            }
        }
        if (!found) {
            result.add(targetEntry)
        }
        return result
    }

    suspend fun loadProjectKey(projectId: String, keyName: String): String? {
        return try {
            val file = TemplateFile("templates/${sanitizeProjectId(projectId)}/config.conf")
            if (!file.exists()) return null
            val bytes = file.readBytes() ?: return null
            val lines = bytes.decodeToString().lines()
            parseConfLines(lines)[keyName]
        } catch (e: Exception) {
            AppLogger.w("AppConfigStore", "loadProjectKey 异常: projectId=$projectId, keyName=$keyName, ${e.message}")
            null
        }
    }

    suspend fun saveProjectKey(projectId: String, keyName: String, keyValue: String) {
        projectConfigMutex.withLock {
            try {
                val file = TemplateFile("templates/${sanitizeProjectId(projectId)}/config.conf")
                val existingLines = if (file.exists()) {
                    file.readBytes()?.decodeToString()?.lines().orEmpty()
                } else {
                    emptyList()
                }
                val updatedLines = upsertConfLines(existingLines, keyName, keyValue)
                file.createParentDirs()
                file.writeBytes(updatedLines.joinToString("\n").encodeToByteArray())
                notifyConfigChanged()
            } catch (e: Exception) {
                AppLogger.w("AppConfigStore", "saveProjectKey 异常: projectId=$projectId, keyName=$keyName, ${e.message}")
            }
        }
    }

    suspend fun loadEffectiveKey(
        keyName: String,
        projectId: String? = activeProjectIdFlow.value,
        configManager: ConfigManager = ConfigManager()
    ): String? {
        if (projectId != null && keyName in PROJECT_SCOPED_KEYS) {
            val projectVal = loadProjectKey(projectId, keyName)
            if (projectVal != null) {
                return projectVal
            }
        }
        return configManager.loadKey(keyName)
    }

    suspend fun saveEffectiveKey(
        keyName: String,
        keyValue: String,
        projectId: String? = activeProjectIdFlow.value,
        configManager: ConfigManager = ConfigManager()
    ) {
        if (projectId != null && keyName in PROJECT_SCOPED_KEYS) {
            saveProjectKey(projectId, keyName, keyValue)
        } else {
            configManager.saveKey(keyName, keyValue)
            notifyConfigChanged()
        }
    }

    suspend fun migrateLegacyAgentPrefIfNeeded(
        projectId: String?,
        configManager: ConfigManager = ConfigManager()
    ) {
        val json = Json { ignoreUnknownKeys = true }
        try {
            val globalPrefFile = TemplateFile("preferences/agent_pref.json")
            if (globalPrefFile.exists()) {
                val bytes = globalPrefFile.readBytes()
                if (bytes != null && bytes.isNotEmpty()) {
                    val pref = json.decodeFromString<AgentPreference>(bytes.decodeToString())
                    if (configManager.loadKey("AI_CHAT_MODEL") == null) {
                        configManager.saveKey("AI_CHAT_MODEL", pref.modelName)
                    }
                    if (configManager.loadKey("AI_THINKING_LEVEL") == null) {
                        configManager.saveKey("AI_THINKING_LEVEL", pref.thinkingLevel.name)
                    }
                    if (configManager.loadKey("API_FLAVOR") == null) {
                        configManager.saveKey("API_FLAVOR", pref.apiFlavor.name)
                    }
                    if (configManager.loadKey("AI_TEMPERATURE") == null) {
                        configManager.saveKey("AI_TEMPERATURE", pref.temperature.toString())
                    }
                }
                globalPrefFile.delete()
            }
        } catch (e: Exception) {
            AppLogger.w("AppConfigStore", "迁移全局旧 agent_pref.json 失败: ${e.message}")
        }

        if (projectId != null) {
            val cleanProj = sanitizeProjectId(projectId)
            try {
                val projPrefFile = TemplateFile("templates/$cleanProj/agent_pref.json")
                if (projPrefFile.exists()) {
                    val bytes = projPrefFile.readBytes()
                    if (bytes != null && bytes.isNotEmpty()) {
                        val pref = json.decodeFromString<AgentPreference>(bytes.decodeToString())
                        if (loadProjectKey(cleanProj, "AI_CHAT_MODEL") == null) {
                            saveProjectKey(cleanProj, "AI_CHAT_MODEL", pref.modelName)
                        }
                        if (loadProjectKey(cleanProj, "AI_THINKING_LEVEL") == null) {
                            saveProjectKey(cleanProj, "AI_THINKING_LEVEL", pref.thinkingLevel.name)
                        }
                        if (loadProjectKey(cleanProj, "API_FLAVOR") == null) {
                            saveProjectKey(cleanProj, "API_FLAVOR", pref.apiFlavor.name)
                        }
                        if (loadProjectKey(cleanProj, "AI_TEMPERATURE") == null) {
                            saveProjectKey(cleanProj, "AI_TEMPERATURE", pref.temperature.toString())
                        }
                    }
                    projPrefFile.delete()
                }
                val legacyConfigFile = TemplateFile("templates/$cleanProj/agent_config.json")
                if (legacyConfigFile.exists()) {
                    legacyConfigFile.delete()
                }
            } catch (e: Exception) {
                AppLogger.w("AppConfigStore", "迁移项目 $cleanProj 旧 agent_pref.json 失败: ${e.message}")
            }
        }
    }
}
