package com.uiforge.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
actual fun VerticalScrollbarAdapter(
    modifier: Modifier,
    scrollState: ScrollState,
    edgeNav: ScrollEdgeNavConfig?
) {
    val interactionSource = remember { MutableInteractionSource() }
    val alpha = rememberAutoHideScrollbarAlpha(scrollState.isScrollInProgress, interactionSource)

    VerticalScrollbar(
        modifier = modifier.alpha(alpha),
        adapter = rememberScrollbarAdapter(scrollState),
        interactionSource = interactionSource,
        style = defaultScrollbarStyle().copy(
            unhoverColor = Color.White.copy(alpha = 0.3f),
            hoverColor = Color.White.copy(alpha = 0.6f),
            thickness = 8.dp
        )
    )

    if (edgeNav != null && edgeNav.enabled) {
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            ScrollEdgeNavCapsule(
                config = edgeNav,
                scrollState = scrollState,
                modifier = edgeNav.modifier.align(edgeNav.alignment)
            )
        }
    }
}

@Composable
actual fun VerticalScrollbarAdapter(
    modifier: Modifier,
    scrollState: LazyListState,
    edgeNav: ScrollEdgeNavConfig?
) {
    // JS 占位符
}
