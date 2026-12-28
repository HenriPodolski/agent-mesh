package com.webjected.agentmesh.data.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.browser.BrowserGuardrails
import com.webjected.agentmesh.data.chat.ChatSessionManager
import com.webjected.agentmesh.data.chat.PersistedToolCall
import com.webjected.agentmesh.data.local.db.ConversationDao
import com.webjected.agentmesh.data.local.db.ConversationEntity
import com.webjected.agentmesh.data.local.db.LocalModelDao
import com.webjected.agentmesh.data.local.db.MessageDao
import com.webjected.agentmesh.data.local.db.MessageEntity
import com.webjected.agentmesh.data.local.db.ProviderConfigDao
import com.webjected.agentmesh.data.local.db.ScheduledTaskDao
import com.webjected.agentmesh.data.local.db.TaskRunLogEntity
import com.webjected.agentmesh.data.local.llm.LiteRtLmClient
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.KeyVaultKeys
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.McpServerPermissionMode
import com.webjected.agentmesh.data.mcp.McpSessionDiscovery
import com.webjected.agentmesh.data.remote.llm.AnthropicLlmClient
import com.webjected.agentmesh.data.remote.llm.LlmMessage
import com.webjected.agentmesh.data.remote.llm.LlmRequest
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import com.webjected.agentmesh.data.remote.llm.LlmToolCall
import com.webjected.agentmesh.data.remote.llm.LlmToolDefinition
import com.webjected.agentmesh.data.remote.llm.LlmToolResult
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import com.webjected.agentmesh.data.remote.llm.ProviderNetworkOptions
import com.webjected.agentmesh.data.text.AppText
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TaskToolTraceRecord(
    val toolUri: String,
    val latencyMs: Long,
    val status: String,
)

/**
 * Headless background agent runner executed by WorkManager for Scheduled & On-Demand Planned Tasks.
 * - Promotes to `ForegroundService` (`dataSync`) for reliable execution.
 * - Enforces headless MCP tool safety (auto-denies unapproved write/destructive calls and logs why).
 * - Creates a persistent `Scheduled` conversation thread, saves a [TaskRunLogEntity], and fires
 *   a notification deep-linking straight to the resulting thread.
 */
@HiltWorker
class ScheduledTaskWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val scheduledTaskDao: ScheduledTaskDao,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val providerConfigDao: ProviderConfigDao,
    private val localModelDao: LocalModelDao,
    private val keyVault: KeyVault,
    private val settingsDataStore: SettingsDataStore,
    private val mcpManager: McpManager,
    private val anthropicClient: AnthropicLlmClient,
    private val openAiClient: OpenAiCompatibleLlmClient,
    private val liteRtLmClient: LiteRtLmClient,
    private val notificationManager: TaskNotificationManager,
    private val taskScheduler: TaskScheduler,
    private val tolerantJson: TolerantJson,
    private val json: Json,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return@withContext Result.failure()
        val triggerType = inputData.getString(KEY_TRIGGER_TYPE) ?: "SCHEDULED"
        val task = scheduledTaskDao.getTaskById(taskId) ?: return@withContext Result.success()

        if (triggerType == "SCHEDULED" && !task.isActive) {
            return@withContext Result.success()
        }

        val startMs = System.currentTimeMillis()
        setForegroundSafe(task.name)
        scheduledTaskDao.updateRunStatus(taskId, startMs, "RUNNING")

        val settings = settingsDataStore.settingsFlow.first()
        val maxSteps = settings.maxMcpSteps.coerceIn(1, 12)
        val systemPrompt = settings.defaultSystemPrompt

        val allowedMcpIds = tolerantJson.decodeOrQuarantine<List<String>>(
            raw = task.enabledMcpServerIdsJson,
            sourceTag = "scheduled_tasks.enabledMcpServerIdsJson",
            fallback = emptyList(),
        ).toSet()

        val executedToolCalls = mutableListOf<PersistedToolCall>()
        val toolTraces = mutableListOf<TaskToolTraceRecord>()
        val contentBuilder = StringBuilder()
        var reportedTokens = 0
        var runError: String? = null

        try {
            val effectiveModelKey = resolveModelKeyForTask(task.modelId, settings.activeModelId)
            val parsedModel = ChatSessionManager.parseModelKey(effectiveModelKey)

            if (parsedModel.providerId == "local") {
                val localModel = localModelDao.getAllSync().firstOrNull {
                    it.id == parsedModel.rawModelId || it.name.equals(task.modelId, true)
                }
                val filePath = localModel?.localFilePath
                if (localModel == null || !localModel.installed || filePath.isNullOrBlank()) {
                    runError = AppText.get(R.string.task_error_model_missing, task.modelId.substringAfter("::"))
                } else {
                    val req = LlmRequest(
                        modelId = localModel.id,
                        systemPrompt = systemPrompt,
                        messages = listOf(LlmMessage("user", task.prompt)),
                    )
                    val requiredRamGb = com.webjected.agentmesh.data.local.llm.DeviceMemoryMonitor
                        .parseRamGbFromLabel(localModel.ramLabel)
                    liteRtLmClient.streamChat(req, filePath, requiredRamGb).collect { event ->
                        when (event) {
                            is LlmStreamEvent.ContentDelta -> contentBuilder.append(event.text)
                            is LlmStreamEvent.Usage -> reportedTokens += event.outputTokens
                            is LlmStreamEvent.Error -> runError = event.message
                            else -> Unit
                        }
                    }
                }
            } else {
                val provider = providerConfigDao.getById(parsedModel.providerId)
                if (provider == null) {
                    runError = AppText.get(R.string.task_error_no_provider, task.modelId.substringAfter("::"))
                } else {
                    val apiKey = keyVault.getSecret(KeyVaultKeys.providerApiKey(provider.id)).orEmpty()
                    val client = if (provider.providerType == "ANTHROPIC") anthropicClient else openAiClient

                    val discovery = if (allowedMcpIds.isNotEmpty()) {
                        runCatching { mcpManager.discoverActiveSession(allowRemote = true) }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrDefault(McpSessionDiscovery(emptyList(), emptyMap()))
                    } else {
                        McpSessionDiscovery(emptyList(), emptyMap())
                    }
                    val scopedTools = discovery.tools.filter { it.server.id in allowedMcpIds }
                    val scopedServerNames = scopedTools.map { it.server.name }.toSet()
                    val effectiveSystemPrompt = McpManager.appendServerInstructions(
                        baseSystemPrompt = systemPrompt,
                        instructionsByServer = discovery.serverInstructions.filterKeys { it in scopedServerNames },
                    )
                    val toolByQualified = scopedTools.associateBy { it.definition.qualifiedName }
                    val toolByRaw = scopedTools.associateBy { it.definition.name }
                    val llmToolDefs = scopedTools.map {
                        LlmToolDefinition(
                            name = it.definition.qualifiedName,
                            description = "[${it.server.name}] ${it.definition.description}",
                            inputSchemaJson = it.definition.inputSchemaJson,
                        )
                    }

                    val workingMessages = mutableListOf(LlmMessage("user", task.prompt))

                    for (step in 1..maxSteps) {
                        val stepContent = StringBuilder()
                        val stepCalls = mutableListOf<LlmToolCall>()
                        var stepErrored = false

                        val req = LlmRequest(
                            modelId = parsedModel.rawModelId,
                            systemPrompt = effectiveSystemPrompt,
                            messages = workingMessages.toList(),
                            tools = llmToolDefs,
                            extendedThinking = false,
                        )
                        val providerNetOpts = ProviderNetworkOptions(
                            allowSelfSignedTls = provider.allowSelfSignedTls,
                            forceHttp11 = provider.forceHttp11,
                        )
                        client.streamChat(req, provider.baseUrl, apiKey, providerNetOpts).collect { event ->
                            when (event) {
                                is LlmStreamEvent.ContentDelta -> {
                                    if (step > 1 && stepContent.isEmpty() && contentBuilder.isNotEmpty()) {
                                        contentBuilder.append("\n\n")
                                    }
                                    stepContent.append(event.text)
                                    contentBuilder.append(event.text)
                                }
                                is LlmStreamEvent.ToolCallRequested -> {
                                    stepCalls += LlmToolCall(event.callId, event.toolName, event.argumentsJson)
                                }
                                is LlmStreamEvent.Usage -> reportedTokens += event.outputTokens
                                is LlmStreamEvent.Error -> {
                                    stepErrored = true
                                    runError = event.message
                                }
                                else -> Unit
                            }
                        }

                        if (stepErrored || stepCalls.isEmpty()) break

                        val stepResults = mutableListOf<LlmToolResult>()
                        for (call in stepCalls) {
                            val resolved = toolByQualified[call.name] ?: toolByRaw[call.name]
                            if (resolved == null) {
                                val errText = "Tool '${call.name}' is not enabled for this scheduled task."
                                toolTraces += TaskToolTraceRecord("mcp://unknown · ${call.name}", 0L, "Blocked")
                                stepResults += LlmToolResult(call.id, call.name, errText, isError = true)
                                continue
                            }

                            val uriLabel = "${resolved.definition.serverUri} · ${resolved.definition.name}"

                            // Strictly block interactive WebView browser tools in headless WorkManager tasks
                            if (resolved.server.id == LocalMcpToolProvider.SERVER_DEVICE_BROWSER) {
                                val fgPayload = BrowserGuardrails.buildRequiresForegroundJson(resolved.definition.name)
                                executedToolCalls += PersistedToolCall(
                                    id = call.id,
                                    serverId = resolved.server.id,
                                    serverUri = uriLabel,
                                    toolName = resolved.definition.name,
                                    status = "DENIED",
                                    argsJson = call.argumentsJson,
                                    resultText = fgPayload,
                                )
                                toolTraces += TaskToolTraceRecord(uriLabel, 0L, "Requires Foreground")
                                stepResults += LlmToolResult(call.id, call.name, fgPayload, isError = true)
                                notificationManager.showBrowserRequiresForegroundNotification(task.id, task.name)
                                continue
                            }

                            val permMode = McpServerPermissionMode.fromStored(resolved.server.permissionMode)
                            val blockedHeadless = McpManager.requiresApproval(
                                permissionMode = permMode,
                                tool = resolved.definition,
                                // Selecting Web Fetch (GET only) in the task is the user's approval; "Always ask" still wins.
                                threadAllowedServerIds = if (permMode == McpServerPermissionMode.ALWAYS_ASK) {
                                    emptySet()
                                } else {
                                    setOf(LocalMcpToolProvider.SERVER_WEB_FETCH)
                                },
                                headlessMode = true,
                            )

                            if (blockedHeadless) {
                                val blockedMsg = "Blocked in headless background run (requires interactive approval; set server to Full Auto to allow unattended writes)."
                                executedToolCalls += PersistedToolCall(
                                    id = call.id,
                                    serverId = resolved.server.id,
                                    serverUri = uriLabel,
                                    toolName = resolved.definition.name,
                                    status = "DENIED",
                                    argsJson = call.argumentsJson,
                                    resultText = blockedMsg,
                                )
                                toolTraces += TaskToolTraceRecord(uriLabel, 0L, "Blocked")
                                stepResults += LlmToolResult(call.id, call.name, blockedMsg, isError = true)
                                continue
                            }

                            val toolResult = mcpManager.executeTool(resolved, call.argumentsJson)
                            executedToolCalls += PersistedToolCall(
                                id = call.id,
                                serverId = resolved.server.id,
                                serverUri = uriLabel,
                                toolName = resolved.definition.name,
                                status = if (toolResult.isError) "ERROR" else "SUCCESS",
                                latencyMs = toolResult.durationMs,
                                argsJson = call.argumentsJson,
                                resultText = toolResult.contentText,
                            )
                            toolTraces += TaskToolTraceRecord(
                                toolUri = uriLabel,
                                latencyMs = toolResult.durationMs,
                                status = if (toolResult.isError) "Error" else "Success",
                            )
                            stepResults += LlmToolResult(
                                callId = call.id,
                                toolName = call.name,
                                content = toolResult.contentText,
                                isError = toolResult.isError,
                            )
                        }

                        workingMessages += LlmMessage("assistant", stepContent.toString(), toolCalls = stepCalls)
                        workingMessages += LlmMessage("user", "", toolResults = stepResults)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            runError = AppText.forError(t)
        }

        val endMs = System.currentTimeMillis()
        val durationMs = (endMs - startMs).coerceAtLeast(1L)
        val finalText = contentBuilder.toString().trim()
        val succeeded = runError == null && finalText.isNotEmpty()
        val finalStatus = if (succeeded) "SUCCESS" else "FAILED"
        val finalTokens = reportedTokens.takeIf { it > 0 } ?: (finalText.length / 4)

        // Persist resulting conversation — either reusing a single recurring thread or spawning a new one
        val reuseThread = task.deliveryMode.equals("EXISTING_THREAD", ignoreCase = true)
        val existingTarget = if (reuseThread && !task.targetConversationId.isNullOrBlank()) {
            conversationDao.getById(task.targetConversationId)
        } else {
            null
        }
        val conversationId = if (existingTarget != null) {
            conversationDao.updateModelAndTimestamp(
                id = existingTarget.id,
                modelId = task.modelId,
                updatedAt = endMs,
            )
            existingTarget.id
        } else {
            val newId = UUID.randomUUID().toString()
            conversationDao.upsert(
                ConversationEntity(
                    id = newId,
                    title = task.name,
                    modelId = task.modelId,
                    isPinned = false,
                    isIncognito = false,
                    sourceTaskId = task.id,
                    createdAt = startMs,
                    updatedAt = endMs,
                ),
            )
            newId
        }
        messageDao.upsert(
            MessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = conversationId,
                role = "user",
                content = task.prompt,
                createdAt = startMs,
            ),
        )
        messageDao.upsert(
            MessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = conversationId,
                role = "assistant",
                content = finalText,
                toolCallsJson = if (executedToolCalls.isNotEmpty()) json.encodeToString(executedToolCalls) else null,
                telemetry = "${AppText.get(R.string.drawer_scheduled_badge)} · ${"%.1f".format(durationMs / 1000f)}s · ${task.modelId.substringAfter("::")}",
                errorMessage = runError,
                status = if (succeeded) "COMPLETED" else "ERROR",
                createdAt = endMs,
            ),
        )

        val summary = if (succeeded) {
            finalText.replace(Regex("\\s+"), " ").take(240)
        } else {
            runError ?: AppText.get(R.string.task_no_output)
        }

        scheduledTaskDao.insertLog(
            TaskRunLogEntity(
                id = UUID.randomUUID().toString(),
                taskId = task.id,
                conversationId = conversationId,
                triggerType = triggerType,
                status = finalStatus,
                durationMs = durationMs,
                tokenCount = finalTokens,
                toolTraceJson = if (toolTraces.isNotEmpty()) json.encodeToString(toolTraces) else null,
                summary = summary,
                errorMessage = runError,
                executedAt = endMs,
            ),
        )
        if (reuseThread && task.targetConversationId != conversationId) {
            // Targeted update: `task` was read before the run, so writing it back would undo later edits.
            scheduledTaskDao.setTargetConversation(task.id, conversationId)
        }
        scheduledTaskDao.updateRunStatus(task.id, endMs, finalStatus)

        // Chain the next exact execution for recurring scheduled tasks; auto-complete one-time or ended tasks
        if (triggerType == "SCHEDULED") {
            val latest = scheduledTaskDao.getTaskById(task.id)
            if (latest != null && latest.isActive) {
                val spec = TaskScheduleSpec.fromEntity(latest, json)
                if (spec.frequency == TaskFrequency.ONCE) {
                    scheduledTaskDao.setActive(latest.id, false, finalStatus)
                } else {
                    val enqueuedNext = taskScheduler.scheduleTask(latest, nowMillis = endMs + 1_000L)
                    if (!enqueuedNext) {
                        scheduledTaskDao.setActive(latest.id, false, finalStatus)
                    }
                }
            }
        }

        notificationManager.showTaskResultNotification(
            taskId = task.id,
            taskName = task.name,
            summary = summary,
            isError = !succeeded,
            conversationId = conversationId,
        )

        if (succeeded) Result.success() else Result.failure()
    }

    private suspend fun resolveModelKeyForTask(taskModelId: String, fallbackActiveModelId: String): String {
        if (taskModelId.contains("::")) return taskModelId
        // Match by local model name/id if user picked a label
        val localMatch = localModelDao.getAllSync().firstOrNull {
            it.id == taskModelId || it.name.equals(taskModelId, true) || it.shortName.equals(taskModelId, true)
        }
        if (localMatch != null) return ChatSessionManager.buildModelKey("local", localMatch.id)

        // Otherwise fall back to the active configured BYOK model
        if (fallbackActiveModelId.contains("::")) return fallbackActiveModelId
        val firstProvider = providerConfigDao.getAllSync().firstOrNull { it.isVerified }
        if (firstProvider != null) {
            val firstModel = tolerantJson.decodeOrQuarantine<List<String>>(
                raw = firstProvider.availableModelsJson,
                sourceTag = "provider_configs.availableModelsJson",
                fallback = emptyList(),
            ).firstOrNull()
            if (!firstModel.isNullOrBlank()) {
                return ChatSessionManager.buildModelKey(firstProvider.id, firstModel)
            }
        }
        return taskModelId
    }

    private suspend fun setForegroundSafe(taskName: String) {
        val notification = notificationManager.buildTaskRunningNotification(taskName)
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                TaskNotificationManager.NOTIFICATION_ID_TASK_RUNNING,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(TaskNotificationManager.NOTIFICATION_ID_TASK_RUNNING, notification)
        }
        runCatching { setForeground(info) }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_TRIGGER_TYPE = "trigger_type"
    }
}
