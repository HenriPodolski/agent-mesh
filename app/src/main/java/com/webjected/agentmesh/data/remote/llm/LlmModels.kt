package com.webjected.agentmesh.data.remote.llm

import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.images.DiscoveredImageModel
import com.webjected.agentmesh.data.images.GeneratedImagePayload
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.model.ErrorActionType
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
    val httpCode: Int? = null,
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

/** Adds the server's own explanation, which may be in another language, on a separate line. */
private fun String.withDetail(detail: String): String = if (detail.isEmpty()) this else "$this\n$detail"

internal fun formatHttpError(code: Int, bodySnippet: String?): LlmStreamEvent.Error {
    val cleanSnippet = bodySnippet?.take(220)?.trim().orEmpty()
    return when (code) {
        401 -> LlmStreamEvent.Error(
            message = AppText.get(R.string.error_http_401),
            httpCode = 401,
            retryable = false,
            actionType = ErrorActionType.OPEN_BYOK_PROVIDERS,
        )
        403 -> LlmStreamEvent.Error(
            message = AppText.get(R.string.error_http_403),
            httpCode = 403,
            retryable = false,
            actionType = ErrorActionType.OPEN_BYOK_PROVIDERS,
        )
        404 -> LlmStreamEvent.Error(
            message = AppText.get(R.string.error_http_404).withDetail(cleanSnippet),
            httpCode = 404,
            retryable = false,
            actionType = ErrorActionType.OPEN_MODEL_SELECTOR,
        )
        429 -> LlmStreamEvent.Error(
            message = AppText.get(R.string.error_http_429).withDetail(cleanSnippet),
            httpCode = 429,
            retryable = true,
        )
        in 500..599 -> LlmStreamEvent.Error(
            message = AppText.get(R.string.error_http_server, code),
            httpCode = code,
            retryable = true,
        )
        else -> LlmStreamEvent.Error(
            message = AppText.get(R.string.error_http_other, code).withDetail(cleanSnippet),
            httpCode = code,
            retryable = false,
        )
    }
}
