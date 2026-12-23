package com.webjected.agentmesh.data.images

import java.util.Base64

/**
 * Pure domain policy for image generation capability resolution, API parameter mapping,
 * bounded follow-up editing context, and safe inline data-URI extraction.
 *
 * Free of Android framework types for deterministic JVM unit testing.
 */
object ImageGenerationPolicy {

    const val MAX_IMAGE_BYTES = 20 * 1024 * 1024 // 20 MB safety cap
    const val MAX_FOLLOWUP_CONTEXT_IMAGES = 1

    private val SUPPORTED_MIME_TO_EXT = mapOf(
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/jpg" to "jpg",
        "image/webp" to "webp",
        "image/gif" to "gif",
    )

    private val DATA_URI_IMAGE_REGEX = Regex(
        """(!\[[^\]]*]\(\s*)?data:(image/(?:png|jpeg|jpg|webp|gif));base64,([A-Za-z0-9+/=\r\n]+)(\s*\))?""",
        setOf(RegexOption.IGNORE_CASE),
    )

    /**
     * Resolves whether a provider + model combination can generate images and which protocol to use.
     * Strictly defaults to [ResolvedImageCapability.NONE] for all standard text/chat models.
     */
    fun resolveCapability(
        providerId: String,
        providerType: String,
        baseUrl: String,
        rawModelId: String,
        discoveredImageModels: List<DiscoveredImageModel> = emptyList(),
    ): ResolvedImageCapability {
        val modelId = rawModelId.trim()
        if (modelId.isBlank()) return ResolvedImageCapability.NONE
        if (providerId == "local" || providerType.equals("ANTHROPIC", ignoreCase = true)) {
            return ResolvedImageCapability.NONE
        }

        val lowerModel = modelId.lowercase()
        val lowerUrl = baseUrl.lowercase()
        val isOpenRouter = lowerUrl.contains("openrouter.ai") ||
            providerId.equals("openrouter", ignoreCase = true) ||
            providerId.startsWith("openrouter_", ignoreCase = true)
        val isGeminiDirect = lowerUrl.contains("generativelanguage.googleapis.com") ||
            providerId.equals("gemini", ignoreCase = true) ||
            providerId.startsWith("gemini_", ignoreCase = true)

        val discovered = discoveredImageModels.firstOrNull {
            it.modelId.equals(modelId, ignoreCase = true)
        }

        if (isOpenRouter) {
            if (discovered != null) {
                return ResolvedImageCapability(
                    capability = ImageOutputCapability.OPENROUTER_CHAT_MODALITIES,
                    supportsTextOutput = discovered.supportsTextOutput,
                    supportsImageEditing = true,
                )
            }
            if (isKnownOpenRouterImageModel(lowerModel)) {
                return ResolvedImageCapability(
                    capability = ImageOutputCapability.OPENROUTER_CHAT_MODALITIES,
                    supportsTextOutput = !isDedicatedImageOnlyName(lowerModel),
                    supportsImageEditing = true,
                )
            }
            return ResolvedImageCapability.NONE
        }

        if (isGeminiDirect) {
            if (isImagenModel(lowerModel)) {
                return ResolvedImageCapability(
                    capability = ImageOutputCapability.GEMINI_IMAGEN,
                    supportsTextOutput = false,
                    supportsImageEditing = false,
                )
            }
            if (isGeminiNativeImageModel(lowerModel) || discovered != null) {
                return ResolvedImageCapability(
                    capability = ImageOutputCapability.GEMINI_NATIVE_IMAGE,
                    supportsTextOutput = true,
                    supportsImageEditing = true,
                )
            }
            return ResolvedImageCapability.NONE
        }

        // OpenAI and custom OpenAI-compatible endpoints
        if (isOpenAiDedicatedImageModel(lowerModel) || discovered != null) {
            return ResolvedImageCapability(
                capability = ImageOutputCapability.OPENAI_IMAGES_API,
                supportsTextOutput = false,
                supportsImageEditing = supportsOpenAiImageEdits(lowerModel),
            )
        }

        return ResolvedImageCapability.NONE
    }

    /**
     * Returns the OpenRouter `modalities` list to send on `/chat/completions`, or `null` when
     * no modalities parameter should be added (leaving standard text requests completely unchanged).
     */
    fun openRouterModalities(
        resolved: ResolvedImageCapability,
        options: ImageGenerationOptions,
    ): List<String>? {
        if (resolved.capability != ImageOutputCapability.OPENROUTER_CHAT_MODALITIES) return null
        if (!options.enabled && resolved.supportsTextOutput) return null
        return if (resolved.supportsTextOutput) {
            listOf("image", "text")
        } else {
            listOf("image")
        }
    }

    /**
     * Maps [ImageAspectRatio] to the `size` parameter accepted by OpenAI `/images/generations`
     * and `/images/edits`. Returns `null` when the model should use its own default or rejects `size`.
     */
    fun openAiImageSize(rawModelId: String, aspectRatio: ImageAspectRatio): String? {
        val lower = rawModelId.lowercase()
        // xAI grok-2-image rejects OpenAI size strings
        if (lower.contains("grok") && lower.contains("image")) return null
        if (lower.contains("dall-e-2")) {
            return "1024x1024"
        }
        if (lower.contains("dall-e-3")) {
            return when (aspectRatio) {
                ImageAspectRatio.AUTO, ImageAspectRatio.SQUARE_1_1 -> "1024x1024"
                ImageAspectRatio.LANDSCAPE_16_9, ImageAspectRatio.LANDSCAPE_4_3 -> "1792x1024"
                ImageAspectRatio.PORTRAIT_9_16, ImageAspectRatio.PORTRAIT_3_4 -> "1024x1792"
            }
        }
        // gpt-image-1 / gpt-image-1-mini / gpt-image-1.5 and other modern OpenAI-compat image models
        return when (aspectRatio) {
            ImageAspectRatio.AUTO -> if (isGptImageModel(lower)) "auto" else null
            ImageAspectRatio.SQUARE_1_1 -> "1024x1024"
            ImageAspectRatio.LANDSCAPE_16_9, ImageAspectRatio.LANDSCAPE_4_3 -> "1536x1024"
            ImageAspectRatio.PORTRAIT_9_16, ImageAspectRatio.PORTRAIT_3_4 -> "1024x1536"
        }
    }

    /**
     * OpenAI `gpt-image-*` models always return `b64_json` and reject `response_format` with HTTP 400.
     * Legacy `dall-e-*` and many compatible proxies default to temporary URLs unless `b64_json` is requested.
     */
    fun shouldRequestOpenAiB64Json(rawModelId: String): Boolean {
        val lower = rawModelId.lowercase()
        return !isGptImageModel(lower)
    }

    fun supportsOpenAiImageEdits(rawModelId: String): Boolean {
        val lower = rawModelId.lowercase()
        return isGptImageModel(lower) || lower.contains("dall-e-2")
    }

    fun isGptImageModel(lowerModel: String): Boolean =
        lowerModel.contains("gpt-image") || lowerModel.contains("chatgpt-image")

    fun normalizeMimeType(rawMime: String?): String {
        val cleaned = rawMime.orEmpty().substringBefore(';').trim().lowercase()
        return when (cleaned) {
            "image/jpg" -> "image/jpeg"
            in SUPPORTED_MIME_TO_EXT -> cleaned
            else -> "image/png"
        }
    }

    fun extensionForMimeType(mimeType: String): String =
        SUPPORTED_MIME_TO_EXT[normalizeMimeType(mimeType)] ?: "png"

    fun isSupportedImageMime(mimeType: String?): Boolean {
        val cleaned = mimeType.orEmpty().substringBefore(';').trim().lowercase()
        return cleaned in SUPPORTED_MIME_TO_EXT
    }

    /**
     * Parses a `data:image/...;base64,...` URI into decoded bytes and normalized MIME type.
     * Returns `null` if invalid or exceeding [MAX_IMAGE_BYTES].
     */
    fun decodeDataImageUri(dataUri: String): Pair<String, ByteArray>? {
        val trimmed = dataUri.trim()
        if (!trimmed.startsWith("data:image/", ignoreCase = true)) return null
        val commaIdx = trimmed.indexOf(',')
        if (commaIdx <= 5) return null
        val meta = trimmed.substring(5, commaIdx)
        if (!meta.contains(";base64", ignoreCase = true)) return null
        val mime = meta.substringBefore(';').trim().lowercase()
        if (!isSupportedImageMime(mime)) return null
        val payload = trimmed.substring(commaIdx + 1).replace(Regex("\\s+"), "")
        if (payload.isEmpty()) return null
        // Quick upper-bound check before allocating decoded array
        val estimatedBytes = (payload.length.toLong() * 3L) / 4L
        if (estimatedBytes > MAX_IMAGE_BYTES) return null
        val bytes = runCatching { Base64.getDecoder().decode(payload) }.getOrNull() ?: return null
        if (bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) return null
        return normalizeMimeType(mime) to bytes
    }

    data class ExtractedInlineImages(
        val cleanedText: String,
        val images: List<GeneratedImagePayload>,
    )

    /**
     * Extracts inline `data:image/...;base64,...` blobs (plain or Markdown `![alt](data:image/...)`)
     * from model text output so they render cleanly as image cards rather than raw base64 walls.
     */
    fun extractInlineDataUriImages(text: String): ExtractedInlineImages {
        if (!text.contains("data:image/", ignoreCase = true)) {
            return ExtractedInlineImages(cleanedText = text, images = emptyList())
        }
        val extracted = mutableListOf<GeneratedImagePayload>()
        val cleaned = DATA_URI_IMAGE_REGEX.replace(text) { match ->
            val mime = match.groupValues[2]
            val b64 = match.groupValues[3]
            val decoded = decodeDataImageUri("data:$mime;base64,$b64")
            if (decoded != null) {
                extracted += GeneratedImagePayload(
                    mimeType = decoded.first,
                    bytes = decoded.second,
                )
                ""
            } else {
                match.value
            }
        }
        return ExtractedInlineImages(
            cleanedText = if (extracted.isNotEmpty()) cleaned.replace(Regex("\n{3,}"), "\n\n").trim() else text,
            images = extracted,
        )
    }

    /**
     * Formats byte size for compact UI summaries (e.g. backup dialog).
     */
    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "${kb.toInt().coerceAtLeast(1)} KB"
        val mb = kb / 1024.0
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    /**
     * Derives the native Google Gemini API root (e.g., `https://generativelanguage.googleapis.com/v1beta`)
     * from either the OpenAI-compat URL (`/v1beta/openai`) or a direct Gemini URL.
     */
    fun deriveGeminiNativeApiRoot(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) return "https://generativelanguage.googleapis.com/v1beta"
        return when {
            trimmed.endsWith("/openai", ignoreCase = true) ->
                trimmed.dropLast("/openai".length).trimEnd('/')
            trimmed.endsWith("/v1beta", ignoreCase = true) || trimmed.endsWith("/v1", ignoreCase = true) ->
                trimmed
            else -> "$trimmed/v1beta"
        }
    }

    private fun isGeminiNativeImageModel(lowerModel: String): Boolean {
        val tail = lowerModel.substringAfterLast('/')
        if (tail.startsWith("nano-banana")) return true
        return tail.contains("gemini") && (
            tail.contains("-image") ||
                tail.contains("image-generation") ||
                tail.contains("image-preview")
            )
    }

    private fun isImagenModel(lowerModel: String): Boolean {
        val tail = lowerModel.substringAfterLast('/')
        return tail.startsWith("imagen-") || tail.startsWith("imagen3") || tail.startsWith("imagen4")
    }

    private fun isOpenAiDedicatedImageModel(lowerModel: String): Boolean {
        val tail = lowerModel.substringAfterLast('/')
        return isGptImageModel(tail) ||
            tail.startsWith("dall-e-") ||
            tail.startsWith("grok-2-image") ||
            tail.startsWith("grok-imagine") ||
            isImagenModel(tail) ||
            tail.startsWith("flux-") ||
            tail.startsWith("flux.") ||
            tail.startsWith("stable-diffusion") ||
            tail.startsWith("sdxl") ||
            tail.startsWith("sd3")
    }

    private fun isKnownOpenRouterImageModel(lowerModel: String): Boolean =
        isGeminiNativeImageModel(lowerModel) ||
            isOpenAiDedicatedImageModel(lowerModel) ||
            lowerModel.contains("gpt-5-image") ||
            lowerModel.contains("seedream") ||
            lowerModel.contains("riverflow") ||
            lowerModel.contains("ideogram") ||
            lowerModel.contains("recraft")

    private fun isDedicatedImageOnlyName(lowerModel: String): Boolean {
        val tail = lowerModel.substringAfterLast('/')
        return tail.startsWith("flux") ||
            tail.startsWith("imagen") ||
            tail.startsWith("dall-e") ||
            tail.startsWith("seedream") ||
            tail.startsWith("riverflow") ||
            tail.startsWith("stable-diffusion") ||
            tail.startsWith("sdxl") ||
            tail.startsWith("sd3") ||
            tail.startsWith("ideogram") ||
            tail.startsWith("recraft") ||
            tail.startsWith("grok-2-image") ||
            tail.startsWith("grok-imagine")
    }
}
