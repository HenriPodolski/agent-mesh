package com.webjected.agentmesh.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val AgentMeshShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

object AgentMeshRadius {
    val InlineCodeShape = RoundedCornerShape(6.dp)
    val BadgeShape = RoundedCornerShape(6.dp)
    val CodeBlockShape = RoundedCornerShape(12.dp)
    val ToolCardShape = RoundedCornerShape(14.dp)
    val StarterCardShape = RoundedCornerShape(16.dp)
    val ListRowShape = RoundedCornerShape(16.dp)
    val TaskCardShape = RoundedCornerShape(18.dp)
    val SettingsGroupShape = RoundedCornerShape(18.dp)
    val UserBubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = 18.dp,
        bottomEnd = 6.dp,
    )
    val ComposerShape = RoundedCornerShape(24.dp)
    val DrawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)
    val BottomSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val PillShape = RoundedCornerShape(50)

    val HairlineWidth = 0.5.dp
}
