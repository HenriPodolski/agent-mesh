package com.webjected.agentmesh.ui.model

import androidx.compose.runtime.Immutable

enum class ErrorActionType {
    OPEN_BYOK_PROVIDERS,
    OPEN_MODEL_SELECTOR,
    OPEN_LOCAL_MODELS,
    OPEN_MCP_SERVERS,
}

@Immutable
data class ErrorAction(
    val type: ErrorActionType,
    val label: String,
    val targetId: String? = null,
) {
    companion object {
        fun fromStored(typeName: String?, targetId: String?): ErrorAction? {
            if (typeName.isNullOrBlank()) return null
            val type = runCatching { ErrorActionType.valueOf(typeName) }.getOrNull() ?: return null
            return ErrorAction(
                type = type,
                label = defaultLabelFor(type),
                targetId = targetId,
            )
        }

        fun defaultLabelFor(type: ErrorActionType): String = when (type) {
            ErrorActionType.OPEN_BYOK_PROVIDERS -> "Connect Provider"
            ErrorActionType.OPEN_MODEL_SELECTOR -> "Switch Model"
            ErrorActionType.OPEN_LOCAL_MODELS -> "Manage Local Models"
            ErrorActionType.OPEN_MCP_SERVERS -> "Configure MCP"
        }
    }
}
