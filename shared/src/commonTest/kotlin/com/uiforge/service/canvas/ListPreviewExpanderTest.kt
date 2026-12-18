package com.uiforge.service.canvas

import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * [ListPreviewExpander] 单元测试：
 * 验证两层嵌套列表展开时的隔离边界、空数据防御、循环引用阻断及不等比缩放计算。
 */
class ListPreviewExpanderTest {

    @Test
    fun testTwoLevelNestedListExpansionWithOverrideIsolation() {
        // 1. 最底层子项页面：SlotItem (单个滚轮图标项，例如 100x100)
        val slotItemPage = UIStudioPage(
            id = "SlotItem",
            width = 100f,
            height = 100f,
            blocks = listOf(
                UIStudioBlock(
                    id = "icon",
                    type = UIBlockType.IMAGE,
                    bounds = SerialRect(0f, 0f, 100f, 100f),
                    assetHash = "default_symbol"
                ),
                UIStudioBlock(
                    id = "title",
                    type = UIBlockType.TEXT,
                    bounds = SerialRect(0f, 80f, 100f, 100f),
                    properties = BlockProperties.TextProperties(text = "default_symbol_name")
                )
            )
        )

        // 2. 中间层单列 Reel 页面：SlotListItem (100x300)
        // 包含合法的同层标题 title，以及嵌套的 LIST（SingleColumn, 3 行），内部包含 3 项真实符号数据
        val innerReelListProps = BlockProperties.ListProperties(
            listLayout = "SingleColumn",
            lineCount = 3,
            defaultItem = "SlotItem",
            listItems = listOf(
                BlockProperties.ListItemData(icon = "sym_cherry", title = "Cherry"),
                BlockProperties.ListItemData(icon = "sym_bell", title = "Bell"),
                BlockProperties.ListItemData(icon = "sym_seven", title = "Seven")
            )
        )

        val slotListItemPage = UIStudioPage(
            id = "SlotListItem",
            width = 100f,
            height = 300f,
            blocks = listOf(
                UIStudioBlock(
                    id = "title",
                    type = UIBlockType.TEXT,
                    bounds = SerialRect(0f, 0f, 100f, 30f),
                    properties = BlockProperties.TextProperties(text = "default_reel_title")
                ),
                UIStudioBlock(
                    id = "inner_reel_list",
                    type = UIBlockType.LIST,
                    bounds = SerialRect(0f, 30f, 100f, 300f),
                    properties = innerReelListProps,
                    children = listOf(
                        UIStudioBlock(
                            id = "icon_in_list_container",
                            type = UIBlockType.IMAGE,
                            bounds = SerialRect(0f, 0f, 20f, 20f),
                            assetHash = "untouched_internal_icon"
                        )
                    )
                )
            )
        )

        val pages = listOf(slotItemPage, slotListItemPage)

        // 3. 最外层 SlotGameView 中的主列表（SingleRow, 5 列 Reel），携带外层干扰数据
        val outerListProps = BlockProperties.ListProperties(
            listLayout = "SingleRow",
            columnCount = 5,
            defaultItem = "SlotListItem",
            listItems = (0 until 5).map { col ->
                BlockProperties.ListItemData(
                    title = "OUTER_POLLUTION_TITLE_$col",
                    icon = "OUTER_POLLUTION_ICON_$col"
                )
            }
        )
        val outerListBlock = UIStudioBlock(
            id = "slot_reels_main",
            type = UIBlockType.LIST,
            bounds = SerialRect(0f, 0f, 500f, 300f),
            properties = outerListProps
        )

        // 4. 第一层展开：5 列 SlotListItem
        val outerPlacements = ListPreviewExpander.computePlacements(
            listBlock = outerListBlock,
            listProps = outerListProps,
            availablePages = pages,
            visitedPageIds = emptySet()
        )
        assertEquals(5, outerPlacements.size, "外层应展开为 5 列 Reel")

        // 针对第 0 列检查展开图元
        val col0Placement = outerPlacements[0]
        val col0Blocks = ListPreviewExpander.applyItemDataToBlocks(
            blocks = col0Placement.page.blocks,
            page = col0Placement.page,
            targetWidth = col0Placement.targetWidth,
            targetHeight = col0Placement.targetHeight,
            itemData = col0Placement.itemData
        )

        // 验证外层合法的 title 被成功覆写
        val col0Title = col0Blocks.find { it.id == "title" }
        assertNotNull(col0Title)
        assertEquals(
            "OUTER_POLLUTION_TITLE_0",
            (col0Title.properties as BlockProperties.TextProperties).text,
            "同层合法 title 应响应外层 itemData.title"
        )

        // 验证嵌套 LIST 节点本身未被外层 itemData.icon 覆写
        val innerListBlock = col0Blocks.find { it.id == "inner_reel_list" }
        assertNotNull(innerListBlock)
        assertEquals(null, innerListBlock.assetHash, "嵌套 LIST 自身的 assetHash 绝不能被外层污染")

        // 验证嵌套 LIST 的 children 未被外层 itemData.icon 覆写
        val listChild = innerListBlock.children.firstOrNull()
        assertNotNull(listChild)
        assertEquals(
            "untouched_internal_icon",
            listChild.assetHash,
            "嵌套 LIST 容器内部的 children 绝不能被外层 itemData.icon 污染"
        )

        // 5. 第二层展开：展开 SlotListItem 内部的 inner_reel_list
        val innerProps = innerListBlock.properties as BlockProperties.ListProperties
        val innerPlacements = ListPreviewExpander.computePlacements(
            listBlock = innerListBlock,
            listProps = innerProps,
            availablePages = pages,
            visitedPageIds = setOf("SlotGameView", "SlotListItem")
        )
        assertEquals(3, innerPlacements.size, "内层单列 Reel 应展开为 3 个符号项")

        // 验证内层各项均使用自身的 itemData，绝不被外层干扰覆盖
        val expectedSymbols = listOf(
            "sym_cherry" to "Cherry",
            "sym_bell" to "Bell",
            "sym_seven" to "Seven"
        )
        for (i in 0 until 3) {
            val placement = innerPlacements[i]
            val itemBlocks = ListPreviewExpander.applyItemDataToBlocks(
                blocks = placement.page.blocks,
                page = placement.page,
                targetWidth = placement.targetWidth,
                targetHeight = placement.targetHeight,
                itemData = placement.itemData
            )

            val iconBlock = itemBlocks.find { it.id == "icon" }
            assertNotNull(iconBlock)
            assertEquals(
                expectedSymbols[i].first,
                iconBlock.assetHash,
                "内层 SlotItem[$i] 图标必须为自身配置符号，不能被外层污染"
            )

            val titleBlock = itemBlocks.find { it.id == "title" }
            assertNotNull(titleBlock)
            assertEquals(
                expectedSymbols[i].second,
                (titleBlock.properties as BlockProperties.TextProperties).text,
                "内层 SlotItem[$i] 标题必须为自身配置文本，不能被外层污染"
            )
        }
    }

    @Test
    fun testEmptyListItemsReturnsEmptyList() {
        val listProps = BlockProperties.ListProperties(
            listLayout = "SingleRow",
            defaultItem = "DummyPage",
            listItems = emptyList()
        )
        val listBlock = UIStudioBlock(
            id = "empty_list",
            type = UIBlockType.LIST,
            bounds = SerialRect(0f, 0f, 200f, 100f),
            properties = listProps
        )
        val dummyPage = UIStudioPage(id = "DummyPage", width = 100f, height = 100f)

        val placements = ListPreviewExpander.computePlacements(
            listBlock = listBlock,
            listProps = listProps,
            availablePages = listOf(dummyPage),
            visitedPageIds = emptySet()
        )
        assertTrue(placements.isEmpty(), "当 listItems 为空时 computePlacements 必须返回 emptyList()")
    }

    @Test
    fun testVisitedPageIdsPreventsCyclicReference() {
        val pageId = "LoopPage"
        val listProps = BlockProperties.ListProperties(
            listLayout = "SingleRow",
            defaultItem = pageId,
            listItems = listOf(BlockProperties.ListItemData(url = pageId))
        )
        val listBlock = UIStudioBlock(
            id = "loop_list",
            type = UIBlockType.LIST,
            bounds = SerialRect(0f, 0f, 200f, 100f),
            properties = listProps
        )
        val loopPage = UIStudioPage(id = pageId, width = 100f, height = 100f)

        // 将 LoopPage 加入 visitedPageIds 模拟上层已访问此页面
        val placements = ListPreviewExpander.computePlacements(
            listBlock = listBlock,
            listProps = listProps,
            availablePages = listOf(loopPage),
            visitedPageIds = setOf(pageId)
        )
        assertTrue(placements.isEmpty(), "若子项页面已被 visitedPageIds 标记，必须阻断展开以防无限死循环")
    }

    @Test
    fun testNonUniformScaleResizesNestedListBounds() {
        val page = UIStudioPage(
            id = "TemplatePage",
            width = 100f,
            height = 200f,
            blocks = listOf(
                UIStudioBlock(
                    id = "nested_list",
                    type = UIBlockType.LIST,
                    bounds = SerialRect(left = 10f, top = 20f, right = 90f, bottom = 180f),
                    children = listOf(
                        UIStudioBlock(
                            id = "child_block",
                            type = UIBlockType.GRAPHIC,
                            bounds = SerialRect(left = 0f, top = 0f, right = 50f, bottom = 50f)
                        )
                    )
                )
            )
        )

        // 目标尺寸：宽从 100 变为 200 (scaleX = 2.0)，高从 200 变为 600 (scaleY = 3.0)
        val expandedBlocks = ListPreviewExpander.applyItemDataToBlocks(
            blocks = page.blocks,
            page = page,
            targetWidth = 200f,
            targetHeight = 600f,
            itemData = BlockProperties.ListItemData(icon = "ignore_icon", title = "ignore_title")
        )

        val nestedList = expandedBlocks.find { it.id == "nested_list" }
        assertNotNull(nestedList)
        assertEquals(20f, nestedList.bounds.left, "nested_list left 缩放应为 10 * 2 = 20")
        assertEquals(60f, nestedList.bounds.top, "nested_list top 缩放应为 20 * 3 = 60")
        assertEquals(180f, nestedList.bounds.right, "nested_list right 缩放应为 90 * 2 = 180")
        assertEquals(540f, nestedList.bounds.bottom, "nested_list bottom 缩放应为 180 * 3 = 540")

        val childBlock = nestedList.children.firstOrNull()
        assertNotNull(childBlock)
        assertEquals(0f, childBlock.bounds.left)
        assertEquals(0f, childBlock.bounds.top)
        assertEquals(100f, childBlock.bounds.right, "childBlock right 缩放应为 50 * 2 = 100")
        assertEquals(150f, childBlock.bounds.bottom, "childBlock bottom 缩放应为 50 * 3 = 150")
    }
}
