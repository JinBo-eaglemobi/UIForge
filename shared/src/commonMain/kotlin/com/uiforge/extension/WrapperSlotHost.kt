package com.uiforge.extension

import androidx.compose.runtime.Composable

@Composable
fun WrapperSlotHost(
    slot: WrapperExtensionSlot,
    registry: AppExtensionRegistry = LocalAppExtensionRegistry.current,
    content: @Composable () -> Unit
) {
    val wrappers = registry.getWrappers(slot)
    if (wrappers.isEmpty()) {
        content()
        return
    }

    val wrappedContent = wrappers.foldRight(content) { wrapper, acc ->
        {
            wrapper.Wrap(acc)
        }
    }

    wrappedContent()
}
