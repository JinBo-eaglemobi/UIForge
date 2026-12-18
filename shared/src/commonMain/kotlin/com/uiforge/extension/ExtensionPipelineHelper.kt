package com.uiforge.extension

object ExtensionPipelineHelper {

    fun <T : OrderedExtensionItem> indexOf(items: List<T>, targetId: String): Int {
        return items.indexOfFirst { it.id == targetId }
    }

    fun <T : OrderedExtensionItem> addBefore(items: List<T>, targetId: String, item: T): List<T> {
        val index = indexOf(items, targetId)
        if (index == -1) return items
        return items.toMutableList().apply { add(index, item) }
    }

    fun <T : OrderedExtensionItem> addAfter(items: List<T>, targetId: String, item: T): List<T> {
        val index = indexOf(items, targetId)
        if (index == -1) {
            return items + item
        }
        return items.toMutableList().apply { add(index + 1, item) }
    }

    fun <T : OrderedExtensionItem> replace(items: List<T>, targetId: String, item: T): List<T> {
        val index = indexOf(items, targetId)
        if (index == -1) return items
        return items.toMutableList().apply { set(index, item) }
    }

    fun <T : OrderedExtensionItem> insertAt(items: List<T>, index: Int, item: T): List<T> {
        val clampedIndex = index.coerceIn(0, items.size)
        return items.toMutableList().apply { add(clampedIndex, item) }
    }

    fun <T : OrderedExtensionItem> applyPlacement(
        items: List<T>,
        item: T,
        placement: ExtensionPlacement
    ): List<T> {
        return when (placement) {
            is ExtensionPlacement.Before -> addBefore(items, placement.targetId, item)
            is ExtensionPlacement.After -> addAfter(items, placement.targetId, item)
            is ExtensionPlacement.Replace -> replace(items, placement.targetId, item)
            is ExtensionPlacement.AtIndex -> insertAt(items, placement.index, item)
            ExtensionPlacement.Append -> items + item
        }
    }

    fun <T : OrderedExtensionItem> merge(
        baseItems: List<T>,
        entries: List<OrderedExtensionEntry<T>>
    ): List<T> {
        return entries.fold(baseItems) { currentList, entry ->
            applyPlacement(currentList, entry.item, entry.placement)
        }
    }
}
