package com.webjected.agentmesh.data.remote.llm

import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import java.io.IOException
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
 * Pure, stateful SSE event parser for Anthropic Messages API streaming responses.
 */
class AnthropicSseParser(
    private val json: Json,
) {
    private var currentToolCallId: String? = null
    private var currentToolName: String? = null
    private val currentToolArgs = StringBuilder()
    private var inputTokens: Int = 0
    private var outputTokens: Int = 0

    fun parseEvent(eventType: String?, data: String): List<LlmStreamEvent> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            ?: return emptyList()

        val type = eventType?.takeIf { it.isNotBlank() }
            ?: root["type"]?.jsonPrimitive?.contentOrNull
            ?: return emptyList()

        return when (type) {
            "message_start" -> {
                val usage = (root["message"] as? JsonObject)?.get("usage") as? JsonObject
                inputTokens = usage?.get("input_tokens")?.jsonPrimitive?.intOrNull ?: inputTokens
                emptyList()
            }

            "content_block_start" -> {
                val block = (root["content_block"] as? JsonObject) ?: return emptyList()
                val blockType = block["type"]?.jsonPrimitive?.contentOrNull
                if (blockType == "tool_use") {
                    currentToolCallId = block["id"]?.jsonPrimitive?.contentOrNull
                    currentToolName = block["name"]?.jsonPrimitive?.contentOrNull
                    currentToolArgs.clear()
                }
                emptyList()
            }

            "content_block_delta" -> {
                val delta = (root["delta"] as? JsonObject) ?: return emptyList()
                when (delta["type"]?.jsonPrimitive?.contentOrNull) {
                    "text_delta" -> {
                        val text = delta["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (text.isNotEmpty()) listOf(LlmStreamEvent.ContentDelta(text)) else emptyList()
                    }
                    "thinking_delta" -> {
                        val thinking = delta["thinking"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (thinking.isNotEmpty()) listOf(LlmStreamEvent.ThinkingDelta(thinking)) else emptyList()
                    }
                    "input_json_delta" -> {
                        val partial = delta["partial_json"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        currentToolArgs.append(partial)
                        emptyList()
                    }
                    else -> emptyList()
                }
            }

            "content_block_stop" -> {
                val callId = currentToolCallId
                val toolName = currentToolName
                if (callId != null && toolName != null) {
                    val args = currentToolArgs.toString().ifBlank { "{}" }
                    currentToolCallId = null
                    currentToolName = null
                    currentToolArgs.clear()
                    listOf(LlmStreamEvent.ToolCallRequested(callId, toolName, args))
                } else {
                    emptyList()
                }
            }

            "message_delta" -> {
                val events = mutableListOf<LlmStreamEvent>()
                val usage = (root["usage"] as? JsonObject)
                val out = usage?.get("output_tokens")?.jsonPrimitive?.intOrNull
                if (out != null) {
                    outputTokens = out
                    events.add(LlmStreamEvent.Usage(inputTokens = inputTokens, outputTokens = outputTokens))
                }
                events
            }

            "message_stop" -> listOf(LlmStreamEvent.Completed())

            "error" -> {
                val errObj = (root["error"] as? JsonObject)
                val msg = errObj?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: AppText.get(R.string.error_unexpected)
                listOf(LlmStreamEvent.Error(message = msg, retryable = false))
            }

            else -> emptyList()
        }
    }
}

/**
 * How a Claude model accepts the `thinking` field. Sending the wrong form is an HTTP 400.
 * See https://platform.claude.com/docs/en/build-with-claude/thinking/reference/configuration
 */
internal enum class ClaudeThinkingMode(val minOutputTokens: Int) {
    NONE(0),
    FIXED_BUDGET(4_096),

    /** Thinking counts towards the output limit, and 5.x models think even when it is not requested. */
    ADAPTIVE(16_000),
    ;

    companion object {
        // "claude-opus-4-7", "claude-haiku-5-5", "claude-sonnet-4.6"; a date suffix is not a minor version.
        private val FAMILY_FIRST = Regex("""claude-[a-z]+-(\d{1,2})(?:[-.](\d{1,2}))?(?!\d)""")

        // "claude-3-7-sonnet", "claude-4-opus"
        private val VERSION_FIRST = Regex("""claude-(\d)(?:[-.](\d{1,2}))?(?!\d)""")

        fun forModel(modelId: String): ClaudeThinkingMode {
            val id = modelId.lowercase()
            if (id.contains("claude-mythos-preview")) return ADAPTIVE
            val match = FAMILY_FIRST.find(id) ?: VERSION_FIRST.find(id) ?: return NONE
            val major = match.groupValues[1].toInt()
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            return when {
                major >= 5 || (major == 4 && minor >= 6) -> ADAPTIVE
                major == 4 || (major == 3 && minor == 7) -> FIXED_BUDGET
                else -> NONE
            }
        }
    }
}

class AnthropicLlmClient(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) : LlmClient {

    override fun streamChat(
        request: LlmRequest,
        baseUrl: String,
        apiKey: String,
        networkOptions: ProviderNetworkOptions,
    ): Flow<LlmStreamEvent> = channelFlow {
        val isLocalProxy = isLocalProxyUrl(baseUrl)
        if (apiKey.isBlank() && !isLocalProxy) {
            send(
                LlmStreamEvent.Error(
                    message = AppText.get(R.string.error_anthropic_key),
                    actionType = com.webjected.agentmesh.data.model.ErrorActionType.OPEN_BYOK_PROVIDERS,
                ),
            )
            return@channelFlow
        }

        val normalizedBase = sanitizeAnthropicBaseUrl(baseUrl)
        val url = "$normalizedBase/messages"
        val isCustomProxy = !normalizedBase.contains("api.anthropic.com", ignoreCase = true)
        val thinkingMode = ClaudeThinkingMode.forModel(request.modelId)
        val effectiveMaxTokens = maxOf(request.maxTokens, thinkingMode.minOutputTokens)

        val bodyJson = buildJsonObject {
            put("model", request.modelId)
            put("max_tokens", effectiveMaxTokens)
            put("stream", true)
            if (request.systemPrompt.isNotBlank()) {
                put("system", request.systemPrompt)
            }
            if (request.extendedThinking) {
                when (thinkingMode) {
                    ClaudeThinkingMode.ADAPTIVE -> put(
                        "thinking",
                        buildJsonObject {
                            put("type", "adaptive")
                            // Newer models leave the reasoning text empty unless a summary is requested.
                            put("display", "summarized")
                        },
                    )
                    ClaudeThinkingMode.FIXED_BUDGET -> put(
                        "thinking",
                        buildJsonObject {
                            put("type", "enabled")
                            put("budget_tokens", 2048)
                        },
                    )
                    ClaudeThinkingMode.NONE -> Unit
                }
            }
            if (request.tools.isNotEmpty()) {
                put(
                    "tools",
                    buildJsonArray {
                        request.tools.forEach { tool ->
                            val schemaObj = runCatching {
                                json.parseToJsonElement(tool.inputSchemaJson).jsonObject
                            }.getOrElse {
                                buildJsonObject {
                                    put("type", "object")
                                    put("properties", buildJsonObject {})
                                }
                            }
                            add(
                                buildJsonObject {
                                    put("name", tool.name)
                                    if (tool.description.isNotBlank()) {
                                        put("description", tool.description)
                                    }
                                    put("input_schema", schemaObj)
                                },
                            )
                        }
                    },
                )
            }
            put(
                "messages",
                buildJsonArray {
                    request.messages.forEach { msg ->
                        when {
                            msg.toolResults.isNotEmpty() -> {
                                add(
                                    buildJsonObject {
                                        put("role", "user")
                                        put(
                                            "content",
                                            buildJsonArray {
                                                msg.toolResults.forEach { res ->
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "tool_result")
                                                            put("tool_use_id", res.callId)
                                                            put("content", res.content)
                                                            if (res.isError) put("is_error", true)
                                                        },
                                                    )
                                                }
                                            },
                                        )
                                    },
                                )
                            }

                            msg.role == "assistant" && msg.toolCalls.isNotEmpty() -> {
                                add(
                                    buildJsonObject {
                                        put("role", "assistant")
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
                                                msg.toolCalls.forEach { tc ->
                                                    val inputObj = runCatching {
                                                        json.parseToJsonElement(tc.argumentsJson).jsonObject
                                                    }.getOrElse { buildJsonObject {} }
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "tool_use")
                                                            put("id", tc.id)
                                                            put("name", tc.name)
                                                            put("input", inputObj)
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
                                                msg.images.forEach { img ->
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "image")
                                                            put(
                                                                "source",
                                                                buildJsonObject {
                                                                    put("type", "base64")
                                                                    put("media_type", img.mimeType)
                                                                    put("data", img.base64Data)
                                                                },
                                                            )
                                                        },
                                                    )
                                                }
                                                if (msg.content.isNotBlank()) {
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "text")
                                                            put("text", msg.content)
                                                        },
                                                    )
                                                }
                                            },
                                        )
                                    },
                                )
                            }

                            msg.role == "user" || msg.role == "assistant" -> {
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
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Accept", "text/event-stream")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
        if (apiKey.isNotBlank()) {
            reqBuilder.header("x-api-key", apiKey.trim())
            // LiteLLM and similar Anthropic proxies often also accept/require Authorization: Bearer
            if (isCustomProxy) {
                reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }
        }
        val httpRequest = reqBuilder.build()
        val effectiveClient = com.webjected.agentmesh.data.network.LlmHttpClientFactory
            .resolveClient(okHttpClient, url, networkOptions)
        val call = effectiveClient.newCall(httpRequest)
        val parser = AnthropicSseParser(json)

        // Run blocking OkHttp I/O in a child IO coroutine while awaitClose listens for
        // cancellation so call.cancel() immediately unblocks socket reads (TTFT / SSE waits).
        launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val errorBody = response.body.string()
                        send(formatHttpError(response.code, extractAnthropicError(errorBody)))
                        return@launch
                    }

                    val source = response.body.source()
                    var currentEvent: String? = null
                    val dataBuffer = StringBuilder()

                    while (isActive && !source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        when {
                            line.startsWith("event:") -> {
                                currentEvent = line.removePrefix("event:").trim()
                            }
                            line.startsWith("data:") -> {
                                if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                                dataBuffer.append(line.removePrefix("data:").trimStart())
                            }
                            line.isEmpty() -> {
                                if (dataBuffer.isNotEmpty()) {
                                    val events = parser.parseEvent(currentEvent, dataBuffer.toString())
                                    events.forEach { send(it) }
                                    dataBuffer.clear()
                                    currentEvent = null
                                }
                            }
                        }
                    }

                    if (dataBuffer.isNotEmpty() && isActive) {
                        parser.parseEvent(currentEvent, dataBuffer.toString()).forEach { send(it) }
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
        if (apiKey.isBlank() && !isLocalProxyUrl(baseUrl)) {
            return@withContext ProviderTestResult(
                success = false,
                latencyMs = 0L,
                errorMessage = AppText.get(R.string.error_anthropic_key),
            )
        }

        val startMs = System.currentTimeMillis()
        val normalizedBase = sanitizeAnthropicBaseUrl(baseUrl)
        val isCustomProxy = !normalizedBase.contains("api.anthropic.com", ignoreCase = true)
        val candidateBases = buildList {
            add(normalizedBase)
            if (!normalizedBase.endsWith("/v1")) {
                add("$normalizedBase/v1")
            }
        }

        var lastFailure: ProviderTestResult? = null
        for (activeBase in candidateBases) {
            val collectedIds = linkedSetOf<String>()
            var afterId: String? = null
            var pagesFetched = 0

            try {
                while (pagesFetched < MAX_MODEL_PAGES) {
                    val url = buildString {
                        append(activeBase)
                        append("/models?limit=100")
                        if (!afterId.isNullOrBlank()) {
                            append("&after_id=")
                            append(java.net.URLEncoder.encode(afterId, "UTF-8"))
                        }
                    }
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .header("anthropic-version", ANTHROPIC_VERSION)
                        .get()
                    if (apiKey.isNotBlank()) {
                        reqBuilder.header("x-api-key", apiKey.trim())
                        if (isCustomProxy) {
                            reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
                        }
                    }

                    val effectiveClient = com.webjected.agentmesh.data.network.LlmHttpClientFactory
                        .resolveClient(okHttpClient, url, networkOptions)
                    effectiveClient.newCall(reqBuilder.build()).execute().use { response ->
                        val latency = System.currentTimeMillis() - startMs
                        val body = response.body.string()
                        if (!response.isSuccessful) {
                            if (collectedIds.isNotEmpty()) {
                                return@withContext ProviderTestResult(
                                    success = true,
                                    latencyMs = latency,
                                    modelIds = collectedIds.toList(),
                                    resolvedBaseUrl = activeBase,
                                )
                            }
                            val err = formatHttpError(response.code, extractAnthropicError(body))
                            val failure = ProviderTestResult(
                                success = false,
                                latencyMs = latency,
                                errorMessage = "${err.message} ($url)",
                            httpCode = response.code,
                            )
                            lastFailure = failure
                            if (response.code == 404 && activeBase != candidateBases.last()) {
                                // Break inner loop to try /v1 fallback base
                                pagesFetched = MAX_MODEL_PAGES
                            } else {
                                return@withContext failure
                            }
                        } else {
                            val root = json.parseToJsonElement(body).jsonObject
                            val dataArray = root["data"] as? JsonArray
                            dataArray?.forEach { elem ->
                                val id = (elem as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull
                                if (!id.isNullOrBlank()) collectedIds.add(id)
                            }

                            val hasMore = root["has_more"]?.jsonPrimitive?.contentOrNull?.toBoolean() == true
                            val nextCursor = root["last_id"]?.jsonPrimitive?.contentOrNull
                            pagesFetched++
                            if (!hasMore || nextCursor.isNullOrBlank() || nextCursor == afterId) {
                                return@withContext ProviderTestResult(
                                    success = true,
                                    latencyMs = latency,
                                    modelIds = collectedIds.toList(),
                                    resolvedBaseUrl = activeBase,
                                )
                            }
                            afterId = nextCursor
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                return@withContext ProviderTestResult(
                    success = false,
                    latencyMs = System.currentTimeMillis() - startMs,
                    errorMessage = "${AppText.forError(e, R.string.error_connection)} ($activeBase/models)",
                )
            }
        }

        lastFailure ?: ProviderTestResult(
            success = false,
            latencyMs = System.currentTimeMillis() - startMs,
            errorMessage = AppText.get(R.string.error_provider_connect),
        )
    }

    private fun sanitizeAnthropicBaseUrl(raw: String): String {
        var url = normalizeBaseUrl(raw)
        listOf("/messages", "/models").forEach { suffix ->
            if (url.endsWith(suffix, ignoreCase = true)) {
                url = url.dropLast(suffix.length).trimEnd('/')
            }
        }
        return url
    }

    private fun isLocalProxyUrl(baseUrl: String): Boolean {
        val host = runCatching { java.net.URI(baseUrl.trim()).host.orEmpty() }.getOrDefault("")
        return com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor.isAllowedCleartextHost(host)
    }

    private fun extractAnthropicError(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            (root["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: raw
    }

    private companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
        const val MAX_MODEL_PAGES = 10
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
