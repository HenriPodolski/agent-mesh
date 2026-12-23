package com.webjected.agentmesh

import com.webjected.agentmesh.data.images.DiscoveredImageModel
import com.webjected.agentmesh.data.images.ImageAspectRatio
import com.webjected.agentmesh.data.images.ImageGenerationOptions
import com.webjected.agentmesh.data.images.ImageGenerationPolicy
import com.webjected.agentmesh.data.images.ImageOutputCapability
import com.webjected.agentmesh.data.local.db.AgentMeshDatabase
import com.webjected.agentmesh.data.remote.llm.ImageGenerationClient
import com.webjected.agentmesh.data.remote.llm.LlmImageAttachment
import com.webjected.agentmesh.data.remote.llm.LlmMessage
import com.webjected.agentmesh.data.remote.llm.LlmRequest
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import com.webjected.agentmesh.data.remote.llm.OpenAiSseParser
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ImageGenerationTest {

    @Before
    fun installTexts() = TestTexts.installEnglish()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val tinyPngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private val tinyPngB64 = Base64.getEncoder().encodeToString(tinyPngBytes)

    @Test
    fun policy_textOnlyModelsResolveToNoneAcrossAllProviders() {
        val cases = listOf(
            Triple("openai", "OPENAI_COMPATIBLE", "https://api.openai.com/v1") to "gpt-4o",
            Triple("openai", "OPENAI_COMPATIBLE", "https://api.openai.com/v1") to "o3-mini",
            Triple("openrouter", "OPENAI_COMPATIBLE", "https://openrouter.ai/api/v1") to "anthropic/claude-sonnet-4",
            Triple("openrouter", "OPENAI_COMPATIBLE", "https://openrouter.ai/api/v1") to "deepseek/deepseek-r1",
            Triple("gemini", "OPENAI_COMPATIBLE", "https://generativelanguage.googleapis.com/v1beta/openai") to "gemini-2.5-flash",
            Triple("anthropic", "ANTHROPIC", "https://api.anthropic.com/v1") to "claude-sonnet-4-20250514",
            Triple("local", "LOCAL", "") to "gemma-3-1b",
        )
        cases.forEach { (provider, model) ->
            val resolved = ImageGenerationPolicy.resolveCapability(
                providerId = provider.first,
                providerType = provider.second,
                baseUrl = provider.third,
                rawModelId = model,
            )
            assertEquals("Expected NONE for $model", ImageOutputCapability.NONE, resolved.capability)
            assertFalse(resolved.isImageCapable)
            assertNull(ImageGenerationPolicy.openRouterModalities(resolved, ImageGenerationOptions()))
        }
    }

    @Test
    fun policy_openRouterUsesDiscoveredOutputModalitiesAndDistinguishesHybridVsImageOnly() {
        val discovered = listOf(
            DiscoveredImageModel(modelId = "google/gemini-2.5-flash-image-preview", supportsTextOutput = true),
            DiscoveredImageModel(modelId = "black-forest-labs/flux.2-pro", supportsTextOutput = false),
        )

        val hybrid = ImageGenerationPolicy.resolveCapability(
            providerId = "openrouter",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://openrouter.ai/api/v1",
            rawModelId = "google/gemini-2.5-flash-image-preview",
            discoveredImageModels = discovered,
        )
        assertEquals(ImageOutputCapability.OPENROUTER_CHAT_MODALITIES, hybrid.capability)
        assertTrue(hybrid.canToggleImageOutput)
        assertEquals(
            listOf("image", "text"),
            ImageGenerationPolicy.openRouterModalities(hybrid, ImageGenerationOptions(enabled = true)),
        )
        assertNull(
            ImageGenerationPolicy.openRouterModalities(hybrid, ImageGenerationOptions(enabled = false)),
        )

        val imageOnly = ImageGenerationPolicy.resolveCapability(
            providerId = "openrouter",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://openrouter.ai/api/v1",
            rawModelId = "black-forest-labs/flux.2-pro",
            discoveredImageModels = discovered,
        )
        assertEquals(ImageOutputCapability.OPENROUTER_CHAT_MODALITIES, imageOnly.capability)
        assertFalse(imageOnly.canToggleImageOutput)
        assertEquals(
            listOf("image"),
            ImageGenerationPolicy.openRouterModalities(imageOnly, ImageGenerationOptions(enabled = false)),
        )
    }

    @Test
    fun policy_geminiAndOpenAiCapabilitiesAndParameters() {
        val geminiImage = ImageGenerationPolicy.resolveCapability(
            providerId = "gemini",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            rawModelId = "gemini-2.5-flash-image",
        )
        assertEquals(ImageOutputCapability.GEMINI_NATIVE_IMAGE, geminiImage.capability)
        assertTrue(geminiImage.canToggleImageOutput)
        assertTrue(geminiImage.supportsImageEditing)

        val imagen = ImageGenerationPolicy.resolveCapability(
            providerId = "gemini",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            rawModelId = "imagen-4.0-generate-001",
        )
        assertEquals(ImageOutputCapability.GEMINI_IMAGEN, imagen.capability)
        assertFalse(imagen.canToggleImageOutput)

        val gptImage = ImageGenerationPolicy.resolveCapability(
            providerId = "openai",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://api.openai.com/v1",
            rawModelId = "gpt-image-1",
        )
        assertEquals(ImageOutputCapability.OPENAI_IMAGES_API, gptImage.capability)
        assertTrue(gptImage.supportsImageEditing)
        assertFalse(ImageGenerationPolicy.shouldRequestOpenAiB64Json("gpt-image-1"))
        assertEquals("auto", ImageGenerationPolicy.openAiImageSize("gpt-image-1", ImageAspectRatio.AUTO))
        assertEquals("1536x1024", ImageGenerationPolicy.openAiImageSize("gpt-image-1", ImageAspectRatio.LANDSCAPE_16_9))
        assertEquals("1024x1536", ImageGenerationPolicy.openAiImageSize("gpt-image-1", ImageAspectRatio.PORTRAIT_9_16))

        val dalle3 = ImageGenerationPolicy.resolveCapability(
            providerId = "openai",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://api.openai.com/v1",
            rawModelId = "dall-e-3",
        )
        assertEquals(ImageOutputCapability.OPENAI_IMAGES_API, dalle3.capability)
        assertFalse(dalle3.supportsImageEditing)
        assertTrue(ImageGenerationPolicy.shouldRequestOpenAiB64Json("dall-e-3"))
        assertEquals("1792x1024", ImageGenerationPolicy.openAiImageSize("dall-e-3", ImageAspectRatio.LANDSCAPE_16_9))

        assertNull(ImageGenerationPolicy.openAiImageSize("grok-2-image", ImageAspectRatio.SQUARE_1_1))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta",
            ImageGenerationPolicy.deriveGeminiNativeApiRoot("https://generativelanguage.googleapis.com/v1beta/openai"),
        )
    }

    @Test
    fun policy_extractsInlineDataUriImagesAndIgnoresRemoteMarkdownUrls() {
        val markdown = """
            Here is your fox:

            ![Watercolor fox](data:image/png;base64,$tinyPngB64)

            And a remote link that should not be auto-fetched: ![remote](https://example.com/pixel.png)
        """.trimIndent()

        val result = ImageGenerationPolicy.extractInlineDataUriImages(markdown)
        assertEquals(1, result.images.size)
        assertEquals("image/png", result.images.first().mimeType)
        assertArrayEquals(tinyPngBytes, result.images.first().bytes)
        assertFalse(result.cleanedText.contains("data:image/png"))
        assertTrue(result.cleanedText.contains("https://example.com/pixel.png"))

        // Reject unsupported SVG data URIs
        assertNull(ImageGenerationPolicy.decodeDataImageUri("data:image/svg+xml;base64,$tinyPngB64"))
    }

    @Test
    fun openAiSseParser_parsesDeltaImagesMultimodalContentAndMessageImages() {
        val parser = OpenAiSseParser(json)

        val openRouterChunk = """
            {
              "choices": [{
                "delta": {
                  "content": "Here you go!",
                  "images": [{
                    "type": "image_url",
                    "image_url": { "url": "data:image/png;base64,$tinyPngB64" }
                  }]
                }
              }]
            }
        """.trimIndent()
        val events = parser.parseData(openRouterChunk)
        assertEquals(2, events.size)
        assertEquals(LlmStreamEvent.ContentDelta("Here you go!"), events[0])
        val imgEvent = events[1] as LlmStreamEvent.ImageGenerated
        assertEquals("image/png", imgEvent.payload.mimeType)
        assertArrayEquals(tinyPngBytes, imgEvent.payload.bytes)

        val contentArrayChunk = """
            {
              "choices": [{
                "delta": {
                  "content": [
                    {"type": "text", "text": "Part text"},
                    {"type": "image_url", "image_url": {"url": "https://cdn.example.com/out.png"}}
                  ]
                }
              }]
            }
        """.trimIndent()
        val arrayEvents = parser.parseData(contentArrayChunk)
        assertEquals(2, arrayEvents.size)
        assertEquals(LlmStreamEvent.ContentDelta("Part text"), arrayEvents[0])
        val remoteImg = arrayEvents[1] as LlmStreamEvent.ImageGenerated
        assertEquals("https://cdn.example.com/out.png", remoteImg.payload.remoteUrl)
    }

    @Test
    fun openAiModelDiscovery_extractsImageOutputModalitiesAccurately() {
        val payload = """
            {
              "data": [
                {"id": "anthropic/claude-sonnet-4", "architecture": {"output_modalities": ["text"]}},
                {"id": "google/gemini-2.5-flash-image-preview", "architecture": {"output_modalities": ["text", "image"]}},
                {"id": "black-forest-labs/flux.2-pro", "architecture": {"output_modalities": ["image"]}}
              ]
            }
        """.trimIndent()

        val discovered = OpenAiCompatibleLlmClient.extractImageCapableModels(json, payload)
        assertEquals(2, discovered.size)
        assertEquals("google/gemini-2.5-flash-image-preview", discovered[0].modelId)
        assertTrue(discovered[0].supportsTextOutput)
        assertEquals("black-forest-labs/flux.2-pro", discovered[1].modelId)
        assertFalse(discovered[1].supportsTextOutput)
    }

    @Test
    fun imageGenerationClient_buildsAndParsesOpenAiAndGeminiPayloads() {
        // OpenAI gpt-image-1 omits response_format, includes auto size
        val gptBody = json.parseToJsonElement(
            ImageGenerationClient.buildOpenAiGenerationsBody("gpt-image-1", "A cabin in snow", ImageAspectRatio.AUTO),
        ).jsonObject
        assertEquals("gpt-image-1", gptBody["model"]?.jsonPrimitive?.content)
        assertEquals("auto", gptBody["size"]?.jsonPrimitive?.content)
        assertNull(gptBody["response_format"])

        // OpenAI dall-e-3 requests b64_json and maps 16:9 -> 1792x1024
        val dalleBody = json.parseToJsonElement(
            ImageGenerationClient.buildOpenAiGenerationsBody("dall-e-3", "A cabin in snow", ImageAspectRatio.LANDSCAPE_16_9),
        ).jsonObject
        assertEquals("b64_json", dalleBody["response_format"]?.jsonPrimitive?.content)
        assertEquals("1792x1024", dalleBody["size"]?.jsonPrimitive?.content)

        // Parse OpenAI Images response
        val openAiResp = """
            {
              "output_format": "webp",
              "data": [
                {"b64_json": "$tinyPngB64", "revised_prompt": "A cozy alpine cabin in fresh snow"}
              ]
            }
        """.trimIndent()
        val openAiImages = ImageGenerationClient.parseOpenAiImagesResponse(json, openAiResp)
        assertEquals(1, openAiImages.size)
        assertEquals("image/webp", openAiImages.first().mimeType)
        assertEquals("A cozy alpine cabin in fresh snow", openAiImages.first().revisedPrompt)
        assertArrayEquals(tinyPngBytes, openAiImages.first().bytes)

        // Gemini native generateContent request + response
        val geminiReq = LlmRequest(
            modelId = "gemini-2.5-flash-image",
            systemPrompt = "Be creative",
            messages = listOf(
                LlmMessage(
                    role = "user",
                    content = "Make it sunset",
                    images = listOf(LlmImageAttachment("image/png", tinyPngB64)),
                ),
            ),
        )
        val geminiBody = json.parseToJsonElement(
            ImageGenerationClient.buildGeminiNativeGenerateContentBody(geminiReq, ImageAspectRatio.LANDSCAPE_16_9),
        ).jsonObject
        val genConfig = geminiBody["generationConfig"]!!.jsonObject
        assertEquals(2, genConfig["responseModalities"]!!.jsonArray.size)
        assertEquals("16:9", genConfig["imageConfig"]!!.jsonObject["aspectRatio"]?.jsonPrimitive?.content)

        val geminiResp = """
            {
              "usageMetadata": {"promptTokenCount": 42, "candidatesTokenCount": 128},
              "candidates": [{
                "finishReason": "STOP",
                "content": {
                  "parts": [
                    {"text": "Updated to a warm sunset."},
                    {"inlineData": {"mimeType": "image/jpeg", "data": "$tinyPngB64"}}
                  ]
                }
              }]
            }
        """.trimIndent()
        val geminiEvents = ImageGenerationClient.parseGeminiNativeResponse(json, geminiResp)
        assertTrue(geminiEvents.any { it == LlmStreamEvent.Usage(42, 128) })
        assertTrue(geminiEvents.any { it == LlmStreamEvent.ContentDelta("Updated to a warm sunset.") })
        val gemImg = geminiEvents.filterIsInstance<LlmStreamEvent.ImageGenerated>().firstOrNull()
        assertNotNull(gemImg)
        assertEquals("image/jpeg", gemImg?.payload?.mimeType)
        assertArrayEquals(tinyPngBytes, gemImg?.payload?.bytes)
        assertTrue(geminiEvents.last() is LlmStreamEvent.Completed)

        // Gemini safety block surfaces clear error
        val blockedResp = """{"promptFeedback":{"blockReason":"SAFETY"}}"""
        val blockedEvents = ImageGenerationClient.parseGeminiNativeResponse(json, blockedResp)
        assertEquals(1, blockedEvents.size)
        assertTrue((blockedEvents.first() as LlmStreamEvent.Error).message.contains("SAFETY"))

        // Gemini Imagen predict request + response
        val imagenBody = json.parseToJsonElement(
            ImageGenerationClient.buildGeminiImagenBody("Neon skyline", ImageAspectRatio.PORTRAIT_9_16),
        ).jsonObject
        assertEquals("9:16", imagenBody["parameters"]!!.jsonObject["aspectRatio"]?.jsonPrimitive?.content)

        val imagenResp = """{"predictions":[{"bytesBase64Encoded":"$tinyPngB64","mimeType":"image/png"}]}"""
        val imagenParsed = ImageGenerationClient.parseGeminiImagenResponse(json, imagenResp)
        assertEquals(1, imagenParsed.size)
        assertArrayEquals(tinyPngBytes, imagenParsed.first().bytes)
    }

    @Test
    fun utilities_formatByteSizeAndMigration5To6() {
        assertEquals("0 KB", ImageGenerationPolicy.formatByteSize(0L))
        assertEquals("1 KB", ImageGenerationPolicy.formatByteSize(512L))
        assertEquals("250 KB", ImageGenerationPolicy.formatByteSize(250 * 1024L))
        assertEquals("2.5 MB", ImageGenerationPolicy.formatByteSize((2.5 * 1024 * 1024).toLong()))

        assertEquals(5, AgentMeshDatabase.MIGRATION_5_6.startVersion)
        assertEquals(6, AgentMeshDatabase.MIGRATION_5_6.endVersion)
    }

    @Test
    fun formatHttpError_429PreservesProviderQuotaDetailWhenPresent() {
        val withDetail = com.webjected.agentmesh.data.remote.llm.formatHttpError(
            429,
            "You exceeded your current quota, limit: 0 for free tier.",
        )
        assertEquals(429, withDetail.httpCode)
        assertTrue(withDetail.retryable)
        assertTrue(withDetail.message.contains("limit: 0"))

        val withoutDetail = com.webjected.agentmesh.data.remote.llm.formatHttpError(429, null)
        assertTrue(withoutDetail.message.contains("Wait a moment and try again"))
    }
}
