package com.webjected.agentmesh.ui.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.webjected.agentmesh.R

enum class ErrorActionType {
    OPEN_BYOK_PROVIDERS,
    OPEN_MODEL_SELECTOR,
    OPEN_LOCAL_MODELS,
    OPEN_MCP_SERVERS,
}

@Immutable
data class ErrorAction(
    val type: ErrorActionType,
    @param:StringRes val labelRes: Int,
    val targetId: String? = null,
) {
    companion object {
        fun fromStored(typeName: String?, targetId: String?): ErrorAction? {
            if (typeName.isNullOrBlank()) return null
            val type = runCatching { ErrorActionType.valueOf(typeName) }.getOrNull() ?: return null
            return ErrorAction(
                type = type,
                labelRes = labelFor(type),
                targetId = targetId,
            )
        }

        @StringRes
        private fun labelFor(type: ErrorActionType): Int = when (type) {
            ErrorActionType.OPEN_BYOK_PROVIDERS -> R.string.error_action_connect_provider
            ErrorActionType.OPEN_MODEL_SELECTOR -> R.string.folder_switch_model_action
            ErrorActionType.OPEN_LOCAL_MODELS -> R.string.error_action_manage_local
            ErrorActionType.OPEN_MCP_SERVERS -> R.string.error_action_configure_mcp
        }
    }
}
