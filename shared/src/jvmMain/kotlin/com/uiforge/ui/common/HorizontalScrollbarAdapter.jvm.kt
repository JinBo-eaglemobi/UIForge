package com.uiforge.ui.common

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * JVM 桌面端横向滚动条实现（针对普通 [ScrollState]）。
 */
@Composable
actual fun HorizontalScrollbarAdapter(
    modifier: Modifier,
    scrollState: ScrollState
) {
    val interactionSource = remember { MutableInteractionSource() }
    val alpha = rememberAutoHideScrollbarAlpha(scrollState.isScrollInProgress, interactionSource)

    HorizontalScrollbar(
        modifier = modifier.alpha(alpha),
        adapter = rememberScrollbarAdapter(scrollState),
        interactionSource = interactionSource,
        style = defaultScrollbarStyle().copy(
            unhoverColor = Color.White.copy(alpha = 0.3f),
            hoverColor = Color.White.copy(alpha = 0.6f),
            thickness = 8.dp
        )
    )
}

/**
 * JVM 桌面端横向滚动条实现（针对长列表 [LazyListState]）。
 */
@Composable
actual fun HorizontalScrollbarAdapter(
    modifier: Modifier,
    scrollState: LazyListState
) {
    val interactionSource = remember { MutableInteractionSource() }
    val alpha = rememberAutoHideScrollbarAlpha(scrollState.isScrollInProgress, interactionSource)

    HorizontalScrollbar(
        modifier = modifier.alpha(alpha),
        adapter = rememberScrollbarAdapter(scrollState),
        interactionSource = interactionSource,
        style = defaultScrollbarStyle().copy(
            unhoverColor = Color.White.copy(alpha = 0.3f),
            hoverColor = Color.White.copy(alpha = 0.6f),
            thickness = 8.dp
        )
    )
}
