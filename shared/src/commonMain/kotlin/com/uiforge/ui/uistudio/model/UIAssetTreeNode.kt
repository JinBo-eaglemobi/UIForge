package com.uiforge.ui.uistudio.model

/**
 * 素材库树形列表展平后的可视节点模型。
 */
sealed interface UIAssetTreeNode {
    /**
     * 文件夹树节点。
     *
     * @property folder 文件夹实体
     * @property depth 层级深度（顶层为 0）
     * @property recursiveItemCount 当前文件夹及其所有子孙文件夹内包含的素材总数
     */
    data class Folder(
        val folder: UIAssetFolder,
        val depth: Int,
        val recursiveItemCount: Int
    ) : UIAssetTreeNode

    /**
     * 素材叶子节点。
     *
     * @property item 素材实体
     * @property depth 层级深度（根目录素材为 0，顶层文件夹内素材为 1，以此类推）
     */
    data class Asset(
        val item: UIAssetItem,
        val depth: Int
    ) : UIAssetTreeNode
}
