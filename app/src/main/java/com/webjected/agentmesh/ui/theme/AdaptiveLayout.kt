package com.webjected.agentmesh.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 adaptive layout breakpoints and editorial reading-width containers
 * for compact phones, landscape phones, foldables, tablets, and split-screen windows.
 */
object AdaptiveLayout {
    val ExpandedWidthBreakpoint: Dp = 840.dp
    val MaxEditorialWidth: Dp = 800.dp
    val PermanentDrawerWidth: Dp = 304.dp
}

@Composable
fun isExpandedWindowWidth(): Boolean {
    val density = LocalDensity.current
    val widthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    return widthDp >= AdaptiveLayout.ExpandedWidthBreakpoint
}

@Composable
fun ResponsiveMaxWidthBox(
    modifier: Modifier = Modifier,
    maxWidth: Dp = AdaptiveLayout.MaxEditorialWidth,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                // Order matters: after fillMaxWidth the limit would have no effect.
                .widthIn(max = maxWidth)
                .fillMaxWidth(),
            content = content,
        )
    }
}
