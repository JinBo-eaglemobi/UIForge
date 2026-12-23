package com.uiforge.ui.uistudio.model

import com.uiforge.model.ui.UIStudioBlock

/**
 * 素材哈希引用迁移器：递归替换图元树中的 url（素材哈希）引用（旧 → 新），
 * 未命中的子树保持原实例，供素材哈希重校验与图片编辑覆写共用。
 */
object AssetHashRemapper {

    fun replaceAssetHashRecursive(
        blocks: List<UIStudioBlock>,
        oldHash: String,
        newHash: String
    ): List<UIStudioBlock> = blocks.map { blk ->
        val nextUrl = if (blk.url == oldHash) newHash else blk.url
        val nextChildren = if (blk.children.isNotEmpty()) {
            replaceAssetHashRecursive(blk.children, oldHash, newHash)
        } else blk.children
        if (nextUrl != blk.url || nextChildren !== blk.children) {
            blk.copy(url = nextUrl, children = nextChildren)
        } else blk
    }
}
