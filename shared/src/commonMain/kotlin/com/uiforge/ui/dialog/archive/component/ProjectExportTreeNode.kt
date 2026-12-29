package com.uiforge.ui.dialog.archive.component

import androidx.compose.ui.state.ToggleableState
import com.uiforge.model.archive.ProjectArchiveFileCategory
import com.uiforge.model.archive.ProjectArchiveFileEntry

/**
 * 工程导出树节点模型。
 *
 * @property id 节点唯一标识
 * @property name 显示名称
 * @property relativePath 工程内相对路径
 * @property isDirectory 是否为目录
 * @property sizeBytes 包含的字节数（文件为单文件体积，目录为递归聚合总和）
 * @property fileCount 包含的文件数量（文件为 1，目录为递归叶子文件总数）
 * @property category 文件所属类型（PAGE / ASSET / OTHER）
 * @property leafPaths 该节点下所有叶子文件的相对路径集合（用于批量勾选/排除计算）
 * @property children 子节点列表
 */
data class ProjectExportTreeNode(
    val id: String,
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val fileCount: Int,
    val category: ProjectArchiveFileCategory,
    val leafPaths: Set<String>,
    val children: List<ProjectExportTreeNode> = emptyList()
)

/**
 * 扁平化展示的树行数据。
 *
 * @property node 树节点数据
 * @property depth 缩进深度（根节点为 0）
 * @property isExpanded 是否已展开（仅对目录有效）
 * @property toggleState 勾选三态状态
 */
data class FlattenedExportTreeRow(
    val node: ProjectExportTreeNode,
    val depth: Int,
    val isExpanded: Boolean,
    val toggleState: ToggleableState
)

/**
 * 将扫描出的文件列表构造成视图与素材分级树根节点。
 */
fun buildExportTreeRoots(
    entries: List<ProjectArchiveFileEntry>,
    pagesGroupTitle: String,
    assetsGroupTitle: String
): List<ProjectExportTreeNode> {
    val roots = mutableListOf<ProjectExportTreeNode>()

    val pageEntries = entries.filter { it.category == ProjectArchiveFileCategory.PAGE }
    if (pageEntries.isNotEmpty()) {
        val children = buildCategoryChildren("pages", pageEntries, ProjectArchiveFileCategory.PAGE)
        val leafPaths = children.flatMap { it.leafPaths }.toSet()
        roots.add(
            ProjectExportTreeNode(
                id = "group:pages",
                name = pagesGroupTitle,
                relativePath = "pages",
                isDirectory = true,
                sizeBytes = children.sumOf { it.sizeBytes },
                fileCount = children.sumOf { it.fileCount },
                category = ProjectArchiveFileCategory.PAGE,
                leafPaths = leafPaths,
                children = children
            )
        )
    }

    val assetEntries = entries.filter { it.category == ProjectArchiveFileCategory.ASSET }
    if (assetEntries.isNotEmpty()) {
        val children = buildCategoryChildren("assets", assetEntries, ProjectArchiveFileCategory.ASSET)
        val leafPaths = children.flatMap { it.leafPaths }.toSet()
        roots.add(
            ProjectExportTreeNode(
                id = "group:assets",
                name = assetsGroupTitle,
                relativePath = "assets",
                isDirectory = true,
                sizeBytes = children.sumOf { it.sizeBytes },
                fileCount = children.sumOf { it.fileCount },
                category = ProjectArchiveFileCategory.ASSET,
                leafPaths = leafPaths,
                children = children
            )
        )
    }

    return roots
}

private class TreeDirBuilder(val name: String, val dirRelativePath: String) {
    val subDirs = mutableMapOf<String, TreeDirBuilder>()
    val files = mutableListOf<ProjectArchiveFileEntry>()
}

private fun buildCategoryChildren(
    prefix: String,
    entries: List<ProjectArchiveFileEntry>,
    category: ProjectArchiveFileCategory
): List<ProjectExportTreeNode> {
    val rootBuilder = TreeDirBuilder(prefix, prefix)

    for (entry in entries) {
        val normalized = entry.relativePath.replace('\\', '/')
        val stripped = normalized.removePrefix("$prefix/").removePrefix(prefix).trimStart('/')
        if (stripped.isEmpty()) continue

        val parts = stripped.split('/')
        var current = rootBuilder
        for (i in 0 until parts.size - 1) {
            val dirPart = parts[i]
            val nextDirRelativePath = if (current.dirRelativePath == prefix) {
                "$prefix/$dirPart"
            } else {
                "${current.dirRelativePath}/$dirPart"
            }
            current = current.subDirs.getOrPut(dirPart) {
                TreeDirBuilder(dirPart, nextDirRelativePath)
            }
        }
        current.files.add(entry)
    }

    fun convert(builder: TreeDirBuilder): List<ProjectExportTreeNode> {
        val dirNodes = builder.subDirs.values.map { subBuilder ->
            val subChildren = convert(subBuilder)
            val subLeafPaths = subChildren.flatMap { it.leafPaths }.toSet()
            ProjectExportTreeNode(
                id = "dir:${subBuilder.dirRelativePath}",
                name = subBuilder.name,
                relativePath = subBuilder.dirRelativePath,
                isDirectory = true,
                sizeBytes = subChildren.sumOf { it.sizeBytes },
                fileCount = subChildren.sumOf { it.fileCount },
                category = category,
                leafPaths = subLeafPaths,
                children = subChildren
            )
        }

        val fileNodes = builder.files.map { fileEntry ->
            val normPath = fileEntry.relativePath.replace('\\', '/')
            val fileName = normPath.substringAfterLast('/')
            ProjectExportTreeNode(
                id = "file:$normPath",
                name = fileName,
                relativePath = normPath,
                isDirectory = false,
                sizeBytes = fileEntry.sizeBytes,
                fileCount = 1,
                category = category,
                leafPaths = setOf(normPath),
                children = emptyList()
            )
        }

        return (dirNodes + fileNodes).sortedWith(
            compareByDescending<ProjectExportTreeNode> { it.isDirectory }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    return convert(rootBuilder)
}

/**
 * 格式化字节大小显示。
 */
fun formatExportBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    val b = bytes.toDouble()
    return when {
        b >= gb -> {
            val v = (b / gb * 10).toLong() / 10.0
            "$v GB"
        }
        b >= mb -> {
            val v = (b / mb * 10).toLong() / 10.0
            "$v MB"
        }
        b >= kb -> {
            val v = (b / kb * 10).toLong() / 10.0
            "$v KB"
        }
        else -> "$bytes B"
    }
}

/**
 * 递归收集所有目录节点的 ID（用于全部展开）。
 */
fun collectAllDirectoryIds(roots: List<ProjectExportTreeNode>): Set<String> {
    val result = mutableSetOf<String>()
    fun traverse(node: ProjectExportTreeNode) {
        if (node.isDirectory) {
            result.add(node.id)
            node.children.forEach { traverse(it) }
        }
    }
    roots.forEach { traverse(it) }
    return result
}

/**
 * 按照折叠展开状态与排除集合，将树型节点扁平化为便于 LazyColumn 渲染的行列表。
 */
fun flattenExportTree(
    roots: List<ProjectExportTreeNode>,
    expandedIds: Set<String>,
    excludedPaths: Set<String>
): List<FlattenedExportTreeRow> {
    val result = mutableListOf<FlattenedExportTreeRow>()

    fun traverse(node: ProjectExportTreeNode, depth: Int) {
        val isExpanded = node.id in expandedIds
        val toggleState = if (node.isDirectory) {
            val total = node.leafPaths.size
            if (total == 0) {
                ToggleableState.Off
            } else {
                val included = node.leafPaths.count { it !in excludedPaths }
                when (included) {
                    0 -> ToggleableState.Off
                    total -> ToggleableState.On
                    else -> ToggleableState.Indeterminate
                }
            }
        } else {
            if (node.relativePath in excludedPaths) ToggleableState.Off else ToggleableState.On
        }

        result.add(FlattenedExportTreeRow(node, depth, isExpanded, toggleState))

        if (node.isDirectory && isExpanded) {
            node.children.forEach { child ->
                traverse(child, depth + 1)
            }
        }
    }

    roots.forEach { traverse(it, 0) }
    return result
}
