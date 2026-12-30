package com.uiforge.data.repository

import com.uiforge.data.isFileExistsInternal
import kotlinx.serialization.json.Json
import com.uiforge.state.ui.ProjectState
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.*
import com.uiforge.getCurrentTimeMillis
import com.uiforge.getPlatform
import com.uiforge.model.app.UIModule
import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIStudioProjectConfig
import com.uiforge.model.ui.UIStudioPageIndexItem
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.service.controller.ControllerLogicEngine
import com.uiforge.service.studio.NameConflictPolicy
import com.uiforge.service.studio.StudioAssetManagerService
import com.uiforge.ui.uistudio.model.BuiltInTemplateResourceLoader
import com.uiforge.ui.uistudio.model.BuiltInViewPackageType
import com.uiforge.ui.uistudio.model.BuiltInViewTemplates

/**
 * 模板持久化仓库类，负责 UI Studio 项目模板及关联资源的保存、读取和删除
 */
open class TemplateRepository(
    val fileStorage: LocalFileStorage = LocalFileStorage()
) {

    /** 模板项目存放在数据根目录下的相对子目录名称 */
    val PROJECTS_DIR = "templates"

    /** 自定义项目物理路径注册表持久化文件名 */
    private val REGISTRY_FILE = "ui_projects_registry.json"

    /**
     * 读取自定义工程与历史目录注册表。
     */
    private suspend fun readRegistry(): UIProjectRegistry {
        return try {
            val content = fileStorage.readFromFile(REGISTRY_FILE)
            if (!content.isNullOrBlank()) {
                looseJson.decodeFromString<UIProjectRegistry>(content)
            } else {
                UIProjectRegistry()
            }
        } catch (_: Exception) {
            UIProjectRegistry()
        }
    }

    /**
     * 原子写入自定义工程与历史目录注册表。
     */
    private suspend fun writeRegistry(registry: UIProjectRegistry) {
        val json = looseJson.encodeToString(registry)
        fileStorage.saveToFileAtomic(REGISTRY_FILE, json)
    }

    /**
     * 获取最近使用的自定义项目父目录列表（置顶最新，去重且过滤空白与默认目录）。
     */
    suspend fun getRecentParentDirs(): List<String> {
        val registry = readRegistry()
        val defaultParent = "${fileStorage.getDataDir().replace("\\", "/").trimEnd('/')}/$PROJECTS_DIR"
        val result = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (rawPath in registry.recentParentDirs) {
            val normalized = rawPath.replace("\\", "/").trimEnd('/')
            if (normalized.isNotBlank() && !normalized.equals(defaultParent, ignoreCase = true)) {
                if (seen.add(normalized.lowercase())) {
                    result.add(normalized)
                }
            }
        }
        return result
    }

    /**
     * 将自定义父目录添加至历史记录（置顶插入、去重，最多保留 20 条）。
     */
    suspend fun addRecentParentDir(parentDir: String) {
        val normalized = parentDir.replace("\\", "/").trimEnd('/')
        if (normalized.isBlank()) return
        val defaultParent = "${fileStorage.getDataDir().replace("\\", "/").trimEnd('/')}/$PROJECTS_DIR"
        if (normalized.equals(defaultParent, ignoreCase = true)) return

        try {
            val currentRegistry = readRegistry()
            val existing = currentRegistry.recentParentDirs
                .map { it.replace("\\", "/").trimEnd('/') }
                .filter { it.isNotBlank() && !it.equals(defaultParent, ignoreCase = true) }

            val newList = mutableListOf<String>()
            newList.add(normalized)
            val seen = mutableSetOf(normalized.lowercase())
            for (item in existing) {
                if (seen.add(item.lowercase())) {
                    newList.add(item)
                }
            }
            val capped = newList.take(20)
            writeRegistry(currentRegistry.copy(recentParentDirs = capped))
            AppLogger.d("TemplateRepository", "📌 已记录最近工程父目录: $normalized (共 ${capped.size} 条)")
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 记录最近工程父目录失败: $parentDir: ${e.message}")
        }
    }

    /**
     * 从历史记录中移除指定的自定义父目录（仅删除记忆记录，不删除物理磁盘目录）。
     */
    suspend fun removeRecentParentDir(parentDir: String) {
        val normalized = parentDir.replace("\\", "/").trimEnd('/')
        try {
            val currentRegistry = readRegistry()
            val updated = currentRegistry.recentParentDirs.filterNot {
                it.replace("\\", "/").trimEnd('/').equals(normalized, ignoreCase = true)
            }
            if (updated.size != currentRegistry.recentParentDirs.size) {
                writeRegistry(currentRegistry.copy(recentParentDirs = updated))
                AppLogger.d("TemplateRepository", "🗑️ 已移除最近工程父目录记录: $normalized")
            }
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 移除最近工程父目录记录失败: $parentDir: ${e.message}")
        }
    }

    /**
     * 同步自定义项目注册表至全局运行环境 [GlobalAppEnv]。
     */
    suspend fun syncCustomProjectRegistry() {
        try {
            val registry = readRegistry()
            GlobalAppEnv.replaceCustomProjectDirs(registry.projects)
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 同步自定义工程注册表失败: ${e.message}")
        }
    }

    /**
     * 注册自定义工程物理路径映射至持久化注册表与 [GlobalAppEnv]。
     */
    suspend fun registerCustomProject(sanitizedName: String, projectDir: String) {
        val cleanDir = projectDir.replace("\\", "/").trimEnd('/')
        try {
            val currentRegistry = readRegistry()
            val updatedProjects = currentRegistry.projects + (sanitizedName to cleanDir)
            val updatedRegistry = currentRegistry.copy(projects = updatedProjects)
            writeRegistry(updatedRegistry)
            GlobalAppEnv.registerCustomProjectDir(sanitizedName, cleanDir)
            AppLogger.i("TemplateRepository", "📝 已持久化注册自定义工程目录: $sanitizedName -> $cleanDir")
        } catch (e: Exception) {
            AppLogger.e("TemplateRepository", "❌ 注册自定义工程目录失败: $sanitizedName", e)
        }
    }

    /**
     * 注销指定自定义工程的物理路径映射并持久化更新注册表。
     */
    suspend fun unregisterCustomProject(sanitizedName: String) {
        try {
            val currentRegistry = readRegistry()
            if (sanitizedName in currentRegistry.projects) {
                val updatedProjects = currentRegistry.projects - sanitizedName
                val updatedRegistry = currentRegistry.copy(projects = updatedProjects)
                writeRegistry(updatedRegistry)
            }
            GlobalAppEnv.unregisterCustomProjectDir(sanitizedName)
            AppLogger.i("TemplateRepository", "🗑️ 已注销自定义工程目录: $sanitizedName")
        } catch (e: Exception) {
            AppLogger.e("TemplateRepository", "❌ 注销自定义工程目录失败: $sanitizedName", e)
        }
    }

    /**
     * 保存 UI Studio 工程到本地。
     * 遵循工业级分包复合文档规范（Figma/VSCode 模式）：
     * - 主 template.json 写入纯粹的「项目级公用配置文件 (UIStudioProjectConfig)」，
     *   仅保存工程元信息及轻量页面文件索引清单（pageIndex），彻底剥离界面专属私有信息；
     * - 各平级视图界面的独立宽高、背景色及完整图元树 100% 单独保存至 pages/{page.id}.json（原子刷盘）。
     */
    suspend fun saveTemplate(
        templateName: String,
        projectState: ProjectState,
        unloadedPageIds: Set<String> = emptySet()
    ) {
        val sanitizedName = sanitizeName(templateName)
        AppLogger.i("TemplateRepository", "💾 开始保存工程配置: $templateName")

        val pagesDir = "$PROJECTS_DIR/$sanitizedName/pages"
        val validRelPaths = projectState.studioPages.map { "${it.id.replace('\\', '/').trim('/')}.json" }.toSet()
        // 1. 仅将内存中已加载的页面写入 pages/{page.id}.json（自动创建父目录）；已释放内存的页面跳过覆盖磁盘
        projectState.studioPages.forEach { page ->
            if (page.id in unloadedPageIds) return@forEach
            try {
                val pageJson = ControllerLogicEngine.encodeStudioPageWithFlatGears(page, looseJson)
                fileStorage.saveToFileAtomic("$pagesDir/${page.id.replace('\\', '/').trim('/')}.json", pageJson)
            } catch (e: Exception) {
                AppLogger.e("TemplateRepository", "❌ 保存独立页面失败: ${page.id}", e)
            }
        }
        // 递归清理 pages/ 目录下已被重命名、移动或移除的残留旧页面文件
        try {
            if (fileStorage.exists(pagesDir)) {
                listPageJsonFilesRecursive(pagesDir)
                    .filter { it !in validRelPaths }
                    .forEach { staleRelPath ->
                        deleteLocalFile(fileStorage.getFilePath("$pagesDir/$staleRelPath"))
                        AppLogger.i("TemplateRepository", "🧹 已自动清理旧页面文件: $staleRelPath")
                    }
            }
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 清理旧页面文件异常: ${e.message}")
        }

        // 2. 主 template.json 写入纯净的项目级公用配置（仅含元数据与页面轻量文件索引，无任何页面私有信息）
        val projectConfig = UIStudioProjectConfig(
            projectId = projectState.projectId,
            projectName = sanitizedName,
            formatVersion = "2.0",
            createdAt = projectState.createdAt,
            updatedAt = com.uiforge.getCurrentTimeMillis(),
            gameProjectPath = projectState.gameProjectPath,
            exportConfig = projectState.exportConfig,
            viewFolders = projectState.studioViewFolders,
            pageIndex = projectState.studioPages.map { page ->
                UIStudioPageIndexItem(id = page.id)
            },
            projectDir = projectState.projectDir,
            fontIndex = loadProjectConfig(sanitizedName)?.fontIndex ?: emptyList()
        )
        val jsonRelPath = "$PROJECTS_DIR/$sanitizedName/template.json"
        val configJson = looseJson.encodeToString(projectConfig)
        fileStorage.saveToFileAtomic(jsonRelPath, configJson)
        AppLogger.i("TemplateRepository", "✅ 项目公用配置 (template.json) 与独立页面已全部原子更新: $templateName")
    }

    /**
     * 单独从本地磁盘加载指定页面 `pages/{pageId}.json`。
     * 用于每次打开视图时重新读取最新本地页面数据并自动绑定父子引用。
     */
    suspend fun loadStudioPage(templateName: String, pageId: String): UIStudioPage? {
        val pageRelPath = getStudioPageRelPath(templateName, pageId)
        val content = fileStorage.readFromFile(pageRelPath) ?: return null
        return try {
            val rawPage = ControllerLogicEngine.decodeStudioPageWithFlatGears(content, looseJson)
            val boundBlocks = rawPage.blocks.bindParents().filterIsInstance<UIStudioBlock>()
            rawPage.copy(
                id = rawPage.id.ifBlank { pageId },
                blocks = boundBlocks
            )
        } catch (e: Exception) {
            AppLogger.e("TemplateRepository", "❌ 加载独立页面失败: $pageId", e)
            null
        }
    }

    /**
     * 将内存中处于 [unloadedPageIds] 卸载态的页面从磁盘重新补全完整图元树，供离屏渲染与结构诊断使用。
     */
    suspend fun hydrateUnloadedPages(
        projectState: ProjectState,
        unloadedPageIds: Set<String>
    ): ProjectState {
        if (unloadedPageIds.isEmpty()) return projectState
        val reloadedMap = mutableMapOf<String, UIStudioPage>()
        for (pageId in unloadedPageIds) {
            loadStudioPage(projectState.projectId, pageId)?.let { reloadedMap[pageId] = it }
        }
        if (reloadedMap.isEmpty()) return projectState
        return projectState.copy(
            studioPages = projectState.studioPages.map { page ->
                reloadedMap[page.id]?.copy(folderId = page.folderId) ?: page
            }
        )
    }

    /**
     * 获取指定页面 JSON 文件的相对工程存储路径。
     */
    fun getStudioPageRelPath(templateName: String, pageId: String): String {
        val sanitizedName = sanitizeName(templateName)
        return "$PROJECTS_DIR/$sanitizedName/pages/$pageId.json"
    }

    /**
     * 获取指定工程 `pages/` 目录的相对存储路径。
     */
    fun getStudioPagesDirRelPath(templateName: String): String {
        val sanitizedName = sanitizeName(templateName)
        return "$PROJECTS_DIR/$sanitizedName/pages"
    }

    /**
     * 根据文件夹 ID 与文件夹清单，解析其相对于 `pages/` 的真实物理子目录路径（统一 `/` 分隔，无首尾斜杠）。
     */
    fun resolveFolderRelPath(folderId: String?, allFolders: List<UIViewFolder>): String {
        if (folderId.isNullOrBlank()) return ""
        val byId = allFolders.associateBy { it.id }
        val segments = mutableListOf<String>()
        val visited = mutableSetOf<String>()
        var current = byId[folderId]
        while (current != null && visited.add(current.id)) {
            val seg = current.name.replace('\\', '/').trim('/')
            if (seg.isNotBlank()) segments.add(seg)
            current = current.parentId?.let { byId[it] }
        }
        return segments.asReversed().joinToString("/")
    }

    /**
     * 递归扫描 `pages/` 目录下所有 `.json` 页面文件，返回相对 `pages/` 的路径列表（统一 `/` 分隔）。
     */
    private suspend fun listPageJsonFilesRecursive(pagesDir: String, subRel: String = ""): List<String> {
        val currentDir = if (subRel.isEmpty()) pagesDir else "$pagesDir/$subRel"
        val results = mutableListOf<String>()
        try {
            fileStorage.listFiles(currentDir)
                .filter { it.endsWith(".json", ignoreCase = true) }
                .forEach { fileName ->
                    results.add(if (subRel.isEmpty()) fileName else "$subRel/$fileName")
                }
            fileStorage.listDirectories(currentDir)
                .filter { !it.startsWith(".") }
                .forEach { dirName ->
                    val nextSub = if (subRel.isEmpty()) dirName else "$subRel/$dirName"
                    results.addAll(listPageJsonFilesRecursive(pagesDir, nextSub))
                }
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 递归扫描页面目录失败: $currentDir: ${e.message}")
        }
        return results
    }

    /**
     * 递归扫描 `pages/` 目录下所有子文件夹，返回相对 `pages/` 的目录路径列表（统一 `/` 分隔）。
     */
    private suspend fun listPageDirectoriesRecursive(pagesDir: String, subRel: String = ""): List<String> {
        val currentDir = if (subRel.isEmpty()) pagesDir else "$pagesDir/$subRel"
        val results = mutableListOf<String>()
        try {
            fileStorage.listDirectories(currentDir)
                .filter { !it.startsWith(".") }
                .forEach { dirName ->
                    val nextSub = if (subRel.isEmpty()) dirName else "$subRel/$dirName"
                    results.add(nextSub)
                    results.addAll(listPageDirectoriesRecursive(pagesDir, nextSub))
                }
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 递归扫描子目录失败: $currentDir: ${e.message}")
        }
        return results
    }

    /**
     * 确保相对路径对应的层级 [UIViewFolder] 均存在于 [folders] 中，返回叶子文件夹 ID（根目录返回 null）。
     */
    private fun ensureFoldersForRelPath(relDir: String, folders: MutableList<UIViewFolder>): String? {
        val clean = relDir.replace('\\', '/').trim('/')
        if (clean.isBlank()) return null
        val segments = clean.split('/').filter { it.isNotBlank() }
        var parentId: String? = null
        var pathSoFar = ""
        for (segment in segments) {
            pathSoFar = if (pathSoFar.isEmpty()) segment else "$pathSoFar/$segment"
            val existing = folders.firstOrNull {
                it.parentId == parentId && it.name.equals(segment, ignoreCase = true)
            }
            if (existing != null) {
                parentId = existing.id
            } else {
                val created = UIViewFolder(
                    id = "vf_disk_${pathSoFar.replace('/', '_')}",
                    name = segment,
                    parentId = parentId
                )
                folders.add(created)
                parentId = created.id
            }
        }
        return parentId
    }

    /**
     * 物理移动/重命名页面 JSON 文件：原子写入新路径，并删除旧路径文件。
     */
    suspend fun moveStudioPageFile(
        templateName: String,
        oldPageId: String,
        newPageId: String,
        updatedPage: UIStudioPage
    ) {
        val sanitizedName = sanitizeName(templateName)
        val newCleanId = newPageId.replace('\\', '/').trim('/')
        val oldCleanId = oldPageId.replace('\\', '/').trim('/')
        val pageJson = ControllerLogicEngine.encodeStudioPageWithFlatGears(updatedPage.copy(id = newCleanId), looseJson)
        fileStorage.saveToFileAtomic("$PROJECTS_DIR/$sanitizedName/pages/$newCleanId.json", pageJson)
        if (!oldCleanId.equals(newCleanId, ignoreCase = true)) {
            deleteStudioPage(templateName, oldCleanId)
        }
    }

    /**
     * 递归扫描磁盘 `pages/` 目录，完全以真实磁盘目录与文件作为唯一事实源，
     * 返回 `(diskFolders, diskPages)`（彻底抛弃旧版内存虚拟文件夹兼容）。
     */
    suspend fun scanViewsFromDisk(
        templateName: String
    ): Pair<List<UIViewFolder>, List<UIStudioPage>> {
        val sanitizedName = sanitizeName(templateName)
        val pagesDir = "$PROJECTS_DIR/$sanitizedName/pages"
        val diskFolders = mutableListOf<UIViewFolder>()
        if (!fileStorage.exists(pagesDir)) {
            return diskFolders to emptyList()
        }
        // 收录所有真实物理子目录（含空目录）
        listPageDirectoriesRecursive(pagesDir).sorted().forEach { relDir ->
            ensureFoldersForRelPath(relDir, diskFolders)
        }
        val jsonRelPaths = listPageJsonFilesRecursive(pagesDir).sorted()
        val scannedPages = mutableListOf<UIStudioPage>()
        for (relPath in jsonRelPaths) {
            try {
                val content = fileStorage.readFromFile("$pagesDir/$relPath") ?: continue
                if (content.isBlank()) continue
                val cleanBom = content.trim().removePrefix("\uFEFF")
                val normalized = if (cleanBom.contains("org.gemini.ui.forge")) {
                    cleanBom.replace("org.gemini.ui.forge", "com.uiforge")
                } else cleanBom
                val rawPage = ControllerLogicEngine.decodeStudioPageWithFlatGears(normalized, looseJson)
                val diskPageId = relPath.removeSuffix(".json").replace('\\', '/').trim('/')
                val relDir = if (diskPageId.contains('/')) diskPageId.substringBeforeLast('/') else ""
                val resolvedFolderId = if (relDir.isNotEmpty()) {
                    ensureFoldersForRelPath(relDir, diskFolders)
                } else {
                    null
                }
                scannedPages.add(
                    rawPage.copy(
                        id = diskPageId,
                        folderId = resolvedFolderId,
                        blocks = rawPage.blocks.bindParents()
                    )
                )
            } catch (e: Exception) {
                AppLogger.e("TemplateRepository", "❌ 扫描页面文件失败: $relPath", e)
            }
        }
        return diskFolders to scannedPages
    }

    /**
     * 单独保存指定页面到 pages/{page.id}.json（极速单页面原子落盘，无需重写主清单和其他页面）。
     * 原封不动保存内存数据，零篡改、零干预，彻底保留已有历史数据。
     */
    suspend fun saveStudioPage(templateName: String, page: UIStudioPage) {
        val sanitizedName = sanitizeName(templateName)
        val pageRelPath = "$PROJECTS_DIR/$sanitizedName/pages/${page.id}.json"
        val pageJson = ControllerLogicEngine.encodeStudioPageWithFlatGears(page, looseJson)
        fileStorage.saveToFileAtomic(pageRelPath, pageJson)
        AppLogger.d("TemplateRepository", "📄 独立页面已原子更新: ${page.id}")
    }

    /**
     * 删除指定的独立页面文件。
     */
    suspend fun deleteStudioPage(templateName: String, pageId: String) {
        val sanitizedName = sanitizeName(templateName)
        val pageRelPath = "$PROJECTS_DIR/$sanitizedName/pages/$pageId.json"
        try {
            deleteLocalFile(fileStorage.getFilePath(pageRelPath))
            AppLogger.d("TemplateRepository", "🗑️ 独立页面文件已删除: $pageId")
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 删除页面文件失败: $pageId: ${e.message}")
        }
    }

    /**
     * 获取指定工程位图字体目录的相对存储路径。
     */
    fun getBitmapFontsDirRelPath(templateName: String): String {
        val sanitizedName = sanitizeName(templateName)
        return "$PROJECTS_DIR/$sanitizedName/fonts"
    }

    /**
     * 获取指定工程中特定位图字体 JSON 文件的相对存储路径。
     */
    fun getBitmapFontRelPath(templateName: String, fontId: String): String {
        return "${getBitmapFontsDirRelPath(templateName)}/$fontId.json"
    }

    /**
     * 列出指定工程下所有位图字体的 ID 列表（去后缀并升序排序）。
     * 若目录不存在或扫描发生异常则返回空列表。
     */
    suspend fun listBitmapFontIds(templateName: String): List<String> {
        val fontsDir = getBitmapFontsDirRelPath(templateName)
        return try {
            fileStorage.listFiles(fontsDir)
                .filter { it.endsWith(".json", ignoreCase = true) }
                .map { it.substringBeforeLast('.') }
                .sorted()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * 从本地磁盘加载指定位图字体配置 `fonts/{fontId}.json`。
     */
    suspend fun loadBitmapFont(templateName: String, fontId: String): BitmapFontDefinition? {
        val fontRelPath = getBitmapFontRelPath(templateName, fontId)
        val content = fileStorage.readFromFile(fontRelPath) ?: return null
        return try {
            looseJson.decodeFromString<BitmapFontDefinition>(content)
        } catch (e: Exception) {
            AppLogger.e("TemplateRepository", "❌ 读取位图字体失败: $fontRelPath", e)
            null
        }
    }

    /**
     * 单独保存指定位图字体到 `fonts/{font.id}.json`（原子持久化落盘）。
     */
    suspend fun saveBitmapFont(templateName: String, font: BitmapFontDefinition) {
        val fontRelPath = getBitmapFontRelPath(templateName, font.id)
        val json = looseJson.encodeToString(font)
        fileStorage.saveToFileAtomic(fontRelPath, json)
        AppLogger.d("TemplateRepository", "🔤 位图字体已原子更新: ${font.id} ($templateName)")
    }

    /**
     * 删除指定的位图字体文件。
     */
    suspend fun deleteBitmapFont(templateName: String, fontId: String) {
        val fontRelPath = getBitmapFontRelPath(templateName, fontId)
        try {
            deleteLocalFile(fileStorage.getFilePath(fontRelPath))
            AppLogger.d("TemplateRepository", "🗑️ 位图字体文件已删除: $fontId ($templateName)")
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 删除位图字体文件失败: $fontId: ${e.message}")
        }
    }

    /**
     * 读取指定工程的主公用配置文件 (template.json)。
     */
    suspend fun loadProjectConfig(templateName: String): UIStudioProjectConfig? {
        val sanitizedName = sanitizeName(templateName)
        val relPath = "$PROJECTS_DIR/$sanitizedName/template.json"
        val content = fileStorage.readFromFile(relPath) ?: return null
        return try {
            val cleanBomContent = content.trim().removePrefix("\uFEFF")
            val normalizedContent = if (cleanBomContent.contains("org.gemini.ui.forge")) {
                cleanBomContent.replace("org.gemini.ui.forge", "com.uiforge")
            } else cleanBomContent
            looseJson.decodeFromString<UIStudioProjectConfig>(normalizedContent)
        } catch (e: Exception) {
            AppLogger.w("TemplateRepository", "⚠️ 读取项目公用配置失败: $relPath: ${e.message}")
            null
        }
    }

    /**
     * 原子保存指定工程的主公用配置文件 (template.json)。
     */
    suspend fun saveProjectConfig(templateName: String, config: UIStudioProjectConfig) {
        val sanitizedName = sanitizeName(templateName)
        val relPath = "$PROJECTS_DIR/$sanitizedName/template.json"
        val json = looseJson.encodeToString(config)
        fileStorage.saveToFileAtomic(relPath, json)
        AppLogger.d("TemplateRepository", "📝 项目公用配置 (template.json) 已原子更新: $sanitizedName")
    }

    /**
     * 删除指定的模板及其所有关联资源：
     * 先原子移入 `.pending_deletes/` 暂存区并写入持久化队列，后台并发清理，
     * 避免大目录同步删除造成界面假死，且重启后自动续删。
     *
     * @return true 表示已成功移入待删除队列（界面可立即移除）；false 表示移入失败
     */
    suspend fun deleteTemplate(templateName: String): Boolean {
        val sanitizedName = templateName.replace(" ", "_")
        AppLogger.i("TemplateRepository", "🗑️ 正在将模板移入后台待删除队列: $sanitizedName")
        val enqueued = com.uiforge.service.template.PendingDeletionService.enqueueTemplateDeletion(
            sourceRelativePath = "$PROJECTS_DIR/$sanitizedName",
            templateName = sanitizedName
        )
        if (enqueued) {
            unregisterCustomProject(sanitizedName)
        }
        return enqueued
    }

    /**
     * 规范化模板工程名称（消除首尾空格、将空格转换为下划线）
     */
    fun sanitizeName(name: String): String = name.trim().replace(" ", "_")

    /**
     * 项目级公用函数：创建标准 UI Studio 空白工程状态（可选立即原子持久化落盘）。
     * 统一供新建工程界面表单 (StandaloneUIProjectForm)、工作台默认兜底 (UIStudioViewModel)
     * 以及外部/AI 工具 (CreateTemplateTool) 共用，彻底消除多处手搓分裂。
     *
     * @param projectName 工程名称
     * @param canvasWidth 初始主视图画布宽度（默认 1280f）
     * @param canvasHeight 初始主视图画布高度（默认 720f）
     * @param initialViewId 初始主视图唯一 ID（默认 "MainPage"，与 pages/MainPage.json 强绑定）
     * @param persistToDisk 是否立即原子写入磁盘（默认 true）
     * @param includeBuiltInPackages 是否默认注入内置 init 与 common 视图包及切片资产（默认 true）
     */
    suspend fun createStudioProject(
        projectName: String,
        canvasWidth: Float = 1280f,
        canvasHeight: Float = 720f,
        initialViewId: String = "MainPage",
        persistToDisk: Boolean = true,
        includeBuiltInPackages: Boolean = true,
        customParentDir: String? = null
    ): ProjectState {
        val sanitized = sanitizeName(projectName).ifBlank { "New_UI_Project" }
        val cleanViewId = initialViewId.trim().ifBlank { "MainPage" }
        val pages = mutableListOf(
            UIStudioPage(
                id = cleanViewId,
                width = canvasWidth,
                height = canvasHeight,
                blocks = emptyList()
            )
        )
        val folders = mutableListOf<UIViewFolder>()
        val existingIdsLower = mutableSetOf(cleanViewId.lowercase())

        if (includeBuiltInPackages) {
            for (pkgType in BuiltInViewPackageType.entries) {
                val rootFolder = UIViewFolder(
                    id = "vf_builtin_${pkgType.packageKey}_${getCurrentTimeMillis()}",
                    name = pkgType.packageKey,
                    parentId = null
                )
                folders.add(rootFolder)
                val bundle = BuiltInViewTemplates.createBundle(pkgType, rootFolder)
                folders.addAll(bundle.folders)
                for (bp in bundle.pages) {
                    if (existingIdsLower.add(bp.id.lowercase())) {
                        pages.add(bp)
                    }
                }
            }
        }

        val defaultParent = "${fileStorage.getDataDir().replace("\\", "/").trimEnd('/')}/$PROJECTS_DIR"
        val cleanParent = customParentDir?.trim()?.replace("\\", "/")?.trimEnd('/')
        val isCustom = !cleanParent.isNullOrBlank() && !cleanParent.equals(defaultParent, ignoreCase = true)
        val targetProjectDir = if (isCustom) "$cleanParent/$sanitized" else "$defaultParent/$sanitized"
        if (isCustom) {
            registerCustomProject(sanitized, targetProjectDir)
        }

        val projectState = ProjectState(
            projectId = sanitized,
            studioPages = pages,
            studioViewFolders = folders,
            projectDir = targetProjectDir
        )
        if (persistToDisk) {
            try {
                saveTemplate(sanitized, projectState)
                if (includeBuiltInPackages) {
                    for (pkgType in BuiltInViewPackageType.entries) {
                        val assetBytesMap = BuiltInTemplateResourceLoader.loadAssetBytes(pkgType.packageKey)
                        for ((fileName, bytes) in assetBytesMap) {
                            StudioAssetManagerService.saveImageToLibrary(
                                projectName = sanitized,
                                imageBytes = bytes,
                                fileName = fileName,
                                folderPath = pkgType.packageKey,
                                isTransparent = true,
                                autoRemoveBg = false,
                                conflictPolicy = NameConflictPolicy.OVERWRITE,
                                storage = fileStorage,
                                syncActiveWorkspace = false,
                                showToast = false
                            )
                        }
                    }
                }
                if (isCustom && !cleanParent.isNullOrBlank()) {
                    addRecentParentDir(cleanParent)
                }
            } catch (e: Exception) {
                if (isCustom) {
                    unregisterCustomProject(sanitized)
                }
                throw e
            }
        }
        return projectState
    }

    /**
     * 组装完整的 UIStudioPage 列表：
     * 1. 若 pages/ 目录存在独立页面 JSON，按主清单顺序（及目录增量文件）组装完整 blocks；
     * 2. 若 pages/ 不存在（老工程），直接使用 template.json 中自带的 studioPages，并自动自愈拆分存盘至 pages/ 目录。
     */
    private suspend fun assembleStudioPages(sanitizedName: String, projectState: ProjectState): ProjectState {
        val pagesDir = "$PROJECTS_DIR/$sanitizedName/pages"
        val pageFiles = try {
            if (fileStorage.exists(pagesDir)) listPageJsonFilesRecursive(pagesDir) else emptyList()
        } catch (e: Exception) {
            emptyList()
        }

        if (pageFiles.isNotEmpty()) {
            val diskFolders = mutableListOf<UIViewFolder>()
            if (fileStorage.exists(pagesDir)) {
                listPageDirectoriesRecursive(pagesDir).sorted().forEach { relDir ->
                    ensureFoldersForRelPath(relDir, diskFolders)
                }
            }
            val loadedPagesMap = linkedMapOf<String, UIStudioPage>()
            for (relPath in pageFiles) {
                try {
                    val content = fileStorage.readFromFile("$pagesDir/$relPath")
                    if (!content.isNullOrBlank()) {
                        val cleanBom = content.trim().removePrefix("\uFEFF")
                        val normalized = if (cleanBom.contains("org.gemini.ui.forge")) {
                            cleanBom.replace("org.gemini.ui.forge", "com.uiforge")
                        } else cleanBom
                        val page = ControllerLogicEngine.decodeStudioPageWithFlatGears(normalized, looseJson)
                        val diskPageId = relPath.removeSuffix(".json").replace('\\', '/').trim('/')
                        val relDir = if (diskPageId.contains('/')) diskPageId.substringBeforeLast('/') else ""
                        val resolvedFolderId = if (relDir.isNotEmpty()) {
                            ensureFoldersForRelPath(relDir, diskFolders)
                        } else {
                            null
                        }
                        loadedPagesMap[diskPageId] = page.copy(id = diskPageId, folderId = resolvedFolderId)
                    }
                } catch (e: Exception) {
                    AppLogger.e("TemplateRepository", "❌ 读取独立页面失败: $relPath", e)
                }
            }

            // 仅按主清单排序重组真实存在于磁盘的页面，丢弃磁盘已删除的幽灵条目
            val assembledPages = mutableListOf<UIStudioPage>()
            val visitedIds = mutableSetOf<String>()
            for (summary in projectState.studioPages) {
                val fullPage = loadedPagesMap[summary.id] ?: continue
                assembledPages.add(fullPage)
                visitedIds.add(summary.id)
            }
            for ((id, page) in loadedPagesMap) {
                if (!visitedIds.contains(id)) {
                    assembledPages.add(page)
                }
            }
            return projectState.copy(
                studioViewFolders = diskFolders,
                studioPages = assembledPages.map { it.copy(blocks = it.blocks.bindParents()) }
            )
        } else if (projectState.studioPages.isNotEmpty()) {
            // 老工程自愈升级：老 template.json 中已带有完整 blocks，自动无感拆分写入 pages/ 目录（原封不动保存，不篡改数据）
            AppLogger.i("TemplateRepository", "🔄 检测到存量工程，正在自动拆分为独立页面存储: $sanitizedName")
            for (page in projectState.studioPages) {
                try {
                    val pageJson = ControllerLogicEngine.encodeStudioPageWithFlatGears(page, looseJson)
                    fileStorage.saveToFileAtomic("$pagesDir/${page.id}.json", pageJson)
                } catch (e: Exception) {
                    AppLogger.w("TemplateRepository", "⚠️ 老工程拆分保存失败: ${page.id}: ${e.message}")
                }
            }
            return projectState.copy(studioPages = projectState.studioPages.map { it.copy(blocks = it.blocks.bindParents()) })
        }
        return projectState
    }

    /**
     * 单点统一解析 template.json 内容：优先按照 UIStudioProjectConfig 纯净公用配置解码并组装独立页面；
     * 优雅向后兼容存量旧版 ProjectState 并在读取时无感拆分。
     */
    private suspend fun parseTemplateJsonContent(
        dirName: String,
        content: String,
        projectDirOverride: String? = null
    ): ProjectState? {
        val sanitizedName = sanitizeName(dirName)
        val cleanBomContent = content.trim().removePrefix("\uFEFF")
        val normalizedContent = if (cleanBomContent.contains("org.gemini.ui.forge")) {
            cleanBomContent.replace("org.gemini.ui.forge", "com.uiforge")
        } else cleanBomContent
        // 1. 优先尝试解析为全新的纯净项目级公用配置 (UIStudioProjectConfig)
        if (normalizedContent.contains("\"pageIndex\"")) {
            try {
                val config = looseJson.decodeFromString<UIStudioProjectConfig>(normalizedContent)
                val (healedFolders, assembledPages) = assembleStudioPagesFromConfig(sanitizedName, config)
                val resolvedProjectDir = projectDirOverride ?: config.projectDir ?: GlobalAppEnv.resolveProjectDir(sanitizedName)
                val runtimeState = ProjectState(
                    projectId = config.projectId,
                    studioPages = assembledPages,
                    studioViewFolders = healedFolders,
                    createdAt = config.createdAt,
                    updatedAt = config.updatedAt,
                    gameProjectPath = config.gameProjectPath,
                    exportConfig = config.exportConfig,
                    projectDir = resolvedProjectDir
                )
                return runtimeState
            } catch (e: Exception) {
                AppLogger.w("TemplateRepository", "⚠️ 尝试按 UIStudioProjectConfig 解析失败，将降级尝试旧版 ProjectState 格式: $dirName: ${e.message}")
            }
        }

        // 2. 存量早期 UI Studio 工程兼容：解码旧版 ProjectState 并自动组装/无感拆分 pages/ 目录
        return try {
            val state = looseJson.decodeFromString<ProjectState>(normalizedContent)
            val assembled = assembleStudioPages(sanitizedName, state)
            val resolvedProjectDir = projectDirOverride ?: assembled.projectDir ?: state.projectDir ?: GlobalAppEnv.resolveProjectDir(sanitizedName)
            assembled.copy(projectDir = resolvedProjectDir)
        } catch (e: Exception) {
            AppLogger.e("TemplateRepository", "❌ 解析模板 JSON 失败: $dirName", e)
            null
        }
    }

    /**
     * 从 UIStudioProjectConfig 的页面索引清单中递归读取 pages/ 目录下的独立页面 JSON，
     * 并自动自愈补全与真实物理子目录对应的 [UIViewFolder] 层级树。
     */
    private suspend fun assembleStudioPagesFromConfig(
        sanitizedName: String,
        config: UIStudioProjectConfig
    ): Pair<List<UIViewFolder>, List<UIStudioPage>> {
        val pagesDir = "$PROJECTS_DIR/$sanitizedName/pages"
        val diskFolders = mutableListOf<UIViewFolder>()
        val loadedPagesMap = linkedMapOf<String, UIStudioPage>()

        if (fileStorage.exists(pagesDir)) {
            listPageDirectoriesRecursive(pagesDir).sorted().forEach { relDir ->
                ensureFoldersForRelPath(relDir, diskFolders)
            }
        }

        val pageFiles = try {
            if (fileStorage.exists(pagesDir)) listPageJsonFilesRecursive(pagesDir) else emptyList()
        } catch (e: Exception) {
            emptyList()
        }

        for (relPath in pageFiles) {
            try {
                val content = fileStorage.readFromFile("$pagesDir/$relPath")
                if (!content.isNullOrBlank()) {
                    val cleanBom = content.trim().removePrefix("\uFEFF")
                    val normalized = if (cleanBom.contains("org.gemini.ui.forge")) {
                        cleanBom.replace("org.gemini.ui.forge", "com.uiforge")
                    } else cleanBom
                    val page = ControllerLogicEngine.decodeStudioPageWithFlatGears(normalized, looseJson)
                    val diskPageId = relPath.removeSuffix(".json").replace('\\', '/').trim('/')
                    val relDir = if (diskPageId.contains('/')) diskPageId.substringBeforeLast('/') else ""
                    val resolvedFolderId = if (relDir.isNotEmpty()) {
                        ensureFoldersForRelPath(relDir, diskFolders)
                    } else {
                        null
                    }
                    loadedPagesMap[diskPageId] = page.copy(id = diskPageId, folderId = resolvedFolderId)
                }
            } catch (e: Exception) {
                AppLogger.e("TemplateRepository", "❌ 读取独立页面失败: $relPath", e)
            }
        }

        val result = mutableListOf<UIStudioPage>()
        val visitedIds = mutableSetOf<String>()

        // 仅按 pageIndex 排序加载真实存在于磁盘的页面，彻底抛弃幽灵条目与旧版虚拟文件夹
        for (indexItem in config.pageIndex) {
            val fullPage = loadedPagesMap[indexItem.id] ?: continue
            result.add(fullPage)
            visitedIds.add(indexItem.id)
        }

        // 自动收录 pages/ 目录下存在但清单未记录的页面文件（磁盘为唯一真源）
        for ((id, page) in loadedPagesMap) {
            if (!visitedIds.contains(id)) {
                result.add(page)
            }
        }

        if (result.isEmpty()) {
            result.add(UIStudioPage(id = "MainPage"))
        }

        return diskFolders to result.map { it.copy(blocks = it.blocks.bindParents()) }
    }

    /**
     * 根据名称直接精确定位读取单个模板（支持原始下划线名与带空格名称，无需扫描全部目录）
     */
    suspend fun getTemplateByName(name: String): ProjectState? {
        val sanitizedName = sanitizeName(name)
        val customDir = GlobalAppEnv.getCustomProjectDir(sanitizedName)
        if (customDir != null) {
            val customContent = fileStorage.readFromFile("$customDir/template.json")
            if (customContent != null) {
                val state = parseTemplateJsonContent(sanitizedName, customContent, projectDirOverride = customDir)
                if (state != null) return state
            }
        }
        val resolvedDir = GlobalAppEnv.resolveProjectDir(sanitizedName)
        val resolvedContent = fileStorage.readFromFile("$resolvedDir/template.json")
        if (resolvedContent != null) {
            val state = parseTemplateJsonContent(sanitizedName, resolvedContent, projectDirOverride = resolvedDir)
            if (state != null) return state
        }

        val directPath = "$PROJECTS_DIR/$sanitizedName/template.json"
        val directContent = fileStorage.readFromFile(directPath)
        if (directContent != null) {
            val state = parseTemplateJsonContent(sanitizedName, directContent)
            if (state != null) return state
        }

        // 兜底扫描：若直接定位未命中，在已有工程列表中做不区分大小写与下划线/空格的宽容匹配
        val all = getTemplates()
        return all.firstOrNull { (title, projState) ->
            sanitizeName(title).equals(sanitizedName, ignoreCase = true) ||
            sanitizeName(projState.projectId).equals(sanitizedName, ignoreCase = true)
        }?.second
    }

    /**
     * 查找模板并返回其标准保存标识名与工程状态（彻底解决空格与下划线不匹配导致的查找失败）
     */
    suspend fun findTemplatePair(projectName: String): Pair<String, ProjectState>? {
        val sanitized = sanitizeName(projectName)
        val direct = getTemplateByName(projectName)
        if (direct != null) {
            return sanitized to direct
        }
        val all = getTemplates()
        val match = all.firstOrNull { (title, projState) ->
            sanitizeName(title).equals(sanitized, ignoreCase = true) ||
            sanitizeName(projState.projectId).equals(sanitized, ignoreCase = true)
        } ?: return null
        return sanitizeName(match.first) to match.second
    }

    /**
     * 扫描本地已保存的所有模板项目，并返回名称与工程状态的配对列表。
     *
     * 内部自动执行参考图物理有效性校验，确保丢失文件的模块在内存中置空而不会崩溃。
     *
     * @return 包含模板标题与 [ProjectState] 的二元组列表
     */
    suspend fun getTemplates(): List<Pair<String, ProjectState>> {
        AppLogger.d("TemplateRepository", "🔍 正在扫描本地模板列表...")
        syncCustomProjectRegistry()
        val dirs = fileStorage.listDirectories(PROJECTS_DIR)
        val defaultTemplates = dirs.mapNotNull { dirName ->
            val relativePath = "$PROJECTS_DIR/$dirName"
            val content = fileStorage.readFromFile("$relativePath/template.json")
            if (content != null) {
                val state = parseTemplateJsonContent(dirName, content)
                if (state != null) {
                    val title = dirName.replace("_", " ")
                    AppLogger.d("TemplateRepository", "📖 已加载模板并完成内存参考图校验: $title")
                    title to state
                } else null
            } else null
        }
        val defaultDirSet = dirs.map { it.lowercase() }.toSet()
        val customProjects = mutableListOf<Pair<String, ProjectState>>()
        for ((customName, customDir) in GlobalAppEnv.getCustomProjectDirs()) {
            if (customName.lowercase() !in defaultDirSet) {
                val content = fileStorage.readFromFile("$customDir/template.json")
                if (content != null) {
                    val state = parseTemplateJsonContent(customName, content, projectDirOverride = customDir)
                    if (state != null) {
                        val title = customName.replace("_", " ")
                        AppLogger.d("TemplateRepository", "📖 已加载自定义路径模板: $title ($customDir)")
                        customProjects.add(title to state)
                    }
                }
            }
        }
        return defaultTemplates + customProjects
    }

    /**
     * 更新本地持久化数据根目录路径。
     *
     * @param newPath 新的数据存储绝对物理路径
     * @return 迁移/切换成功返回 true，失败返回 false
     */
    suspend fun updateStorageDir(newPath: String): Boolean {
        return fileStorage.updateDataDir(newPath)
    }

    /**
     * 获取当前有效的数据存储根目录绝对路径。
     *
     * @return 当前数据目录绝对路径
     */
    suspend fun getDataDir(): String {
        return fileStorage.getDataDir()
    }

    /**
     * 在操作系统的原生文件资源管理器中打开指定模板工程所在的物理目录。
     *
     * @param module 目标 UI 模块或模板工程信息
     */
    suspend fun openFileDir(module: UIModule) {
        val sanitizedName = sanitizeName(module.id)
        val path = GlobalAppEnv.resolveProjectDir(sanitizedName)
        AppLogger.i("TemplateRepository", "📂 正在打开模板目录: $path")
        getPlatform().openInFileExplorer(path)
    }

    /**
     * 解析指定工程在本地的物理绝对根目录。
     *
     * @param projectNameOrId 项目名称或项目 ID
     * @return 对应的物理目录绝对路径
     */
    suspend fun resolveProjectPhysicalDir(projectNameOrId: String): String {
        val sanitized = sanitizeName(projectNameOrId)
        return GlobalAppEnv.resolveProjectDir(sanitized)
    }

    /**
     * 获取内置工程的默认父级存储物理目录（数据目录下的 templates 目录）。
     *
     * @return 默认父目录绝对路径
     */
    suspend fun getDefaultProjectsParentDir(): String {
        return "${fileStorage.getDataDir().replace("\\", "/").trimEnd('/')}/$PROJECTS_DIR"
    }

    /**
     * 检查目标父目录下是否存在同名的工程物理目录。
     *
     * @param parentDir 目标父目录绝对路径
     * @param projectName 待检查的项目名称
     * @return true 表示存在同名工程，false 表示不存在
     */
    suspend fun isProjectNameExists(parentDir: String, projectName: String): Boolean {
        val sanitized = sanitizeName(projectName)
        val candidateDir = "${parentDir.replace("\\", "/").trimEnd('/')}/$sanitized"
        return isFileExistsInternal(candidateDir)
    }

    /**
     * 在目标父目录下寻找一个不发生命名冲突的唯一项目名称。
     * 若原名称已存在，则自动添加数字后缀递增，例如 "Project (2)", "Project (3)"。
     *
     * @param parentDir 目标父目录绝对路径
     * @param desiredName 期望的项目名称
     * @return 不冲突的唯一项目名称
     */
    suspend fun resolveUniqueProjectName(parentDir: String, desiredName: String): String {
        val baseName = desiredName.trim()
        if (!isProjectNameExists(parentDir, baseName)) {
            return baseName
        }

        var counter = 2
        while (true) {
            val candidateName = "$baseName ($counter)"
            if (!isProjectNameExists(parentDir, candidateName)) {
                return candidateName
            }
            counter++
        }
    }

    /**
     * 注册导入落地后的工程。
     * 若为自定义外部父目录工程，将建立自定义物理路径映射并记录到最近父目录列表。
     *
     * @param projectName 工程显示名称
     * @param projectDir 工程绝对物理路径
     * @param isCustomParentDir 是否为外部自定义父目录
     */
    suspend fun registerImportedProject(projectName: String, projectDir: String, isCustomParentDir: Boolean) {
        val sanitized = sanitizeName(projectName)
        if (isCustomParentDir) {
            registerCustomProject(sanitized, projectDir)
            val parentDir = projectDir.replace("\\", "/").substringBeforeLast('/')
            if (parentDir.isNotBlank()) {
                addRecentParentDir(parentDir)
            }
        }
    }

    companion object : TemplateRepository()
}
