package com.uiforge.extension

data class OrderedExtensionEntry<T : OrderedExtensionItem>(
    val item: T,
    val placement: ExtensionPlacement = ExtensionPlacement.Append
)
