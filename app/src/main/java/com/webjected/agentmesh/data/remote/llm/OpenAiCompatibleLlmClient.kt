package com.webjected.agentmesh.data.remote.llm

import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.images.DiscoveredImageModel
import com.webjected.agentmesh.data.images.GeneratedImagePayload
import com.webjected.agentmesh.data.images.ImageGenerationPolicy
import com.webjected.agentmesh.data.text.AppText
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Pure, stateful SSE chunk parser for OpenAI-compatible Chat Completions streams
 * (OpenAI, OpenRouter, Ollama, vLLM, DeepSeek, Gemini OpenAI-compat).
 */
class OpenAiSseParser(
    private val json: Json,
) {
    private data class PendingToolCall(
        var id: String = "",
        var name: String = "",
        val args: StringBuilder = StringBuilder(),
    )

    private val pendingToolCalls = linkedMapOf<Int, PendingToolCall>()

    fun parseData(data: String): List<LlmStreamEvent> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed == "[DONE]") {
            val events = flushPendingToolCalls().toMutableList()
            events.add(LlmStreamEvent.Completed())
            return events
        }

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            ?: return emptyList()

        // Inline streaming error object
        (root["error"] as? JsonObject)?.let { err ->
            val msg = err["message"]?.jsonPrimitive?.contentOrNull ?: AppText.get(R.string.error_unexpected)
            return listOf(LlmStreamEvent.Error(message = msg))
        }

        val events = mutableListOf<LlmStreamEvent>()

        // Usage chunk (OpenAI stream_options.include_usage)
        (root["usage"] as? JsonObject)?.let { usage ->
            val prompt = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull
            val completion = usage["completion_tokens"]?.jsonPrimitive?.intOrNull
            if (prompt != null && completion != null) {
                events.add(LlmStreamEvent.Usage(inputTokens = prompt, outputTokens = completion))
            }
        }

        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return events
        val delta = (choice["delta"] as? JsonObject)

        if (delta != null) {
            // Reasoning tokens (DeepSeek R1 / OpenRouter reasoning)
            val reasoning = delta["reasoning_content"]?.jsonPrimitive?.contentOrNull
                ?: delta["reasoning"]?.jsonPrimitive?.contentOrNull
            if (!reasoning.isNullOrEmpty()) {
                events.add(LlmStreamEvent.ThinkingDelta(reasoning))
            }

            // Standard content tokens (string or multimodal content-part array)
            when (val contentElem = delta["content"]) {
                is JsonPrimitive -> {
                    val content = contentElem.contentOrNull
                    if (!content.isNullOrEmpty()) {
                        events.add(LlmStreamEvent.ContentDelta(content))
                    }
                }
                is JsonArray -> {
                    contentElem.forEach { part ->
                        val partObj = part as? JsonObject ?: return@forEach
                        when (partObj["type"]?.jsonPrimitive?.contentOrNull) {
                            "text", "output_text" -> {
                                val text = partObj["text"]?.jsonPrimitive?.contentOrNull
                                if (!text.isNullOrEmpty()) {
                                    events.add(LlmStreamEvent.ContentDelta(text))
                                }
                            }
                            "image_url", "image" -> {
                                extractImagePayloadFromJson(partObj)?.let {
                                    events.add(LlmStreamEvent.ImageGenerated(it))
                                }
                            }
                        }
                    }
                }
                else -> Unit
            }

            // OpenRouter / OpenAI-compatible streaming image deltas (`delta.images[]`)
            (delta["images"] as? JsonArray)?.forEach { elem ->
                val imgObj = elem as? JsonObject ?: return@forEach
                extractImagePayloadFromJson(imgObj)?.let {
                    events.add(LlmStreamEvent.ImageGenerated(it))
                }
            }

            // Incremental tool_calls deltas
            val toolCalls = delta["tool_calls"] as? JsonArray
            toolCalls?.forEach { elem ->
                val tcObj = elem as? JsonObject ?: return@forEach
                val idx = tcObj["index"]?.jsonPrimitive?.intOrNull ?: 0
                val entry = pendingToolCalls.getOrPut(idx) { PendingToolCall() }
                tcObj["id"]?.jsonPrimitive?.contentOrNull?.let { if (it.isNotEmpty()) entry.id = it }
                val fn = (tcObj["function"] as? JsonObject)
                fn?.get("name")?.jsonPrimitive?.contentOrNull?.let { if (it.isNotEmpty()) entry.name = it }
                fn?.get("arguments")?.jsonPrimitive?.contentOrNull?.let { entry.args.append(it) }
            }
        }

        // Some endpoints attach generated images on the final `message.images` array
        val messageObj = choice["message"] as? JsonObject
        (messageObj?.get("images") as? JsonArray)?.forEach { elem ->
            val imgObj = elem as? JsonObject ?: return@forEach
            extractImagePayloadFromJson(imgObj)?.let {
                events.add(LlmStreamEvent.ImageGenerated(it))
            }
        }

        val finishReason = choice["finish_reason"]?.jsonPrimitive?.contentOrNull
        if (!finishReason.isNullOrBlank()) {
            if (finishReason == "tool_calls") {
                events.addAll(flushPendingToolCalls())
            }
        }

        return events
    }

    private fun extractImagePayloadFromJson(obj: JsonObject): GeneratedImagePayload? {
        val urlCandidate = (obj["image_url"] as? JsonObject)
            ?.get("url")?.jsonPrimitive?.contentOrNull
            ?: obj["image_url"]?.let { (it as? JsonPrimitive)?.contentOrNull }
            ?: obj["url"]?.let { (it as? JsonPrimitive)?.contentOrNull }
        val revisedPrompt = (obj["revised_prompt"] as? JsonPrimitive)?.contentOrNull

        if (!urlCandidate.isNullOrBlank()) {
            if (urlCandidate.startsWith("data:image/", ignoreCase = true)) {
                val decoded = ImageGenerationPolicy.decodeDataImageUri(urlCandidate) ?: return null
                return GeneratedImagePayload(
                    mimeType = decoded.first,
                    bytes = decoded.second,
                    revisedPrompt = revisedPrompt,
                )
            }
            if (urlCandidate.startsWith("https://", ignoreCase = true) ||
                urlCandidate.startsWith("http://", ignoreCase = true)
            ) {
                return GeneratedImagePayload(
                    mimeType = "image/png",
                    remoteUrl = urlCandidate,
                    revisedPrompt = revisedPrompt,
                )
            }
        }

        val b64 = (obj["b64_json"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["data"] as? JsonPrimitive)?.contentOrNull
        if (!b64.isNullOrBlank()) {
            val mime = (obj["mime_type"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["mimeType"] as? JsonPrimitive)?.contentOrNull
                ?: "image/png"
            val bytes = runCatching { Base64.getDecoder().decode(b64.replace(Regex("\\s+"), "")) }.getOrNull()
            if (bytes != null && bytes.isNotEmpty() && bytes.size <= ImageGenerationPolicy.MAX_IMAGE_BYTES) {
                return GeneratedImagePayload(
                    mimeType = ImageGenerationPolicy.normalizeMimeType(mime),
                    bytes = bytes,
                    revisedPrompt = revisedPrompt,
                )
            }
        }
        return null
    }

    private fun flushPendingToolCalls(): List<LlmStreamEvent> {
        if (pendingToolCalls.isEmpty()) return emptyList()
        val result = pendingToolCalls.values
            .filter { it.name.isNotBlank() }
            .map {
                LlmStreamEvent.ToolCallRequested(
                    callId = it.id.ifBlank { "call_${System.currentTimeMillis()}" },
                    toolName = it.name,
                    argumentsJson = it.args.toString().ifBlank { "{}" },
                )
            }
        pendingToolCalls.clear()
        return result
    }
}

class OpenAiCompatibleLlmClient(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) : LlmClient {

    override fun streamChat(
        request: LlmRequest,
        baseUrl: String,
        apiKey: String,
        networkOptions: ProviderNetworkOptions,
    ): Flow<LlmStreamEvent> = channelFlow {
        val normalizedUrl = sanitizeOpenAiBaseUrl(baseUrl)
        if (normalizedUrl.isBlank()) {
            send(
                LlmStreamEvent.Error(
                    message = AppText.get(R.string.error_provider_url_missing),
                    actionType = com.webjected.agentmesh.data.model.ErrorActionType.OPEN_BYOK_PROVIDERS,
                ),
            )
            return@channelFlow
        }

        val url = "$normalizedUrl/chat/completions"
        val bodyJson = buildJsonObject {
            put("model", request.modelId)
            put("stream", true)
            val (limitField, limit) = outputLimitFor(normalizedUrl, request.modelId, request.maxTokens)
            put(limitField, limit)
            if (!request.modalities.isNullOrEmpty()) {
                put(
                    "modalities",
                    buildJsonArray {
                        request.modalities.forEach { add(JsonPrimitive(it)) }
                    },
                )
                if (!request.imageAspectRatio.isNullOrBlank()) {
                    put(
                        "image_config",
                        buildJsonObject {
                            put("aspect_ratio", request.imageAspectRatio)
                        },
                    )
                }
            }
            if (request.tools.isNotEmpty()) {
                put(
                    "tools",
                    buildJsonArray {
                        request.tools.forEach { tool ->
                            val paramsObj = runCatching {
                                json.parseToJsonElement(tool.inputSchemaJson).jsonObject
                            }.getOrElse {
                                buildJsonObject {
                                    put("type", "object")
                                    put("properties", buildJsonObject {})
                                }
                            }
                            add(
                                buildJsonObject {
                                    put("type", "function")
                                    put(
                                        "function",
                                        buildJsonObject {
                                            put("name", tool.name)
                                            if (tool.description.isNotBlank()) {
                                                put("description", tool.description)
                                            }
                                            put("parameters", paramsObj)
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
                put("tool_choice", "auto")
            }
            put(
                "messages",
                buildJsonArray {
                    if (request.systemPrompt.isNotBlank()) {
                        add(
                            buildJsonObject {
                                put("role", "system")
                                put("content", request.systemPrompt)
                            },
                        )
                    }
                    request.messages.forEach { msg ->
                        when {
                            msg.toolResults.isNotEmpty() -> {
                                msg.toolResults.forEach { res ->
                                    add(
                                        buildJsonObject {
                                            put("role", "tool")
                                            put("tool_call_id", res.callId)
                                            put("content", res.content)
                                        },
                                    )
                                }
                            }

                            msg.role == "assistant" && msg.toolCalls.isNotEmpty() -> {
                                add(
                                    buildJsonObject {
                                        put("role", "assistant")
                                        if (msg.content.isNotBlank()) {
                                            put("content", msg.content)
                                        }
                                        put(
                                            "tool_calls",
                                            buildJsonArray {
                                                msg.toolCalls.forEach { tc ->
                                                    add(
                                                        buildJsonObject {
                                                            put("id", tc.id)
                                                            put("type", "function")
                                                            put(
                                                                "function",
                                                                buildJsonObject {
                                                                    put("name", tc.name)
                                                                    put("arguments", tc.argumentsJson.ifBlank { "{}" })
                                                                },
                                                            )
                                                        },
                                                    )
                                                }
                                            },
                                        )
                                    },
                                )
                            }

                            msg.role == "user" && msg.images.isNotEmpty() -> {
                                add(
                                    buildJsonObject {
                                        put("role", "user")
                                        put(
                                            "content",
                                            buildJsonArray {
                                                if (msg.content.isNotBlank()) {
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "text")
                                                            put("text", msg.content)
                                                        },
                                                    )
                                                }
                                                msg.images.forEach { img ->
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "image_url")
                                                            put(
                                                                "image_url",
                                                                buildJsonObject {
                                                                    put(
                                                                        "url",
                                                                        "data:${img.mimeType};base64,${img.base64Data}",
                                                                    )
                                                                },
                                                            )
                                                        },
                                                    )
                                                }
                                            },
                                        )
                                    },
                                )
                            }

                            else -> {
                                add(
                                    buildJsonObject {
                                        put("role", msg.role)
                                        put("content", msg.content)
                                    },
                                )
                            }
                        }
                    }
                },
            )
        }.toString()

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "text/event-stream")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))

        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        if (normalizedUrl.contains("openrouter.ai", ignoreCase = true)) {
            reqBuilder.header("HTTP-Referer", "https://agentmesh.webjected.com")
            reqBuilder.header("X-Title", "Agent Mesh Android")
        }

        val effectiveClient = com.webjected.agentmesh.data.network.LlmHttpClientFactory
            .resolveClient(okHttpClient, url, networkOptions)
        val call = effectiveClient.newCall(reqBuilder.build())
        val parser = OpenAiSseParser(json)

        // Run blocking OkHttp I/O in a child IO coroutine while awaitClose listens for
        // cancellation so call.cancel() immediately unblocks socket reads (TTFT / SSE waits).
        launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val errorBody = response.body.string()
                        send(formatHttpError(response.code, extractOpenAiError(errorBody)))
                        return@launch
                    }

                    val source = response.body.source()
                    val dataBuffer = StringBuilder()
                    var emittedCompleted = false

                    while (isActive && !source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        when {
                            line.startsWith("data:") -> {
                                if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                                dataBuffer.append(line.removePrefix("data:").trimStart())
                            }
                            line.isEmpty() -> {
                                if (dataBuffer.isNotEmpty()) {
                                    val events = parser.parseData(dataBuffer.toString())
                                    events.forEach { event ->
                                        if (event is LlmStreamEvent.Completed) emittedCompleted = true
                                        send(event)
                                    }
                                    dataBuffer.clear()
                                }
                            }
                        }
                    }

                    if (dataBuffer.isNotEmpty() && isActive) {
                        parser.parseData(dataBuffer.toString()).forEach { event ->
                            if (event is LlmStreamEvent.Completed) emittedCompleted = true
                            send(event)
                        }
                    }

                    if (!emittedCompleted && isActive) {
                        send(LlmStreamEvent.Completed())
                    }
                }
            } catch (ce: CancellationException) {
                call.cancel()
                throw ce
            } catch (ioe: IOException) {
                if (!isActive || call.isCanceled()) {
                    throw CancellationException("Stream cancelled", ioe)
                }
                send(
                    LlmStreamEvent.Error(
                        message = AppText.forError(ioe, R.string.error_connection),
                        retryable = true,
                    ),
                )
            } finally {
                close()
            }
        }

        awaitClose {
            call.cancel()
        }
    }

    override suspend fun testConnectionAndFetchModels(
        baseUrl: String,
        apiKey: String,
        networkOptions: ProviderNetworkOptions,
    ): ProviderTestResult = withContext(Dispatchers.IO) {
        val normalizedUrl = sanitizeOpenAiBaseUrl(baseUrl)
        if (normalizedUrl.isBlank()) {
            return@withContext ProviderTestResult(
                success = false,
                latencyMs = 0L,
                errorMessage = AppText.get(R.string.error_invalid_url),
            )
        }

        val startMs = System.currentTimeMillis()
        // Pair of (modelsEndpointUrl, resolvedBaseUrlForChat)
        val candidates = buildList {
            add("$normalizedUrl/models" to normalizedUrl)
            if (!normalizedUrl.endsWith("/v1") && !normalizedUrl.contains("/v1beta")) {
                add("$normalizedUrl/v1/models" to "$normalizedUrl/v1")
                add("$normalizedUrl/api/tags" to "$normalizedUrl/v1")
            }
        }

        var lastError: ProviderTestResult? = null
        for ((candidateUrl, chatBaseUrl) in candidates) {
            val reqBuilder = Request.Builder()
                .url(candidateUrl)
                .get()
            if (apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }
            if (normalizedUrl.contains("openrouter.ai", ignoreCase = true)) {
                reqBuilder.header("HTTP-Referer", "https://agentmesh.webjected.com")
                reqBuilder.header("X-Title", "Agent Mesh Android")
            }

            try {
                val effectiveClient = com.webjected.agentmesh.data.network.LlmHttpClientFactory
                    .resolveClient(okHttpClient, candidateUrl, networkOptions)
                effectiveClient.newCall(reqBuilder.build()).execute().use { response ->
                    val latency = System.currentTimeMillis() - startMs
                    val body = response.body.string()
                    if (!response.isSuccessful) {
                        val err = formatHttpError(response.code, extractOpenAiError(body))
                        val failure = ProviderTestResult(
                            success = false,
                            latencyMs = latency,
                            errorMessage = "${err.message} ($candidateUrl)",
                            httpCode = response.code,
                        )
                        lastError = failure
                        // Try fallback paths on 404 or 405
                        if (response.code != 404 && response.code != 405) {
                            return@withContext failure
                        }
                    } else {
                        val modelIds = extractModelIds(json, body)
                        val imageCapableModels = extractImageCapableModels(json, body)
                        return@withContext ProviderTestResult(
                            success = true,
                            latencyMs = latency,
                            modelIds = modelIds,
                            imageCapableModels = imageCapableModels,
                            resolvedBaseUrl = chatBaseUrl,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                return@withContext ProviderTestResult(
                    success = false,
                    latencyMs = System.currentTimeMillis() - startMs,
                    errorMessage = "${AppText.forError(e, R.string.error_connection)} ($candidateUrl)",
                )
            }
        }

        lastError ?: ProviderTestResult(
            success = false,
            latencyMs = System.currentTimeMillis() - startMs,
            errorMessage = AppText.get(R.string.error_provider_connect),
        )
    }

    private fun extractOpenAiError(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            (root["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: raw
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val REASONING_MODEL = Regex("""^(o\d|gpt-[5-9])""", RegexOption.IGNORE_CASE)

        /**
         * OpenAI and Azure reject `max_tokens` for reasoning models and accept `max_completion_tokens`
         * for all of them; other compatible servers often only know `max_tokens`. Reasoning counts
         * towards the limit, so those models get more room or the visible answer could stay empty.
         */
        internal fun outputLimitFor(baseUrl: String, modelId: String, maxTokens: Int): Pair<String, Int> {
            val host = runCatching { java.net.URI(baseUrl).host.orEmpty().lowercase() }.getOrDefault("")
            val isOpenAi = host == "api.openai.com" || host.endsWith(".api.openai.com") || host.endsWith(".openai.azure.com")
            return when {
                !isOpenAi -> "max_tokens" to maxTokens
                REASONING_MODEL.containsMatchIn(modelId) -> "max_completion_tokens" to maxOf(maxTokens, 16_000)
                else -> "max_completion_tokens" to maxTokens
            }
        }

        fun sanitizeOpenAiBaseUrl(raw: String): String {
            var url = normalizeBaseUrl(raw)
            listOf("/chat/completions", "/completions", "/models").forEach { suffix ->
                if (url.endsWith(suffix, ignoreCase = true)) {
                    url = url.dropLast(suffix.length).trimEnd('/')
                }
            }
            return url
        }

        fun extractModelIds(json: Json, body: String): List<String> {
            val element = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
            val rawIds = when (element) {
                is JsonArray -> element.mapNotNull { entry ->
                    (entry as? JsonObject)?.let { obj ->
                        obj["id"]?.jsonPrimitive?.contentOrNull
                            ?: obj["name"]?.jsonPrimitive?.contentOrNull
                    }
                }
                is JsonObject -> {
                    val fromData = (element["data"] as? JsonArray)
                        ?.mapNotNull { entry ->
                            (entry as? JsonObject)?.let { obj ->
                                obj["id"]?.jsonPrimitive?.contentOrNull
                                    ?: obj["name"]?.jsonPrimitive?.contentOrNull
                            }
                        }
                        .orEmpty()
                    val fromModels = (element["models"] as? JsonArray)
                        ?.mapNotNull { entry ->
                            (entry as? JsonObject)?.let { obj ->
                                obj["id"]?.jsonPrimitive?.contentOrNull
                                    ?: obj["name"]?.jsonPrimitive?.contentOrNull
                            }
                        }
                        .orEmpty()
                    fromData + fromModels
                }
                else -> emptyList()
            }
            return rawIds
                .map { it.trim().removePrefix("models/") }
                .filter { it.isNotBlank() }
                .distinct()
        }

        /**
         * Extracts models advertising `"image"` output modality from `/models` payloads
         * (e.g., OpenRouter's `architecture.output_modalities: ["text", "image"]` or `["image"]`).
         */
        fun extractImageCapableModels(json: Json, body: String): List<DiscoveredImageModel> {
            val element = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
            val entries: List<JsonObject> = when (element) {
                is JsonArray -> element.mapNotNull { it as? JsonObject }
                is JsonObject -> {
                    val fromData = (element["data"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                    val fromModels = (element["models"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                    fromData + fromModels
                }
                else -> emptyList()
            }

            return entries.mapNotNull { obj ->
                val rawId = (obj["id"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["name"] as? JsonPrimitive)?.contentOrNull
                    ?: return@mapNotNull null
                val cleanId = rawId.trim().removePrefix("models/")
                if (cleanId.isBlank()) return@mapNotNull null

                val outputModalities = (obj["architecture"] as? JsonObject)
                    ?.get("output_modalities") as? JsonArray
                    ?: obj["output_modalities"] as? JsonArray
                    ?: return@mapNotNull null

                val modalitiesLower = outputModalities
                    .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
                if ("image" !in modalitiesLower) return@mapNotNull null

                DiscoveredImageModel(
                    modelId = cleanId,
                    supportsTextOutput = "text" in modalitiesLower,
                )
            }.distinctBy { it.modelId.lowercase() }
        }
    }
}
