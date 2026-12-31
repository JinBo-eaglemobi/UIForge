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
 * 2. 复用通用 ExternalResourceLoader 基础加载器，外部优先 -> 内置出厂预设兜底，Cache Miss 时自动释放落盘到磁盘；
 * 3. 动态扫描支持：自动感知 ~/.uiforge/skills/<skill_id>/SKILL.md 子目录下新增的标准技能并动态挂载；
 * 4. 严格遵循完全按需懒加载原则（On-Demand Loading），使用时异步加载并进入内存缓存，启动期零 I/O；
 * 5. 独立于 PromptManager，专职于技能结构反序列化与运行时工具调度。
 */
object UiStudioSkillManager {
    private const val TAG = "UiStudioSkillManager"
    private const val SKILLS_DIR = "skills"
    private const val SKILL_ENTRY_FILE = "SKILL.md"
    private const val BUILTIN_SKILLS_MANIFEST = "builtin_skills.json"
    private val ALLOWED_RESOURCE_DIRS = setOf("references", "docs", "scripts", "assets")

    @Serializable
    private data class BuiltinSkillEntry(
        val id: String,
        val files: List<String> = emptyList()
    )

    private val storage = LocalFileStorage()
    val resourceLoader = ExternalResourceLoader(storage)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** 内存技能缓存 */
    private var cachedSkills: List<UiStudioSkill>? = null
    /** 内置清单缓存（id -> files），用于资源列表兜底合并 */
    private var cachedBuiltinFilesMap: Map<String, List<String>> = emptyMap()

    /**
     * 按需获取已注册的全部技能列表（纯动态外部目录扫描 + 数据驱动出厂自愈）
     * 【架构铁律】：代码中 0 技能名称硬编码，技能清单与元数据 100% 由外部 Markdown 自描述驱动
     */
    suspend fun getRegisteredSkills(bypassCache: Boolean = false): List<UiStudioSkill> {
        if (!bypassCache && cachedSkills != null) {
            return cachedSkills!!
        }

        val loadedMap = LinkedHashMap<String, UiStudioSkill>()
        val builtinFilesMap = LinkedHashMap<String, List<String>>()

        // 1. 出厂内置技能自愈释放（纯数据驱动：读取 skills/builtin_skills.json 新对象数组清单）
        try {
            val builtinManifestRaw = resourceLoader.loadDefaultResourceText(SKILLS_DIR, BUILTIN_SKILLS_MANIFEST)
            val builtinEntries = json.decodeFromString<List<BuiltinSkillEntry>>(builtinManifestRaw)
            ensureDiskManifestUpToDate(builtinManifestRaw)

            for (entry in builtinEntries) {
                val dirName = entry.id.trim()
                if (dirName.isEmpty()) continue
                builtinFilesMap[dirName] = entry.files.mapNotNull(::normalizeSafeResourcePath)
                try {
                    resourceLoader.syncBuiltinText(SKILLS_DIR, "$dirName/$SKILL_ENTRY_FILE")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.w(TAG, "自愈释放出厂技能 [$dirName/$SKILL_ENTRY_FILE] 失败: ${e.message}")
                }
                for (rawRel in entry.files) {
                    val safeRel = normalizeSafeResourcePath(rawRel) ?: continue
                    try {
                        resourceLoader.syncBuiltinText(SKILLS_DIR, "$dirName/$safeRel")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.w(TAG, "自愈释放出厂技能附随资源 [$dirName/$safeRel] 失败: ${e.message}")
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(TAG, "未配置或读取出厂技能清单失败: ${e.message}")
        }
        cachedBuiltinFilesMap = builtinFilesMap

        // 2. 纯动态扫描外部 skills/ 目录下的所有独立技能子目录（Folder-per-Skill 业界标准架构）
        try {
            val skillDirs = storage.listDirectories(SKILLS_DIR)
            for (dirName in skillDirs) {
                if (dirName.startsWith(".")) continue

                val entryRelativePath = "$SKILLS_DIR/$dirName/$SKILL_ENTRY_FILE"
                try {
                    val content = storage.readFromFile(entryRelativePath)
                    if (!content.isNullOrBlank()) {
                        val skill = SkillMarkdownParser.parse(content, defaultId = dirName)
                        if (!loadedMap.containsKey(skill.id)) {
                            loadedMap[skill.id] = skill
                            AppLogger.i(TAG, "✨ 成功动态加载技能: ${skill.name} (${skill.id}) [来自 $entryRelativePath]")
                        }
                    }
                } catch (e: Exception) {
                    AppLogger.w(TAG, "解析外部技能目录 [$dirName] 失败: ${e.message}")
                }
            }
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
     * 若磁盘上的 builtin_skills.json 不存在、损坏或不符合新对象数组格式，直接用内置新版覆盖更新
     */
    private suspend fun ensureDiskManifestUpToDate(builtinManifestRaw: String) {
        val manifestPath = "$SKILLS_DIR/$BUILTIN_SKILLS_MANIFEST"
        val diskRaw = try {
            if (storage.exists(manifestPath)) storage.readFromFile(manifestPath) else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        val diskValid = !diskRaw.isNullOrBlank() && runCatching {
            json.decodeFromString<List<BuiltinSkillEntry>>(diskRaw)
        }.isSuccess

        if (!diskValid) {
            try {
                storage.saveToFile(manifestPath, builtinManifestRaw)
                AppLogger.i(TAG, "🔄 检测到磁盘 $manifestPath 缺失或为旧格式，已使用内置新版覆盖更新")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w(TAG, "覆盖更新磁盘 $manifestPath 失败: ${e.message}")
            }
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
     * 读取用户被禁用的技能 ID 集合
     */
    suspend fun getDisabledSkillIds(): Set<String> {
        val content = storage.readFromFile("$SKILLS_DIR/disabled_skills.json") ?: return emptySet()
        return runCatching {
            json.decodeFromString<Set<String>>(content)
        }.getOrDefault(emptySet())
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
