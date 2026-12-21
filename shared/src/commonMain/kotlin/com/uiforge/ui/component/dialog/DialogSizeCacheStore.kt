package com.uiforge.ui.component.dialog

/**
 * 弹窗尺寸与相对位移缓存快照。
 * 记录相对宿主视口全景的百分比比例，确保在窗口缩放重开后无缝等比复原。
 */
data class DialogSizeRatioCache(
    val widthRatio: Float,
    val heightRatio: Float,
    val offsetXRatio: Float,
    val offsetYRatio: Float
)

/**
 * 内存级弹窗尺寸与位移百分比比例缓存仓库。
 */
object DialogSizeCacheStore {
    private val cache = mutableMapOf<String, DialogSizeRatioCache>()

    fun get(key: String): DialogSizeRatioCache? = cache[key]

    fun put(key: String, cacheRatio: DialogSizeRatioCache) {
        cache[key] = cacheRatio
    }

    fun remove(key: String) {
        cache.remove(key)
    }

    fun clear() {
        cache.clear()
    }
}
