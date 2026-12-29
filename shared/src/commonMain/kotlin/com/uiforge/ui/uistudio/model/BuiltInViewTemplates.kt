package com.uiforge.ui.uistudio.model

import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.service.controller.ControllerLogicEngine
import com.uiforge.utils.AppLogger
import com.uiforge.utils.bindParents
import com.uiforge.utils.looseJson

/**
 * 内置视图模板生成工厂
 *
 * 优先从项目内缓存目录 `templates/builtin_ui/{packageKey}/pages/`（支持多级子目录）
 * 动态扫描并加载完整、可编辑的独立页面 JSON（结构与程序保存的 `pages/{id}.json` 100% 一致）。
 */
object BuiltInViewTemplates {

    private const val TAG = "BuiltInViewTemplates"

    /** 核心入口视图优先级排序，确保在标签栏与列表顶部优先呈现 */
    private val PRIORITY_ORDER = listOf(
        "LoadingWindow",
        "HomePrompt",
        "ImageWindow",
        "WindowModalWaiting",
        "GlobalModalWaiting",
        "Notice",
        "MessageTip",
        "PromptWindow",
        "HelpWindow",
        "HelpWindowH",
        "TopView",
        "BottomView",
        "CouponWindow",
        "JackpotView"
    )

    /**
     * 根据模板类型与根文件夹，加载包含嵌套子目录结构与完整页面列表的 [BuiltInTemplateBundle]。
     * 页面 `id` 自动带上根文件夹路径前缀（如 `gameCommon/奖金池/Button1`），与物理目录 1:1 绑定。
     */
    fun createBundle(
        type: BuiltInViewPackageType,
        rootFolder: UIViewFolder
    ): BuiltInTemplateBundle {
        val rawPages = BuiltInTemplateResourceLoader.loadPageJsons(type.packageKey)
        if (rawPages.isEmpty()) {
            AppLogger.w(TAG, "未在项目内置缓存找到模板 [${type.packageKey}] 的页面文件")
            return BuiltInTemplateBundle(emptyList(), emptyList())
        }

        val subFolderByRelPath = linkedMapOf<String, UIViewFolder>()
        val rootPrefix = rootFolder.name.trim('/').ifBlank { type.packageKey }

        fun ensureSubFolder(relDir: String): String {
            val cleanDir = relDir.replace('\\', '/').trim('/')
            if (cleanDir.isBlank()) return rootFolder.id
            subFolderByRelPath[cleanDir]?.let { return it.id }

            val segments = cleanDir.split('/').filter { it.isNotBlank() }
            var currentPath = ""
            var parentId = rootFolder.id
            for (segment in segments) {
                currentPath = if (currentPath.isEmpty()) segment else "$currentPath/$segment"
                val existing = subFolderByRelPath[currentPath]
                if (existing != null) {
                    parentId = existing.id
                } else {
                    val created = UIViewFolder(
                        id = "${rootFolder.id}_sub_${currentPath.replace('/', '_')}",
                        name = segment,
                        parentId = parentId
                    )
                    subFolderByRelPath[currentPath] = created
                    parentId = created.id
                }
            }
            return parentId
        }

        val normalizedPageKeys = rawPages.keys
            .map { it.replace('\\', '/').trim('/') }
            .toSet()

        fun remapTargetPageIds(blocks: List<UIStudioBlock>): List<UIStudioBlock> {
            return blocks.map { block ->
                val remappedTarget = block.targetPageId?.let { rawRef ->
                    val normalizedRef = rawRef.replace('\\', '/').trim('/')
                    val defaultPrefix = "${type.packageKey}/"
                    when {
                        normalizedRef in normalizedPageKeys -> "$rootPrefix/$normalizedRef"
                        normalizedRef.startsWith(defaultPrefix) &&
                            normalizedRef.removePrefix(defaultPrefix) in normalizedPageKeys ->
                            "$rootPrefix/${normalizedRef.removePrefix(defaultPrefix)}"
                        else -> rawRef
                    }
                }
                val remappedChildren = if (block.children.isNotEmpty()) {
                    remapTargetPageIds(block.children)
                } else {
                    block.children
                }
                if (remappedTarget == block.targetPageId && remappedChildren === block.children) {
                    block
                } else {
                    block.copy(targetPageId = remappedTarget, children = remappedChildren)
                }
            }
        }

        val decoded = rawPages.entries.mapNotNull { (relPageKey, jsonText) ->
            try {
                val normalizedKey = relPageKey.replace('\\', '/').trim('/')
                val relDir = if (normalizedKey.contains('/')) normalizedKey.substringBeforeLast('/') else ""
                val leafFolderId = ensureSubFolder(relDir)
                val page = ControllerLogicEngine.decodeStudioPageWithFlatGears(jsonText, looseJson)
                val fixedBlocks = remapTargetPageIds(page.blocks.bindParents())
                val canonicalId = "$rootPrefix/$normalizedKey"
                page.copy(
                    id = canonicalId,
                    folderId = leafFolderId,
                    blocks = fixedBlocks
                )
            } catch (e: Exception) {
                AppLogger.e(TAG, "解析内置模板页面失败: ${type.packageKey}/$relPageKey.json", e)
                null
            }
        }

        val sortedPages = decoded.sortedWith(compareBy<UIStudioPage> { page ->
            val idx = PRIORITY_ORDER.indexOf(page.displayName)
            if (idx >= 0) idx else Int.MAX_VALUE
        }.thenBy { it.id })

        return BuiltInTemplateBundle(
            folders = subFolderByRelPath.values.toList(),
            pages = sortedPages
        )
    }

    /**
     * 兼容旧签名的页面列表加载入口。
     */
    fun createPages(
        type: BuiltInViewPackageType,
        folderId: String
    ): List<UIStudioPage> {
        val tempRoot = UIViewFolder(id = folderId, name = type.packageKey, parentId = null)
        return createBundle(type, tempRoot).pages
    }
}
