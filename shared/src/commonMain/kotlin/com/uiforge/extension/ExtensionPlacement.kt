package com.uiforge.extension

sealed interface ExtensionPlacement {
    data class Before(val targetId: String) : ExtensionPlacement
    data class After(val targetId: String) : ExtensionPlacement
    data class Replace(val targetId: String) : ExtensionPlacement
    data class AtIndex(val index: Int) : ExtensionPlacement
    data object Append : ExtensionPlacement
}
