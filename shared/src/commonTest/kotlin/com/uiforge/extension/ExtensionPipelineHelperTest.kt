package com.uiforge.extension

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private data class TestItem(
    override val id: String,
    val value: String
) : OrderedExtensionItem

class ExtensionPipelineHelperTest {

    private val baseItems = listOf(
        TestItem("1", "first"),
        TestItem("2", "second"),
        TestItem("3", "third")
    )

    @Test
    fun testApplyPlacementBeforeMatched() {
        val newItem = TestItem("new", "before_second")
        val result = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            newItem,
            ExtensionPlacement.Before("2")
        )
        assertEquals(listOf("1", "new", "2", "3"), result.map { it.id })
    }

    @Test
    fun testApplyPlacementBeforeUnmatched() {
        val newItem = TestItem("new", "before_missing")
        val result = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            newItem,
            ExtensionPlacement.Before("missing")
        )
        assertEquals(baseItems, result)
    }

    @Test
    fun testApplyPlacementAfterMatched() {
        val newItem = TestItem("new", "after_second")
        val result = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            newItem,
            ExtensionPlacement.After("2")
        )
        assertEquals(listOf("1", "2", "new", "3"), result.map { it.id })
    }

    @Test
    fun testApplyPlacementAfterUnmatchedAppends() {
        val newItem = TestItem("new", "after_missing")
        val result = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            newItem,
            ExtensionPlacement.After("missing")
        )
        assertEquals(listOf("1", "2", "3", "new"), result.map { it.id })
    }

    @Test
    fun testApplyPlacementReplaceMatched() {
        val newItem = TestItem("2", "replaced_second")
        val result = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            newItem,
            ExtensionPlacement.Replace("2")
        )
        assertEquals(listOf("1", "2", "3"), result.map { it.id })
        assertEquals("replaced_second", result[1].value)
    }

    @Test
    fun testApplyPlacementReplaceUnmatched() {
        val newItem = TestItem("new", "replace_missing")
        val result = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            newItem,
            ExtensionPlacement.Replace("missing")
        )
        assertEquals(baseItems, result)
    }

    @Test
    fun testApplyPlacementAtIndexClamped() {
        val itemNegative = TestItem("neg", "at_-5")
        val resultNegative = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            itemNegative,
            ExtensionPlacement.AtIndex(-5)
        )
        assertEquals(listOf("neg", "1", "2", "3"), resultNegative.map { it.id })

        val itemHuge = TestItem("huge", "at_100")
        val resultHuge = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            itemHuge,
            ExtensionPlacement.AtIndex(100)
        )
        assertEquals(listOf("1", "2", "3", "huge"), resultHuge.map { it.id })

        val itemMiddle = TestItem("mid", "at_1")
        val resultMiddle = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            itemMiddle,
            ExtensionPlacement.AtIndex(1)
        )
        assertEquals(listOf("1", "mid", "2", "3"), resultMiddle.map { it.id })
    }

    @Test
    fun testApplyPlacementAppend() {
        val newItem = TestItem("new", "append")
        val result = ExtensionPipelineHelper.applyPlacement(
            baseItems,
            newItem,
            ExtensionPlacement.Append
        )
        assertEquals(listOf("1", "2", "3", "new"), result.map { it.id })
    }

    @Test
    fun testMergeMultipleEntries() {
        val entries = listOf(
            OrderedExtensionEntry(TestItem("b0", "v"), ExtensionPlacement.Before("1")),
            OrderedExtensionEntry(TestItem("a2", "v"), ExtensionPlacement.After("2")),
            OrderedExtensionEntry(TestItem("rep3", "v"), ExtensionPlacement.Replace("3")),
            OrderedExtensionEntry(TestItem("end", "v"), ExtensionPlacement.Append)
        )

        val result = ExtensionPipelineHelper.merge(baseItems, entries)
        assertEquals(listOf("b0", "1", "2", "a2", "rep3", "end"), result.map { it.id })
    }

    @Test
    fun testAppExtensionRegistryOrderedMerge() {
        val slot = OrderedExtensionSlot<TestItem>("test.slot")
        val registry = AppExtensionRegistry.builder()
            .registerOrdered(slot, TestItem("0", "first_extra"), ExtensionPlacement.AtIndex(0))
            .registerOrdered(slot, TestItem("4", "appended"))
            .build()

        val merged = registry.mergeOrdered(slot, baseItems)
        assertEquals(listOf("0", "1", "2", "3", "4"), merged.map { it.id })

        val emptySlot = OrderedExtensionSlot<TestItem>("empty.slot")
        assertEquals(baseItems, registry.mergeOrdered(emptySlot, baseItems))
    }

    @Test
    fun testAppExtensionRegistryWrappers() {
        val wrapperSlot = WrapperExtensionSlot("test.wrapper")
        val w1 = WrapperExtension { it() }
        val w2 = WrapperExtension { it() }

        val registry = AppExtensionRegistry.builder()
            .registerWrapper(wrapperSlot, w1)
            .registerWrapper(wrapperSlot, w2)
            .build()

        val wrappers = registry.getWrappers(wrapperSlot)
        assertEquals(2, wrappers.size)

        val unregSlot = WrapperExtensionSlot("unreg.wrapper")
        assertEquals(0, registry.getWrappers(unregSlot).size)
    }

    @Test
    fun testAppExtensionRegistryActions() = runBlocking {
        val actionSlot = ActionExtensionSlot<String, Int>("test.action")
        val registry = AppExtensionRegistry.builder()
            .registerAction(actionSlot) { it.length }
            .build()

        val action = registry.getAction(actionSlot)
        assertEquals(5, action?.invoke("hello"))

        val unregSlot = ActionExtensionSlot<String, Int>("unreg.action")
        assertNull(registry.getAction(unregSlot))
    }
}
