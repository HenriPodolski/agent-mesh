package com.webjected.agentmesh.data.mcp

import com.webjected.agentmesh.data.local.db.McpServerDao
import com.webjected.agentmesh.data.local.db.McpServerEntity
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.KeyVaultKeys
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class ResolvedMcpTool(
    val server: McpServerEntity,
    val definition: McpToolDefinition,
)

data class McpSessionDiscovery(
    val tools: List<ResolvedMcpTool>,
    val serverInstructions: Map<String, String> = emptyMap(),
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
    /**
     * Collects all available tools from currently enabled MCP servers.
     * Built-in tools resolve instantly; remote servers use live discovery with cached fallback.
     */
    suspend fun discoverActiveSession(allowRemote: Boolean = true): McpSessionDiscovery {
        val servers = mcpServerDao.getAllSync().filter { it.enabled }
        val resolved = mutableListOf<ResolvedMcpTool>()
        val instructions = linkedMapOf<String, String>()

        for (server in servers) {
            if (server.isBuiltIn || localProvider.isBuiltInServer(server.id)) {
                val tools = localProvider.toolsForServer(server.id)
                val builtInInstructions = server.serverInstructions?.takeIf { it.isNotBlank() }
                    ?: LocalMcpToolProvider.defaultInstructionsFor(server.id)
                if (!builtInInstructions.isNullOrBlank()) {
                    instructions[server.name] = builtInInstructions
                }
                if (tools.size != server.toolCount || server.serverInstructions != builtInInstructions) {
                    runCatching {
                        mcpServerDao.upsert(
                            server.copy(
                                toolCount = tools.size,
                                cachedToolsJson = json.encodeToString(tools),
                                serverInstructions = builtInInstructions,
                            ),
                        )
                    }
                }
                tools.forEach { resolved += ResolvedMcpTool(server, it) }
            } else if (allowRemote) {
                val cached = parseCachedTools(server.cachedToolsJson)
                val token = keyVault.getSecret(KeyVaultKeys.mcpBearerToken(server.id))
                val live = runCatching {
                    remoteTransport.listToolsWithInstructions(
                        rawUrl = server.url,
                        serverId = server.id,
                        serverName = server.name,
                        bearerToken = token,
                    )
                }.getOrNull()

                val tools = live?.tools ?: cached
                val serverInstr = live?.instructions ?: server.serverInstructions
                if (!serverInstr.isNullOrBlank()) {
                    instructions[server.name] = serverInstr
                }
                if (live != null) {
                    runCatching {
                        mcpServerDao.upsert(
                            server.copy(
                                toolCount = live.tools.size,
                                cachedToolsJson = json.encodeToString(live.tools),
                                serverInstructions = serverInstr,
                            ),
                        )
                    }
                }
                tools.forEach { resolved += ResolvedMcpTool(server, it) }
            }
        }
        return McpSessionDiscovery(tools = resolved, serverInstructions = instructions)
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
