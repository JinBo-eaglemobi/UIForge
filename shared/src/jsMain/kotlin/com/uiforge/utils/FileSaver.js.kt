package com.uiforge.utils

import androidx.compose.runtime.Composable

@Composable
actual fun rememberFileSaver(
    title: String,
    suggestedName: String,
    extension: String,
    initialPath: String?,
    onResult: (String?) -> Unit
): () -> Unit = {
    onResult(null)
}
