package com.uiforge.ui.uistudio.delegate

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Layers
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import com.uiforge.data.TemplateFile
import com.uiforge.getPlatform
import com.uiforge.manager.AppConfigStore
import com.uiforge.manager.ExternalDocManager
import com.uiforge.manager.ExternalDocRecord
import com.uiforge.manager.PromptManager
import com.uiforge.manager.UiStudioSkillManager
import com.uiforge.model.ai.AiModelInfo
import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.chat.MentionCategory
import com.uiforge.model.chat.MentionItem
import com.uiforge.model.chat.MentionPayload
import com.uiforge.model.chat.ThinkingLevel
import com.uiforge.model.skill.SkillActivationMode
import com.uiforge.model.skill.UiStudioSkill
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.state.MentionState
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.model.ProjectAgentConfig
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.MentionFuzzyMatcher
import com.uiforge.utils.Toast
import com.uiforge.utils.asset.AssetManifestHelper
import com.uiforge.utils.looseJson

/**
 * UI Studio 智能体配置领域委托 (aiConfig)
 *
 * 职责范围：
 * - Agent 人设与偏好配置：全局系统指令弹窗、模型/思考等级/通信协议切换、
 *   统一通过 AppConfigStore (config.conf) 读写与版本响应式同步；
 * - 技能体系：技能注册清单探测、启用/停用状态持久化、目录指纹监视循环与自动同步；
 * - 外部参考文档与 @ Mention 引用体系：历史引用登记、拖拽文件分流挂载、
 *   多源候选（文档/素材/视图/图元）模糊检索。
 */
class AiConfigDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
    private val jsonHelper: Json,
    private val storage: LocalFileStorage,
) {

    /** 状态桥接属性：使平移自 ViewModel 的方法体可零改动读写宿主状态 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    private val disabledSkillsFile = "skills/disabled_skills.json"

    /**
     * 从本地磁盘读取被用户显式禁用的技能 ID 集合
     */
    private suspend fun loadDisabledSkillIds(): Set<String> {
        val content = storage.readFromFile(disabledSkillsFile) ?: return emptySet()
        return runCatching {
            looseJson.decodeFromString<Set<String>>(content)
        }.getOrDefault(emptySet())
    }

    /**
     * 将被用户显式禁用的技能 ID 集合持久化落盘
     */
    private suspend fun saveDisabledSkillIds(disabledIds: Set<String>) {
        try {
            val jsonStr = looseJson.encodeToString(disabledIds)
            storage.saveToFile(disabledSkillsFile, jsonStr)
        } catch (e: Exception) {
            AppLogger.w("AiConfigDelegate", "持久化禁用技能配置失败: ${e.message}")
        }
    }

    init {
        scope.launch(Dispatchers.Default) {
            val skills = UiStudioSkillManager.getRegisteredSkills(bypassCache = true)
            allSkills = skills
            val disabledIds = loadDisabledSkillIds()
            enabledSkillIds = skills
                .filter { it.id !in disabledIds && it.isSkillEnabled }
                .map { it.id }
                .toSet()
        }
    }

    /** 当前工程引用的外部参考规范文档清单 */
    var registeredExternalDocs by mutableStateOf<List<ExternalDocRecord>>(emptyList())
        private set

    /** 所有已探测并注册的 UI Studio 技能清单 */
    var allSkills by mutableStateOf<List<UiStudioSkill>>(emptyList())
        private set

    /** 当前处于启用/加载状态的技能 ID 集合（默认全启用） */
    var enabledSkillIds by mutableStateOf<Set<String>>(emptySet())
        private set

    /** 切换单个技能的加载状态 */
    fun toggleSkill(skillId: String, isEnabled: Boolean) {
        AppLogger.d("AiConfig", "[切换技能] 切换技能加载状态: skillId=$skillId, isEnabled=$isEnabled")
        enabledSkillIds = if (isEnabled) {
            enabledSkillIds + skillId
        } else {
            enabledSkillIds - skillId
        }
        val disabledIds = allSkills.map { it.id }.filterNot { it in enabledSkillIds }.toSet()
        scope.launch(Dispatchers.Default) {
            saveDisabledSkillIds(disabledIds)
        }
        val targetSkill = allSkills.find { it.id == skillId }
        val skillName = targetSkill?.name ?: skillId
        if (isEnabled) {
            Toast.show("已加载技能: $skillName", ToastType.INFO)
        } else {
            Toast.show("已停用技能: $skillName", ToastType.INFO)
        }
    }

    /** 当前激活的技能模式 */
    var skillMode by mutableStateOf(SkillActivationMode.AUTO)

    /** 当前智能判定的激活技能列表 */
    val activeSkills: List<UiStudioSkill>
        get() = UiStudioSkillManager.resolveActiveSkillsSync(
            prompt = mentionState.searchQuery,
            attachedMentions = mentionState.attachedMentions,
            mode = skillMode,
            enabledSkillIds = enabledSkillIds
        )

    /** 输入栏 @ 引用体系共享状态 */
    val mentionState = MentionState()

    /**
     * 异步加载当前工程关联的外部参考文档
     */
    fun loadExternalDocs(projectId: String) {
        AppLogger.d("AiConfig", "[加载文档] 加载工程外部参考文档: projectId=$projectId")
        scope.launch(Dispatchers.Default) {
            registeredExternalDocs = ExternalDocManager.getDocsForProject(projectId)
        }
    }

    /**
     * 正式登记外部参考文档到当前工程历史引用库
     */
    fun registerExternalDoc(filePath: String) {
        AppLogger.d("AiConfig", "[登记文档] 登记外部参考文档: filePath=$filePath")
        val projId = state.project?.projectId ?: "default"
        scope.launch(Dispatchers.Default) {
            val fileName = filePath.substringAfterLast('\\').substringAfterLast('/')
            ExternalDocManager.registerDoc(
                projectName = projId,
                fileName = fileName,
                absolutePath = filePath
            )
            registeredExternalDocs = ExternalDocManager.getDocsForProject(projId)
        }
    }

    /**
     * 消息发送时正式沉淀文档引用到当前工程历史引用库并异步刷新清单
     */
    fun commitDocReference(fileName: String, absolutePath: String) {
        val projId = state.project?.projectId ?: "default"
        scope.launch(Dispatchers.Default) {
            try {
                ExternalDocManager.registerDoc(
                    projectName = projId,
                    fileName = fileName,
                    absolutePath = absolutePath
                )
                registeredExternalDocs = ExternalDocManager.getDocsForProject(projId)
            } catch (e: Exception) {
                AppLogger.w("AiConfigDelegate", "登记历史文档失败: $absolutePath, ${e.message}")
            }
        }
    }

    /**
     * 从当前工程历史引用库中移除指定的外部参考文档
     */
    fun deleteExternalDoc(filePath: String) {
        AppLogger.d("AiConfig", "[删除文档] 移除外部参考文档: filePath=$filePath")
        val projId = state.project?.projectId ?: "default"
        scope.launch(Dispatchers.Default) {
            val fileName = filePath.substringAfterLast('\\').substringAfterLast('/')
            ExternalDocManager.removeDocByPath(
                projectName = projId,
                path = filePath
            )
            registeredExternalDocs = ExternalDocManager.getDocsForProject(projId)
            Toast.show("已清除历史引用: $fileName", ToastType.INFO)
        }
    }

    /**
     * 处理拖入文件的分流与自动挂载：
     * 1. 图片格式切片（png/jpg/webp 等）已由输入栏内部自动挂载为多模态附件；
     * 2. 规范与文档格式（md/txt/json/yaml 等）在此作为待发送的参考文档在输入栏挂载为 @ 药丸（暂不写入历史库，消息发送时才正式沉淀）。
     */
    fun handleFileDropped(filePath: String) {
        val ext = filePath.substringAfterLast('.', "").lowercase()
        val isImage = ext in setOf("png", "jpg", "jpeg", "webp")
        if (!isImage) {
            val fileName = filePath.substringAfterLast('\\').substringAfterLast('/')
            mentionState.attachMention(
                MentionItem(
                    id = "doc_$filePath",
                    title = fileName,
                    subtitle = filePath,
                    category = MentionCategory.DOC,
                    icon = Icons.Default.Description,
                    payload = MentionPayload.DocPayload(
                        fileName = fileName,
                        absolutePath = filePath
                    )
                )
            )
            Toast.show("已挂载参考文档: $fileName", ToastType.INFO)
        }
    }

    /**
     * 获取当前工程中所有可供「@」引用的候选实体列表，支持根据关键词即时过滤
     */
    fun getMentionCandidates(query: String = ""): List<MentionItem> {
        val candidates = mutableListOf<MentionItem>()
        val trimmed = query.trim()
        val tokens = trimmed.split(Regex("""\s+""")).filter { it.isNotBlank() }
        val projId = state.project?.projectId ?: "default"

        if (registeredExternalDocs.isEmpty()) {
            loadExternalDocs(projId)
        }

        // 1. 历史引用 (Recent References) - 提升为最高第 1 优先级置顶展示，默认最多显示最近引用的 5 项
        if (registeredExternalDocs.isEmpty()) {
            loadExternalDocs(projId)
        }
        val allDocs = registeredExternalDocs.sortedByDescending { it.lastReferencedAt }

        val displayDocs = if (tokens.isEmpty()) {
            allDocs.take(5)
        } else {
            allDocs.filter { doc ->
                MentionFuzzyMatcher.matchTokens(tokens, doc.fileName, doc.absolutePath) != null
            }
        }

        displayDocs.forEach { doc ->
            candidates.add(
                MentionItem(
                    id = "doc_${doc.absolutePath}",
                    title = doc.fileName,
                    subtitle = doc.absolutePath,
                    category = MentionCategory.DOC,
                    icon = Icons.Default.Description,
                    payload = MentionPayload.DocPayload(
                        fileName = doc.fileName,
                        absolutePath = doc.absolutePath
                    )
                )
            )
        }

        // 2. 素材库切片资产 (Assets) - 拼装首要原材料
        if (state.assetLibrary.items.isNotEmpty()) {
            candidates.add(
                MentionItem(
                    id = "all_assets_manifest",
                    title = "📦 全部素材库清单 (All Assets - 共 ${state.assetLibrary.items.size} 项)",
                    subtitle = "轻量结构化索引 · 包含全部切片名、物理宽高与智能角色标注",
                    category = MentionCategory.ASSET,
                    icon = Icons.Default.Inventory2,
                    payload = MentionPayload.AssetPayload(
                        assetHash = "all_assets",
                        fileName = "ALL_ASSETS_MANIFEST",
                        filePath = "ALL",
                        width = state.assetLibrary.items.size,
                        height = 0
                    )
                )
            )

            // 2.2 素材库文件夹 (含所有深度子文件夹与内部切片统计)
            state.assetLibrary.folders.forEach { folder ->
                val recursiveItems = state.assetLibrary.getItemsInFolderRecursive(folder.id)
                val displayPath = state.assetLibrary.getFolderDisplayPath(folder.id)
                val subFolders = state.assetLibrary.getSubFolders(folder.id)
                val extraDesc = if (subFolders.isNotEmpty()) "含 ${subFolders.size} 个子文件夹 · " else ""
                candidates.add(
                    MentionItem(
                        id = "asset_folder_${folder.id}",
                        title = "📁 ${folder.name} (共 ${recursiveItems.size} 项)",
                        subtitle = "${extraDesc}路径: $displayPath · 包含该目录及全部深度子目录素材",
                        category = MentionCategory.ASSET,
                        icon = Icons.Default.Folder,
                        payload = MentionPayload.AssetFolderPayload(
                            folderId = folder.id,
                            folderName = folder.name,
                            folderPath = displayPath,
                            totalAssetsCount = recursiveItems.size
                        )
                    )
                )
            }
        }

        state.assetLibrary.items.forEach { asset ->
            val role = AssetManifestHelper.inferAssetRole(asset.name)
            val roleSuffix = if (role != null) " · 角色: $role" else ""
            candidates.add(
                MentionItem(
                    id = "asset_${asset.hash}",
                    title = asset.name,
                    subtitle = "尺寸: ${asset.width}x${asset.height}$roleSuffix",
                    category = MentionCategory.ASSET,
                    icon = Icons.Default.Image,
                    previewImagePath = asset.relativePath,
                    payload = MentionPayload.AssetPayload(
                        assetHash = asset.hash,
                        fileName = asset.name,
                        filePath = asset.relativePath,
                        width = asset.width,
                        height = asset.height
                    )
                )
            )
        }

        // 3. 视图界面 (Views)
        state.project?.studioPages?.forEach { page ->
            candidates.add(
                MentionItem(
                    id = "view_${page.id}",
                    title = page.id,
                    subtitle = "${page.width.toInt()}x${page.height.toInt()} · ${page.blocks.size} 个图元",
                    category = MentionCategory.VIEW,
                    icon = Icons.Default.AspectRatio,
                    payload = MentionPayload.ViewPayload(
                        viewId = page.id,
                        viewName = page.id,
                        width = page.width.toInt(),
                        height = page.height.toInt(),
                        blockCount = page.blocks.size
                    )
                )
            )
        }

        // 4. 全工程所有页面图层图元 (Blocks - 优先排列当前活跃视图，随后遍历所有视图)
        val currentViewId = state.currentView?.id
        val allPages = state.project?.studioPages ?: listOfNotNull(state.currentView)
        val sortedPages = allPages.sortedByDescending { it.id == currentViewId }

        fun collectBlocks(pageId: String, pageName: String, blocks: List<UIStudioBlock>) {
            val isCurrent = pageId == currentViewId
            val viewPrefix = if (isCurrent) "视图: $pageName (当前)" else "视图: $pageName"
            blocks.forEach { block ->
                val w = block.bounds.width.toInt()
                val h = block.bounds.height.toInt()
                candidates.add(
                    MentionItem(
                        id = "block_${pageId}_${block.id}",
                        title = block.id,
                        subtitle = "$viewPrefix · 类型: ${block.type.name} · 尺寸: ${w}x${h}",
                        category = MentionCategory.BLOCK,
                        icon = Icons.Default.Layers,
                        payload = MentionPayload.BlockPayload(
                            blockId = block.id,
                            blockName = block.id,
                            type = block.type.name,
                            bounds = "",
                            width = w,
                            height = h,
                            isContainer = block.type == com.uiforge.model.ui.UIBlockType.COMPONENT || block.type == com.uiforge.model.ui.UIBlockType.LIST || block.children.isNotEmpty() || block.targetPageId != null,
                            viewId = pageId,
                            viewName = pageName
                        )
                    )
                )
                collectBlocks(pageId, pageName, block.children)
            }
        }
        sortedPages.forEach { page ->
            collectBlocks(page.id, page.id, page.blocks)
        }

        if (tokens.isEmpty()) return candidates
        return candidates.mapNotNull { item ->
            MentionFuzzyMatcher.matchTokens(tokens, item.title, item.subtitle)?.let { (score, _) ->
                item to score
            }
        }
            .sortedWith(compareByDescending<Pair<MentionItem, Int>> { it.second })
            .map { it.first }
    }

    private var skillsWatcherJob: Job? = null

    /**
     * 重新扫描技能目录，并自动执行失活技能 ID 清除与状态对齐
     */
    fun refreshSkills(userInitiated: Boolean = false) {
        AppLogger.d("AiConfig", "[刷新技能] 重新扫描技能目录: userInitiated=$userInitiated")
        scope.launch(Dispatchers.Default) {
            val newSkills = UiStudioSkillManager.getRegisteredSkills(bypassCache = true)
            allSkills = newSkills
            val validIds = newSkills.map { it.id }.toSet()
            val disabledIds = loadDisabledSkillIds()
            enabledSkillIds = newSkills
                .filter { it.id in validIds && it.id !in disabledIds && it.isSkillEnabled }
                .map { it.id }
                .toSet()
            if (userInitiated) {
                Toast.show("已重新扫描技能目录 (共 ${newSkills.size} 个技能)", ToastType.INFO)
            }
        }
    }

    /**
     * 在本地系统文件管理器中打开外部技能配置目录
     */
    fun openSkillsDirectory() {
        scope.launch(Dispatchers.Default) {
            val path = storage.getFilePath("skills")
            getPlatform().openInFileExplorer(path)
        }
    }

    private suspend fun computeSkillsDirectoryFingerprint(): String {
        return try {
            val skillDirs = storage.listDirectories("skills").sorted()
            val sb = StringBuilder()
            for (dirName in skillDirs) {
                if (dirName.startsWith(".")) continue
                val hash = storage.readFromFile("skills/$dirName/SKILL.md")?.hashCode() ?: 0
                sb.append(dirName).append(':').append(hash).append(';')
            }
            val disabledHash = storage.readFromFile("skills/disabled_skills.json")?.hashCode() ?: 0
            sb.append("disabled:").append(disabledHash).append(';')
            sb.toString()
        } catch (_: Exception) {
            "error"
        }
    }

    /**
     * 启动针对外部技能目录的动态变动感知监视循环
     */
    internal fun startSkillsDirectoryWatcher() {
        skillsWatcherJob?.cancel()
        skillsWatcherJob = scope.launch(Dispatchers.Default) {
            var lastFingerprint = computeSkillsDirectoryFingerprint()
            while (isActive) {
                delay(2500L) // 2.5 秒轻量检测
                val currentFingerprint = computeSkillsDirectoryFingerprint()
                if (currentFingerprint != lastFingerprint) {
                    lastFingerprint = currentFingerprint
                    val newSkills = UiStudioSkillManager.getRegisteredSkills(bypassCache = true)
                    allSkills = newSkills
                    val validIds = newSkills.map { it.id }.toSet()
                    val disabledIds = loadDisabledSkillIds()
                    enabledSkillIds = newSkills
                        .filter { it.id in validIds && it.id !in disabledIds && it.isSkillEnabled }
                        .map { it.id }
                        .toSet()
                    Toast.show("检测到外部技能文件变动，已自动同步", ToastType.INFO)
                }
            }
        }
    }

    internal fun stopSkillsDirectoryWatcher() {
        skillsWatcherJob?.cancel()
        skillsWatcherJob = null
    }

    fun openSystemInstructionDialog() {
        state = state.copy(isSystemInstructionDialogVisible = true)
    }

    fun closeSystemInstructionDialog() {
        state = state.copy(isSystemInstructionDialogVisible = false)
    }

    fun loadProjectAgentConfig() {
        AppLogger.d("AiConfig", "[加载配置] 加载项目 AI 配置: projectId=${state.project?.projectId}")
        val proj = state.project ?: return
        scope.launch(Dispatchers.Default) {
            try {
                // 1. 先迁移并清理旧 agent_pref.json 及旧版 agent_config.json
                AppConfigStore.migrateLegacyAgentPrefIfNeeded(proj.projectId)

                // 2. 系统人设统一从全局 Markdown 文件 prompts/ui_studio_agent_prompt.md 加载
                val globalPrompt = PromptManager.getUiStudioAgentPrompt()

                // 3. 随后通过 AppConfigStore.loadEffectiveKey 依次读取项目/全局有效配置
                val effectiveModel = AppConfigStore.loadEffectiveKey("AI_CHAT_MODEL", proj.projectId)
                    ?.ifBlank { null }
                    ?: state.projectAgentConfig.modelName
                val effectiveThinking = AppConfigStore.loadEffectiveKey("AI_THINKING_LEVEL", proj.projectId)
                    ?.let { levelStr -> runCatching { ThinkingLevel.valueOf(levelStr) }.getOrNull() }
                    ?: state.projectAgentConfig.thinkingLevel
                val effectiveFlavor = AppConfigStore.loadEffectiveKey("API_FLAVOR", proj.projectId)
                    ?.let { flavorStr -> runCatching { ApiFlavor.valueOf(flavorStr) }.getOrNull() }
                    ?: state.projectAgentConfig.apiFlavor
                val effectiveTemperature = AppConfigStore.loadEffectiveKey("AI_TEMPERATURE", proj.projectId)
                    ?.toFloatOrNull()
                    ?: state.projectAgentConfig.temperature

                state = state.copy(
                    projectAgentConfig = state.projectAgentConfig.copy(
                        systemPrompt = if (globalPrompt.isNotBlank()) globalPrompt else state.projectAgentConfig.systemPrompt,
                        modelName = effectiveModel,
                        thinkingLevel = effectiveThinking,
                        apiFlavor = effectiveFlavor,
                        temperature = effectiveTemperature
                    )
                )
                AppLogger.i("AiConfigDelegate", "✨ 已成功加载智能设计助理配置: model=$effectiveModel, thinking=$effectiveThinking, flavor=$effectiveFlavor")
            } catch (e: Exception) {
                AppLogger.e("AiConfigDelegate", "加载 Agent 配置失败", e)
            }
        }
    }

    suspend fun syncFromConfigStore() {
        val proj = state.project ?: return
        try {
            val currentConfig = state.projectAgentConfig
            val effectiveModel = AppConfigStore.loadEffectiveKey("AI_CHAT_MODEL", proj.projectId)
                ?.ifBlank { null }
                ?: currentConfig.modelName
            val effectiveThinking = AppConfigStore.loadEffectiveKey("AI_THINKING_LEVEL", proj.projectId)
                ?.let { levelStr -> runCatching { ThinkingLevel.valueOf(levelStr) }.getOrNull() }
                ?: currentConfig.thinkingLevel
            val effectiveFlavor = AppConfigStore.loadEffectiveKey("API_FLAVOR", proj.projectId)
                ?.let { flavorStr -> runCatching { ApiFlavor.valueOf(flavorStr) }.getOrNull() }
                ?: currentConfig.apiFlavor
            val effectiveTemperature = AppConfigStore.loadEffectiveKey("AI_TEMPERATURE", proj.projectId)
                ?.toFloatOrNull()
                ?: currentConfig.temperature

            if (effectiveModel != currentConfig.modelName ||
                effectiveThinking != currentConfig.thinkingLevel ||
                effectiveFlavor != currentConfig.apiFlavor ||
                effectiveTemperature != currentConfig.temperature
            ) {
                state = state.copy(
                    projectAgentConfig = currentConfig.copy(
                        modelName = effectiveModel,
                        thinkingLevel = effectiveThinking,
                        apiFlavor = effectiveFlavor,
                        temperature = effectiveTemperature
                    )
                )
                AppLogger.d("AiConfigDelegate", "🔄 从 ConfigStore 同步最新 Agent 配置: model=$effectiveModel, flavor=$effectiveFlavor")
            }
        } catch (e: Exception) {
            AppLogger.w("AiConfigDelegate", "syncFromConfigStore 异常: ${e.message}")
        }
    }

    fun updateProjectAgentConfig(config: ProjectAgentConfig) {
        saveProjectAgentConfig(config)
    }

    fun updateProjectModel(modelName: String) {
        state = state.copy(projectAgentConfig = state.projectAgentConfig.copy(modelName = modelName))
        scope.launch(Dispatchers.Default) {
            AppConfigStore.saveEffectiveKey("AI_CHAT_MODEL", modelName, state.project?.projectId)
        }
        Toast.show("已切换模型: $modelName", ToastType.SUCCESS)
    }

    fun updateProjectModel(model: AiModelInfo) {
        state = state.copy(projectAgentConfig = state.projectAgentConfig.copy(modelName = model.modelName))
        scope.launch(Dispatchers.Default) {
            AppConfigStore.saveEffectiveKey("AI_CHAT_MODEL", model.modelName, state.project?.projectId)
        }
        Toast.show("已切换模型: ${model.displayName}", ToastType.SUCCESS)
    }

    fun updateProjectSystemPrompt(systemPrompt: String) {
        val updated = state.projectAgentConfig.copy(systemPrompt = systemPrompt)
        saveProjectAgentConfig(updated, notifyUser = true)
    }

    fun updateProjectApiFlavor(apiFlavor: ApiFlavor) {
        state = state.copy(projectAgentConfig = state.projectAgentConfig.copy(apiFlavor = apiFlavor))
        scope.launch(Dispatchers.Default) {
            AppConfigStore.saveEffectiveKey("API_FLAVOR", apiFlavor.name, state.project?.projectId)
        }
        Toast.show("已切换通信协议: ${apiFlavor.displayNameZh}", ToastType.SUCCESS)
    }

    fun updateProjectThinkingLevel(level: ThinkingLevel) {
        state = state.copy(projectAgentConfig = state.projectAgentConfig.copy(thinkingLevel = level))
        scope.launch(Dispatchers.Default) {
            AppConfigStore.saveEffectiveKey("AI_THINKING_LEVEL", level.name, state.project?.projectId)
        }
        Toast.show("思考等级: ${level.displayName}", ToastType.SUCCESS)
    }

    fun saveProjectAgentConfig(config: ProjectAgentConfig, notifyUser: Boolean = true) {
        AppLogger.d("AiConfig", "[保存配置] 保存项目 AI 配置: modelName=${config.modelName}, notifyUser=$notifyUser")
        state = state.copy(projectAgentConfig = config)
        scope.launch(Dispatchers.Default) {
            try {
                // 系统人设统一持久化到全局 Markdown 文件 (ui_studio_agent_prompt.md)
                val isSuccess = PromptManager.saveUiStudioAgentPrompt(config.systemPrompt)
                if (notifyUser) {
                    if (isSuccess) {
                        Toast.show("智能设计助理全局人设已更新", ToastType.SUCCESS)
                    } else {
                        Toast.show("保存人设配置失败", ToastType.ERROR)
                    }
                }
            } catch (e: Exception) {
                AppLogger.e("AiConfigDelegate", "保存全局 Agent 人设失败", e)
            }
        }
    }
}
