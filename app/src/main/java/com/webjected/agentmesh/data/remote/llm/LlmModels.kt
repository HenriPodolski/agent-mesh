package com.webjected.agentmesh.data.remote.llm

import com.webjected.agentmesh.data.images.DiscoveredImageModel
import com.webjected.agentmesh.data.images.GeneratedImagePayload
import com.webjected.agentmesh.ui.model.ErrorActionType
import kotlinx.coroutines.flow.Flow

enum class LlmProviderType {
    ANTHROPIC,
    OPENAI_COMPATIBLE,
}

data class ProviderNetworkOptions(
    val allowSelfSignedTls: Boolean = false,
    val forceHttp11: Boolean = false,
)

data class LlmImageAttachment(
    val mimeType: String,
    val base64Data: String,
)

data class LlmToolDefinition(
    val name: String,
    val description: String,
    val inputSchemaJson: String = """{"type":"object","properties":{}}""",
)

data class LlmToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String,
)

data class LlmToolResult(
    val callId: String,
    val toolName: String,
    val content: String,
    val isError: Boolean = false,
)

data class LlmMessage(
    val role: String, // "user" | "assistant" | "system" | "tool"
    val content: String,
    val images: List<LlmImageAttachment> = emptyList(),
    val toolCalls: List<LlmToolCall> = emptyList(),
    val toolResults: List<LlmToolResult> = emptyList(),
)

data class LlmRequest(
    val modelId: String,
    val systemPrompt: String,
    val messages: List<LlmMessage>,
    val tools: List<LlmToolDefinition> = emptyList(),
    val extendedThinking: Boolean = false,
    val maxTokens: Int = 4096,
    val modalities: List<String>? = null,
    val imageAspectRatio: String? = null,
)

sealed interface LlmStreamEvent {
    data class ThinkingDelta(val text: String) : LlmStreamEvent
    data class ContentDelta(val text: String) : LlmStreamEvent
    data class ImageGenerated(val payload: GeneratedImagePayload) : LlmStreamEvent
    data class ToolCallRequested(
        val callId: String,
        val toolName: String,
        val argumentsJson: String,
    ) : LlmStreamEvent
    data class Usage(
        val inputTokens: Int,
        val outputTokens: Int,
    ) : LlmStreamEvent
    data class Completed(val stopReason: String? = null) : LlmStreamEvent
    data class Error(
        val message: String,
        val httpCode: Int? = null,
        val retryable: Boolean = false,
        val actionType: ErrorActionType? = null,
    ) : LlmStreamEvent
}

data class ProviderTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val modelIds: List<String> = emptyList(),
    val imageCapableModels: List<DiscoveredImageModel> = emptyList(),
    val errorMessage: String? = null,
    val resolvedBaseUrl: String? = null,
)

interface LlmClient {
    fun streamChat(
        request: LlmRequest,
        baseUrl: String,
        apiKey: String,
        networkOptions: ProviderNetworkOptions = ProviderNetworkOptions(),
    ): Flow<LlmStreamEvent>

    suspend fun testConnectionAndFetchModels(
        baseUrl: String,
        apiKey: String,
        networkOptions: ProviderNetworkOptions = ProviderNetworkOptions(),
    ): ProviderTestResult
}

internal fun normalizeBaseUrl(raw: String): String =
    raw.trim().trimEnd('/')

internal fun formatHttpError(code: Int, bodySnippet: String?): LlmStreamEvent.Error {
    val cleanSnippet = bodySnippet?.take(220)?.trim().orEmpty()
    return when (code) {
        401 -> LlmStreamEvent.Error(
            message = "Authentication failed (HTTP 401). Sign in or update your provider API key.",
            httpCode = 401,
            retryable = false,
            actionType = ErrorActionType.OPEN_BYOK_PROVIDERS,
        )
        403 -> LlmStreamEvent.Error(
            message = "Access forbidden (HTTP 403). Check your key permissions or switch models.",
            httpCode = 403,
            retryable = false,
            actionType = ErrorActionType.OPEN_BYOK_PROVIDERS,
        )
        404 -> LlmStreamEvent.Error(
            message = "Model or endpoint not found (HTTP 404). ${cleanSnippet.ifEmpty { "Pick another model or verify the Base URL." }}",
            httpCode = 404,
            retryable = false,
            actionType = ErrorActionType.OPEN_MODEL_SELECTOR,
        )
        429 -> LlmStreamEvent.Error(
            message = if (cleanSnippet.isNotEmpty()) {
                "Rate limit or quota exceeded (HTTP 429): $cleanSnippet"
            } else {
                "Rate limit exceeded (HTTP 429). Wait a moment and retry."
            },
            httpCode = 429,
            retryable = true,
        )
        in 500..599 -> LlmStreamEvent.Error(
            message = "Provider server error (HTTP $code). Please retry shortly.",
            httpCode = code,
            retryable = true,
        )
        else -> LlmStreamEvent.Error(
            message = "Request failed (HTTP $code)${if (cleanSnippet.isNotEmpty()) ": $cleanSnippet" else ""}",
            httpCode = code,
            retryable = false,
        )
    }
}
