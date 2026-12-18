package com.webjected.agentmesh.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// =========================================================================
// AGENT MESH — "QUIET PRECISION" (ALABASTER & GLACIER) DESIGN TOKENS
// Extracted from docs/design/agent_mesh_android_m3_prototype.html
// =========================================================================

// Light Palette ("Alabaster & Glacier")
val LightCanvas = Color(0xFFFBFBFD)
val LightSurfaceLowest = Color(0xFFFFFFFF)
val LightSurfaceLow = Color(0xFFF3F6F9)
val LightSurface = Color(0xFFEBF0F5)
val LightSurfaceHigh = Color(0xFFE1E8F0)
val LightSurfaceHighest = Color(0xFFD6E0EB)

val LightPrimary = Color(0xFF1565A8)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFDFF0FE)
val LightOnPrimaryContainer = Color(0xFF0B3559)
val LightGlacierAccent = Color(0xFF5BB0F0)

val LightSecondary = Color(0xFF526475)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFD8E4F0)
val LightOnSecondaryContainer = Color(0xFF14222F)

val LightOnSurface = Color(0xFF12161A)
val LightOnSurfaceVariant = Color(0xFF5A6570)
val LightOutline = Color(0xFFC5D0DB)
val LightOutlineVariant = Color(0xFFE3E9EF)

val LightError = Color(0xFFC93B3B)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFCE8E8)
val LightOnErrorContainer = Color(0xFF691212)

val LightSuccess = Color(0xFF1B8755)
val LightSuccessContainer = Color(0xFFE3F5EC)
val LightScrim = Color(0x5C12161A) // rgba(18, 22, 26, 0.36)

// Dark Palette ("Obsidian & Luminous Glacier")
val DarkCanvas = Color(0xFF0E1114)
val DarkSurfaceLowest = Color(0xFF090B0D)
val DarkSurfaceLow = Color(0xFF151A1F)
val DarkSurface = Color(0xFF1C2229)
val DarkSurfaceHigh = Color(0xFF242C35)
val DarkSurfaceHighest = Color(0xFF2E3844)

val DarkPrimary = Color(0xFF7CC4FA)
val DarkOnPrimary = Color(0xFF062642)
val DarkPrimaryContainer = Color(0xFF123A5C)
val DarkOnPrimaryContainer = Color(0xFFD4ECFF)
val DarkGlacierAccent = Color(0xFF9BD5FF)

val DarkSecondary = Color(0xFF9FB1C2)
val DarkOnSecondary = Color(0xFF152533)
val DarkSecondaryContainer = Color(0xFF243442)
val DarkOnSecondaryContainer = Color(0xFFD5E3F0)

val DarkOnSurface = Color(0xFFEDF2F7)
val DarkOnSurfaceVariant = Color(0xFF98A4B0)
val DarkOutline = Color(0xFF394450)
val DarkOutlineVariant = Color(0xFF242C35)

val DarkError = Color(0xFFF28B82)
val DarkOnError = Color(0xFF4A0E0E)
val DarkErrorContainer = Color(0xFF3B1818)
val DarkOnErrorContainer = Color(0xFFFCDAD7)

val DarkSuccess = Color(0xFF6DD58C)
val DarkSuccessContainer = Color(0xFF123022)
val DarkScrim = Color(0x9E000000) // rgba(0, 0, 0, 0.62)

@Immutable
data class AgentMeshExtendedColors(
    val glacierAccent: Color,
    val success: Color,
    val successContainer: Color,
    val scrim: Color,
    val codeKeyword: Color,
    val codeString: Color,
    val codeNumber: Color,
    val codeComment: Color,
)

val LightExtendedColors = AgentMeshExtendedColors(
    glacierAccent = LightGlacierAccent,
    success = LightSuccess,
    successContainer = LightSuccessContainer,
    scrim = LightScrim,
    codeKeyword = LightPrimary,
    codeString = LightSuccess,
    codeNumber = LightGlacierAccent,
    codeComment = LightOnSurfaceVariant,
)

val DarkExtendedColors = AgentMeshExtendedColors(
    glacierAccent = DarkGlacierAccent,
    success = DarkSuccess,
    successContainer = DarkSuccessContainer,
    scrim = DarkScrim,
    codeKeyword = DarkPrimary,
    codeString = DarkSuccess,
    codeNumber = DarkGlacierAccent,
    codeComment = DarkOnSurfaceVariant,
)
