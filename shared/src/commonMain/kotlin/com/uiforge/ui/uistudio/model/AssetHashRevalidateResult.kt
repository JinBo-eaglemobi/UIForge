package com.uiforge.ui.uistudio.model

/**
 * 素材库哈希一致性重校验结果。
 *
 * @property checked 完成物理文件哈希比对的素材数（不含跳过项；checked + skipped 即本轮实际遍历的条数）
 * @property repaired 账本哈希被纠偏重写的素材数，与 [remapped] 条数一致
 * @property remapped 旧哈希 → 新哈希映射，供调用方追加提示
 * @property skipped 因物理文件缺失或新哈希与账本其他素材冲突而未修复的素材数
 */
data class AssetHashRevalidateResult(
    val checked: Int,
    val repaired: Int,
    val remapped: Map<String, String>,
    val skipped: Int = 0
)
