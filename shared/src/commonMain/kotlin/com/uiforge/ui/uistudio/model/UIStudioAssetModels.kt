package com.uiforge.ui.uistudio.model

import kotlinx.serialization.Serializable
import com.uiforge.model.ai.AiModelRole
import com.uiforge.model.app.ApiFlavor
import com.uiforge.model.chat.VisualChatMessage
import com.uiforge.model.chat.VisualChatSession
import com.uiforge.service.ai.AiModelRegistry

/**
 * UI Studio 单个素材资产实体。
 *
 * @property hash 素材内容 SHA-256 哈希码（作为素材唯一不可变物理凭据；
 *                页面图元通过该哈希引用素材而非路径，素材移动/改名后图元引用自动跟随无需修改）
 * @property relativePath 相对数据存储目录的相对路径（如 "templates/{proj}/assets/{folder}/{name}.png"）
 * @property width 素材物理宽度（像素）
 * @property height 素材物理高度（像素）
 * @property category 业务分类标签（如 "button", "symbol", "icon" 等）
 * @property folderId 所属文件夹 ID，为 null 时表示归属于根目录
 * @property updatedAt 最近一次修改/更新时间戳，用于 UI 内存图片缓存击穿与版本感知
 * @property atlasExportMode 纹理集导出策略模式（默认 [AssetAtlasExportMode.DEFAULT]，打入工程默认图集）
 * @property atlasGroup 当 [atlasExportMode] 为 [AssetAtlasExportMode.ASSIGNED] 时绑定的目标图集分组名称
 * @property hashLocked 是否锁定哈希（原地覆盖缩放等操作后置为 true，防止哈希重校验自动改写 hash 与引用）
 */
@Serializable
data class UIAssetItem(
    val hash: String = "",
    val relativePath: String,
    val width: Int,
    val height: Int,
    val category: String = "default",
    val folderId: String? = null,
    val updatedAt: Long = 0L,
    val atlasExportMode: AssetAtlasExportMode = AssetAtlasExportMode.DEFAULT,
    val atlasGroup: String = "",
    val hashLocked: Boolean = false
) {
    /**
     * 素材显示名称（不参与序列化，只读计算属性）。
     * 读取规则：将路径 relativePath 读取文件名字，去除目录前缀与扩展名后缀。
     */
    val name: String
        get() = relativePath.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
}

/**
 * UI Studio 素材文件夹实体。
 *
 * @property id 文件夹唯一标识 ID
 * @property name 文件夹显示名称
 * @property parentFolderId 父级文件夹 ID，为 null 时表示顶层文件夹
 */
@Serializable
data class UIAssetFolder(
    val id: String,
    val name: String,
    val parentFolderId: String? = null
)

/**
 * UI Studio 项目素材库整体数据契约。
 *
 * @property folders 自定义文件夹列表
 * @property items 已导入或切片生成的全部素材列表
 */
@Serializable
data class UIAssetLibrary(
    val folders: List<UIAssetFolder> = emptyList(),
    val items: List<UIAssetItem> = emptyList(),
    val customAtlasGroups: List<String> = emptyList()
) {
    /**
     * 获取指定文件夹下的直接子素材列表（folderId 为 null 时表示根目录素材）。
     */
    fun getItemsInFolder(folderId: String?): List<UIAssetItem> {
        return items.filter { it.folderId == folderId }
    }

    /**
     * 获取指定父文件夹下的直接子文件夹列表。
     */
    fun getSubFolders(parentFolderId: String? = null): List<UIAssetFolder> {
        return folders.filter { it.parentFolderId == parentFolderId }
    }

    /**
     * 递归收集指定文件夹及其所有子孙文件夹的 ID 集合。
     */
    fun collectAllDescendantFolderIds(folderId: String): Set<String> {
        val result = mutableSetOf<String>()
        val directChildren = folders.filter { it.parentFolderId == folderId }
        for (child in directChildren) {
            result.add(child.id)
            result.addAll(collectAllDescendantFolderIds(child.id))
        }
        return result
    }

    /**
     * 递归获取指定文件夹（包含其所有深度子文件夹）内的全部素材列表。
     */
    fun getItemsInFolderRecursive(folderId: String): List<UIAssetItem> {
        val allFolderIds = collectAllDescendantFolderIds(folderId) + folderId
        return items.filter { it.folderId in allFolderIds }
    }

    /**
     * 计算文件夹的层级展示路径（如 "UI/Icons/Buttons"）。
     */
    fun getFolderDisplayPath(folderId: String): String {
        val folder = folders.find { it.id == folderId } ?: return ""
        val segments = mutableListOf<String>()
        var current: UIAssetFolder? = folder
        while (current != null) {
            segments.add(0, current.name.trim())
            val parentId = current.parentFolderId
            current = if (parentId != null) {
                folders.find { it.id == parentId }
            } else null
        }
        return segments.joinToString("/")
    }

    /**
     * 根据展开状态列表构建树形结构展平后的可视节点列表。
     */
    fun buildVisibleTreeNodes(expandedFolderIds: Set<String>): List<UIAssetTreeNode> {
        val result = mutableListOf<UIAssetTreeNode>()
        val folderIdSet = folders.map { it.id }.toSet()
        val visitedIds = mutableSetOf<String>()

        fun appendFolder(folder: UIAssetFolder, depth: Int) {
            if (!visitedIds.add(folder.id)) return
            result.add(
                UIAssetTreeNode.Folder(
                    folder = folder,
                    depth = depth,
                    recursiveItemCount = getItemsInFolderRecursive(folder.id).size
                )
            )
            if (folder.id in expandedFolderIds) {
                val subFolders = getSubFolders(folder.id).sortedWith { x, y ->
                    compareNaturalAssetName(x.name, y.name)
                }
                for (sub in subFolders) {
                    appendFolder(sub, depth + 1)
                }
                val folderItems = getItemsInFolder(folder.id).sortedWith { x, y ->
                    compareNaturalAssetName(x.name, y.name)
                }
                for (item in folderItems) {
                    result.add(UIAssetTreeNode.Asset(item = item, depth = depth + 1))
                }
            }
        }

        val rootFolders = folders
            .filter { it.parentFolderId == null || it.parentFolderId !in folderIdSet }
            .sortedWith { x, y -> compareNaturalAssetName(x.name, y.name) }
        for (rootFolder in rootFolders) {
            appendFolder(rootFolder, 0)
        }

        val rootItems = getItemsInFolder(null).sortedWith { x, y ->
            compareNaturalAssetName(x.name, y.name)
        }
        for (item in rootItems) {
            result.add(UIAssetTreeNode.Asset(item = item, depth = 0))
        }

        return result
    }

    /**
     * 收集素材库中已配置的所有自定义图集分组名（排除 "0" 默认图集后去重自然排序）。
     *
     * 收集规则：优先按 [customAtlasGroups] 顺序去重收集（trim 后非空且 != "0"），
     * 再补充 [items] 中存在（[UIAssetItem.atlasExportMode] 为 [AssetAtlasExportMode.ASSIGNED]
     * 或非空 [UIAssetItem.atlasGroup]）但未在 [customAtlasGroups] 中出现的分组（排除 "0"，
     * 经 [compareNaturalAssetName] 自然排序）。
     */
    fun collectExistingAtlasGroups(): List<String> {
        val configuredGroups = customAtlasGroups
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "0" }
            .distinct()
            .toList()
        val configuredSet = configuredGroups.toSet()

        val extraGroups = items
            .asSequence()
            .filter { it.atlasExportMode == AssetAtlasExportMode.ASSIGNED || it.atlasGroup.isNotBlank() }
            .map { it.atlasGroup.trim() }
            .filter { it.isNotEmpty() && it != "0" && it !in configuredSet }
            .distinct()
            .sortedWith { a, b -> compareNaturalAssetName(a, b) }
            .toList()

        return configuredGroups + extraGroups
    }
}

/**
 * 自然文件名排序比较函数。
 * 逐段扫描两个字符串，遇到连续数字子串时先去除前导零按数字长度与字典序比较数值大小
 * （若数值相等则比较原始数字串长度，短的在前），非数字部分按 ignoreCase = true 比较，
 * 最后若大小写有差异再按原字符序兜底，确保 btn_2 排在 btn_10 前面。
 */
fun compareNaturalAssetName(a: String, b: String): Int {
    var ia = 0
    var ib = 0
    val la = a.length
    val lb = b.length

    while (ia < la && ib < lb) {
        val ca = a[ia]
        val cb = b[ib]

        if (ca.isDigit() && cb.isDigit()) {
            val startA = ia
            while (ia < la && a[ia].isDigit()) {
                ia++
            }
            val numStrA = a.substring(startA, ia)

            val startB = ib
            while (ib < lb && b[ib].isDigit()) {
                ib++
            }
            val numStrB = b.substring(startB, ib)

            val trimmedA = numStrA.trimStart('0')
            val trimmedB = numStrB.trimStart('0')

            if (trimmedA.length != trimmedB.length) {
                return trimmedA.length.compareTo(trimmedB.length)
            }
            val numCompare = trimmedA.compareTo(trimmedB)
            if (numCompare != 0) {
                return numCompare
            }

            if (numStrA.length != numStrB.length) {
                return numStrA.length.compareTo(numStrB.length)
            }
        } else {
            val diff = ca.lowercaseChar().compareTo(cb.lowercaseChar())
            if (diff != 0) {
                return diff
            }
            ia++
            ib++
        }
    }

    if (ia < la || ib < lb) {
        return la.compareTo(lb)
    }

    return a.compareTo(b)
}

/**
 * UI Studio 针对当前项目独立配置的 Agent 架构模型。
 *
 * @property apiFlavor 底层通信协议架构（默认采用新一代链式交互 API INTERACTIONS）
 * @property systemPrompt 专属于当前项目的角色定义与排版规范指令（为空时自动从外部资源 prompts/ui_studio_agent_prompt.md 动态读取）
 * @property modelName 默认使用的模型名称（由外置默认配置或能力规则动态确定）
 * @property temperature 采样温度
 */
@Serializable
data class ProjectAgentConfig(
    val apiFlavor: ApiFlavor = ApiFlavor.INTERACTIONS,
    val systemPrompt: String = "",
    val modelName: String = AiModelRegistry.getDefaultModelId(AiModelRole.CHAT),
    val temperature: Float = 0.7f,
    val thinkingLevel: com.uiforge.model.chat.ThinkingLevel = com.uiforge.model.chat.ThinkingLevel.DEFAULT
)

