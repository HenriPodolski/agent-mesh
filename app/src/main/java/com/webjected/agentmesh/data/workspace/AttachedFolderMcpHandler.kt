package com.webjected.agentmesh.data.workspace

import com.webjected.agentmesh.data.local.db.McpServerEntity
import com.webjected.agentmesh.data.mcp.McpServerPermissionMode
import com.webjected.agentmesh.data.mcp.McpToolAnnotations
import com.webjected.agentmesh.data.mcp.McpToolCallResult
import com.webjected.agentmesh.data.mcp.McpToolDefinition
import com.webjected.agentmesh.data.mcp.ResolvedMcpTool
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Exposes an attached device folder as a virtual built-in MCP tool suite scoped strictly to the
 * active conversation's SAF folder tree.
 *
 * Read tools (`folder_list`, `folder_read`, `folder_search`) are auto-approved; write tools
 * (`folder_write`, `folder_edit`, `folder_create_dir`) prompt inline approval unless allowed for
 * the thread; `folder_delete` is marked destructive and always prompts.
 */
class AttachedFolderMcpHandler(
    private val workspaceEngine: SafFolderWorkspaceEngine,
    private val json: Json,
) {
    fun virtualServerEntity(folder: AttachedFolderConfig): McpServerEntity =
        Companion.virtualServerEntity(folder)

    fun resolvedToolsFor(folder: AttachedFolderConfig): List<ResolvedMcpTool> =
        Companion.resolvedToolsFor(folder)

    fun toolsForFolder(folder: AttachedFolderConfig): List<McpToolDefinition> =
        Companion.toolsForFolder(folder)

    suspend fun executeTool(
        folder: AttachedFolderConfig,
        toolName: String,
        argumentsJson: String,
    ): McpToolCallResult {
        val startMs = System.currentTimeMillis()
        val args: JsonObject = runCatching {
            if (argumentsJson.isBlank()) buildJsonObject {}
            else json.parseToJsonElement(argumentsJson).jsonObject
        }.getOrElse { buildJsonObject {} }

        val isWriteTool = toolName in WRITE_TOOL_NAMES
        if (isWriteTool && !folder.canWrite) {
            return McpToolCallResult(
                isError = true,
                contentText = "Write denied: '${folder.displayName}' is attached in Read-Only mode. Ask the user to tap the folder pill and switch to Read & Write if they want to allow edits.",
                durationMs = System.currentTimeMillis() - startMs,
            )
        }

        if (!workspaceEngine.hasPersistedAccess(folder.treeUri, requireWrite = isWriteTool)) {
            val detail = if (isWriteTool && workspaceEngine.hasPersistedAccess(folder.treeUri, requireWrite = false)) {
                "Android only granted read-only permission for '${folder.displayName}'. Ask the user to reconnect the folder with write access."
            } else {
                "Folder access to '${folder.displayName}' is no longer available. Ask the user to tap the attached folder pill and choose Reconnect Folder."
            }
            return McpToolCallResult(
                isError = true,
                contentText = detail,
                durationMs = System.currentTimeMillis() - startMs,
            )
        }

        val (isError, resultText) = try {
            when (toolName) {
                TOOL_LIST -> workspaceEngine.listDirectory(
                    treeUriString = folder.treeUri,
                    subpath = args["subpath"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    recursive = args["recursive"]?.jsonPrimitive?.booleanOrNull ?: false,
                    maxDepth = args["max_depth"]?.jsonPrimitive?.intOrNull ?: 2,
                )

                TOOL_READ -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return errorResult(startMs, "Missing required argument: 'path'.")
                    workspaceEngine.readFile(
                        treeUriString = folder.treeUri,
                        path = path,
                        startLine = args["start_line"]?.jsonPrimitive?.intOrNull,
                        endLine = args["end_line"]?.jsonPrimitive?.intOrNull,
                    )
                }

                TOOL_SEARCH -> {
                    val query = args["query"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return errorResult(startMs, "Missing required argument: 'query'.")
                    workspaceEngine.searchFolder(
                        treeUriString = folder.treeUri,
                        query = query,
                        subpath = args["subpath"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        isRegex = args["is_regex"]?.jsonPrimitive?.booleanOrNull ?: false,
                        filenameOnly = args["filename_only"]?.jsonPrimitive?.booleanOrNull ?: false,
                    )
                }

                TOOL_WRITE -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return errorResult(startMs, "Missing required argument: 'path'.")
                    val content = args["content"]?.jsonPrimitive?.contentOrNull
                        ?: return errorResult(startMs, "Missing required argument: 'content'.")
                    workspaceEngine.writeFile(
                        treeUriString = folder.treeUri,
                        path = path,
                        content = content,
                    )
                }

                TOOL_EDIT -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return errorResult(startMs, "Missing required argument: 'path'.")
                    val oldText = args["old_text"]?.jsonPrimitive?.contentOrNull
                        ?: return errorResult(startMs, "Missing required argument: 'old_text'.")
                    val newText = args["new_text"]?.jsonPrimitive?.contentOrNull
                        ?: return errorResult(startMs, "Missing required argument: 'new_text'.")
                    val replaceAll = args["replace_all"]?.jsonPrimitive?.booleanOrNull ?: false
                    workspaceEngine.editFile(
                        treeUriString = folder.treeUri,
                        path = path,
                        oldText = oldText,
                        newText = newText,
                        replaceAll = replaceAll,
                    )
                }

                TOOL_CREATE_DIR -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return errorResult(startMs, "Missing required argument: 'path'.")
                    workspaceEngine.createDirectory(
                        treeUriString = folder.treeUri,
                        path = path,
                    )
                }

                TOOL_DELETE -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: return errorResult(startMs, "Missing required argument: 'path'.")
                    workspaceEngine.deleteEntry(
                        treeUriString = folder.treeUri,
                        path = path,
                    )
                }

                else -> true to "Unknown attached-folder tool: $toolName"
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            true to "Folder tool error: ${t.message ?: t::class.simpleName}"
        }

        return McpToolCallResult(
            isError = isError,
            contentText = resultText,
            durationMs = System.currentTimeMillis() - startMs,
        )
    }

    private fun errorResult(startMs: Long, message: String) = McpToolCallResult(
        isError = true,
        contentText = message,
        durationMs = System.currentTimeMillis() - startMs,
    )

    companion object {
        const val SERVER_ATTACHED_FOLDER = "attached_folder"
        const val SERVER_URI = "mcp://android.builtin/attached-folder"

        const val TOOL_LIST = "folder_list"
        const val TOOL_READ = "folder_read"
        const val TOOL_SEARCH = "folder_search"
        const val TOOL_WRITE = "folder_write"
        const val TOOL_EDIT = "folder_edit"
        const val TOOL_CREATE_DIR = "folder_create_dir"
        const val TOOL_DELETE = "folder_delete"

        val WRITE_TOOL_NAMES = setOf(TOOL_WRITE, TOOL_EDIT, TOOL_CREATE_DIR, TOOL_DELETE)

        fun virtualServerEntity(folder: AttachedFolderConfig): McpServerEntity = McpServerEntity(
            id = SERVER_ATTACHED_FOLDER,
            name = "Folder: ${folder.displayName}",
            url = SERVER_URI,
            toolCount = toolsForFolder(folder).size,
            enabled = true,
            isBuiltIn = true,
            permissionMode = McpServerPermissionMode.AUTO_READ_ONLY.name,
        )

        fun resolvedToolsFor(folder: AttachedFolderConfig): List<ResolvedMcpTool> {
            val server = virtualServerEntity(folder)
            return toolsForFolder(folder).map { ResolvedMcpTool(server = server, definition = it) }
        }

        fun toolsForFolder(folder: AttachedFolderConfig): List<McpToolDefinition> {
            val serverName = "Folder: ${folder.displayName}"
            val readTools = listOf(
                McpToolDefinition(
                    serverId = SERVER_ATTACHED_FOLDER,
                    serverName = serverName,
                    serverUri = SERVER_URI,
                    name = TOOL_LIST,
                    description = "Lists files and subdirectories inside the attached folder '${folder.displayName}'. Supports optional recursive traversal (skips .git, node_modules, build).",
                    inputSchemaJson = """{"type":"object","properties":{"subpath":{"type":"string","description":"Optional relative subdirectory path (empty or '/' for folder root)."},"recursive":{"type":"boolean","description":"Set true to list nested subdirectories (default false)."},"max_depth":{"type":"integer","description":"Maximum depth when recursive=true (1..5, default 2)."}}}""",
                    annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
                ),
                McpToolDefinition(
                    serverId = SERVER_ATTACHED_FOLDER,
                    serverName = serverName,
                    serverUri = SERVER_URI,
                    name = TOOL_READ,
                    description = "Reads UTF-8 text or extracts text from a PDF file inside the attached folder '${folder.displayName}'. Supports optional 1-based line ranges for large files.",
                    inputSchemaJson = """{"type":"object","properties":{"path":{"type":"string","description":"Relative file path inside the attached folder (e.g. 'README.md' or 'src/Main.kt')."},"start_line":{"type":"integer","description":"Optional 1-based start line (inclusive)."},"end_line":{"type":"integer","description":"Optional 1-based end line (inclusive)."}},"required":["path"]}""",
                    annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
                ),
                McpToolDefinition(
                    serverId = SERVER_ATTACHED_FOLDER,
                    serverName = serverName,
                    serverUri = SERVER_URI,
                    name = TOOL_SEARCH,
                    description = "Searches filenames and UTF-8 text file contents inside the attached folder '${folder.displayName}'. Skips binary files and build directories.",
                    inputSchemaJson = """{"type":"object","properties":{"query":{"type":"string","description":"Text or regex pattern to search for."},"subpath":{"type":"string","description":"Optional relative subdirectory to restrict the search."},"is_regex":{"type":"boolean","description":"Interpret query as a case-insensitive regex (default false)."},"filename_only":{"type":"boolean","description":"Search file paths only without reading file contents (default false)."}},"required":["query"]}""",
                    annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
                ),
            )

            if (!folder.canWrite) return readTools

            val writeTools = listOf(
                McpToolDefinition(
                    serverId = SERVER_ATTACHED_FOLDER,
                    serverName = serverName,
                    serverUri = SERVER_URI,
                    name = TOOL_WRITE,
                    description = "Creates or overwrites a UTF-8 text file inside the attached folder '${folder.displayName}', automatically creating parent directories if needed.",
                    inputSchemaJson = """{"type":"object","properties":{"path":{"type":"string","description":"Relative file path inside the attached folder."},"content":{"type":"string","description":"Full UTF-8 text content to write."}},"required":["path","content"]}""",
                    annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false, openWorldHint = false),
                ),
                McpToolDefinition(
                    serverId = SERVER_ATTACHED_FOLDER,
                    serverName = serverName,
                    serverUri = SERVER_URI,
                    name = TOOL_EDIT,
                    description = "Performs a targeted search-and-replace edit on an existing UTF-8 text file inside '${folder.displayName}'. Fails safely if old_text is not found or ambiguous.",
                    inputSchemaJson = """{"type":"object","properties":{"path":{"type":"string","description":"Relative file path inside the attached folder."},"old_text":{"type":"string","description":"Exact existing text snippet to replace."},"new_text":{"type":"string","description":"Replacement text."},"replace_all":{"type":"boolean","description":"Replace every occurrence instead of requiring a unique match (default false)."}},"required":["path","old_text","new_text"]}""",
                    annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false, openWorldHint = false),
                ),
                McpToolDefinition(
                    serverId = SERVER_ATTACHED_FOLDER,
                    serverName = serverName,
                    serverUri = SERVER_URI,
                    name = TOOL_CREATE_DIR,
                    description = "Creates a directory (including any missing parent directories) inside the attached folder '${folder.displayName}'.",
                    inputSchemaJson = """{"type":"object","properties":{"path":{"type":"string","description":"Relative directory path to create (e.g. 'docs/notes')."}},"required":["path"]}""",
                    annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = true, openWorldHint = false),
                ),
                McpToolDefinition(
                    serverId = SERVER_ATTACHED_FOLDER,
                    serverName = serverName,
                    serverUri = SERVER_URI,
                    name = TOOL_DELETE,
                    description = "Permanently deletes a file or directory inside the attached folder '${folder.displayName}'. Cannot delete the root folder itself.",
                    inputSchemaJson = """{"type":"object","properties":{"path":{"type":"string","description":"Relative path of the file or directory to delete."}},"required":["path"]}""",
                    annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = true, openWorldHint = false),
                ),
            )

            return readTools + writeTools
        }
    }
}
