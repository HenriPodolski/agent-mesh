package com.webjected.agentmesh.data.mcp

import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

/**
 * Remote MCP client supporting:
 * 1. Modern MCP Streamable HTTP (`POST` JSON-RPC 2.0 with `Mcp-Session-Id` + JSON or SSE response).
 * 2. Legacy MCP HTTP+SSE (`GET` SSE stream discovering `event: endpoint` + `POST` JSON-RPC calls).
 */
class StreamableHttpMcpTransport(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    private val requestIdGen = AtomicInteger(1)

    private val shortCallClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun testConnection(
        rawUrl: String,
        serverId: String,
        serverName: String,
        bearerToken: String?,
    ): McpServerTestResult = withContext(Dispatchers.IO) {
        val url = normalizeMcpUrl(rawUrl)
        if (url.isBlank()) {
            return@withContext McpServerTestResult(
                success = false,
                protocolLabel = "Invalid URL",
                errorMessage = AppText.get(R.string.error_invalid_url),
            )
        }

        val startMs = System.currentTimeMillis()
        val preferLegacySse = url.endsWith("/sse", ignoreCase = true)

        if (!preferLegacySse) {
            val streamable = runCatchingIo {
                runStreamableSession(url, bearerToken) { session, initInstructions ->
                    val toolsJson = session.request("tools/list", buildJsonObject {})
                    McpDiscoveryResult(
                        tools = parseToolsList(toolsJson, serverId, serverName, url),
                        instructions = initInstructions,
                    )
                }
            }
            if (streamable.isSuccess) {
                val disc = streamable.getOrThrow()
                return@withContext McpServerTestResult(
                    success = true,
                    protocolLabel = "Streamable HTTP",
                    tools = disc.tools,
                    instructions = disc.instructions,
                    latencyMs = System.currentTimeMillis() - startMs,
                )
            }
            // Fall through to legacy HTTP+SSE when server rejects Streamable POST
            val streamableErr = streamable.exceptionOrNull()
            if (streamableErr is AuthException) {
                return@withContext McpServerTestResult(
                    success = false,
                    protocolLabel = "Streamable HTTP",
                    latencyMs = System.currentTimeMillis() - startMs,
                    errorMessage = streamableErr.message,
                )
            }
        }

        val legacy = runCatchingIo {
            runLegacySseSession(url, bearerToken) { session, initInstructions ->
                val toolsJson = session.request("tools/list", buildJsonObject {})
                McpDiscoveryResult(
                    tools = parseToolsList(toolsJson, serverId, serverName, url),
                    instructions = initInstructions,
                )
            }
        }
        if (legacy.isSuccess) {
            val disc = legacy.getOrThrow()
            return@withContext McpServerTestResult(
                success = true,
                protocolLabel = "HTTP + SSE",
                tools = disc.tools,
                instructions = disc.instructions,
                latencyMs = System.currentTimeMillis() - startMs,
            )
        }

        // If user entered a `/sse` URL that actually speaks Streamable HTTP, try once as fallback
        if (preferLegacySse) {
            val streamableFallback = runCatchingIo {
                runStreamableSession(url, bearerToken) { session, initInstructions ->
                    val toolsJson = session.request("tools/list", buildJsonObject {})
                    McpDiscoveryResult(
                        tools = parseToolsList(toolsJson, serverId, serverName, url),
                        instructions = initInstructions,
                    )
                }
            }
            if (streamableFallback.isSuccess) {
                val disc = streamableFallback.getOrThrow()
                return@withContext McpServerTestResult(
                    success = true,
                    protocolLabel = "Streamable HTTP",
                    tools = disc.tools,
                    instructions = disc.instructions,
                    latencyMs = System.currentTimeMillis() - startMs,
                )
            }
        }

        McpServerTestResult(
            success = false,
            protocolLabel = "MCP",
            latencyMs = System.currentTimeMillis() - startMs,
            errorMessage = legacy.exceptionOrNull()?.let { AppText.forError(it, R.string.error_mcp_connect) }
                ?: AppText.get(R.string.error_mcp_connect),
        )
    }

    suspend fun listToolsWithInstructions(
        rawUrl: String,
        serverId: String,
        serverName: String,
        bearerToken: String?,
    ): McpDiscoveryResult {
        val result = testConnection(rawUrl, serverId, serverName, bearerToken)
        if (!result.success) {
            throw IOException(result.errorMessage ?: "Failed to list tools from $serverName")
        }
        return McpDiscoveryResult(tools = result.tools, instructions = result.instructions)
    }

    suspend fun listTools(
        rawUrl: String,
        serverId: String,
        serverName: String,
        bearerToken: String?,
    ): List<McpToolDefinition> = listToolsWithInstructions(rawUrl, serverId, serverName, bearerToken).tools

    suspend fun callTool(
        rawUrl: String,
        bearerToken: String?,
        toolName: String,
        argumentsJson: String,
    ): McpToolCallResult = withContext(Dispatchers.IO) {
        val url = normalizeMcpUrl(rawUrl)
        val startMs = System.currentTimeMillis()
        val parsedArgs = runCatching {
            if (argumentsJson.isBlank()) buildJsonObject {}
            else json.parseToJsonElement(argumentsJson).jsonObject
        }.getOrElse { buildJsonObject {} }

        val params = buildJsonObject {
            put("name", toolName)
            put("arguments", parsedArgs)
        }

        val responseObj = try {
            callToolOnce(url, bearerToken, params)
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            return@withContext McpToolCallResult(
                isError = true,
                contentText = "MCP tool call failed: ${err.message ?: err::class.simpleName}",
                durationMs = System.currentTimeMillis() - startMs,
            )
        }

        val elapsed = System.currentTimeMillis() - startMs
        parseToolCallResult(responseObj, elapsed)
    }

    /**
     * Falls back to the other transport only while `tools/call` has not been sent. After that the
     * tool may already have run, so a second attempt could, for example, create a ticket twice.
     */
    private suspend fun callToolOnce(url: String, bearerToken: String?, params: JsonObject): JsonObject {
        var callSent = false
        val call: suspend (RpcSession, String?) -> JsonObject = { session, _ ->
            callSent = true
            try {
                session.request("tools/call", params)
            } catch (timeout: SocketTimeoutException) {
                throw IOException(
                    AppText.get(R.string.error_mcp_call_timeout),
                    timeout,
                )
            }
        }
        val legacyFirst = url.endsWith("/sse", ignoreCase = true)
        return try {
            if (legacyFirst) runLegacySseSession(url, bearerToken, call) else runStreamableSession(url, bearerToken, call)
        } catch (first: IOException) {
            if (callSent || first is AuthException) throw first
            try {
                if (legacyFirst) runStreamableSession(url, bearerToken, call) else runLegacySseSession(url, bearerToken, call)
            } catch (second: IOException) {
                throw if (callSent || second is AuthException) second else first
            }
        }
    }

    private class HttpReply(val code: Int, val sessionId: String?, val contentType: String, val body: String)

    /** Runs the call so that cancelling the coroutine aborts the connection instead of waiting for it. */
    private suspend fun execute(request: Request): HttpReply = suspendCancellableCoroutine { cont ->
        val call = shortCallClient.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val reply = try {
                    response.use {
                        HttpReply(
                            code = it.code,
                            sessionId = it.header("Mcp-Session-Id"),
                            contentType = it.header("Content-Type").orEmpty(),
                            body = it.body.string(),
                        )
                    }
                } catch (e: IOException) {
                    cont.resumeWithException(e)
                    return
                }
                cont.resume(reply)
            }
        })
    }

    private interface RpcSession {
        suspend fun request(method: String, params: JsonObject?): JsonObject
    }

    private suspend fun <T> runStreamableSession(
        url: String,
        bearerToken: String?,
        block: suspend (RpcSession, String?) -> T,
    ): T {
        var sessionId: String? = null

        suspend fun postRpc(payload: JsonObject, expectResult: Boolean): JsonObject? {
            val requestBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/json, text/event-stream")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))

            if (!bearerToken.isNullOrBlank()) {
                requestBuilder.header("Authorization", "Bearer ${bearerToken.trim()}")
            }
            if (!sessionId.isNullOrBlank()) {
                requestBuilder.header("Mcp-Session-Id", sessionId!!)
            }

            val reply = execute(requestBuilder.build())
            if (!reply.sessionId.isNullOrBlank()) {
                sessionId = reply.sessionId
            }
            if (reply.code == 401 || reply.code == 403) {
                throw AuthException(AppText.get(R.string.error_mcp_auth, reply.code))
            }
            if (reply.code !in 200..299) {
                throw IOException(AppText.get(R.string.error_mcp_server, "HTTP ${reply.code} ${reply.body.take(180)}"))
            }
            if (!expectResult) return null
            if (reply.body.isBlank()) return buildJsonObject {}

            val trimmedBody = reply.body.trimStart()
            val rawJsonPayload = if (reply.contentType.contains("text/event-stream", ignoreCase = true) ||
                trimmedBody.startsWith("event:") ||
                trimmedBody.startsWith("data:")
            ) {
                extractJsonRpcFromSseBody(reply.body)
                    ?: throw IOException(AppText.get(R.string.error_invalid_response))
            } else {
                reply.body
            }
            return unwrapJsonRpcResult(json, rawJsonPayload)
        }

        val session = object : RpcSession {
            override suspend fun request(method: String, params: JsonObject?): JsonObject {
                val id = requestIdGen.getAndIncrement()
                val req = buildJsonRpcRequest(id, method, params)
                return postRpc(req, expectResult = true) ?: buildJsonObject {}
            }
        }

        // MCP handshake: initialize -> notifications/initialized
        val initResult = session.request("initialize", buildInitializeParams())
        val serverInstructions = initResult["instructions"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        runCatchingIo {
            postRpc(
                buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("method", "notifications/initialized")
                },
                expectResult = false,
            )
        }

        return block(session, serverInstructions)
    }

    private suspend fun <T> runLegacySseSession(
        sseUrl: String,
        bearerToken: String?,
        block: suspend (RpcSession, String?) -> T,
    ): T {
        val endpointDeferred = CompletableDeferred<String>()
        val pendingResponses = mutableMapOf<Int, CompletableDeferred<String>>()
        val lock = Any()

        val sseReqBuilder = Request.Builder()
            .url(sseUrl)
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
            .get()

        if (!bearerToken.isNullOrBlank()) {
            sseReqBuilder.header("Authorization", "Bearer ${bearerToken.trim()}")
        }

        val eventSource = EventSources.createFactory(okHttpClient).newEventSource(
            sseReqBuilder.build(),
            object : EventSourceListener() {
                override fun onEvent(
                    eventSource: EventSource,
                    id: String?,
                    type: String?,
                    data: String,
                ) {
                    if (type.equals("endpoint", ignoreCase = true)) {
                        try {
                            val resolved = resolveRelativeEndpoint(sseUrl, data.trim())
                            endpointDeferred.complete(resolved)
                        } catch (e: IOException) {
                            endpointDeferred.completeExceptionally(e)
                            eventSource.cancel()
                        }
                        return
                    }
                    val trimmed = data.trim()
                    if (trimmed.startsWith("{")) {
                        val parsedId = runCatching {
                            json.parseToJsonElement(trimmed).jsonObject["id"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        }.getOrNull()
                        if (parsedId != null) {
                            synchronized(lock) {
                                pendingResponses.remove(parsedId)?.complete(trimmed)
                            }
                        }
                    }
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    val code = response?.code
                    val ex = if (code == 401 || code == 403) {
                        AuthException(AppText.get(R.string.error_mcp_auth, code))
                    } else {
                        IOException(
                            when {
                                code != null -> AppText.get(R.string.error_mcp_server, "HTTP $code")
                                t != null -> AppText.forError(t, R.string.error_mcp_connect)
                                else -> AppText.get(R.string.error_mcp_connect)
                            },
                        )
                    }
                    endpointDeferred.completeExceptionally(ex)
                    synchronized(lock) {
                        pendingResponses.values.forEach { it.completeExceptionally(ex) }
                        pendingResponses.clear()
                    }
                }
            },
        )

        try {
            val postEndpoint = withTimeoutOrNull(12_000L) { endpointDeferred.await() }
                ?: throw SocketTimeoutException(AppText.get(R.string.error_timeout))

            suspend fun postToEndpoint(payload: JsonObject, id: Int?): JsonObject? {
                val deferred = if (id != null) {
                    CompletableDeferred<String>().also {
                        synchronized(lock) { pendingResponses[id] = it }
                    }
                } else {
                    null
                }

                val reqBuilder = Request.Builder()
                    .url(postEndpoint)
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))

                if (!bearerToken.isNullOrBlank()) {
                    reqBuilder.header("Authorization", "Bearer ${bearerToken.trim()}")
                }

                val reply = execute(reqBuilder.build())
                if (reply.code == 401 || reply.code == 403) {
                    throw AuthException(AppText.get(R.string.error_mcp_auth, reply.code))
                }
                if (reply.code !in 200..299) {
                    throw IOException(AppText.get(R.string.error_mcp_server, "HTTP ${reply.code} ${reply.body.take(160)}"))
                }
                // Some hybrid servers answer directly in HTTP 200 JSON body
                if (id != null && reply.body.trimStart().startsWith("{")) {
                    synchronized(lock) { pendingResponses.remove(id) }
                    return unwrapJsonRpcResult(json, reply.body)
                }

                return if (deferred != null) {
                    val raw = withTimeoutOrNull(30_000L) { deferred.await() }
                        ?: throw SocketTimeoutException(AppText.get(R.string.error_timeout))
                    unwrapJsonRpcResult(json, raw)
                } else {
                    null
                }
            }

            val session = object : RpcSession {
                override suspend fun request(method: String, params: JsonObject?): JsonObject {
                    val id = requestIdGen.getAndIncrement()
                    val payload = buildJsonRpcRequest(id, method, params)
                    return postToEndpoint(payload, id) ?: buildJsonObject {}
                }
            }

            val initResult = session.request("initialize", buildInitializeParams())
            val serverInstructions = initResult["instructions"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            runCatchingIo {
                postToEndpoint(
                    buildJsonObject {
                        put("jsonrpc", "2.0")
                        put("method", "notifications/initialized")
                    },
                    id = null,
                )
            }

            return block(session, serverInstructions)
        } finally {
            eventSource.cancel()
        }
    }

    private fun buildInitializeParams(): JsonObject = buildJsonObject {
        put("protocolVersion", "2025-03-26")
        put("capabilities", buildJsonObject {})
        put(
            "clientInfo",
            buildJsonObject {
                put("name", "AgentMesh")
                put("version", "1.0.0")
            },
        )
    }

    private inline fun <T> runCatchingIo(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Result.failure(e)
    }

    private class AuthException(message: String) : IOException(message)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun normalizeMcpUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed.trimEnd('/')
            } else {
                val host = trimmed.substringBefore('/').substringBefore(':')
                val useHttp = com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
                    .isAllowedCleartextHost(host)
                val scheme = if (useHttp) "http://" else "https://"
                "$scheme${trimmed.trimEnd('/')}"
            }
        }

        fun buildJsonRpcRequest(id: Int, method: String, params: JsonObject?): JsonObject =
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", id)
                put("method", method)
                if (params != null) {
                    put("params", params)
                }
            }

        /**
         * Resolves a legacy MCP SSE `endpoint` event against [sseUrl] and enforces an exact
         * same-origin match (scheme, host, effective port) so a server cannot redirect
         * authenticated JSON-RPC POSTs cross-origin, downgrade HTTPS -> HTTP, or pivot to LAN hosts.
         */
        fun resolveRelativeEndpoint(sseUrl: String, endpointData: String): String {
            val trimmed = endpointData.trim()
            if (trimmed.isEmpty()) {
                throw IOException("MCP SSE endpoint event was empty")
            }
            val origin = try {
                URI(sseUrl.trim())
            } catch (e: Exception) {
                throw IOException("Invalid MCP SSE origin URL", e)
            }
            val resolved = try {
                origin.resolve(trimmed)
            } catch (e: Exception) {
                throw IOException("Invalid MCP SSE endpoint URL: $trimmed", e)
            }
            val originScheme = origin.scheme?.lowercase()
            val resolvedScheme = resolved.scheme?.lowercase()
            val originHost = origin.host?.lowercase()
            val resolvedHost = resolved.host?.lowercase()
            val sameScheme = originScheme != null && originScheme == resolvedScheme &&
                (originScheme == "http" || originScheme == "https")
            val sameHost = !originHost.isNullOrBlank() && originHost == resolvedHost
            val samePort = effectivePort(origin) == effectivePort(resolved)
            if (!sameScheme || !sameHost || !samePort) {
                throw IOException(
                    "Blocked cross-origin MCP SSE endpoint '${resolved.host ?: trimmed}' (expected ${origin.host})",
                )
            }
            return resolved.toString()
        }

        private fun effectivePort(uri: URI): Int = when {
            uri.port > 0 -> uri.port
            uri.scheme.equals("https", ignoreCase = true) -> 443
            uri.scheme.equals("http", ignoreCase = true) -> 80
            else -> -1
        }

        fun extractJsonRpcFromSseBody(sseBody: String): String? {
            var lastJson: String? = null
            val currentData = StringBuilder()
            fun flush() {
                val candidate = currentData.toString().trim()
                currentData.clear()
                if (candidate.startsWith("{") && candidate.contains("\"jsonrpc\"")) {
                    lastJson = candidate
                }
            }
            sseBody.lineSequence().forEach { line ->
                when {
                    line.startsWith("data:") -> {
                        if (currentData.isNotEmpty()) currentData.append('\n')
                        currentData.append(line.removePrefix("data:").trimStart())
                    }
                    line.isBlank() -> flush()
                }
            }
            flush()
            return lastJson
        }

        fun unwrapJsonRpcResult(json: Json, rawPayload: String): JsonObject {
            val root = json.parseToJsonElement(rawPayload).jsonObject
            val errorObj = root["error"] as? JsonObject
            if (errorObj != null) {
                val msg = errorObj["message"]?.jsonPrimitive?.contentOrNull ?: "JSON-RPC error"
                val code = errorObj["code"]?.jsonPrimitive?.contentOrNull
                throw IOException(AppText.get(R.string.error_mcp_server, if (code != null) "$msg ($code)" else msg))
            }
            return root["result"] as? JsonObject ?: buildJsonObject {}
        }

        fun parseToolsList(
            resultObj: JsonObject,
            serverId: String,
            serverName: String,
            serverUri: String,
        ): List<McpToolDefinition> {
            val toolsArray = resultObj["tools"]?.jsonArray ?: return emptyList()
            return toolsArray.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val schemaElement: JsonElement? = obj["inputSchema"]
                val schemaJson = schemaElement?.toString()
                    ?: """{"type":"object","properties":{}}"""
                val annObj = obj["annotations"] as? JsonObject
                val annotations = McpToolAnnotations(
                    readOnlyHint = annObj?.get("readOnlyHint")?.jsonPrimitive?.booleanOrNull ?: false,
                    destructiveHint = annObj?.get("destructiveHint")?.jsonPrimitive?.booleanOrNull ?: false,
                    idempotentHint = annObj?.get("idempotentHint")?.jsonPrimitive?.booleanOrNull ?: false,
                    openWorldHint = annObj?.get("openWorldHint")?.jsonPrimitive?.booleanOrNull ?: true,
                )
                McpToolDefinition(
                    serverId = serverId,
                    serverName = serverName,
                    serverUri = serverUri,
                    name = name,
                    description = description,
                    inputSchemaJson = schemaJson,
                    annotations = annotations,
                )
            }
        }

        fun parseToolCallResult(resultObj: JsonObject, durationMs: Long): McpToolCallResult {
            val isError = resultObj["isError"]?.jsonPrimitive?.booleanOrNull ?: false
            val contentArray = resultObj["content"] as? JsonArray
            val text = if (contentArray != null && contentArray.isNotEmpty()) {
                contentArray.mapNotNull { item ->
                    val obj = item as? JsonObject ?: return@mapNotNull item.toString()
                    when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                        "text" -> obj["text"]?.jsonPrimitive?.contentOrNull
                        "resource" -> {
                            val res = obj["resource"] as? JsonObject
                            res?.get("text")?.jsonPrimitive?.contentOrNull ?: res?.toString()
                        }
                        else -> obj["text"]?.jsonPrimitive?.contentOrNull ?: obj.toString()
                    }
                }.joinToString("\n\n")
            } else {
                resultObj.toString()
            }
            return McpToolCallResult(
                isError = isError,
                contentText = text.ifBlank { if (isError) "Tool returned an error." else "OK" },
                durationMs = durationMs,
            )
        }
    }
}
