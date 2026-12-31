package com.uiforge.manager

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import com.uiforge.manager.resource.ExternalResourceLoader
import com.uiforge.model.chat.MentionCategory
import com.uiforge.model.chat.MentionItem
import com.uiforge.model.chat.MentionPayload
import com.uiforge.model.skill.SkillActivationMode
import com.uiforge.model.skill.SkillMarkdownParser
import com.uiforge.model.skill.UiStudioSkill
import com.uiforge.service.ai.GeminiToolConfig
import com.uiforge.service.tool.ToolGatePolicyEvaluator
import com.uiforge.service.tool.ai.AiToolRegistry
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage

/**
 * UI Studio 技能与智能体能力调度管理器（标准 AI 智能体 Markdown 规范）
 *
 * 【核心架构原则】：
 * 1. 技能配置文件与人设指令 100% 外部 Markdown 文件化（YAML Frontmatter + Markdown Instructions），代码中 0 技能数据硬编码；
 * 2. 双层合并策略：内置出厂技能纯内存直读 composeResources（零落盘、升级即生效）；外部 `~/.uiforge/skills/` 仅承载用户新增或同名覆盖；
 * 3. 动态扫描支持：自动感知 ~/.uiforge/skills/<skill_id>/SKILL.md 子目录下新增或覆盖的标准技能并动态挂载；
 * 4. 严格遵循完全按需懒加载原则（On-Demand Loading），使用时异步加载并进入内存缓存，启动期零写盘 I/O；
 * 5. 独立于 PromptManager，专职于技能结构反序列化与运行时工具调度；停用状态统一由 ConfigManager 持久化。
 */
object UiStudioSkillManager {
    private const val TAG = "UiStudioSkillManager"
    private const val SKILLS_DIR = "skills"
    private const val SKILL_ENTRY_FILE = "SKILL.md"
    private const val BUILTIN_SKILLS_MANIFEST = "builtin_skills.json"
    private const val LEGACY_DISABLED_SKILLS_FILE = "disabled_skills.json"
    private const val DISABLED_SKILLS_CONFIG_KEY = "DISABLED_SKILLS"
    private const val LEGACY_CACHE_CLEANED_CONFIG_KEY = "SKILLS_LEGACY_CACHE_CLEANED"
    private val ALLOWED_RESOURCE_DIRS = setOf("references", "docs", "scripts", "assets")

    @Serializable
    private data class BuiltinSkillEntry(
        val id: String,
        val files: List<String> = emptyList()
    )

    private val storage = LocalFileStorage()
    private val configManager = ConfigManager()
    val resourceLoader = ExternalResourceLoader(storage)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** 内存技能缓存 */
    private var cachedSkills: List<UiStudioSkill>? = null
    /** 内置清单缓存（id -> files），用于资源列表兜底合并 */
    private var cachedBuiltinFilesMap: Map<String, List<String>> = emptyMap()

    /**
     * 按需获取已注册的全部技能列表（内置纯内存直读 + 外部用户目录动态叠加/覆盖，零落盘）
     * 【架构铁律】：代码中 0 技能名称硬编码，技能清单与元数据 100% 由外部 Markdown 自描述驱动
     */
    suspend fun getRegisteredSkills(bypassCache: Boolean = false): List<UiStudioSkill> {
        if (!bypassCache && cachedSkills != null) {
            return cachedSkills!!
        }

        val loadedMap = LinkedHashMap<String, UiStudioSkill>()
        val builtinFilesMap = LinkedHashMap<String, List<String>>()

        // 1. 内置只读层：直接从 composeResources 内存读取（零落盘，软件升级即刻生效）
        try {
            val builtinManifestRaw = resourceLoader.loadDefaultResourceText(SKILLS_DIR, BUILTIN_SKILLS_MANIFEST)
            val builtinEntries = json.decodeFromString<List<BuiltinSkillEntry>>(builtinManifestRaw)

            for (entry in builtinEntries) {
                val dirName = entry.id.trim()
                if (dirName.isEmpty()) continue
                builtinFilesMap[dirName] = entry.files.mapNotNull(::normalizeSafeResourcePath)
                try {
                    val content = resourceLoader.loadDefaultResourceText(SKILLS_DIR, "$dirName/$SKILL_ENTRY_FILE")
                    if (content.isNotBlank()) {
                        val skill = SkillMarkdownParser.parse(content, defaultId = dirName)
                        loadedMap[skill.id] = skill
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.w(TAG, "读取内置技能 [$dirName/$SKILL_ENTRY_FILE] 失败: ${e.message}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "未配置或读取内置技能清单失败: ${e.message}")
        }
        cachedBuiltinFilesMap = builtinFilesMap

        // 1.5 一次性迁移旧版 disabled_skills.json 并清理旧版释放的同名内置技能缓存目录
        cleanupLegacyBuiltinCacheOnce(builtinFilesMap.keys)

        // 2. 外部覆盖/新增层：纯动态扫描用户 ~/.uiforge/skills/ 目录（同名时外部优先覆盖内置）
        try {
            val skillDirs = storage.listDirectories(SKILLS_DIR)
            for (dirName in skillDirs) {
                if (dirName.startsWith(".")) continue

                val entryRelativePath = "$SKILLS_DIR/$dirName/$SKILL_ENTRY_FILE"
                try {
                    val content = storage.readFromFile(entryRelativePath)
                    if (!content.isNullOrBlank()) {
                        val skill = SkillMarkdownParser.parse(content, defaultId = dirName)
                        val isOverride = loadedMap.containsKey(skill.id)
                        loadedMap[skill.id] = skill
                        val tagText = if (isOverride) "覆盖内置" else "新增挂载"
                        AppLogger.i(TAG, "✨ 成功动态加载外部技能($tagText): ${skill.name} (${skill.id}) [来自 $entryRelativePath]")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.w(TAG, "解析外部技能目录 [$dirName] 失败: ${e.message}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "扫描外部技能目录失败", e)
        }

        val allList = loadedMap.values.toList()
        cachedSkills = allList
        return allList
    }

    /**
     * 同步获取当前内存已缓存的技能列表（若未加载则返回空列表）
     */
    fun getCachedSkills(): List<UiStudioSkill> {
        return cachedSkills ?: emptyList()
    }

    /**
     * 清除技能缓存（在外部技能文件变动时调用）
     */
    fun invalidateCache() {
        cachedSkills = null
        cachedBuiltinFilesMap = emptyMap()
        resourceLoader.clearCache()
    }

    /**
     * 升级自愈（仅执行一次）：
     * 1. 若存在旧版 skills/disabled_skills.json，迁移至 ConfigManager（仅当新配置为空时）并删除旧文件；
     * 2. 删除旧版释放的 skills/builtin_skills.json；
     * 3. 删除 ~/.uiforge/skills/ 下与内置技能同名的历史副本目录（保留用户自建的非内置目录）。
     *
     * 完成后写入标记，避免后续误删用户主动新建的同名覆盖技能。
     */
    private suspend fun cleanupLegacyBuiltinCacheOnce(builtinIds: Set<String>) {
        if (builtinIds.isEmpty()) return
        val alreadyCleaned = try {
            configManager.loadKey(LEGACY_CACHE_CLEANED_CONFIG_KEY) == "1"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (alreadyCleaned) return

        // 1. 迁移并删除旧版 disabled_skills.json
        val legacyDisabledPath = "$SKILLS_DIR/$LEGACY_DISABLED_SKILLS_FILE"
        try {
            if (storage.exists(legacyDisabledPath)) {
                val existingNew = getDisabledSkillIds()
                if (existingNew.isEmpty()) {
                    val raw = storage.readFromFile(legacyDisabledPath)
                    if (!raw.isNullOrBlank()) {
                        val migrated = runCatching {
                            json.decodeFromString<Set<String>>(raw)
                        }.getOrDefault(emptySet())
                        if (migrated.isNotEmpty()) {
                            setDisabledSkillIds(migrated)
                            AppLogger.i(TAG, "🔄 已迁移旧版禁用技能配置 (${migrated.size} 项) 至 ConfigManager")
                        }
                    }
                }
                storage.deleteFile(legacyDisabledPath)
                AppLogger.i(TAG, "🧹 已清理旧版状态文件: $legacyDisabledPath")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "迁移/清理旧版 $legacyDisabledPath 失败: ${e.message}")
        }

        // 2. 删除旧版释放的 builtin_skills.json
        val legacyManifestPath = "$SKILLS_DIR/$BUILTIN_SKILLS_MANIFEST"
        try {
            if (storage.exists(legacyManifestPath)) {
                storage.deleteFile(legacyManifestPath)
                AppLogger.i(TAG, "🧹 已清理旧版清单文件: $legacyManifestPath")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "清理旧版 $legacyManifestPath 失败: ${e.message}")
        }

        // 3. 删除与内置技能同名的历史副本目录（严格保留非内置的用户自定义目录）
        try {
            val diskDirs = storage.listDirectories(SKILLS_DIR)
            for (dirName in diskDirs) {
                if (dirName.startsWith(".") || dirName !in builtinIds) continue
                try {
                    val deleted = storage.deleteDirectory("$SKILLS_DIR/$dirName")
                    if (deleted) {
                        AppLogger.i(TAG, "🧹 已清理旧版内置技能同名缓存目录: $SKILLS_DIR/$dirName")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.w(TAG, "清理旧版内置技能目录 [$dirName] 失败: ${e.message}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "扫描清理旧版内置技能目录失败: ${e.message}")
        }

        // 4. 写入一次性完成标记，避免未来误删用户主动创建的同名覆盖技能
        try {
            configManager.saveKey(LEGACY_CACHE_CLEANED_CONFIG_KEY, "1")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "写入旧版技能清理完成标记失败: ${e.message}")
        }
    }

    /**
     * 列出指定技能下可供渐进式按需读取的附随资源文件（支持标准外部技能目录免清单自动发现）
     */
    suspend fun listSkillResourceFiles(skillId: String): List<String> {
        val safeSkillId = skillId.trim()
        if (safeSkillId.isEmpty() || safeSkillId.contains('/') || safeSkillId.contains('\\') || safeSkillId.contains("..")) {
            return emptyList()
        }
        val result = LinkedHashSet<String>()
        val skillRoot = "$SKILLS_DIR/$safeSkillId"

        for (subDir in ALLOWED_RESOURCE_DIRS) {
            collectSkillFilesRecursively("$skillRoot/$subDir", subDir, depth = 0, out = result)
        }
        cachedBuiltinFilesMap[safeSkillId]?.forEach { result.add(it) }
        return result.toList().sorted()
    }

    /**
     * 按相对路径安全读取指定技能的单一附随资源文件（磁盘优先 -> 内置资源兜底）
     */
    suspend fun readSkillResourceFile(skillId: String, resourcePath: String): String? {
        val safeSkillId = skillId.trim()
        if (safeSkillId.isEmpty() || safeSkillId.contains('/') || safeSkillId.contains('\\') || safeSkillId.contains("..")) {
            return null
        }
        val safeRel = normalizeSafeResourcePath(resourcePath) ?: return null
        val diskPath = "$SKILLS_DIR/$safeSkillId/$safeRel"

        val fromDisk = try {
            if (storage.exists(diskPath)) storage.readFromFile(diskPath) else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (!fromDisk.isNullOrBlank()) return fromDisk

        return try {
            resourceLoader.loadDefaultResourceText(SKILLS_DIR, "$safeSkillId/$safeRel")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun collectSkillFilesRecursively(
        storageDir: String,
        relPrefix: String,
        depth: Int,
        out: MutableSet<String>
    ) {
        if (depth > 3) return
        val files = try {
            storage.listFiles(storageDir)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        for (fileName in files) {
            if (fileName.startsWith(".")) continue
            out.add("$relPrefix/$fileName")
        }
        val subDirs = try {
            storage.listDirectories(storageDir)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        for (child in subDirs) {
            if (child.startsWith(".")) continue
            collectSkillFilesRecursively("$storageDir/$child", "$relPrefix/$child", depth + 1, out)
        }
    }

    private fun normalizeSafeResourcePath(raw: String): String? {
        val normalized = raw.trim().replace('\\', '/').trimStart('/')
        if (normalized.isEmpty()) return null
        if (normalized.contains(':') || normalized.contains("..")) return null
        val segments = normalized.split('/')
        if (segments.size < 2 || segments.any { it.isBlank() || it == "." || it == ".." }) return null
        if (segments.first() !in ALLOWED_RESOURCE_DIRS) return null
        return normalized
    }

    /**
     * 智能判定当前用户会话应激活的技能列表（挂起/异步按需版本）
     */
    suspend fun resolveActiveSkills(
        prompt: String,
        attachedMentions: List<MentionItem>,
        mode: SkillActivationMode = SkillActivationMode.AUTO,
        enabledSkillIds: Set<String>? = null
    ): List<UiStudioSkill> {
        val allSkills = getRegisteredSkills()
        val filtered = if (enabledSkillIds != null) allSkills.filter { it.id in enabledSkillIds } else allSkills
        return resolveFromSkills(filtered, prompt, attachedMentions, mode)
    }

    /**
     * 读取用户被禁用的技能 ID 集合（统一由 ConfigManager 持久化，逗号分隔无引号）
     */
    suspend fun getDisabledSkillIds(): Set<String> {
        val raw = try {
            configManager.loadKey(DISABLED_SKILLS_CONFIG_KEY)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "读取禁用技能配置失败: ${e.message}")
            null
        } ?: return emptySet()
        return raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    /**
     * 持久化用户被禁用的技能 ID 集合（统一由 ConfigManager 存储）
     */
    suspend fun setDisabledSkillIds(disabledIds: Set<String>) {
        try {
            val serialized = disabledIds
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .sorted()
                .joinToString(",")
            configManager.saveKey(DISABLED_SKILLS_CONFIG_KEY, serialized)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "持久化禁用技能配置失败: ${e.message}")
        }
    }

    /**
     * 校验技能当前是否处于启用状态
     */
    suspend fun isSkillEnabled(skillId: String): Boolean {
        val disabledIds = getDisabledSkillIds()
        if (skillId in disabledIds) return false
        val allSkills = getRegisteredSkills()
        val target = allSkills.firstOrNull { it.id == skillId } ?: return false
        return target.isSkillEnabled
    }

    /**
     * 获取所有当前已启用的技能清单（已排除被禁用的技能，红线隔离）
     */
    suspend fun getEnabledSkills(): List<UiStudioSkill> {
        val disabledIds = getDisabledSkillIds()
        return getRegisteredSkills().filter { it.isSkillEnabled && it.id !in disabledIds }
    }

    /**
     * 同步纯内存判定激活的技能列表（供 UI 状态高频绑定使用，复用已缓存技能）
     */
    fun resolveActiveSkillsSync(
        prompt: String,
        attachedMentions: List<MentionItem>,
        mode: SkillActivationMode = SkillActivationMode.AUTO,
        enabledSkillIds: Set<String>? = null
    ): List<UiStudioSkill> {
        val allSkills = getCachedSkills()
        val filtered = if (enabledSkillIds != null) allSkills.filter { it.id in enabledSkillIds } else allSkills
        return resolveFromSkills(filtered, prompt, attachedMentions, mode)
    }

    private fun resolveFromSkills(
        skills: List<UiStudioSkill>,
        prompt: String,
        attachedMentions: List<MentionItem>,
        mode: SkillActivationMode
    ): List<UiStudioSkill> {
        if (mode == SkillActivationMode.DISABLED) return emptyList()
        if (mode == SkillActivationMode.ALWAYS_ON) return skills

        // AUTO 模式：智能意图探测
        val active = mutableListOf<UiStudioSkill>()
        val lowerPrompt = prompt.lowercase()

        val hasDocMention = attachedMentions.any { it.category == MentionCategory.DOC }
        val hasAllAssetsMention = attachedMentions.any { it.id == "all_assets_manifest" }
        val hasFolderMention = attachedMentions.any { it.payload is MentionPayload.AssetFolderPayload }

        for (skill in skills) {
            val matchesKeywords = skill.effectiveTriggers.any { lowerPrompt.contains(it.lowercase()) }
            if (hasDocMention || hasAllAssetsMention || hasFolderMention || matchesKeywords) {
                active.add(skill)
            }
        }

        return active
    }

    /**
     * 构建 Gemini 官方标准的 ToolConfig 工具声明
     *
     * 【自主大脑精炼工具集架构】：
     * 绝不平铺下发 43+ 个全量 MCP 工具（彻底切断 Slots 模板底层运维等噪音工具对大模型的干扰）；
     * 仅下发：专属界面排版装配工具 (apply_view_layout) + 工作区核心工具 + 4 个探索发现元工具 (search_tools, list_tools, search_skills, read_skill_spec)。
     * 大模型如同人类大脑，遇到未掌握的细节通过元工具自主搜索与索取。
     */
    suspend fun buildToolConfigs(skills: List<UiStudioSkill> = emptyList(), enableGoogleSearch: Boolean = true): List<GeminiToolConfig> {
        ToolGatePolicyEvaluator.ensureLoaded()
        val extraExplicitToolNames = skills.flatMap { it.toolNames }.toSet()
        val coreConfigs = AiToolRegistry.buildStudioCoreGeminiTools(
            enableGoogleSearch = enableGoogleSearch,
            extraExplicitToolNames = extraExplicitToolNames,
            activeImageModel = ToolGatePolicyEvaluator.resolveActiveImageModelName()
        )
        val declarations = mutableListOf<JsonObject>()

        // 注入精炼核心工作区工具与探索元工具（单一事实源统一由 AiToolRegistry 驱动，严禁手动重复追加）
        coreConfigs.forEach { config ->
            config.functionDeclarations?.let { declarations.addAll(it) }
        }

        return listOf(
            GeminiToolConfig(
                functionDeclarations = declarations,
                googleSearch = if (enableGoogleSearch) buildJsonObject {} else null
            )
        )
    }
}
