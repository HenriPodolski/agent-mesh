package com.webjected.agentmesh.data.model

/**
 * Shared domain enums persisted in preferences/database and referenced across data and UI layers.
 * Kept free of Android/Compose types to preserve the strict `ui -> data` dependency direction.
 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class ErrorActionType {
    OPEN_BYOK_PROVIDERS,
    OPEN_MODEL_SELECTOR,
    OPEN_LOCAL_MODELS,
    OPEN_MCP_SERVERS,
}
