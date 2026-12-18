package com.uiforge.extension

class OrderedExtensionSlot<T : OrderedExtensionItem>(
    override val slotId: String
) : ExtensionSlot<T>
