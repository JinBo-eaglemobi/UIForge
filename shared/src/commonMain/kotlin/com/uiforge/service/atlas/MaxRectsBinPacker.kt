package com.uiforge.service.atlas

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 纯 Kotlin 跨平台 MaxRects (Best Short Side Fit) 二维矩形装箱算法。
 *
 * 核心特性：
 * 1. 零外部依赖，100% 运行于 `commonMain`（JVM / Android / JS / iOS 结果完全一致）；
 * 2. 默认输出紧凑 NPOT（非 2 的幂次方）尺寸，亦支持 `powerOfTwo = true` 对齐至 2 的幂次方；
 * 3. 支持切片间安全间距 `padding`，防止游戏引擎双线性采样产生边缘渗色；
 * 4. 单页放不下时自动拆分多页图集；若单张图元本身超出 `maxWidth × maxHeight`，则为其单独成页并按原尺寸输出，不中断导出。
 */
object MaxRectsBinPacker {

    /**
     * 对输入切片尺寸列表执行矩形装箱。
     *
     * @param items 待装箱的切片尺寸列表
     * @param maxWidth 单张图集最大宽度限制（`<= 0` 表示不限制，自动扩展将全部图片打包进单个图集）
     * @param maxHeight 单张图集最大高度限制（`<= 0` 表示不限制，自动扩展将全部图片打包进单个图集）
     * @param padding 切片之间的像素间距（默认 0）
     * @param powerOfTwo 是否将每页输出宽高向上取整到 2 的幂次方（默认 false，即 NPOT）
     * @param autoPage 超出单张图集最大尺寸时是否自动分页（默认 true，若为 false 且放不下则抛出异常）
     * @param forceSquare 是否强制图集宽高相等为正方形（默认 false）
     * @param allowRotation 是否允许切片旋转 90 度以获得更高利用率（默认 false）
     * @return 分页后的装箱布局结果列表
     */
    fun pack(
        items: List<AtlasSizeItem>,
        maxWidth: Int = 2048,
        maxHeight: Int = 2048,
        padding: Int = 0,
        powerOfTwo: Boolean = false,
        autoPage: Boolean = true,
        forceSquare: Boolean = false,
        allowRotation: Boolean = false
    ): List<AtlasPageLayout> {
        if (items.isEmpty()) return emptyList()

        val safePadding = max(0, padding)

        // 按面积/最大边降序排列，显著提高 MaxRects 空间利用率
        val sortedItems = items
            .filter { it.width > 0 && it.height > 0 }
            .sortedWith(compareByDescending<AtlasSizeItem> { max(it.width, it.height) }.thenByDescending { it.width * it.height })

        if (sortedItems.isEmpty()) return emptyList()

        // 单图集无上限模式：动态扩展画布边界，确保所有图片打包到同一个图集中
        if (maxWidth <= 0 || maxHeight <= 0) {
            return listOf(packAllIntoSinglePage(sortedItems, safePadding, powerOfTwo, forceSquare, allowRotation))
        }

        val safeMaxW = max(1, maxWidth)
        val safeMaxH = max(1, maxHeight)
        val remaining = sortedItems.toMutableList()
        val pages = mutableListOf<AtlasPageLayout>()

        while (remaining.isNotEmpty()) {
            val first = remaining.first()
            val normalFits = first.width <= safeMaxW && first.height <= safeMaxH
            val rotatedFits = allowRotation && (first.height <= safeMaxW && first.width <= safeMaxH)

            // 若单张图片自身超限（正常放不下，且允许旋转时旋转后也放不下）
            if (!normalFits && !rotatedFits) {
                if (!autoPage) {
                    throw IllegalStateException("图集单页尺寸超出上限 ${safeMaxW}px，且未开启「超出后自动分页」，请增大最大尺寸或勾选自动分页")
                }
                remaining.removeAt(0)
                var w = if (powerOfTwo) nextPowerOfTwo(first.width) else first.width
                var h = if (powerOfTwo) nextPowerOfTwo(first.height) else first.height
                if (forceSquare) {
                    val side = max(w, h)
                    w = side
                    h = side
                }
                pages.add(
                    AtlasPageLayout(
                        width = max(1, w),
                        height = max(1, h),
                        frames = listOf(
                            AtlasPackedFrame(
                                name = first.name,
                                x = 0,
                                y = 0,
                                width = first.width,
                                height = first.height,
                                rotated = false,
                                trimmed = first.trimmed,
                                offsetX = first.offsetX,
                                offsetY = first.offsetY,
                                origWidth = first.origWidth,
                                origHeight = first.origHeight
                            )
                        )
                    )
                )
                continue
            }

            val pageResult = packSinglePage(
                candidates = remaining,
                maxWidth = safeMaxW,
                maxHeight = safeMaxH,
                padding = safePadding,
                powerOfTwo = powerOfTwo,
                forceSquare = forceSquare,
                allowRotation = allowRotation
            )
            pages.add(pageResult)

            if (!autoPage && remaining.isNotEmpty()) {
                throw IllegalStateException("图集单页尺寸超出上限 ${safeMaxW}px，且未开启「超出后自动分页」，请增大最大尺寸或勾选自动分页")
            }
        }

        return pages
    }

    /**
     * 单图集自动扩展装箱：按总面积估算初始边长并按需递增，确保全部切片落入同一张图集。
     */
    private fun packAllIntoSinglePage(
        sortedItems: List<AtlasSizeItem>,
        padding: Int,
        powerOfTwo: Boolean,
        forceSquare: Boolean,
        allowRotation: Boolean
    ): AtlasPageLayout {
        val totalArea = sortedItems.sumOf {
            (it.width + padding).toLong() * (it.height + padding).toLong()
        }
        val minW = sortedItems.maxOf { it.width }
        val minH = sortedItems.maxOf { it.height }
        var side = max(max(minW, minH), ceil(sqrt(totalArea.toDouble() * 1.15)).toInt())

        while (true) {
            val attempt = sortedItems.toMutableList()
            val layout = packSinglePage(
                candidates = attempt,
                maxWidth = max(side, minW),
                maxHeight = max(side, minH),
                padding = padding,
                powerOfTwo = powerOfTwo,
                forceSquare = forceSquare,
                allowRotation = allowRotation
            )
            if (attempt.isEmpty()) {
                return layout
            }
            side = max(side + max(64, side / 4), side + 1)
        }
    }

    /**
     * 在单页最大矩形容器内尽可能装入最多矩形，并从 [candidates] 中移除已装入项。
     */
    private fun packSinglePage(
        candidates: MutableList<AtlasSizeItem>,
        maxWidth: Int,
        maxHeight: Int,
        padding: Int,
        powerOfTwo: Boolean,
        forceSquare: Boolean,
        allowRotation: Boolean
    ): AtlasPageLayout {
        // 初始空闲矩形覆盖整个可用画布
        val freeRects = mutableListOf(IntRect(0, 0, maxWidth, maxHeight))
        val placedFrames = mutableListOf<AtlasPackedFrame>()

        while (candidates.isNotEmpty()) {
            var bestCandidateIndex = -1
            var bestNode: IntRect? = null
            var bestRotated = false
            var bestShortSideFit = Int.MAX_VALUE
            var bestLongSideFit = Int.MAX_VALUE

            for (i in candidates.indices) {
                val item = candidates[i]

                val canRotate = allowRotation && (item.width != item.height)
                val orientations = if (canRotate) listOf(false, true) else listOf(false)

                for (tryRotated in orientations) {
                    val itemW = if (tryRotated) item.height else item.width
                    val itemH = if (tryRotated) item.width else item.height

                    // 内部占位尺寸：若原图加 padding 刚好超 max，但原图本身能放下，则允许贴边放置
                    val tryW = if (itemW + padding <= maxWidth) itemW + padding else itemW
                    val tryH = if (itemH + padding <= maxHeight) itemH + padding else itemH

                    if (tryW > maxWidth || tryH > maxHeight) continue

                    for (free in freeRects) {
                        if (free.width >= tryW && free.height >= tryH) {
                            val leftoverH = abs(free.width - tryW)
                            val leftoverV = abs(free.height - tryH)
                            val shortSide = min(leftoverH, leftoverV)
                            val longSide = max(leftoverH, leftoverV)
                            if (shortSide < bestShortSideFit || (shortSide == bestShortSideFit && longSide < bestLongSideFit)) {
                                bestCandidateIndex = i
                                bestNode = IntRect(free.x, free.y, tryW, tryH)
                                bestRotated = tryRotated
                                bestShortSideFit = shortSide
                                bestLongSideFit = longSide
                            }
                        }
                    }
                }
            }

            if (bestCandidateIndex == -1 || bestNode == null) {
                // 当前页已无法继续装入任何剩余切片
                break
            }

            val placedItem = candidates.removeAt(bestCandidateIndex)
            placedFrames.add(
                AtlasPackedFrame(
                    name = placedItem.name,
                    x = bestNode.x,
                    y = bestNode.y,
                    width = placedItem.width,
                    height = placedItem.height,
                    rotated = bestRotated,
                    trimmed = placedItem.trimmed,
                    offsetX = placedItem.offsetX,
                    offsetY = placedItem.offsetY,
                    origWidth = placedItem.origWidth,
                    origHeight = placedItem.origHeight
                )
            )

            // 分割所有与新放入矩形相交的空闲矩形
            var i = 0
            while (i < freeRects.size) {
                if (splitFreeNode(freeRects[i], bestNode, freeRects)) {
                    freeRects.removeAt(i)
                } else {
                    i++
                }
            }
            pruneFreeList(freeRects)
        }

        val usedWidth = placedFrames.maxOfOrNull { frame ->
            val frameW = if (frame.rotated) frame.height else frame.width
            frame.x + frameW
        } ?: 1
        val usedHeight = placedFrames.maxOfOrNull { frame ->
            val frameH = if (frame.rotated) frame.width else frame.height
            frame.y + frameH
        } ?: 1

        var finalWidth = if (powerOfTwo) nextPowerOfTwo(usedWidth) else usedWidth
        var finalHeight = if (powerOfTwo) nextPowerOfTwo(usedHeight) else usedHeight
        if (forceSquare) {
            val side = max(finalWidth, finalHeight)
            finalWidth = side
            finalHeight = side
        }

        return AtlasPageLayout(
            width = max(1, finalWidth),
            height = max(1, finalHeight),
            frames = placedFrames
        )
    }

    /**
     * 将与 [usedNode] 相交的空闲矩形 [freeNode] 沿四条边分裂为最多 4 个子空闲矩形。
     */
    private fun splitFreeNode(freeNode: IntRect, usedNode: IntRect, freeList: MutableList<IntRect>): Boolean {
        if (usedNode.x >= freeNode.right || usedNode.right <= freeNode.x ||
            usedNode.y >= freeNode.bottom || usedNode.bottom <= freeNode.y
        ) {
            return false
        }

        if (usedNode.x < freeNode.right && usedNode.right > freeNode.x) {
            if (usedNode.y > freeNode.y && usedNode.y < freeNode.bottom) {
                freeList.add(IntRect(freeNode.x, freeNode.y, freeNode.width, usedNode.y - freeNode.y))
            }
            if (usedNode.bottom < freeNode.bottom) {
                freeList.add(IntRect(freeNode.x, usedNode.bottom, freeNode.width, freeNode.bottom - usedNode.bottom))
            }
        }

        if (usedNode.y < freeNode.bottom && usedNode.bottom > freeNode.y) {
            if (usedNode.x > freeNode.x && usedNode.x < freeNode.right) {
                freeList.add(IntRect(freeNode.x, freeNode.y, usedNode.x - freeNode.x, freeNode.height))
            }
            if (usedNode.right < freeNode.right) {
                freeList.add(IntRect(usedNode.right, freeNode.y, freeNode.right - usedNode.right, freeNode.height))
            }
        }

        return true
    }

    /**
     * 移除完全被另一个空闲矩形包含的冗余矩形，保持搜索集合精简。
     */
    private fun pruneFreeList(freeList: MutableList<IntRect>) {
        var i = 0
        while (i < freeList.size) {
            var j = i + 1
            var removedI = false
            while (j < freeList.size) {
                if (isContainedIn(freeList[i], freeList[j])) {
                    freeList.removeAt(i)
                    removedI = true
                    break
                }
                if (isContainedIn(freeList[j], freeList[i])) {
                    freeList.removeAt(j)
                } else {
                    j++
                }
            }
            if (!removedI) i++
        }
    }

    private fun isContainedIn(a: IntRect, b: IntRect): Boolean =
        a.x >= b.x && a.y >= b.y && a.right <= b.right && a.bottom <= b.bottom

    /**
     * 计算大于等于 [value] 的最小 2 的幂次方整数。
     */
    fun nextPowerOfTwo(value: Int): Int {
        if (value <= 1) return 1
        var v = value - 1
        v = v or (v shr 1)
        v = v or (v shr 2)
        v = v or (v shr 4)
        v = v or (v shr 8)
        v = v or (v shr 16)
        return v + 1
    }

    private class IntRect(val x: Int, val y: Int, val width: Int, val height: Int) {
        val right: Int get() = x + width
        val bottom: Int get() = y + height
    }
}
