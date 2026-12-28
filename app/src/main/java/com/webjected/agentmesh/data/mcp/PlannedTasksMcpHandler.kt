package com.webjected.agentmesh.data.mcp

import com.webjected.agentmesh.data.local.db.McpServerDao
import com.webjected.agentmesh.data.local.db.McpServerEntity
import com.webjected.agentmesh.data.local.db.ScheduledTaskDao
import com.webjected.agentmesh.data.local.db.ScheduledTaskEntity
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.worker.TaskFrequency
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import com.webjected.agentmesh.data.worker.TaskScheduler
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Built-in MCP tool handler for `mcp://android.builtin/planned-tasks` allowing LLMs in chat
 * to inspect, create, update, pause/resume, and delete background Planned Tasks.
 */
class PlannedTasksMcpHandler(
    private val scheduledTaskDao: ScheduledTaskDao,
    private val mcpServerDao: McpServerDao,
    private val settingsDataStore: SettingsDataStore,
    private val taskScheduler: TaskScheduler,
    private val json: Json,
) {
    suspend fun executeTool(
        toolName: String,
        args: JsonObject,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Pair<Boolean, String> = when (toolName) {
        "list_planned_tasks" -> handleListTasks(nowMillis, zoneId)
        "list_available_mcp_servers" -> handleListMcpServers()
        "create_planned_task" -> handleCreateTask(args, nowMillis, zoneId)
        "update_planned_task" -> handleUpdateTask(args, nowMillis, zoneId)
        "delete_planned_task" -> handleDeleteTask(args)
        else -> true to "Unknown planned_tasks tool: $toolName"
    }

    private suspend fun handleListTasks(nowMillis: Long, zoneId: ZoneId): Pair<Boolean, String> {
        val tasks = scheduledTaskDao.getAllTasksSync()
        val serverNameById = mcpServerDao.getAllSync().associate { it.id to it.name }
        val payload = buildJsonObject {
            put("count", tasks.size)
            put(
                "tasks",
                buildJsonArray {
                    tasks.forEach { entity ->
                        add(taskToJson(entity, serverNameById, nowMillis, zoneId))
                    }
                },
            )
        }
        return false to payload.toString()
    }

    private suspend fun handleListMcpServers(): Pair<Boolean, String> {
        val servers = mcpServerDao.getAllSync()
        val payload = buildJsonObject {
            put("count", servers.size)
            put(
                "servers",
                buildJsonArray {
                    servers.forEach { server ->
                        add(
                            buildJsonObject {
                                put("id", server.id)
                                put("name", server.name)
                                put("enabled", server.enabled)
                                put("isBuiltIn", server.isBuiltIn)
                                put("toolCount", server.toolCount)
                                put("permissionMode", server.permissionMode)
                            },
                        )
                    }
                },
            )
        }
        return false to payload.toString()
    }

    private suspend fun handleCreateTask(
        args: JsonObject,
        nowMillis: Long,
        zoneId: ZoneId,
    ): Pair<Boolean, String> {
        val title = args.string("title")?.trim().orEmpty()
        val prompt = args.string("prompt")?.trim().orEmpty()
        if (title.isEmpty()) return true to "Missing required parameter 'title'."
        if (prompt.isEmpty()) return true to "Missing required parameter 'prompt'."

        val freqRaw = args.string("frequency")?.trim().orEmpty()
        val frequency = parseFrequency(freqRaw)
            ?: return true to "Invalid 'frequency' ('$freqRaw'). Expected one of: ONCE, HOURLY, DAILY, WEEKLY, MONTHLY, MANUAL."

        val spec = parseScheduleSpec(
            args = args,
            frequency = frequency,
            base = null,
            defaultWeekdays = freqRaw.equals("WEEKDAYS", ignoreCase = true),
        )
        if (spec.frequency == TaskFrequency.ONCE && spec.computeNextRun(nowMillis, zoneId) == null) {
            return true to "The selected one-time date & time (${spec.formatSummary()}) is in the past. Call get_current_time and choose a future date/time."
        }

        val allServers = mcpServerDao.getAllSync()
        val resolvedMcpIds = resolveMcpServerIds(args["mcpServerIds"], allServers)
            ?: allServers
                // Web Fetch runs unattended once selected, so it must be named and thus visible in the approval card.
                .filter {
                    it.enabled && it.id != LocalMcpToolProvider.SERVER_PLANNED_TASKS &&
                        it.id != LocalMcpToolProvider.SERVER_WEB_FETCH
                }
                .map { it.id }

        val activeModelId = settingsDataStore.settingsFlow.first().activeModelId
        val modelId = args.string("modelId")?.trim()?.takeIf { it.isNotEmpty() } ?: activeModelId
        val isLocal = modelId.startsWith("local::")
        val requireWifi = args.bool("requireWifi") ?: !isLocal
        val requireCharging = (args.bool("requireCharging") ?: isLocal) || isLocal
        val deliveryMode = if (args.string("deliveryMode").equals("EXISTING_THREAD", ignoreCase = true)) {
            "EXISTING_THREAD"
        } else {
            "NEW_THREAD"
        }
        val isActive = args.bool("isActive") ?: true

        val entity = ScheduledTaskEntity(
            id = UUID.randomUUID().toString(),
            name = title,
            prompt = prompt,
            modelId = modelId,
            enabledMcpServerIdsJson = json.encodeToString(resolvedMcpIds),
            cadenceType = spec.toLegacyCadenceType(),
            scheduleLabel = spec.formatSummary(),
            triggerHour = spec.hour,
            triggerMinute = spec.minute,
            triggerDayOfWeek = spec.daysOfWeek.firstOrNull() ?: spec.dayOfMonth,
            scheduleConfigJson = spec.toJson(json),
            requireUnmeteredWifi = requireWifi,
            requireCharging = requireCharging,
            isActive = isActive,
            deliveryMode = deliveryMode,
            targetConversationId = null,
            lastRunStatus = if (isActive) "READY" else "PAUSED",
        )

        scheduledTaskDao.upsertTask(entity)
        if (isActive) {
            taskScheduler.scheduleTask(entity, nowMillis)
        }

        val serverNameById = allServers.associate { it.id to it.name }
        val payload = buildJsonObject {
            put("status", "created")
            put("task", taskToJson(entity, serverNameById, nowMillis, zoneId))
        }
        return false to payload.toString()
    }

    private suspend fun handleUpdateTask(
        args: JsonObject,
        nowMillis: Long,
        zoneId: ZoneId,
    ): Pair<Boolean, String> {
        val taskId = args.string("taskId")?.trim().orEmpty()
        if (taskId.isEmpty()) return true to "Missing required parameter 'taskId'."
        val existing = scheduledTaskDao.getTaskById(taskId)
            ?: return true to "Planned task not found for taskId='$taskId'."

        val existingSpec = TaskScheduleSpec.fromEntity(existing, json)
        val freqRaw = args.string("frequency")?.trim()
        val frequency = freqRaw?.takeIf { it.isNotEmpty() }?.let { raw ->
            parseFrequency(raw) ?: return true to "Invalid 'frequency' ('$raw')."
        } ?: existingSpec.frequency

        val updatedSpec = parseScheduleSpec(
            args = args,
            frequency = frequency,
            base = existingSpec,
            defaultWeekdays = freqRaw.equals("WEEKDAYS", ignoreCase = true),
        )
        val isActive = args.bool("isActive") ?: existing.isActive
        if (isActive && updatedSpec.frequency == TaskFrequency.ONCE && updatedSpec.computeNextRun(nowMillis, zoneId) == null) {
            return true to "The updated one-time date & time (${updatedSpec.formatSummary()}) is in the past."
        }

        val allServers = mcpServerDao.getAllSync()
        val existingMcpIds = runCatching {
            json.decodeFromString<List<String>>(existing.enabledMcpServerIdsJson)
        }.getOrDefault(emptyList())
        val updatedMcpIds = resolveMcpServerIds(args["mcpServerIds"], allServers) ?: existingMcpIds

        val updatedModelId = args.string("modelId")?.trim()?.takeIf { it.isNotEmpty() } ?: existing.modelId
        val isLocal = updatedModelId.startsWith("local::")
        val updatedDelivery = args.string("deliveryMode")?.let {
            if (it.equals("EXISTING_THREAD", ignoreCase = true)) "EXISTING_THREAD" else "NEW_THREAD"
        } ?: existing.deliveryMode

        val updated = existing.copy(
            name = args.string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: existing.name,
            prompt = args.string("prompt")?.trim()?.takeIf { it.isNotEmpty() } ?: existing.prompt,
            modelId = updatedModelId,
            enabledMcpServerIdsJson = json.encodeToString(updatedMcpIds),
            cadenceType = updatedSpec.toLegacyCadenceType(),
            scheduleLabel = updatedSpec.formatSummary(),
            triggerHour = updatedSpec.hour,
            triggerMinute = updatedSpec.minute,
            triggerDayOfWeek = updatedSpec.daysOfWeek.firstOrNull() ?: updatedSpec.dayOfMonth,
            scheduleConfigJson = updatedSpec.toJson(json),
            requireUnmeteredWifi = args.bool("requireWifi") ?: existing.requireUnmeteredWifi,
            requireCharging = (args.bool("requireCharging") ?: existing.requireCharging) || isLocal,
            isActive = isActive,
            deliveryMode = updatedDelivery,
            lastRunStatus = if (isActive) existing.lastRunStatus ?: "READY" else "PAUSED",
        )

        scheduledTaskDao.upsertTask(updated)
        if (isActive) {
            taskScheduler.scheduleTask(updated, nowMillis)
        } else {
            taskScheduler.cancelScheduled(updated.id)
        }

        val serverNameById = allServers.associate { it.id to it.name }
        val payload = buildJsonObject {
            put("status", "updated")
            put("task", taskToJson(updated, serverNameById, nowMillis, zoneId))
        }
        return false to payload.toString()
    }

    private suspend fun handleDeleteTask(args: JsonObject): Pair<Boolean, String> {
        val taskId = args.string("taskId")?.trim().orEmpty()
        if (taskId.isEmpty()) return true to "Missing required parameter 'taskId'."
        val existing = scheduledTaskDao.getTaskById(taskId)
            ?: return true to "Planned task not found for taskId='$taskId'."

        taskScheduler.cancelAllForTask(taskId)
        scheduledTaskDao.deleteTask(taskId)
        val payload = buildJsonObject {
            put("status", "deleted")
            put("taskId", taskId)
            put("title", existing.name)
        }
        return false to payload.toString()
    }

    private fun parseScheduleSpec(
        args: JsonObject,
        frequency: TaskFrequency,
        base: TaskScheduleSpec?,
        defaultWeekdays: Boolean = false,
    ): TaskScheduleSpec {
        val interval = args.int("interval") ?: base?.interval ?: 1
        val hour = args.int("hour") ?: base?.hour ?: 8
        val minute = args.int("minute") ?: base?.minute ?: 0
        val parsedDays = (args["daysOfWeek"] as? JsonArray)?.mapNotNull { el ->
            (el as? JsonPrimitive)?.contentOrNull?.let(TaskScheduleSpec::parseDayOfWeekToken)
        }
        val daysOfWeek = parsedDays
            ?: if (defaultWeekdays) TaskScheduleSpec.WEEKDAY_ISO_DAYS else base?.daysOfWeek.orEmpty()
        val dayOfMonth = args.int("dayOfMonth") ?: base?.dayOfMonth
        val startDateIso = if ("startDate" in args) {
            args.string("startDate")?.takeIf { it.isNotBlank() }
        } else {
            base?.startDateIso
        }
        val endDateIso = if ("endDate" in args) {
            args.string("endDate")?.takeIf { it.isNotBlank() }
        } else {
            base?.endDateIso
        }
        return TaskScheduleSpec(
            frequency = frequency,
            interval = interval,
            hour = hour,
            minute = minute,
            daysOfWeek = daysOfWeek,
            dayOfMonth = dayOfMonth,
            startDateIso = startDateIso,
            endDateIso = endDateIso,
        ).normalized().withStableHourlyAnchor()
    }

    private fun resolveMcpServerIds(
        rawElement: JsonElement?,
        allServers: List<McpServerEntity>,
    ): List<String>? {
        val arr = rawElement as? JsonArray ?: return null
        val requested = arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        return requested.mapNotNull { token ->
            allServers.firstOrNull { it.id.equals(token, ignoreCase = true) }?.id
                ?: allServers.firstOrNull { it.name.equals(token, ignoreCase = true) }?.id
        }.distinct()
    }

    private fun taskToJson(
        entity: ScheduledTaskEntity,
        serverNameById: Map<String, String>,
        nowMillis: Long,
        zoneId: ZoneId,
    ): JsonObject {
        val spec = TaskScheduleSpec.fromEntity(entity, json)
        val nextRun = spec.computeNextRun(nowMillis, zoneId)
        val mcpIds = runCatching {
            json.decodeFromString<List<String>>(entity.enabledMcpServerIdsJson)
        }.getOrDefault(emptyList())

        return buildJsonObject {
            put("id", entity.id)
            put("title", entity.name)
            put("prompt", entity.prompt)
            put("scheduleSummary", spec.formatSummary())
            put("nextRun", spec.formatNextRun(nowMillis, zoneId))
            if (nextRun != null) {
                put("nextRunIso", nextRun.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            }
            put("frequency", spec.frequency.name)
            put("interval", spec.interval)
            put("hour", spec.hour)
            put("minute", spec.minute)
            put("daysOfWeek", buildJsonArray { spec.daysOfWeek.forEach { add(JsonPrimitive(it)) } })
            spec.dayOfMonth?.let { put("dayOfMonth", it) }
            spec.startDateIso?.let { put("startDate", it) }
            spec.endDateIso?.let { put("endDate", it) }
            put("modelId", entity.modelId)
            put("deliveryMode", entity.deliveryMode)
            put("requireWifi", entity.requireUnmeteredWifi)
            put("requireCharging", entity.requireCharging)
            put("isActive", entity.isActive)
            entity.lastRunStatus?.let { put("lastRunStatus", it) }
            put(
                "mcpServers",
                buildJsonArray {
                    mcpIds.forEach { id ->
                        add(
                            buildJsonObject {
                                put("id", id)
                                put("name", serverNameById[id] ?: id)
                            },
                        )
                    }
                },
            )
        }
    }

    private fun parseFrequency(raw: String): TaskFrequency? = when (raw.uppercase(Locale.US)) {
        "ONCE", "ONE_TIME", "ONETIME" -> TaskFrequency.ONCE
        "HOURLY" -> TaskFrequency.HOURLY
        "DAILY" -> TaskFrequency.DAILY
        "WEEKLY", "WEEKDAYS" -> TaskFrequency.WEEKLY
        "MONTHLY" -> TaskFrequency.MONTHLY
        "MANUAL" -> TaskFrequency.MANUAL
        else -> null
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
    private fun JsonObject.bool(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull
}
