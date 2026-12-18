package com.webjected.agentmesh.data.mcp

import kotlinx.serialization.Serializable

enum class McpServerPermissionMode(val displayLabel: String, val summary: String) {
    AUTO_READ_ONLY(
        displayLabel = "Auto Read-Only",
        summary = "Runs read-only tools automatically; asks before writes",
    ),
    ALWAYS_ASK(
        displayLabel = "Always Ask",
        summary = "Shows an inline approval card before every tool call",
    ),
    FULL_AUTO(
        displayLabel = "Full Auto",
        summary = "Runs all tools on this server without prompting",
    );

    companion object {
        fun fromStored(raw: String?): McpServerPermissionMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AUTO_READ_ONLY
    }
}

@Serializable
data class McpToolAnnotations(
    val readOnlyHint: Boolean = false,
    val destructiveHint: Boolean = false,
    val idempotentHint: Boolean = false,
    val openWorldHint: Boolean = true,
)

@Serializable
data class McpToolDefinition(
    val serverId: String,
    val serverName: String,
    val serverUri: String,
    val name: String,
    val description: String,
    val inputSchemaJson: String = """{"type":"object","properties":{}}""",
    val annotations: McpToolAnnotations = McpToolAnnotations(),
) {
    /**
     * Tool name safe for both Anthropic (`^[a-zA-Z0-9_-]{1,64}$`) and OpenAI (`^[a-zA-Z0-9_-]{1,64}$`)
     * function calling schemas, namespaced by server to prevent collisions.
     */
    val qualifiedName: String
        get() = buildQualifiedName(serverId, name)

    companion object {
        private val INVALID_CHARS = Regex("[^a-zA-Z0-9_-]")

        fun buildQualifiedName(serverId: String, toolName: String): String {
            val cleanServer = serverId.replace(INVALID_CHARS, "_").take(24)
            val cleanTool = toolName.replace(INVALID_CHARS, "_").take(38)
            return "${cleanServer}__${cleanTool}".take(64)
        }
    }
}

data class McpToolCallResult(
    val isError: Boolean,
    val contentText: String,
    val durationMs: Long,
)

data class McpServerTestResult(
    val success: Boolean,
    val protocolLabel: String,
    val tools: List<McpToolDefinition> = emptyList(),
    val instructions: String? = null,
    val latencyMs: Long = 0L,
    val errorMessage: String? = null,
)

data class McpDiscoveryResult(
    val tools: List<McpToolDefinition>,
    val instructions: String? = null,
)

enum class ToolApprovalDecision {
    APPROVE_ONCE,
    ALWAYS_ALLOW_THREAD,
    DENY,
}

data class PendingToolApproval(
    val callId: String,
    val conversationId: String,
    val serverId: String,
    val serverName: String,
    val serverUri: String,
    val toolName: String,
    val argumentsJson: String,
    val isReadOnly: Boolean,
    val isDestructive: Boolean,
)
