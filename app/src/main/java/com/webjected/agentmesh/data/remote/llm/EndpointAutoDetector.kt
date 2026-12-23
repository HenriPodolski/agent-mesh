package com.webjected.agentmesh.data.remote.llm

import com.webjected.agentmesh.data.images.DiscoveredImageModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI

data class DetectedEndpointResult(
    val success: Boolean,
    val providerType: LlmProviderType,
    val detectedLabel: String,
    val resolvedBaseUrl: String,
    val modelIds: List<String> = emptyList(),
    val imageCapableModels: List<DiscoveredImageModel> = emptyList(),
    val latencyMs: Long = 0L,
    val errorMessage: String? = null,
)

/**
 * Automatically identifies whether a user-supplied endpoint speaks the OpenAI-compatible
 * protocol (LiteLLM, Ollama, vLLM, OpenRouter, OpenAI, Gemini) or native Anthropic Messages API,
 * resolves the canonical `/v1` base URL, and fetches the live model catalog.
 */
class EndpointAutoDetector(
    private val openAiClient: OpenAiCompatibleLlmClient,
    private val anthropicClient: AnthropicLlmClient,
) {
    suspend fun detectAndFetchModels(
        rawBaseUrl: String,
        apiKey: String,
        forcedType: LlmProviderType? = null,
        networkOptions: ProviderNetworkOptions = ProviderNetworkOptions(),
    ): DetectedEndpointResult = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeInputUrl(rawBaseUrl)
        if (cleanUrl.isBlank()) {
            return@withContext DetectedEndpointResult(
                success = false,
                providerType = forcedType ?: LlmProviderType.OPENAI_COMPATIBLE,
                detectedLabel = "Unknown",
                resolvedBaseUrl = "",
                errorMessage = "Enter a valid endpoint URL (e.g., https://proxy.example.com/v1).",
            )
        }

        // If the user explicitly forced a protocol in Edit/Fallback mode, honor it directly
        if (forcedType != null) {
            return@withContext probeSingleType(cleanUrl, apiKey, forcedType, networkOptions = networkOptions)
        }

        // 1. Fast host heuristic for well-known official endpoints
        val heuristic = detectKnownHost(cleanUrl)
        if (heuristic != null) {
            return@withContext probeSingleType(cleanUrl, apiKey, heuristic.first, heuristic.second, networkOptions)
        }

        // 2. Custom / proxy endpoint: probe OpenAI-compatible first (covers LiteLLM, Ollama, vLLM, etc.)
        val openAiResult = openAiClient.testConnectionAndFetchModels(cleanUrl, apiKey, networkOptions)
        if (openAiResult.success) {
            val resolved = openAiResult.resolvedBaseUrl ?: OpenAiCompatibleLlmClient.sanitizeOpenAiBaseUrl(cleanUrl)
            val label = inferCustomLabel(cleanUrl, LlmProviderType.OPENAI_COMPATIBLE)
            return@withContext DetectedEndpointResult(
                success = true,
                providerType = LlmProviderType.OPENAI_COMPATIBLE,
                detectedLabel = label,
                resolvedBaseUrl = resolved,
                modelIds = openAiResult.modelIds,
                imageCapableModels = openAiResult.imageCapableModels,
                latencyMs = openAiResult.latencyMs,
            )
        }

        // 3. Fallback probe: native Anthropic Messages API
        val anthropicResult = anthropicClient.testConnectionAndFetchModels(cleanUrl, apiKey, networkOptions)
        if (anthropicResult.success) {
            val resolved = anthropicResult.resolvedBaseUrl ?: normalizeBaseUrl(cleanUrl)
            return@withContext DetectedEndpointResult(
                success = true,
                providerType = LlmProviderType.ANTHROPIC,
                detectedLabel = "Anthropic-Compatible",
                resolvedBaseUrl = resolved,
                modelIds = anthropicResult.modelIds,
                latencyMs = anthropicResult.latencyMs,
            )
        }

        // Neither succeeded — prefer auth/network error over generic 404
        val preferredError = pickMoreHelpfulError(openAiResult.errorMessage, anthropicResult.errorMessage)
        DetectedEndpointResult(
            success = false,
            providerType = LlmProviderType.OPENAI_COMPATIBLE,
            detectedLabel = "Auto-detect failed",
            resolvedBaseUrl = cleanUrl,
            latencyMs = openAiResult.latencyMs + anthropicResult.latencyMs,
            errorMessage = preferredError,
        )
    }

    private suspend fun probeSingleType(
        cleanUrl: String,
        apiKey: String,
        type: LlmProviderType,
        knownLabel: String? = null,
        networkOptions: ProviderNetworkOptions = ProviderNetworkOptions(),
    ): DetectedEndpointResult {
        val result = if (type == LlmProviderType.ANTHROPIC) {
            anthropicClient.testConnectionAndFetchModels(cleanUrl, apiKey, networkOptions)
        } else {
            openAiClient.testConnectionAndFetchModels(cleanUrl, apiKey, networkOptions)
        }
        val resolved = result.resolvedBaseUrl ?: if (type == LlmProviderType.OPENAI_COMPATIBLE) {
            OpenAiCompatibleLlmClient.sanitizeOpenAiBaseUrl(cleanUrl)
        } else {
            normalizeBaseUrl(cleanUrl)
        }
        return DetectedEndpointResult(
            success = result.success,
            providerType = type,
            detectedLabel = knownLabel ?: inferCustomLabel(cleanUrl, type),
            resolvedBaseUrl = resolved,
            modelIds = result.modelIds,
            imageCapableModels = result.imageCapableModels,
            latencyMs = result.latencyMs,
            errorMessage = result.errorMessage,
        )
    }

    companion object {
        fun normalizeInputUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                val candidateHost = trimmed.substringBefore('/').substringBefore(':')
                val useHttp = com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
                    .isAllowedCleartextHost(candidateHost)
                if (useHttp) "http://$trimmed" else "https://$trimmed"
            }
            return normalizeBaseUrl(withScheme)
        }

        fun detectKnownHost(url: String): Pair<LlmProviderType, String>? {
            val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
            return when {
                host == "api.anthropic.com" -> LlmProviderType.ANTHROPIC to "Anthropic"
                host == "openrouter.ai" -> LlmProviderType.OPENAI_COMPATIBLE to "OpenRouter"
                host == "api.openai.com" -> LlmProviderType.OPENAI_COMPATIBLE to "OpenAI"
                host == "generativelanguage.googleapis.com" -> LlmProviderType.OPENAI_COMPATIBLE to "Google Gemini"
                else -> null
            }
        }

        fun inferCustomLabel(url: String, type: LlmProviderType): String {
            val lower = url.lowercase()
            return when {
                lower.contains("litellm") -> "LiteLLM"
                lower.contains(":11434") || lower.contains("ollama") -> "Ollama"
                lower.contains("vllm") -> "vLLM"
                type == LlmProviderType.ANTHROPIC -> "Anthropic-Compatible"
                else -> "OpenAI-Compatible"
            }
        }

        fun suggestDisplayName(url: String, detectedLabel: String): String {
            val host = runCatching { URI(url).host.orEmpty() }.getOrDefault("")
            return when {
                host.isBlank() -> detectedLabel
                detectedLabel in setOf("Anthropic", "OpenRouter", "OpenAI", "Google Gemini") -> detectedLabel
                else -> "$detectedLabel ($host)"
            }
        }

        private fun pickMoreHelpfulError(first: String?, second: String?): String {
            val f = first.orEmpty()
            val s = second.orEmpty()
            return when {
                f.contains("401") || f.contains("403") -> f
                s.contains("401") || s.contains("403") -> s
                f.contains("Cleartext") -> f
                f.isNotBlank() -> f
                s.isNotBlank() -> s
                else -> "Could not connect or auto-detect API format. Check the URL and credentials."
            }
        }
    }
}
