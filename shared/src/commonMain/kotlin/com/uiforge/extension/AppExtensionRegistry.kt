package com.uiforge.extension

class AppExtensionRegistry private constructor(
    private val orderedEntries: Map<String, List<OrderedExtensionEntry<*>>>,
    private val wrapperEntries: Map<String, List<WrapperExtension>>,
    private val actionEntries: Map<String, Any>
) {
    companion object {
        val Empty = AppExtensionRegistry(
            orderedEntries = emptyMap(),
            wrapperEntries = emptyMap(),
            actionEntries = emptyMap()
        )

        fun builder(): Builder = Builder()
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : OrderedExtensionItem> mergeOrdered(
        slot: OrderedExtensionSlot<T>,
        baseItems: List<T>
    ): List<T> {
        val entries = orderedEntries[slot.slotId] as? List<OrderedExtensionEntry<T>> ?: return baseItems
        return ExtensionPipelineHelper.merge(baseItems, entries)
    }

    fun getWrappers(slot: WrapperExtensionSlot): List<WrapperExtension> {
        return wrapperEntries[slot.slotId] ?: emptyList()
    }

    @Suppress("UNCHECKED_CAST")
    fun <Arg, Res> getAction(slot: ActionExtensionSlot<Arg, Res>): (suspend (Arg) -> Res)? {
        return actionEntries[slot.slotId] as? (suspend (Arg) -> Res)
    }

    class Builder {
        private val orderedEntries = mutableMapOf<String, MutableList<OrderedExtensionEntry<*>>>()
        private val wrapperEntries = mutableMapOf<String, MutableList<WrapperExtension>>()
        private val actionEntries = mutableMapOf<String, Any>()

        fun <T : OrderedExtensionItem> registerOrdered(
            slot: OrderedExtensionSlot<T>,
            item: T,
            placement: ExtensionPlacement = ExtensionPlacement.Append
        ): Builder = apply {
            orderedEntries.getOrPut(slot.slotId) { mutableListOf() }
                .add(OrderedExtensionEntry(item, placement))
        }

        fun registerWrapper(
            slot: WrapperExtensionSlot,
            wrapper: WrapperExtension
        ): Builder = apply {
            wrapperEntries.getOrPut(slot.slotId) { mutableListOf() }
                .add(wrapper)
        }

        fun <Arg, Res> registerAction(
            slot: ActionExtensionSlot<Arg, Res>,
            action: suspend (Arg) -> Res
        ): Builder = apply {
            actionEntries[slot.slotId] = action
        }

        fun build(): AppExtensionRegistry {
            return AppExtensionRegistry(
                orderedEntries = orderedEntries.mapValues { it.value.toList() },
                wrapperEntries = wrapperEntries.mapValues { it.value.toList() },
                actionEntries = actionEntries.toMap()
            )
        }
    }
}
