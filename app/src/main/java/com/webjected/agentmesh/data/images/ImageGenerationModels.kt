package com.webjected.agentmesh.data.images

import kotlinx.serialization.Serializable

/**
 * Typed capability describing how a model produces image output.
 * Standard text/chat models always resolve to [NONE] so existing requests remain untouched.
 */
enum class ImageOutputCapability {
    NONE,
    OPENROUTER_CHAT_MODALITIES,
    GEMINI_NATIVE_IMAGE,
    GEMINI_IMAGEN,
    OPENAI_IMAGES_API,
    ;

    val isImageCapable: Boolean
        get() = this != NONE

    /**
     * Hybrid models can produce text + images in the same conversational turn and allow the user
     * to toggle image generation off when they only want a text reply.
     */
    val isHybridTextAndImage: Boolean
        get() = this == OPENROUTER_CHAT_MODALITIES || this == GEMINI_NATIVE_IMAGE
}

/**
 * Aspect ratio presets supported across OpenRouter, Gemini native/Imagen, and OpenAI image APIs.
 */
enum class ImageAspectRatio(
    val apiValue: String?,
    val label: String,
) {
    AUTO(apiValue = null, label = "Auto"),
    SQUARE_1_1(apiValue = "1:1", label = "1:1"),
    LANDSCAPE_16_9(apiValue = "16:9", label = "16:9"),
    PORTRAIT_9_16(apiValue = "9:16", label = "9:16"),
    LANDSCAPE_4_3(apiValue = "4:3", label = "4:3"),
    PORTRAIT_3_4(apiValue = "3:4", label = "3:4"),
}

/**
 * Per-turn image generation preferences passed from the composer when an image-capable model is active.
 */
data class ImageGenerationOptions(
    val enabled: Boolean = true,
    val aspectRatio: ImageAspectRatio = ImageAspectRatio.AUTO,
)

/**
 * Capability metadata captured from provider model discovery (e.g., OpenRouter `/models`
 * `architecture.output_modalities`) and persisted on `provider_configs`.
 */
@Serializable
data class DiscoveredImageModel(
    val modelId: String,
    val supportsTextOutput: Boolean = true,
)

/**
 * Resolved routing plan for a single model + provider combination.
 */
data class ResolvedImageCapability(
    val capability: ImageOutputCapability,
    val supportsTextOutput: Boolean = true,
    val supportsImageEditing: Boolean = false,
) {
    val isImageCapable: Boolean
        get() = capability.isImageCapable

    val canToggleImageOutput: Boolean
        get() = capability.isHybridTextAndImage && supportsTextOutput

    companion object {
        val NONE = ResolvedImageCapability(
            capability = ImageOutputCapability.NONE,
            supportsTextOutput = true,
            supportsImageEditing = false,
        )
    }
}

/**
 * Lightweight metadata persisted in Room (`messages.generatedImagesJson`) and held in UI/stream state.
 * Raw image bytes are NEVER persisted in SQLite — they live either in app-private storage
 * (`relativePath`) or strictly in memory for Incognito sessions (`isInMemory = true`).
 */
@Serializable
data class PersistedGeneratedImage(
    val id: String,
    val relativePath: String = "",
    val mimeType: String = "image/png",
    val width: Int = 0,
    val height: Int = 0,
    val revisedPrompt: String? = null,
    val isInMemory: Boolean = false,
    val createdAt: Long = 0L,
)

/**
 * Raw image payload emitted by a provider before materialization into [GeneratedImageStore].
 */
data class GeneratedImagePayload(
    val mimeType: String,
    val bytes: ByteArray? = null,
    val remoteUrl: String? = null,
    val revisedPrompt: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GeneratedImagePayload) return false
        return mimeType == other.mimeType &&
            bytes.contentEquals(other.bytes) &&
            remoteUrl == other.remoteUrl &&
            revisedPrompt == other.revisedPrompt
    }

    override fun hashCode(): Int {
        var result = mimeType.hashCode()
        result = 31 * result + (bytes?.contentHashCode() ?: 0)
        result = 31 * result + (remoteUrl?.hashCode() ?: 0)
        result = 31 * result + (revisedPrompt?.hashCode() ?: 0)
        return result
    }
}

/**
 * Summary of stored generated images on disk (used to inform backup size/count choices).
 */
data class GeneratedImagesStorageSummary(
    val imageCount: Int = 0,
    val totalBytes: Long = 0L,
) {
    val hasImages: Boolean
        get() = imageCount > 0
}
