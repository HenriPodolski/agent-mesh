package com.webjected.agentmesh.data.remote.llm

import com.webjected.agentmesh.data.images.GeneratedImagePayload
import com.webjected.agentmesh.data.images.ImageAspectRatio
import com.webjected.agentmesh.data.images.ImageGenerationPolicy
import com.webjected.agentmesh.data.network.LlmHttpClientFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Base64

/**
 * Dedicated client for non-OpenRouter image generation endpoints and secure remote URL materialization:
 * - OpenAI & OpenAI-compatible `/images/generations` and multipart `/images/edits`
 * - Google Gemini AI Studio native `:generateContent` (`responseModalities: ["TEXT", "IMAGE"]`)
 * - Google Gemini Imagen `:predict`
 * - Single-fetch materialization of provider-returned temporary image URLs through
 *   [LlmHttpClientFactory] / `HttpsEnforcementInterceptor` with strict byte & MIME limits.
 */
class ImageGenerationClient(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {

    fun generateOpenAiImage(
        modelId: String,
        prompt: String,
        sourceImages: List<LlmImageAttachment>,
        aspectRatio: ImageAspectRatio,
        baseUrl: String,
        apiKey: String,
        networkOptions: ProviderNetworkOptions = ProviderNetworkOptions(),
    ): Flow<LlmStreamEvent> = channelFlow {
        val normalizedUrl = OpenAiCompatibleLlmClient.sanitizeOpenAiBaseUrl(baseUrl)
        if (normalizedUrl.isBlank()) {
            send(
                LlmStreamEvent.Error(
                    message = "Provider endpoint URL is not configured yet.",
                    actionType = com.webjected.agentmesh.ui.model.ErrorActionType.OPEN_BYOK_PROVIDERS,
                ),
            )
            return@channelFlow
        }

        val useEdits = sourceImages.isNotEmpty() && ImageGenerationPolicy.supportsOpenAiImageEdits(modelId)
        val url = if (useEdits) "$normalizedUrl/images/edits" else "$normalizedUrl/images/generations"

        val httpRequest = try {
            val reqBuilder = Request.Builder().url(url)
            if (apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }
            if (useEdits) {
                reqBuilder.post(buildOpenAiEditsMultipart(modelId, prompt, sourceImages, aspectRatio))
            } else {
                val payload = buildOpenAiGenerationsBody(modelId, prompt, aspectRatio)
                reqBuilder.post(payload.toRequestBody(JSON_MEDIA_TYPE))
            }
            reqBuilder.build()
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            send(LlmStreamEvent.Error(message = t.message ?: "Failed to prepare image generation request."))
            return@channelFlow
        }

        val effectiveClient = LlmHttpClientFactory.resolveClient(okHttpClient, url, networkOptions)
        val call = effectiveClient.newCall(httpRequest)

        launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    val body = response.body.string()
                    if (!response.isSuccessful) {
                        send(formatHttpError(response.code, extractErrorMessage(json, body)))
                        return@launch
                    }

                    val parsed = parseOpenAiImagesResponse(json, body)
                    if (parsed.isEmpty()) {
                        send(
                            LlmStreamEvent.Error(
                                message = "The model returned no image data. Try refining your prompt.",
                            ),
                        )
                        return@launch
                    }

                    parsed.forEach { img ->
                        send(LlmStreamEvent.ImageGenerated(img))
                    }
                    send(LlmStreamEvent.Completed())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (!call.isCanceled()) {
                    send(
                        LlmStreamEvent.Error(
                            message = "Network error during image generation: ${e.message ?: "Connection interrupted"}",
                            retryable = true,
                        ),
                    )
                }
            } catch (e: Exception) {
                send(LlmStreamEvent.Error(message = e.message ?: "Unexpected image generation error"))
            } finally {
                close()
            }
        }

        awaitClose { call.cancel() }
    }

    fun generateGeminiNativeImage(
        request: LlmRequest,
        aspectRatio: ImageAspectRatio,
        baseUrl: String,
        apiKey: String,
        networkOptions: ProviderNetworkOptions = ProviderNetworkOptions(),
    ): Flow<LlmStreamEvent> = channelFlow {
        val nativeRoot = ImageGenerationPolicy.deriveGeminiNativeApiRoot(baseUrl)
        val cleanModel = request.modelId.trim().removePrefix("models/")
        val url = "$nativeRoot/models/$cleanModel:generateContent"
        val bodyJson = buildGeminiNativeGenerateContentBody(
            request = request,
            aspectRatio = aspectRatio,
        )

        val reqBuilder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
        if (apiKey.isNotBlank()) {
            // Send API key via header rather than query param to avoid leaking secrets in URLs/logs.
            reqBuilder.header("x-goog-api-key", apiKey.trim())
        }

        val effectiveClient = LlmHttpClientFactory.resolveClient(okHttpClient, url, networkOptions)
        val call = effectiveClient.newCall(reqBuilder.build())

        launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    val body = response.body.string()
                    if (!response.isSuccessful) {
                        send(formatHttpError(response.code, extractErrorMessage(json, body)))
                        return@launch
                    }

                    val events = parseGeminiNativeResponse(json, body)
                    events.forEach { send(it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (!call.isCanceled()) {
                    send(
                        LlmStreamEvent.Error(
                            message = "Network error during Gemini image generation: ${e.message ?: "Connection interrupted"}",
                            retryable = true,
                        ),
                    )
                }
            } catch (e: Exception) {
                send(LlmStreamEvent.Error(message = e.message ?: "Unexpected Gemini image error"))
            } finally {
                close()
            }
        }

        awaitClose { call.cancel() }
    }

    fun generateGeminiImagen(
        modelId: String,
        prompt: String,
        aspectRatio: ImageAspectRatio,
        baseUrl: String,
        apiKey: String,
        networkOptions: ProviderNetworkOptions = ProviderNetworkOptions(),
    ): Flow<LlmStreamEvent> = channelFlow {
        val nativeRoot = ImageGenerationPolicy.deriveGeminiNativeApiRoot(baseUrl)
        val cleanModel = modelId.trim().removePrefix("models/")
        val url = "$nativeRoot/models/$cleanModel:predict"
        val bodyJson = buildGeminiImagenBody(prompt = prompt, aspectRatio = aspectRatio)

        val reqBuilder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
        if (apiKey.isNotBlank()) {
            reqBuilder.header("x-goog-api-key", apiKey.trim())
        }

        val effectiveClient = LlmHttpClientFactory.resolveClient(okHttpClient, url, networkOptions)
        val call = effectiveClient.newCall(reqBuilder.build())

        launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    val body = response.body.string()
                    if (!response.isSuccessful) {
                        send(formatHttpError(response.code, extractErrorMessage(json, body)))
                        return@launch
                    }

                    val images = parseGeminiImagenResponse(json, body)
                    if (images.isEmpty()) {
                        send(
                            LlmStreamEvent.Error(
                                message = "Imagen returned no images. The prompt may have been filtered by safety settings.",
                            ),
                        )
                        return@launch
                    }
                    images.forEach { send(LlmStreamEvent.ImageGenerated(it)) }
                    send(LlmStreamEvent.Completed())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (!call.isCanceled()) {
                    send(
                        LlmStreamEvent.Error(
                            message = "Network error during Imagen generation: ${e.message ?: "Connection interrupted"}",
                            retryable = true,
                        ),
                    )
                }
            } catch (e: Exception) {
                send(LlmStreamEvent.Error(message = e.message ?: "Unexpected Imagen error"))
            } finally {
                close()
            }
        }

        awaitClose { call.cancel() }
    }

    /**
     * Resolves a [GeneratedImagePayload] into concrete `(mimeType, bytes)`.
     * Remote temporary URLs are fetched once via [LlmHttpClientFactory] (enforcing HTTPS policy)
     * without attaching provider API keys, and capped at [ImageGenerationPolicy.MAX_IMAGE_BYTES].
     */
    suspend fun materializePayload(
        payload: GeneratedImagePayload,
        networkOptions: ProviderNetworkOptions = ProviderNetworkOptions(),
    ): Result<Pair<String, ByteArray>> = withContext(Dispatchers.IO) {
        runCatching {
            val inlineBytes = payload.bytes
            if (inlineBytes != null) {
                require(inlineBytes.isNotEmpty()) { "Generated image was empty." }
                require(inlineBytes.size <= ImageGenerationPolicy.MAX_IMAGE_BYTES) {
                    "Generated image exceeds maximum allowed size."
                }
                return@runCatching ImageGenerationPolicy.normalizeMimeType(payload.mimeType) to inlineBytes
            }

            val remoteUrl = payload.remoteUrl?.takeIf { it.isNotBlank() }
                ?: error("Generated image contained neither inline data nor a downloadable URL.")

            val client = LlmHttpClientFactory.resolveClient(okHttpClient, remoteUrl, networkOptions)
            val request = Request.Builder()
                .url(remoteUrl)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Could not download generated image (HTTP ${response.code}).")
                }
                val contentType = response.header("Content-Type")
                val mime = if (ImageGenerationPolicy.isSupportedImageMime(contentType)) {
                    ImageGenerationPolicy.normalizeMimeType(contentType)
                } else {
                    ImageGenerationPolicy.normalizeMimeType(payload.mimeType)
                }
                val contentLength = response.body.contentLength()
                if (contentLength > ImageGenerationPolicy.MAX_IMAGE_BYTES) {
                    error("Downloaded image exceeds maximum allowed size.")
                }

                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                response.body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > ImageGenerationPolicy.MAX_IMAGE_BYTES) {
                            error("Downloaded image exceeds maximum allowed size.")
                        }
                        out.write(buf, 0, read)
                    }
                }
                val bytes = out.toByteArray()
                require(bytes.isNotEmpty()) { "Downloaded image was empty." }
                mime to bytes
            }
        }
    }

    private fun buildOpenAiEditsMultipart(
        modelId: String,
        prompt: String,
        sourceImages: List<LlmImageAttachment>,
        aspectRatio: ImageAspectRatio,
    ): MultipartBody {
        val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", modelId)
            .addFormDataPart("prompt", prompt)

        ImageGenerationPolicy.openAiImageSize(modelId, aspectRatio)?.let { size ->
            builder.addFormDataPart("size", size)
        }
        if (ImageGenerationPolicy.shouldRequestOpenAiB64Json(modelId)) {
            builder.addFormDataPart("response_format", "b64_json")
        }

        val isGptImage = ImageGenerationPolicy.isGptImageModel(modelId.lowercase())
        val imagesToUpload = if (isGptImage) sourceImages.take(4) else sourceImages.take(1)
        imagesToUpload.forEachIndexed { idx, img ->
            val decoded = Base64.getDecoder().decode(img.base64Data.replace(Regex("\\s+"), ""))
            val mime = ImageGenerationPolicy.normalizeMimeType(img.mimeType)
            val ext = ImageGenerationPolicy.extensionForMimeType(mime)
            val fieldName = if (isGptImage && imagesToUpload.size > 1) "image[]" else "image"
            builder.addFormDataPart(
                fieldName,
                "source_$idx.$ext",
                decoded.toRequestBody(mime.toMediaType()),
            )
        }
        return builder.build()
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun buildOpenAiGenerationsBody(
            modelId: String,
            prompt: String,
            aspectRatio: ImageAspectRatio,
        ): String = buildJsonObject {
            put("model", modelId)
            put("prompt", prompt)
            put("n", 1)
            ImageGenerationPolicy.openAiImageSize(modelId, aspectRatio)?.let { size ->
                put("size", size)
            }
            if (ImageGenerationPolicy.shouldRequestOpenAiB64Json(modelId)) {
                put("response_format", "b64_json")
            }
        }.toString()

        fun parseOpenAiImagesResponse(json: Json, body: String): List<GeneratedImagePayload> {
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return emptyList()
            val dataArray = root["data"] as? JsonArray ?: return emptyList()
            return dataArray.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val revisedPrompt = (obj["revised_prompt"] as? JsonPrimitive)?.contentOrNull
                val b64 = (obj["b64_json"] as? JsonPrimitive)?.contentOrNull
                if (!b64.isNullOrBlank()) {
                    val bytes = runCatching { Base64.getDecoder().decode(b64.replace(Regex("\\s+"), "")) }.getOrNull()
                    if (bytes != null && bytes.isNotEmpty() && bytes.size <= ImageGenerationPolicy.MAX_IMAGE_BYTES) {
                        val outputFormat = (root["output_format"] as? JsonPrimitive)?.contentOrNull
                        val mime = when (outputFormat?.lowercase()) {
                            "jpeg", "jpg" -> "image/jpeg"
                            "webp" -> "image/webp"
                            else -> "image/png"
                        }
                        return@mapNotNull GeneratedImagePayload(
                            mimeType = mime,
                            bytes = bytes,
                            revisedPrompt = revisedPrompt,
                        )
                    }
                }
                val url = (obj["url"] as? JsonPrimitive)?.contentOrNull
                if (!url.isNullOrBlank()) {
                    return@mapNotNull GeneratedImagePayload(
                        mimeType = "image/png",
                        remoteUrl = url,
                        revisedPrompt = revisedPrompt,
                    )
                }
                null
            }
        }

        fun buildGeminiNativeGenerateContentBody(
            request: LlmRequest,
            aspectRatio: ImageAspectRatio,
        ): String = buildJsonObject {
            if (request.systemPrompt.isNotBlank()) {
                put(
                    "systemInstruction",
                    buildJsonObject {
                        put(
                            "parts",
                            buildJsonArray {
                                add(buildJsonObject { put("text", request.systemPrompt) })
                            },
                        )
                    },
                )
            }

            put(
                "contents",
                buildJsonArray {
                    request.messages
                        .filter { it.role == "user" || it.role == "assistant" }
                        .forEach { msg ->
                            val geminiRole = if (msg.role == "assistant") "model" else "user"
                            val parts = buildJsonArray {
                                if (msg.content.isNotBlank()) {
                                    add(buildJsonObject { put("text", msg.content) })
                                }
                                msg.images.forEach { img ->
                                    add(
                                        buildJsonObject {
                                            put(
                                                "inlineData",
                                                buildJsonObject {
                                                    put("mimeType", ImageGenerationPolicy.normalizeMimeType(img.mimeType))
                                                    put("data", img.base64Data)
                                                },
                                            )
                                        },
                                    )
                                }
                            }
                            if (parts.isNotEmpty()) {
                                add(
                                    buildJsonObject {
                                        put("role", geminiRole)
                                        put("parts", parts)
                                    },
                                )
                            }
                        }
                },
            )

            put(
                "generationConfig",
                buildJsonObject {
                    put(
                        "responseModalities",
                        buildJsonArray {
                            add(JsonPrimitive("TEXT"))
                            add(JsonPrimitive("IMAGE"))
                        },
                    )
                    aspectRatio.apiValue?.let { ratio ->
                        put(
                            "imageConfig",
                            buildJsonObject {
                                put("aspectRatio", ratio)
                            },
                        )
                    }
                },
            )
        }.toString()

        fun parseGeminiNativeResponse(json: Json, body: String): List<LlmStreamEvent> {
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return listOf(LlmStreamEvent.Error("Invalid response from Gemini API."))

            root["error"]?.let { errElem ->
                val msg = (errElem as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: "Gemini API error"
                return listOf(LlmStreamEvent.Error(msg))
            }

            val events = mutableListOf<LlmStreamEvent>()

            (root["usageMetadata"] as? JsonObject)?.let { usage ->
                val promptTokens = usage["promptTokenCount"]?.jsonPrimitive?.intOrNull
                val outputTokens = usage["candidatesTokenCount"]?.jsonPrimitive?.intOrNull
                if (promptTokens != null && outputTokens != null) {
                    events += LlmStreamEvent.Usage(inputTokens = promptTokens, outputTokens = outputTokens)
                }
            }

            val candidates = root["candidates"] as? JsonArray
            val firstCandidate = candidates?.firstOrNull() as? JsonObject
            if (firstCandidate == null) {
                val blockReason = (root["promptFeedback"] as? JsonObject)
                    ?.get("blockReason")?.jsonPrimitive?.contentOrNull
                val msg = if (!blockReason.isNullOrBlank()) {
                    "Request was blocked by Gemini safety policy ($blockReason)."
                } else {
                    "Gemini returned no output. Try adjusting your prompt."
                }
                return listOf(LlmStreamEvent.Error(msg))
            }

            val parts = (firstCandidate["content"] as? JsonObject)?.get("parts") as? JsonArray
            var producedAny = false
            parts?.forEach { partElem ->
                val part = partElem as? JsonObject ?: return@forEach
                val text = (part["text"] as? JsonPrimitive)?.contentOrNull
                if (!text.isNullOrEmpty()) {
                    val isThought = (part["thought"] as? JsonPrimitive)?.contentOrNull?.toBoolean() == true
                    if (isThought) {
                        events += LlmStreamEvent.ThinkingDelta(text)
                    } else {
                        events += LlmStreamEvent.ContentDelta(text)
                        producedAny = true
                    }
                }
                val inlineData = (part["inlineData"] as? JsonObject)
                    ?: (part["inline_data"] as? JsonObject)
                if (inlineData != null) {
                    val mime = (inlineData["mimeType"] as? JsonPrimitive)?.contentOrNull
                        ?: (inlineData["mime_type"] as? JsonPrimitive)?.contentOrNull
                        ?: "image/png"
                    val data = (inlineData["data"] as? JsonPrimitive)?.contentOrNull
                    if (!data.isNullOrBlank()) {
                        val bytes = runCatching { Base64.getDecoder().decode(data.replace(Regex("\\s+"), "")) }.getOrNull()
                        if (bytes != null && bytes.isNotEmpty() && bytes.size <= ImageGenerationPolicy.MAX_IMAGE_BYTES) {
                            events += LlmStreamEvent.ImageGenerated(
                                GeneratedImagePayload(
                                    mimeType = ImageGenerationPolicy.normalizeMimeType(mime),
                                    bytes = bytes,
                                ),
                            )
                            producedAny = true
                        }
                    }
                }
            }

            val finishReason = (firstCandidate["finishReason"] as? JsonPrimitive)?.contentOrNull
            if (!producedAny) {
                val msg = if (!finishReason.isNullOrBlank() && finishReason != "STOP") {
                    "Gemini could not generate an image ($finishReason)."
                } else {
                    "Gemini returned an empty response. Try adjusting your prompt."
                }
                return listOf(LlmStreamEvent.Error(msg))
            }

            events += LlmStreamEvent.Completed(stopReason = finishReason)
            return events
        }

        fun buildGeminiImagenBody(
            prompt: String,
            aspectRatio: ImageAspectRatio,
        ): String = buildJsonObject {
            put(
                "instances",
                buildJsonArray {
                    add(buildJsonObject { put("prompt", prompt) })
                },
            )
            put(
                "parameters",
                buildJsonObject {
                    put("sampleCount", 1)
                    aspectRatio.apiValue?.let { ratio ->
                        put("aspectRatio", ratio)
                    }
                },
            )
        }.toString()

        fun parseGeminiImagenResponse(json: Json, body: String): List<GeneratedImagePayload> {
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return emptyList()
            val predictions = root["predictions"] as? JsonArray ?: return emptyList()
            return predictions.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val b64 = (obj["bytesBase64Encoded"] as? JsonPrimitive)?.contentOrNull
                    ?: return@mapNotNull null
                val mime = (obj["mimeType"] as? JsonPrimitive)?.contentOrNull ?: "image/png"
                val bytes = runCatching { Base64.getDecoder().decode(b64.replace(Regex("\\s+"), "")) }.getOrNull()
                    ?: return@mapNotNull null
                if (bytes.isEmpty() || bytes.size > ImageGenerationPolicy.MAX_IMAGE_BYTES) {
                    return@mapNotNull null
                }
                GeneratedImagePayload(
                    mimeType = ImageGenerationPolicy.normalizeMimeType(mime),
                    bytes = bytes,
                )
            }
        }

        fun extractErrorMessage(json: Json, raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val root = json.parseToJsonElement(raw).jsonObject
                (root["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: (root["message"] as? JsonPrimitive)?.contentOrNull
            }.getOrNull() ?: raw
        }
    }
}
