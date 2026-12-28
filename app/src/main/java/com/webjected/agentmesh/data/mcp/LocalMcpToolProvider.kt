package com.webjected.agentmesh.data.mcp

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.network.PublicHttpsOnlyInterceptor
import com.webjected.agentmesh.data.network.PublicOnlyDns
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Built-in on-device MCP tool providers exposed via the exact same [McpToolDefinition] schema
 * as remote Streamable HTTP / SSE MCP servers:
 * - `device_time`
 * - `app_sandbox_files`
 * - `web_fetch`
 * - `calendar_read` (behind `READ_CALENDAR` runtime permission)
 */
class LocalMcpToolProvider(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val browserController: DeviceBrowserController,
    private val plannedTasksHandler: PlannedTasksMcpHandler,
    private val json: Json,
) {
    private val fetchClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .dns(PublicOnlyDns())
            .addInterceptor(PublicHttpsOnlyInterceptor())
            .addNetworkInterceptor(PublicHttpsOnlyInterceptor())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            // Every redirect hop passes the public-HTTPS network interceptor above.
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    // Recreated on access: "Wipe All Local Data" deletes the folder while the app keeps running.
    private val sandboxRoot: File
        get() = File(context.filesDir, SANDBOX_DIR).apply { mkdirs() }

    fun isBuiltInServer(serverId: String): Boolean = serverId in BUILT_IN_SERVER_IDS

    fun toolsForServer(serverId: String): List<McpToolDefinition> = when (serverId) {
        SERVER_DEVICE_TIME -> listOf(
            McpToolDefinition(
                serverId = SERVER_DEVICE_TIME,
                serverName = "Device Time & Utilities",
                serverUri = "mcp://android.builtin/time",
                name = "get_current_time",
                description = "Returns the Android device's current local date, time, day of week, timezone, and UTC epoch timestamp.",
                inputSchemaJson = """{"type":"object","properties":{"timezone":{"type":"string","description":"Optional IANA timezone ID (e.g. 'Europe/Berlin' or 'UTC'). Defaults to device timezone."}}}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
            ),
        )

        SERVER_SANDBOX_FILES -> listOf(
            McpToolDefinition(
                serverId = SERVER_SANDBOX_FILES,
                serverName = "App Sandbox Files",
                serverUri = "mcp://android.builtin/sandbox-files",
                name = "list_files",
                description = "Lists files and directories stored inside Agent Mesh's private on-device sandbox folder.",
                inputSchemaJson = """{"type":"object","properties":{"subpath":{"type":"string","description":"Optional relative subdirectory path inside the sandbox."}}}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
            ),
            McpToolDefinition(
                serverId = SERVER_SANDBOX_FILES,
                serverName = "App Sandbox Files",
                serverUri = "mcp://android.builtin/sandbox-files",
                name = "read_file",
                description = "Reads the UTF-8 text contents of a file inside Agent Mesh's private sandbox folder.",
                inputSchemaJson = """{"type":"object","properties":{"path":{"type":"string","description":"Relative file path inside the sandbox (e.g. 'notes/todo.md')."}},"required":["path"]}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
            ),
            McpToolDefinition(
                serverId = SERVER_SANDBOX_FILES,
                serverName = "App Sandbox Files",
                serverUri = "mcp://android.builtin/sandbox-files",
                name = "write_file",
                description = "Creates or overwrites a UTF-8 text file inside Agent Mesh's private sandbox folder.",
                inputSchemaJson = """{"type":"object","properties":{"path":{"type":"string","description":"Relative file path inside the sandbox."},"content":{"type":"string","description":"UTF-8 text content to write."}},"required":["path","content"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false, openWorldHint = false),
            ),
            McpToolDefinition(
                serverId = SERVER_SANDBOX_FILES,
                serverName = "App Sandbox Files",
                serverUri = "mcp://android.builtin/sandbox-files",
                name = "delete_file",
                description = "Permanently deletes a file inside Agent Mesh's private sandbox folder.",
                inputSchemaJson = """{"type":"object","properties":{"path":{"type":"string","description":"Relative file path to delete."}},"required":["path"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = true, openWorldHint = false),
            ),
        )

        SERVER_WEB_FETCH -> webFetchToolDefinitions()

        SERVER_CALENDAR -> listOf(
            McpToolDefinition(
                serverId = SERVER_CALENDAR,
                serverName = "Android Calendar",
                serverUri = "mcp://android.builtin/calendar",
                name = "list_upcoming_events",
                description = "Lists upcoming calendar events from the user's Android calendar for the next N days.",
                inputSchemaJson = """{"type":"object","properties":{"days":{"type":"integer","description":"Number of days ahead to look (default 7, max 60)."}}}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
            ),
            McpToolDefinition(
                serverId = SERVER_CALENDAR,
                serverName = "Android Calendar",
                serverUri = "mcp://android.builtin/calendar",
                name = "search_events",
                description = "Searches calendar events within the past 30 days and upcoming 60 days by title or location.",
                inputSchemaJson = """{"type":"object","properties":{"query":{"type":"string","description":"Keyword to match in event title or location."}},"required":["query"]}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
            ),
        )

        SERVER_DEVICE_BROWSER -> listOf(
            McpToolDefinition(
                serverId = SERVER_DEVICE_BROWSER,
                serverName = "Local Browser",
                serverUri = "mcp://device.browser",
                name = "browser_open",
                description = "Opens an HTTPS URL in the visible on-device WebView browser. Triggers per-domain user approval on first visit to any new origin.",
                inputSchemaJson = """{"type":"object","properties":{"url":{"type":"string","description":"Full https:// URL to open."}},"required":["url"]}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = false, openWorldHint = true),
            ),
            McpToolDefinition(
                serverId = SERVER_DEVICE_BROWSER,
                serverName = "Local Browser",
                serverUri = "mcp://device.browser",
                name = "browser_read_dom",
                description = "Extracts a compact distilled DOM/accessibility text snapshot of the current page with stable interactive element refs (e1, e2, ...).",
                inputSchemaJson = """{"type":"object","properties":{"maxChars":{"type":"integer","description":"Maximum characters to return (default 8000, max 20000)."}}}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = true),
            ),
            McpToolDefinition(
                serverId = SERVER_DEVICE_BROWSER,
                serverName = "Local Browser",
                serverUri = "mcp://device.browser",
                name = "browser_click",
                description = "Clicks an interactive element matching a ref (e.g. 'e3') returned by the latest browser_read_dom snapshot.",
                inputSchemaJson = """{"type":"object","properties":{"ref":{"type":"string","description":"Element ref from browser_read_dom (e.g. 'e1')."}},"required":["ref"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false, openWorldHint = true),
            ),
            McpToolDefinition(
                serverId = SERVER_DEVICE_BROWSER,
                serverName = "Local Browser",
                serverUri = "mcp://device.browser",
                name = "browser_type",
                description = "Types text into an input field matching a ref from browser_read_dom. Blocked automatically on password, OTP, or payment fields.",
                inputSchemaJson = """{"type":"object","properties":{"ref":{"type":"string","description":"Input element ref from browser_read_dom (e.g. 'e4')."},"text":{"type":"string","description":"Text to enter into the input field."},"submit":{"type":"boolean","description":"Whether to submit the form / press Enter after typing (default false)."}},"required":["ref","text"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false, openWorldHint = true),
            ),
            McpToolDefinition(
                serverId = SERVER_DEVICE_BROWSER,
                serverName = "Local Browser",
                serverUri = "mcp://device.browser",
                name = "browser_screenshot",
                description = "Captures a compressed JPEG screenshot of the visible browser viewport and returns { mimeType, base64 }.",
                inputSchemaJson = """{"type":"object","properties":{"fullPage":{"type":"boolean","description":"When true, captures up to 2x viewport height (default false)."}}}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = true),
            ),
        )

        SERVER_PLANNED_TASKS -> listOf(
            McpToolDefinition(
                serverId = SERVER_PLANNED_TASKS,
                serverName = "Planned Tasks",
                serverUri = "mcp://android.builtin/planned-tasks",
                name = "list_planned_tasks",
                description = "Lists all background Planned Tasks configured in Agent Mesh, including their IDs, schedules, next run times, attached MCP servers, and enabled status.",
                inputSchemaJson = """{"type":"object","properties":{}}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
            ),
            McpToolDefinition(
                serverId = SERVER_PLANNED_TASKS,
                serverName = "Planned Tasks",
                serverUri = "mcp://android.builtin/planned-tasks",
                name = "list_available_mcp_servers",
                description = "Lists all built-in and custom MCP servers configured in Agent Mesh with their exact IDs and display names, so they can be attached when creating or updating a Planned Task.",
                inputSchemaJson = """{"type":"object","properties":{}}""",
                annotations = McpToolAnnotations(readOnlyHint = true, idempotentHint = true, openWorldHint = false),
            ),
            McpToolDefinition(
                serverId = SERVER_PLANNED_TASKS,
                serverName = "Planned Tasks",
                serverUri = "mcp://android.builtin/planned-tasks",
                name = "create_planned_task",
                description = "Creates and schedules a new background Planned Task with flexible date, time, and recurrence (ONCE, HOURLY, DAILY, WEEKLY with interval & daysOfWeek e.g. Mon/Wed every 2 weeks, MONTHLY with dayOfMonth, or MANUAL).",
                inputSchemaJson = """{"type":"object","properties":{"title":{"type":"string","description":"Short descriptive task title."},"prompt":{"type":"string","description":"Autonomous prompt the agent will execute on each scheduled run."},"frequency":{"type":"string","enum":["ONCE","HOURLY","DAILY","WEEKLY","MONTHLY","MANUAL"],"description":"Recurrence frequency."},"interval":{"type":"integer","description":"Repeat interval >= 1 (e.g. 2 for every 2 weeks or every 2 days). Defaults to 1."},"hour":{"type":"integer","description":"Hour of day in 24-hour local time (0-23). Defaults to 8."},"minute":{"type":"integer","description":"Minute of hour (0-59). Defaults to 0."},"daysOfWeek":{"type":"array","items":{"type":"integer"},"description":"For WEEKLY: ISO weekday numbers 1=Monday..7=Sunday (e.g. [1,3] for Mon & Wed)."},"dayOfMonth":{"type":"integer","description":"For MONTHLY: day of month 1-31 (clamped to month length)."},"startDate":{"type":"string","description":"Optional start/run date in YYYY-MM-DD format (required for ONCE on a specific date; anchors interval parity for multi-week schedules)."},"endDate":{"type":"string","description":"Optional inclusive end date in YYYY-MM-DD format for recurring tasks."},"mcpServerIds":{"type":"array","items":{"type":"string"},"description":"Optional list of MCP server IDs or display names to allow during task execution. Include 'web_fetch' if the task must read web pages; it is never added by default."},"modelId":{"type":"string","description":"Optional model key; defaults to the user's currently active model."},"deliveryMode":{"type":"string","enum":["NEW_THREAD","EXISTING_THREAD"],"description":"Whether each run starts a new thread or appends to a single recurring thread."},"requireWifi":{"type":"boolean","description":"Require unmetered Wi-Fi before running."},"requireCharging":{"type":"boolean","description":"Require device charging before running."},"isActive":{"type":"boolean","description":"Whether the task is immediately active (default true)."}},"required":["title","prompt","frequency"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false, openWorldHint = false),
            ),
            McpToolDefinition(
                serverId = SERVER_PLANNED_TASKS,
                serverName = "Planned Tasks",
                serverUri = "mcp://android.builtin/planned-tasks",
                name = "update_planned_task",
                description = "Updates an existing Planned Task's title, prompt, schedule, attached MCP servers, constraints, or active/paused state.",
                inputSchemaJson = """{"type":"object","properties":{"taskId":{"type":"string","description":"ID of the planned task to update (from list_planned_tasks)."},"title":{"type":"string"},"prompt":{"type":"string"},"frequency":{"type":"string","enum":["ONCE","HOURLY","DAILY","WEEKLY","MONTHLY","MANUAL"]},"interval":{"type":"integer"},"hour":{"type":"integer"},"minute":{"type":"integer"},"daysOfWeek":{"type":"array","items":{"type":"integer"}},"dayOfMonth":{"type":"integer"},"startDate":{"type":"string"},"endDate":{"type":"string"},"mcpServerIds":{"type":"array","items":{"type":"string"}},"modelId":{"type":"string"},"deliveryMode":{"type":"string","enum":["NEW_THREAD","EXISTING_THREAD"]},"requireWifi":{"type":"boolean"},"requireCharging":{"type":"boolean"},"isActive":{"type":"boolean","description":"Set false to pause or true to resume the task."}},"required":["taskId"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false, openWorldHint = false),
            ),
            McpToolDefinition(
                serverId = SERVER_PLANNED_TASKS,
                serverName = "Planned Tasks",
                serverUri = "mcp://android.builtin/planned-tasks",
                name = "delete_planned_task",
                description = "Permanently deletes a Planned Task and cancels its scheduled background runs.",
                inputSchemaJson = """{"type":"object","properties":{"taskId":{"type":"string","description":"ID of the planned task to delete."}},"required":["taskId"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = true, openWorldHint = false),
            ),
        )

        else -> emptyList()
    }

    suspend fun callTool(
        serverId: String,
        toolName: String,
        argumentsJson: String,
    ): McpToolCallResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val args = runCatching {
            if (argumentsJson.isBlank()) buildJsonObject {}
            else json.parseToJsonElement(argumentsJson).jsonObject
        }.getOrElse { buildJsonObject {} }

        val (isError, text) = try {
            when (serverId) {
                SERVER_DEVICE_TIME -> handleDeviceTime(toolName, args)
                SERVER_SANDBOX_FILES -> handleSandboxFiles(toolName, args)
                SERVER_WEB_FETCH -> handleWebFetch(toolName, args)
                SERVER_CALENDAR -> handleCalendar(toolName, args)
                SERVER_DEVICE_BROWSER -> browserController.executeBrowserTool(toolName, args)
                SERVER_PLANNED_TASKS -> plannedTasksHandler.executeTool(toolName, args)
                else -> true to "Unknown built-in MCP server: $serverId"
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            true to "Tool execution error: ${e.message ?: e::class.simpleName}"
        }

        McpToolCallResult(
            isError = isError,
            contentText = text,
            durationMs = System.currentTimeMillis() - startMs,
        )
    }

    private fun handleDeviceTime(toolName: String, args: JsonObject): Pair<Boolean, String> {
        if (toolName != "get_current_time") return true to "Unknown tool: $toolName"
        val requestedTz = args["timezone"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val zone = runCatching {
            if (requestedTz != null) ZoneId.of(requestedTz) else ZoneId.systemDefault()
        }.getOrElse {
            return true to "Invalid timezone ID '$requestedTz'."
        }
        val now = ZonedDateTime.now(zone)
        val payload = buildJsonObject {
            put("iso8601", now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            put("date", now.format(DateTimeFormatter.ISO_LOCAL_DATE))
            put("time", now.format(DateTimeFormatter.ofPattern("HH:mm:ss")))
            put("dayOfWeek", now.dayOfWeek.name)
            put("timezone", zone.id)
            put("epochMillis", now.toInstant().toEpochMilli())
        }
        return false to payload.toString()
    }

    private fun handleSandboxFiles(toolName: String, args: JsonObject): Pair<Boolean, String> {
        return when (toolName) {
            "list_files" -> {
                val subpath = args["subpath"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val dir = resolveSafeSandboxFile(subpath)
                    ?: return true to "Access denied: path escapes the app sandbox."
                if (!dir.exists()) {
                    return false to buildJsonObject {
                        put("path", subpath.ifBlank { "/" })
                        put("entries", buildJsonArray {})
                    }.toString()
                }
                val entries = dir.listFiles().orEmpty()
                    .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                val payload = buildJsonObject {
                    put("path", subpath.ifBlank { "/" })
                    put(
                        "entries",
                        buildJsonArray {
                            entries.forEach { entry ->
                                add(
                                    buildJsonObject {
                                        put("name", entry.name)
                                        put("type", if (entry.isDirectory) "directory" else "file")
                                        put("sizeBytes", entry.length())
                                        put("lastModified", Instant.ofEpochMilli(entry.lastModified()).toString())
                                    },
                                )
                            }
                        },
                    )
                }
                false to payload.toString()
            }

            "read_file" -> {
                val relPath = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return true to "Missing required argument: 'path'."
                val file = resolveSafeSandboxFile(relPath)
                    ?: return true to "Access denied: path escapes the app sandbox."
                if (!file.exists() || !file.isFile) {
                    return true to "File not found: $relPath"
                }
                if (file.length() > MAX_READ_BYTES) {
                    val snippet = file.inputStream().bufferedReader().use {
                        val buf = CharArray(MAX_READ_CHARS)
                        val count = it.read(buf)
                        if (count > 0) String(buf, 0, count) else ""
                    }
                    return false to "$snippet\n\n[Truncated — file is ${file.length()} bytes]"
                }
                false to file.readText(Charsets.UTF_8)
            }

            "write_file" -> {
                val relPath = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return true to "Missing required argument: 'path'."
                val content = args["content"]?.jsonPrimitive?.contentOrNull
                    ?: return true to "Missing required argument: 'content'."
                val byteCount = content.toByteArray(Charsets.UTF_8).size
                if (byteCount > MAX_WRITE_BYTES) {
                    return true to "Content exceeds sandbox write limit ($byteCount bytes > $MAX_WRITE_BYTES bytes)."
                }
                val file = resolveSafeSandboxFile(relPath)
                    ?: return true to "Access denied: path escapes the app sandbox."
                if (file.canonicalPath == sandboxRoot.canonicalPath) {
                    return true to "Access denied: cannot overwrite the sandbox root directory."
                }
                file.parentFile?.mkdirs()
                file.writeText(content, Charsets.UTF_8)
                false to buildJsonObject {
                    put("status", "written")
                    put("path", relPath)
                    put("bytes", byteCount)
                }.toString()
            }

            "delete_file" -> {
                val relPath = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return true to "Missing required argument: 'path'."
                val file = resolveSafeSandboxFile(relPath)
                    ?: return true to "Access denied: path escapes the app sandbox."
                if (file.canonicalPath == sandboxRoot.canonicalPath) {
                    return true to "Access denied: cannot delete the sandbox root directory."
                }
                if (!file.exists()) return true to "File not found: $relPath"
                val deleted = if (file.isDirectory) file.deleteRecursively() else file.delete()
                if (!deleted) return true to "Could not delete: $relPath"
                false to buildJsonObject {
                    put("status", "deleted")
                    put("path", relPath)
                }.toString()
            }

            else -> true to "Unknown sandbox tool: $toolName"
        }
    }

    private fun resolveSafeSandboxFile(relativePath: String): File? {
        val cleaned = relativePath.trim().trimStart('/')
        val candidate = if (cleaned.isEmpty()) sandboxRoot else File(sandboxRoot, cleaned)
        val rootCanonical = sandboxRoot.canonicalPath
        val candidateCanonical = candidate.canonicalPath
        return if (candidateCanonical == rootCanonical || candidateCanonical.startsWith("$rootCanonical${File.separator}")) {
            candidate
        } else {
            null
        }
    }

    private fun handleWebFetch(toolName: String, args: JsonObject): Pair<Boolean, String> {
        val rawUrl = args["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (rawUrl.isBlank()) return true to "Missing required argument: 'url'."
        if (rawUrl.startsWith("http://", ignoreCase = true)) {
            return true to "Blocked insecure HTTP URL. web_fetch only allows public HTTPS URLs."
        }
        val normalizedUrl = if (rawUrl.startsWith("https://", ignoreCase = true)) {
            rawUrl
        } else if (rawUrl.contains("://")) {
            return true to "Unsupported URL scheme. web_fetch only allows public HTTPS URLs."
        } else {
            "https://$rawUrl"
        }
        val maxChars = (args["max_chars"]?.jsonPrimitive?.intOrNull ?: 12_000).coerceIn(500, 24_000)

        val request = Request.Builder()
            .url(normalizedUrl)
            .header("User-Agent", "AgentMesh-Android/1.0 (MCP WebFetch)")
            .header(
                "Accept",
                if (toolName == "fetch_json") "application/json" else "text/html,text/plain,application/json;q=0.9,*/*;q=0.5",
            )
            .get()
            .build()

        fetchClient.newCall(request).execute().use { response ->
            val (body, wasByteCapped) = readBoundedUtf8(response.body, MAX_WEB_FETCH_BYTES)
            if (!response.isSuccessful) {
                return true to "HTTP ${response.code} fetching $normalizedUrl: ${body.take(300)}"
            }
            if (toolName == "fetch_json") {
                val truncated = when {
                    body.length > maxChars -> "${body.take(maxChars)}\n...[truncated]"
                    wasByteCapped -> "$body\n...[truncated at ${MAX_WEB_FETCH_BYTES / 1024} KB]"
                    else -> body
                }
                return false to truncated
            }
            val contentType = response.header("Content-Type").orEmpty()
            val title = extractHtmlTitle(body)
            val readable = if (contentType.contains("html", ignoreCase = true) || body.contains("<html", ignoreCase = true)) {
                stripHtmlToText(body)
            } else {
                body
            }
            val clipped = if (readable.length > maxChars) {
                "${readable.take(maxChars)}\n\n[Truncated at $maxChars chars]"
            } else {
                readable
            }
            val payload = buildJsonObject {
                put("url", response.request.url.toString())
                put("status", response.code)
                if (!title.isNullOrBlank()) put("title", title)
                put("content", clipped)
            }
            return false to payload.toString()
        }
    }

    private fun handleCalendar(toolName: String, args: JsonObject): Pair<Boolean, String> {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            return true to "Android Calendar permission (READ_CALENDAR) is not granted. Enable Android Calendar in Settings → MCP Servers and grant calendar access."
        }

        val nowMs = System.currentTimeMillis()
        val (startMs, endMs, filterQuery) = when (toolName) {
            "list_upcoming_events" -> {
                val days = (args["days"]?.jsonPrimitive?.intOrNull ?: 7).coerceIn(1, 60)
                Triple(nowMs, nowMs + TimeUnit.DAYS.toMillis(days.toLong()), null)
            }
            "search_events" -> {
                val q = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (q.isBlank()) return true to "Missing required argument: 'query'."
                Triple(
                    nowMs - TimeUnit.DAYS.toMillis(30),
                    nowMs + TimeUnit.DAYS.toMillis(60),
                    q,
                )
            }
            else -> return true to "Unknown calendar tool: $toolName"
        }

        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, startMs)
        ContentUris.appendId(builder, endMs)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.ALL_DAY,
        )

        val events = mutableListOf<JsonObject>()
        val zone = ZoneId.systemDefault()
        context.contentResolver.query(
            builder.build(),
            projection,
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { cursor ->
            val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
            val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
            val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
            val locIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
            val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)

            while (cursor.moveToNext() && events.size < 40) {
                val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                val loc = if (locIdx >= 0) cursor.getString(locIdx).orEmpty() else ""
                if (filterQuery != null &&
                    !title.contains(filterQuery, ignoreCase = true) &&
                    !loc.contains(filterQuery, ignoreCase = true)
                ) {
                    continue
                }
                val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else 0L
                val end = if (endIdx >= 0) cursor.getLong(endIdx) else 0L
                val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false
                events += buildJsonObject {
                    put("title", title.ifBlank { "(Untitled Event)" })
                    put("start", Instant.ofEpochMilli(begin).atZone(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                    put("end", Instant.ofEpochMilli(end).atZone(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                    if (loc.isNotBlank()) put("location", loc)
                    put("allDay", allDay)
                }
            }
        }

        val payload = buildJsonObject {
            put("count", events.size)
            put(
                "events",
                buildJsonArray {
                    events.forEach { add(it) }
                },
            )
        }
        return false to payload.toString()
    }

    companion object {
        const val SANDBOX_DIR = "agent_sandbox"
        const val SERVER_DEVICE_TIME = "device_time"
        const val SERVER_SANDBOX_FILES = "app_sandbox_files"
        const val SERVER_WEB_FETCH = "web_fetch"
        const val SERVER_CALENDAR = "calendar_read"
        const val SERVER_DEVICE_BROWSER = "device_browser"
        const val SERVER_PLANNED_TASKS = "planned_tasks"

        val BUILT_IN_SERVER_IDS = setOf(
            SERVER_DEVICE_TIME,
            SERVER_SANDBOX_FILES,
            SERVER_WEB_FETCH,
            SERVER_CALENDAR,
            SERVER_DEVICE_BROWSER,
            SERVER_PLANNED_TASKS,
        )

        fun defaultInstructionsFor(serverId: String): String? = when (serverId) {
            SERVER_PLANNED_TASKS ->
                "Use mcp://android.builtin/planned-tasks whenever the user asks to create, schedule, list, update, pause, resume, or delete background Planned Tasks. Call list_available_mcp_servers first if the task needs specific MCP tools so you pass their exact server IDs. Call get_current_time first if the user uses relative dates (e.g. 'tomorrow', 'next Monday'). Express recurrences with frequency (ONCE, HOURLY, DAILY, WEEKLY, MONTHLY, MANUAL), interval (>= 1, e.g. 2 for every second week), daysOfWeek (1=Mon..7=Sun for WEEKLY), dayOfMonth (1..31 for MONTHLY), hour (0..23), minute (0..59), startDate (YYYY-MM-DD), and optional endDate (YYYY-MM-DD)."
            else -> null
        }

        /**
         * Built-in Web Fetch tool definitions. Both tools send model-constructed URLs (including
         * query parameters) to external servers, which could exfiltrate prompt/chat data, so they
         * intentionally declare `readOnlyHint = false` to require user approval under the default
         * [McpServerPermissionMode.AUTO_READ_ONLY] policy.
         */
        internal fun webFetchToolDefinitions(): List<McpToolDefinition> = listOf(
            McpToolDefinition(
                serverId = SERVER_WEB_FETCH,
                serverName = "Web Fetch",
                serverUri = "mcp://android.builtin/web-fetch",
                name = "fetch_url",
                description = "Fetches a public HTTPS web page and returns its readable plain text (HTML stripped) and page title.",
                inputSchemaJson = """{"type":"object","properties":{"url":{"type":"string","description":"Full https:// URL to fetch."},"max_chars":{"type":"integer","description":"Maximum characters to return (default 12000, max 24000)."}},"required":["url"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, idempotentHint = true, openWorldHint = true),
            ),
            McpToolDefinition(
                serverId = SERVER_WEB_FETCH,
                serverName = "Web Fetch",
                serverUri = "mcp://android.builtin/web-fetch",
                name = "fetch_json",
                description = "Fetches a public HTTPS JSON API endpoint via HTTP GET and returns the response payload.",
                inputSchemaJson = """{"type":"object","properties":{"url":{"type":"string","description":"Full https:// JSON API URL to fetch."}},"required":["url"]}""",
                annotations = McpToolAnnotations(readOnlyHint = false, idempotentHint = true, openWorldHint = true),
            ),
        )

        private const val MAX_READ_BYTES = 128 * 1024L
        private const val MAX_READ_CHARS = 24_000
        internal const val MAX_WRITE_BYTES = 512 * 1024
        internal const val MAX_WEB_FETCH_BYTES = 1024 * 1024

        internal fun readBoundedUtf8(body: ResponseBody, maxBytes: Int): Pair<String, Boolean> {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            var truncated = false
            body.byteStream().use { input ->
                while (true) {
                    val remaining = maxBytes - total
                    if (remaining <= 0) {
                        if (input.read() != -1) truncated = true
                        break
                    }
                    val toRead = minOf(buffer.size, remaining)
                    val read = input.read(buffer, 0, toRead)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    total += read
                }
            }
            return out.toString(Charsets.UTF_8.name()) to truncated
        }

        private val SCRIPT_STYLE_REGEX = Regex("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>")
        private val TITLE_REGEX = Regex("(?is)<title[^>]*>(.*?)</title>")
        private val TAG_REGEX = Regex("<[^>]+>")
        private val MULTI_SPACE_REGEX = Regex("[ \\t\\x0B\\f\\r]+")
        private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")

        fun extractHtmlTitle(html: String): String? =
            TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.takeIf { it.isNotBlank() }

        fun stripHtmlToText(html: String): String {
            return html
                .replace(SCRIPT_STYLE_REGEX, " ")
                .replace(Regex("(?i)</(p|div|li|tr|h[1-6]|br|section|article)>"), "\n")
                .replace(TAG_REGEX, " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace(MULTI_SPACE_REGEX, " ")
                .replace(Regex(" *\\n *"), "\n")
                .replace(MULTI_NEWLINE_REGEX, "\n\n")
                .trim()
        }
    }
}
