package com.uiforge.extension

import androidx.compose.runtime.Composable

fun interface WrapperExtension {
    @Composable
    fun Wrap(content: @Composable () -> Unit)
}
