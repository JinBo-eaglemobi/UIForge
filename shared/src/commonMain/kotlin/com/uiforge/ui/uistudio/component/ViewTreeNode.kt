package com.uiforge.ui.uistudio.component

import com.uiforge.model.export.ExportSrcEntry
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.ui.uistudio.model.UIAssetFolder
import com.uiforge.ui.uistudio.model.UIAssetItem

const val SYSTEM_VIEWS_FOLDER_ID = "__system_views_folder__"
const val SYSTEM_ASSETS_FOLDER_ID = "__system_assets_folder__"
const val SYSTEM_SRC_FOLDER_ID = "__system_src_folder__"

/**
 * 视图树扁平化渲染节点契约
 */
sealed interface ViewTreeNode {
    data class SystemAssetsFolderNode(val depth: Int, val count: Int) : ViewTreeNode
    data class SystemSrcFolderNode(
        val depth: Int,
        val label: String,
        val isConfigured: Boolean,
        val count: Int
    ) : ViewTreeNode
    data class FolderNode(val folder: UIViewFolder, val depth: Int, val count: Int) : ViewTreeNode
    data class PageNode(val page: UIStudioPage, val depth: Int) : ViewTreeNode
    data class AssetFolderNode(val folder: UIAssetFolder, val depth: Int, val count: Int) : ViewTreeNode
    data class AssetItemNode(val item: UIAssetItem, val depth: Int) : ViewTreeNode
    data class SrcEntryNode(val entry: ExportSrcEntry, val depth: Int) : ViewTreeNode
}
