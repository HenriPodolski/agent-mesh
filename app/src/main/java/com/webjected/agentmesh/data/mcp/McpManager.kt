package com.webjected.agentmesh.data.mcp

import android.util.Log
import com.webjected.agentmesh.data.local.db.McpServerDao
import com.webjected.agentmesh.data.local.db.McpServerEntity
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.KeyVaultKeys
import com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

data class ResolvedMcpTool(
    val server: McpServerEntity,
    val definition: McpToolDefinition,
)

data class McpSessionDiscovery(
    val tools: List<ResolvedMcpTool>,
    val serverInstructions: Map<String, String> = emptyMap(),
    /** Servers that just stopped answering; ones already known to be down are not repeated. */
    val newlyUnreachable: List<UnreachableMcpServer> = emptyList(),
)

data class UnreachableMcpServer(
    val name: String,
    val hasCachedTools: Boolean,
)

/**
 * Coordinates built-in local Android MCP tools and remote Streamable HTTP / SSE MCP servers:
 * tool discovery, caching into Room, permission checks, and tool invocation routing.
 */
class McpManager(
    private val mcpServerDao: McpServerDao,
    private val keyVault: KeyVault,
    private val localProvider: LocalMcpToolProvider,
    private val remoteTransport: StreamableHttpMcpTransport,
    private val tolerantJson: TolerantJson,
    private val json: Json,
) {
    // Outlives a single message: a server too slow for this reply still refreshes the cache for the next.
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshes = ConcurrentHashMap<String, Deferred<McpDiscoveryResult?>>()
    private val unreachableUrls: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * Collects all available tools from currently enabled MCP servers.
     * Built-in tools resolve instantly. Remote servers are asked in parallel and get
     * [DISCOVERY_WAIT_MS] to answer; after that the reply goes ahead with their last known tools.
     * A server that did not answer is only re-checked in the background until it responds again.
     *
     * @param allowLan whether servers on the local network may be contacted even without internet.
     */
    suspend fun discoverActiveSession(
        allowRemote: Boolean = true,
        allowLan: Boolean = allowRemote,
    ): McpSessionDiscovery = coroutineScope {
        val servers = mcpServerDao.getAllSync().filter { it.enabled }
        val discovered = servers.map { server ->
            async {
                when {
                    server.isBuiltIn || localProvider.isBuiltInServer(server.id) -> discoverBuiltIn(server)
                    allowRemote || (allowLan && HttpsEnforcementInterceptor.isAllowedCleartextUrl(server.url)) ->
                        discoverRemote(server)
                    else -> null
                }
            }
        }.awaitAll().filterNotNull()

        McpSessionDiscovery(
            tools = discovered.flatMap { d -> d.tools.map { ResolvedMcpTool(d.server, it) } },
            serverInstructions = discovered
                .filter { !it.instructions.isNullOrBlank() }
                .associate { it.server.name to it.instructions.orEmpty() },
            newlyUnreachable = discovered.mapNotNull { it.newlyUnreachable },
        )
    }

    private class ServerDiscovery(
        val server: McpServerEntity,
        val tools: List<McpToolDefinition>,
        val instructions: String?,
        val newlyUnreachable: UnreachableMcpServer? = null,
    )

    private suspend fun discoverBuiltIn(server: McpServerEntity): ServerDiscovery {
        val tools = localProvider.toolsForServer(server.id)
        val instructions = server.serverInstructions?.takeIf { it.isNotBlank() }
            ?: LocalMcpToolProvider.defaultInstructionsFor(server.id)
        if (tools.size != server.toolCount || server.serverInstructions != instructions) {
            mcpServerDao.updateDiscovery(server.id, server.url, tools.size, json.encodeToString(tools), instructions)
        }
        return ServerDiscovery(server, tools, instructions)
    }

    private suspend fun discoverRemote(server: McpServerEntity): ServerDiscovery {
        val wasUnreachable = server.url in unreachableUrls
        val refresh = refreshInBackground(server)
        val live = if (wasUnreachable && !refresh.isCompleted) {
            null
        } else {
            withTimeoutOrNull(DISCOVERY_WAIT_MS) { refresh.await() }
        }
        if (live != null) {
            return ServerDiscovery(server, live.tools, live.instructions ?: server.serverInstructions)
        }
        val cached = parseCachedTools(server.cachedToolsJson)
        // The background refresh may have finished between the timeout and this line.
        if (!refresh.isCompleted) unreachableUrls += server.url
        return ServerDiscovery(
            server = server,
            tools = cached,
            instructions = server.serverInstructions,
            newlyUnreachable = UnreachableMcpServer(server.name, hasCachedTools = cached.isNotEmpty())
                .takeUnless { wasUnreachable },
        )
    }

    private fun refreshInBackground(server: McpServerEntity): Deferred<McpDiscoveryResult?> {
        val key = "${server.id}|${server.url}"
        refreshes[key]?.takeIf { it.isActive }?.let { return it }
        return refreshScope.async {
            try {
                val live = remoteTransport.listToolsWithInstructions(
                    rawUrl = server.url,
                    serverId = server.id,
                    serverName = server.name,
                    bearerToken = keyVault.getSecret(KeyVaultKeys.mcpBearerToken(server.id)),
                )
                mcpServerDao.updateDiscovery(
                    id = server.id,
                    url = server.url,
                    toolCount = live.tools.size,
                    cachedToolsJson = json.encodeToString(live.tools),
                    serverInstructions = live.instructions ?: server.serverInstructions,
                )
                unreachableUrls -= server.url
                live
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "MCP discovery failed: ${e::class.simpleName}")
                unreachableUrls += server.url
                null
            }
        }.also { refreshes[key] = it }
    }

    suspend fun discoverActiveTools(allowRemote: Boolean = true): List<ResolvedMcpTool> =
        discoverActiveSession(allowRemote).tools

    suspend fun testRemoteServer(
        serverId: String,
        serverName: String,
        rawUrl: String,
        bearerToken: String?,
    ): McpServerTestResult = remoteTransport.testConnection(
        rawUrl = rawUrl,
        serverId = serverId,
        serverName = serverName,
        bearerToken = bearerToken,
    )

    suspend fun executeTool(
        resolvedTool: ResolvedMcpTool,
        argumentsJson: String,
    ): McpToolCallResult {
        val server = resolvedTool.server
        val def = resolvedTool.definition
        return if (server.isBuiltIn || localProvider.isBuiltInServer(server.id)) {
            localProvider.callTool(
                serverId = server.id,
                toolName = def.name,
                argumentsJson = argumentsJson,
            )
        } else {
            val token = keyVault.getSecret(KeyVaultKeys.mcpBearerToken(server.id))
            remoteTransport.callTool(
                rawUrl = server.url,
                bearerToken = token,
                toolName = def.name,
                argumentsJson = argumentsJson,
            )
        }
    }

    private fun parseCachedTools(rawJson: String): List<McpToolDefinition> =
        tolerantJson.decodeOrQuarantine(
            raw = rawJson,
            sourceTag = "mcp_servers.cachedToolsJson",
            fallback = emptyList(),
        )

    companion object {
        private const val TAG = "McpManager"
        private const val DISCOVERY_WAIT_MS = 3_000L

        fun appendServerInstructions(
            baseSystemPrompt: String,
            instructionsByServer: Map<String, String>,
        ): String {
            val nonBlank = instructionsByServer.filterValues { it.isNotBlank() }
            if (nonBlank.isEmpty()) return baseSystemPrompt
            return buildString {
                if (baseSystemPrompt.isNotBlank()) {
                    append(baseSystemPrompt.trimEnd())
                    append("\n\n")
                }
                append("MCP Server Instructions:\n")
                nonBlank.forEach { (serverName, instr) ->
                    append("- [").append(serverName).append("]: ").append(instr.trim()).append('\n')
                }
            }.trimEnd()
        }

        /**
         * Determines whether executing [tool] on [server] must pause for an inline user
         * Tool Approval card before invocation.
         */
        fun requiresApproval(
            permissionMode: McpServerPermissionMode,
            tool: McpToolDefinition,
            threadAllowedServerIds: Set<String>,
            headlessMode: Boolean = false,
        ): Boolean {
            if (tool.serverId in threadAllowedServerIds && !tool.annotations.destructiveHint) {
                return false
            }
            return when (permissionMode) {
                McpServerPermissionMode.FULL_AUTO -> false
                McpServerPermissionMode.ALWAYS_ASK -> true
                McpServerPermissionMode.AUTO_READ_ONLY -> !tool.annotations.readOnlyHint
            }.let { needsPrompt ->
                // In headless background mode, destructive tools always require explicit FULL_AUTO opt-in
                if (headlessMode && tool.annotations.destructiveHint && permissionMode != McpServerPermissionMode.FULL_AUTO) {
                    true
                } else {
                    needsPrompt
                }
            }
        }
    }
}
