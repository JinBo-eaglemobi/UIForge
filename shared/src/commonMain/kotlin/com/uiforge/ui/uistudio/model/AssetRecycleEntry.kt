package com.uiforge.ui.uistudio.model

import kotlinx.serialization.Serializable

/**
 * 素材回收站条目元数据（持久化于 templates/{proj}/.recycle_bin/index.json）。
 */
@Serializable
data class AssetRecycleEntry(
    val id: String,
    val assetHash: String,
    val relativePath: String,
    val displayName: String,
    val originalWidth: Int,
    val originalHeight: Int,
    val newWidth: Int,
    val newHeight: Int,
    val reason: String,
    val deletedAt: Long
)
