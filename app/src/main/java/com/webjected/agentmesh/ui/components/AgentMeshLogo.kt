package com.webjected.agentmesh.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.ui.theme.AgentMeshTheme

@Composable
fun AgentMeshLogo(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    breathe: Boolean = false,
) {
    val primary = MaterialTheme.colorScheme.primary
    val glacier = AgentMeshTheme.extendedColors.glacierAccent
    val centerNode = MaterialTheme.colorScheme.onPrimaryContainer

    val animatedModifier = if (breathe) {
        val transition = rememberInfiniteTransition(label = "mesh_breathe")
        val scale by transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "mesh_scale",
        )
        val alpha by transition.animateFloat(
            initialValue = 0.90f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "mesh_alpha",
        )
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
    } else {
        modifier.size(size)
    }

    Canvas(modifier = animatedModifier) {
        val w = this.size.width
        val h = this.size.height

        val top = Offset(w * 0.50f, h * 0.203f)
        val bottomLeft = Offset(w * 0.219f, h * 0.703f)
        val bottomRight = Offset(w * 0.781f, h * 0.703f)
        val center = Offset(w * 0.50f, h * 0.516f)

        val strokeWidth = w * 0.044f
        val depthStrokeWidth = strokeWidth * 0.72f
        val depthEdgeColor = glacier.copy(alpha = 0.58f)

        // Receding interior edges & solid recessed background node
        drawLine(depthEdgeColor, top, center, strokeWidth = depthStrokeWidth, cap = StrokeCap.Round)
        drawLine(depthEdgeColor, bottomLeft, center, strokeWidth = depthStrokeWidth, cap = StrokeCap.Round)
        drawLine(depthEdgeColor, bottomRight, center, strokeWidth = depthStrokeWidth, cap = StrokeCap.Round)
        drawCircle(centerNode, radius = w * 0.065f, center = center)

        // Foreground triangle edges & primary vertices
        drawLine(glacier, top, bottomLeft, strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(glacier, top, bottomRight, strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(glacier, bottomLeft, bottomRight, strokeWidth = strokeWidth, cap = StrokeCap.Round)

        drawCircle(primary, radius = w * 0.096f, center = top)
        drawCircle(glacier, radius = w * 0.096f, center = bottomLeft)
        drawCircle(primary, radius = w * 0.096f, center = bottomRight)
    }
}
