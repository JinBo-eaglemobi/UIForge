package com.uiforge.service.canvas

import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import kotlin.math.max
import kotlin.math.min

/**
 * 列表静默预览展开器（纯内存只读展开，零篡改工程真实数据）。
 * 用于在 UI Studio 画布与离屏截图（ComposePageScreenshotTool）中，
 * 根据 LIST 图元的 `listItems` 与 `defaultItem` 动态生成静态多实例预览图元列表。
 */
object ListPreviewExpander {

    data class ExpandedItemPlacement(
        val page: UIStudioPage,
        val relLeft: Float,
        val relTop: Float,
        val targetWidth: Float,
        val targetHeight: Float,
        val itemData: BlockProperties.ListItemData,
        val index: Int
    )

    /**
     * 解析 "top,bottom,left,right" 四边距，非法时返回 0f。
     */
    fun parseMargin(margin: String): FloatArray {
        val parts = margin.split(",").map { it.trim().toFloatOrNull() ?: 0f }
        return floatArrayOf(
            parts.getOrElse(0) { 0f }.coerceAtLeast(0f),
            parts.getOrElse(1) { 0f }.coerceAtLeast(0f),
            parts.getOrElse(2) { 0f }.coerceAtLeast(0f),
            parts.getOrElse(3) { 0f }.coerceAtLeast(0f)
        )
    }

    /**
     * 计算列表项在列表容器局部坐标系中的排布位置与渲染顺序。
     */
    fun computePlacements(
        listBlock: UIStudioBlock,
        listProps: BlockProperties.ListProperties,
        availablePages: List<UIStudioPage>,
        visitedPageIds: Set<String>
    ): List<ExpandedItemPlacement> {
        val items = listProps.listItems
        if (items.isEmpty()) return emptyList()

        val listW = listBlock.bounds.width.coerceAtLeast(1f)
        val listH = listBlock.bounds.height.coerceAtLeast(1f)
        val m = parseMargin(listProps.margin) // top, bottom, left, right
        val innerLeft = m[2]
        val innerTop = m[0]
        val innerW = (listW - m[2] - m[3]).coerceAtLeast(1f)
        val innerH = (listH - m[0] - m[1]).coerceAtLeast(1f)

        val colGap = listProps.columnGap.toFloat()
        val lineGap = listProps.lineGap.toFloat()
        val count = items.size

        // 依据首个可用子项页面估算基准单元尺寸
        val firstPageId = items.firstNotNullOfOrNull { it.url.ifBlank { null } }
            ?: listProps.defaultItem.ifBlank { null }
        val samplePage = firstPageId?.let { id -> availablePages.find { it.id == id } }
        val sampleW = samplePage?.width?.takeIf { it > 0f } ?: 100f
        val sampleH = samplePage?.height?.takeIf { it > 0f } ?: 100f

        val rawPlacements = mutableListOf<ExpandedItemPlacement>()

        when (listProps.listLayout) {
            "SingleRow" -> {
                val visibleCols = if (listProps.columnCount > 0) listProps.columnCount else count
                val cellW = if (listProps.autoResizeItem || listProps.columnCount > 0) {
                    ((innerW - colGap * (visibleCols - 1).coerceAtLeast(0)) / visibleCols.coerceAtLeast(1)).coerceAtLeast(1f)
                } else {
                    sampleW
                }
                val cellH = if (listProps.autoResizeItem) innerH else sampleH

                for (i in 0 until count) {
                    val item = items[i]
                    val pageId = item.url.ifBlank { listProps.defaultItem }
                    val page = availablePages.find { it.id == pageId } ?: continue
                    if (page.id in visitedPageIds) continue
                    val x = innerLeft + i * (cellW + colGap)
                    rawPlacements.add(ExpandedItemPlacement(page, x, innerTop, cellW, cellH, item, i))
                }
            }

            "SingleColumn" -> {
                val visibleLines = if (listProps.lineCount > 0) listProps.lineCount else count
                val cellW = if (listProps.autoResizeItem) innerW else sampleW
                val cellH = if (listProps.autoResizeItem || listProps.lineCount > 0) {
                    ((innerH - lineGap * (visibleLines - 1).coerceAtLeast(0)) / visibleLines.coerceAtLeast(1)).coerceAtLeast(1f)
                } else {
                    sampleH
                }

                for (i in 0 until count) {
                    val item = items[i]
                    val pageId = item.url.ifBlank { listProps.defaultItem }
                    val page = availablePages.find { it.id == pageId } ?: continue
                    if (page.id in visitedPageIds) continue
                    val y = innerTop + i * (cellH + lineGap)
                    rawPlacements.add(ExpandedItemPlacement(page, innerLeft, y, cellW, cellH, item, i))
                }
            }

            else -> {
                // FlowHorizontal / FlowVertical / Pagination 等网格流式布局
                val cols = if (listProps.columnCount > 0) {
                    listProps.columnCount
                } else {
                    max(1, ((innerW + colGap) / (sampleW + colGap)).toInt())
                }
                val cellW = if (listProps.autoResizeItem && listProps.columnCount > 0) {
                    ((innerW - colGap * (cols - 1).coerceAtLeast(0)) / cols).coerceAtLeast(1f)
                } else {
                    sampleW
                }
                val cellH = if (listProps.autoResizeItem && listProps.lineCount > 0) {
                    ((innerH - lineGap * (listProps.lineCount - 1).coerceAtLeast(0)) / listProps.lineCount).coerceAtLeast(1f)
                } else {
                    sampleH
                }

                for (i in 0 until count) {
                    val item = items[i]
                    val pageId = item.url.ifBlank { listProps.defaultItem }
                    val page = availablePages.find { it.id == pageId } ?: continue
                    if (page.id in visitedPageIds) continue
                    val colIdx = i % cols
                    val rowIdx = i / cols
                    val x = innerLeft + colIdx * (cellW + colGap)
                    val y = innerTop + rowIdx * (cellH + lineGap)
                    rawPlacements.add(ExpandedItemPlacement(page, x, y, cellW, cellH, item, i))
                }
            }
        }

        return applyRenderOrder(rawPlacements, listProps.childrenRenderOrder, listProps.apexIndex)
    }

    /**
     * 按 Ascent / Descent / Arch 重排子项绘制顺序（后绘制的压在最上层）。
     */
    private fun applyRenderOrder(
        list: List<ExpandedItemPlacement>,
        order: String,
        apexIndex: Int
    ): List<ExpandedItemPlacement> {
        if (list.size <= 1) return list
        return when (order) {
            "Descent" -> list.reversed()
            "Arch" -> {
                val apex = apexIndex.coerceIn(0, list.lastIndex)
                val result = mutableListOf<ExpandedItemPlacement>()
                var left = 0
                var right = list.lastIndex
                while (left < apex || right > apex) {
                    if (left < apex) {
                        result.add(list[left])
                        left++
                    }
                    if (right > apex) {
                        result.add(list[right])
                        right--
                    }
                }
                result.add(list[apex])
                result
            }
            else -> list
        }
    }

    /**
     * 将 ListItemData 覆写应用到模板子页面根图元列表（仅返回内存预览副本，不修改原始页面）。
     */
    fun applyItemDataToBlocks(
        blocks: List<UIStudioBlock>,
        page: UIStudioPage,
        targetWidth: Float,
        targetHeight: Float,
        itemData: BlockProperties.ListItemData
    ): List<UIStudioBlock> {
        val scaleX = if (page.width > 0f) targetWidth / page.width else 1f
        val scaleY = if (page.height > 0f) targetHeight / page.height else 1f
        return blocks.map { b -> applyOverridesRecursive(b, scaleX, scaleY, itemData) }
    }

    /**
     * 递归缩放图元并按需覆写列表项数据。
     * 当遇到嵌套 LIST 或外部子页面引用节点时，跨层隔离生效：仅按比例缩放 bounds，
     * 禁止外层 itemData 覆写自身及向内传递给 children，确保嵌套列表或组件完全独立。
     */
    private fun applyOverridesRecursive(
        b: UIStudioBlock,
        scaleX: Float,
        scaleY: Float,
        itemData: BlockProperties.ListItemData,
        allowItemOverride: Boolean = true
    ): UIStudioBlock {
        val scaledBounds = SerialRect(
            left = b.bounds.left * scaleX,
            top = b.bounds.top * scaleY,
            right = b.bounds.right * scaleX,
            bottom = b.bounds.bottom * scaleY
        )

        // 跨层隔离边界：嵌套 LIST 或外部页面引用节点完全独立，禁止外层 itemData 覆写自身及向内传递
        val isNestedBoundary = b.type == UIBlockType.LIST || !b.targetPageId.isNullOrBlank()
        val canOverrideCurrent = allowItemOverride && !isNestedBoundary
        val nextAllowItemOverride = allowItemOverride && !isNestedBoundary

        val lowerId = b.id.lowercase()
        val isIconTarget = canOverrideCurrent && (lowerId == "icon" ||
            ((b.type == UIBlockType.IMAGE || b.type == UIBlockType.LOADER) && lowerId.contains("icon")))

        val updatedAssetHash = if (isIconTarget && itemData.icon.isNotBlank()) {
            itemData.icon
        } else {
            b.assetHash
        }

        val isTitleTarget = canOverrideCurrent && lowerId == "title"
        val updatedProps = if (isTitleTarget && itemData.title.isNotBlank()) {
            when (val p = b.properties) {
                is BlockProperties.TextProperties -> p.copy(text = itemData.title)
                is BlockProperties.ButtonProperties -> p.copy(text = itemData.title)
                else -> p
            }
        } else {
            b.properties
        }

        val updatedChildren = if (b.children.isNotEmpty()) {
            b.children.map { child -> applyOverridesRecursive(child, scaleX, scaleY, itemData, nextAllowItemOverride) }
        } else {
            emptyList()
        }

        return b.copy(
            bounds = scaledBounds,
            assetHash = updatedAssetHash,
            properties = updatedProps,
            children = updatedChildren
        )
    }
}
