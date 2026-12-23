package com.webjected.agentmesh.data.chat

import android.content.Context
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.attachments.AttachmentKind
import com.webjected.agentmesh.data.attachments.AttachmentManager
import com.webjected.agentmesh.data.attachments.ContextBudgetEstimator
import com.webjected.agentmesh.data.attachments.PendingAttachment
import com.webjected.agentmesh.data.browser.BrowserGuardrails
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.browser.DomainApprovalDecision
import com.webjected.agentmesh.data.images.DiscoveredImageModel
import com.webjected.agentmesh.data.images.GeneratedImageStore
import com.webjected.agentmesh.data.images.ImageGenerationOptions
import com.webjected.agentmesh.data.images.ImageGenerationPolicy
import com.webjected.agentmesh.data.images.ImageOutputCapability
import com.webjected.agentmesh.data.images.PersistedGeneratedImage
import com.webjected.agentmesh.data.local.db.ConversationDao
import com.webjected.agentmesh.data.local.db.ConversationEntity
import com.webjected.agentmesh.data.local.db.LocalModelDao
import com.webjected.agentmesh.data.local.db.MessageDao
import com.webjected.agentmesh.data.local.db.MessageEntity
import com.webjected.agentmesh.data.local.db.ProviderConfigDao
import com.webjected.agentmesh.data.local.llm.LiteRtLmClient
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.KeyVaultKeys
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.McpServerPermissionMode
import com.webjected.agentmesh.data.mcp.McpSessionDiscovery
import com.webjected.agentmesh.data.mcp.PendingToolApproval
import com.webjected.agentmesh.data.mcp.ToolApprovalDecision
import com.webjected.agentmesh.data.worker.TaskNotificationManager
import com.webjected.agentmesh.data.workspace.AttachedFolderMcpHandler
import com.webjected.agentmesh.data.workspace.ChatWorkspaceController
import com.webjected.agentmesh.data.workspace.FolderAccessMode
import com.webjected.agentmesh.data.workspace.WorkspacePathPolicy
import com.webjected.agentmesh.data.remote.llm.AnthropicLlmClient
import com.webjected.agentmesh.data.remote.llm.ImageGenerationClient
import com.webjected.agentmesh.data.remote.llm.LlmImageAttachment
import com.webjected.agentmesh.data.remote.llm.LlmMessage
import com.webjected.agentmesh.data.remote.llm.LlmRequest
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import com.webjected.agentmesh.data.remote.llm.LlmToolCall
import com.webjected.agentmesh.data.remote.llm.LlmToolDefinition
import com.webjected.agentmesh.data.remote.llm.LlmToolResult
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import com.webjected.agentmesh.data.remote.llm.ProviderNetworkOptions
import com.webjected.agentmesh.ui.model.ErrorActionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class PersistedToolCall(
    val id: String,
    val serverId: String,
    val serverUri: String,
    val toolName: String,
    val status: String, // "AWAITING_APPROVAL" | "RUNNING" | "SUCCESS" | "ERROR" | "DENIED"
    val latencyMs: Long = 0L,
    val argsJson: String = "{}",
    val resultText: String? = null,
)

data class ActiveStreamState(
    val conversationId: String,
    val assistantMessageId: String,
    val modelDisplayName: String = "",
    val content: String = "",
    val thinkingContent: String = "",
    val thinkingSeconds: Int? = null,
    val toolCalls: List<PersistedToolCall> = emptyList(),
    val generatedImages: List<PersistedGeneratedImage> = emptyList(),
    val isGeneratingImage: Boolean = false,
    val isStreaming: Boolean = true,
)

data class IncognitoMessage(
    val id: String,
    val role: String,
    val content: String,
    val attachments: List<PendingAttachment> = emptyList(),
    val thinkingContent: String? = null,
    val thinkingSeconds: Int? = null,
    val toolCalls: List<PersistedToolCall> = emptyList(),
    val generatedImages: List<PersistedGeneratedImage> = emptyList(),
    val telemetry: String = "",
    val errorMessage: String? = null,
    val errorActionType: String? = null,
    val errorActionTarget: String? = null,
    val isStopped: Boolean = false,
    val createdAt: Long,
)

/**
 * Application-scoped Agent Orchestrator & streaming coordinator:
 * - Survives configuration changes and tab navigation while persisting to Room.
 * - Executes multi-step MCP tool loops (built-in + remote Streamable HTTP / SSE).
 * - Suspends safely on inline Tool Approval cards (Approve Once / Always Allow / Deny).
 * - Sends multimodal image + extracted document attachments cleanly.
 */
class ChatSessionManager(
    private val appContext: Context,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val providerConfigDao: ProviderConfigDao,
    private val localModelDao: LocalModelDao,
    private val keyVault: KeyVault,
    private val settingsDataStore: SettingsDataStore,
    private val mcpManager: McpManager,
    private val anthropicClient: AnthropicLlmClient,
    private val openAiClient: OpenAiCompatibleLlmClient,
    private val imageGenerationClient: ImageGenerationClient,
    private val generatedImageStore: GeneratedImageStore,
    private val liteRtLmClient: LiteRtLmClient,
    private val notificationManager: TaskNotificationManager,
    private val browserController: DeviceBrowserController,
    private val workspaceController: ChatWorkspaceController,
    private val attachedFolderMcpHandler: AttachedFolderMcpHandler,
    private val tolerantJson: TolerantJson,
    private val json: Json,
) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var isAppInForeground: Boolean = true

    private var activeJob: Job? = null
    private var activeApprovalDeferred: CompletableDeferred<ToolApprovalDecision>? = null
    private val threadAllowedServers = ConcurrentHashMap<String, MutableSet<String>>()

    private val _activeStream = MutableStateFlow<ActiveStreamState?>(null)
    val activeStream: StateFlow<ActiveStreamState?> = _activeStream.asStateFlow()

    private val _pendingApproval = MutableStateFlow<PendingToolApproval?>(null)
    val pendingApproval: StateFlow<PendingToolApproval?> = _pendingApproval.asStateFlow()

    private val _incognitoMessages = MutableStateFlow<List<IncognitoMessage>>(emptyList())
    val incognitoMessages: StateFlow<List<IncognitoMessage>> = _incognitoMessages.asStateFlow()

    fun setAppInForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
        val pending = _pendingApproval.value
        if (inForeground) {
            notificationManager.cancelToolApprovalNotification()
        } else if (pending != null) {
            notificationManager.showToolApprovalNotification(pending)
        }
    }

    fun clearIncognito() {
        stopStreaming()
        threadAllowedServers.remove(INCOGNITO_THREAD_ID)
        _incognitoMessages.value = emptyList()
        generatedImageStore.clearIncognitoImages()
    }

    fun clearThreadServerApproval(conversationId: String, serverId: String) {
        threadAllowedServers[conversationId]?.remove(serverId)
    }

    fun stopStreaming() {
        activeApprovalDeferred?.cancel()
        activeApprovalDeferred = null
        _pendingApproval.value = null
        browserController.state.value.pendingDomainApproval?.let { pending ->
            browserController.resolveDomainApproval(pending.requestId, DomainApprovalDecision.DENY)
        }
        notificationManager.cancelToolApprovalNotification()
        _activeStream.update(StreamLifecyclePolicy::markStopping)
        activeJob?.cancel()
        activeJob = null
    }

    private suspend fun stopStreamingAndJoin() {
        val previousJob = activeJob
        stopStreaming()
        previousJob?.join()
    }

    fun resolveToolApproval(callId: String, decision: ToolApprovalDecision) {
        val current = _pendingApproval.value
        if (current != null && current.callId == callId) {
            activeApprovalDeferred?.complete(decision)
            activeApprovalDeferred = null
            _pendingApproval.value = null
            notificationManager.cancelToolApprovalNotification()
        }
    }

    suspend fun sendMessage(
        existingConversationId: String?,
        prompt: String,
        attachments: List<PendingAttachment>,
        modelKey: String,
        modelDisplayName: String,
        systemPrompt: String,
        extendedThinking: Boolean,
        mcpToolsEnabled: Boolean,
        isIncognito: Boolean,
        isOnline: Boolean,
        imageOptions: ImageGenerationOptions = ImageGenerationOptions(),
    ): String {
        stopStreamingAndJoin()
        val now = System.currentTimeMillis()
        val trimmed = prompt.trim()
        val displayPrompt = trimmed.ifBlank {
            if (attachments.isNotEmpty()) "Attached ${attachments.joinToString(", ") { it.displayName }}" else ""
        }
        val latestImages = attachments
            .filter { it.kind == AttachmentKind.IMAGE && !it.base64Image.isNullOrBlank() }
            .map { LlmImageAttachment(mimeType = it.mimeType, base64Data = it.base64Image!!) }

        if (isIncognito) {
            val userMsg = IncognitoMessage(
                id = UUID.randomUUID().toString(),
                role = "user",
                content = displayPrompt,
                attachments = attachments,
                createdAt = now,
            )
            val assistantId = UUID.randomUUID().toString()
            val assistantStub = IncognitoMessage(
                id = assistantId,
                role = "assistant",
                content = "",
                createdAt = now + 1,
            )
            val historyBefore = _incognitoMessages.value
            val previousGeneratedImages = historyBefore
                .asReversed()
                .firstOrNull { it.role == "assistant" && it.generatedImages.isNotEmpty() }
                ?.generatedImages
                ?.takeLast(ImageGenerationPolicy.MAX_FOLLOWUP_CONTEXT_IMAGES)
                .orEmpty()
            _incognitoMessages.value = historyBefore + userMsg + assistantStub
            val llmMessages = (historyBefore + userMsg).mapIndexed { idx, msg ->
                val isLatest = idx == historyBefore.size
                val contentForLlm = if (msg.attachments.isNotEmpty()) {
                    AttachmentManager.formatAttachmentsForPrompt(msg.content, msg.attachments)
                } else {
                    msg.content
                }
                LlmMessage(
                    role = msg.role,
                    content = contentForLlm,
                    images = if (isLatest) latestImages else emptyList(),
                )
            }

            launchStream(
                conversationId = INCOGNITO_THREAD_ID,
                assistantMessageId = assistantId,
                llmMessages = llmMessages,
                modelKey = modelKey,
                modelDisplayName = modelDisplayName,
                systemPrompt = systemPrompt,
                extendedThinking = extendedThinking,
                mcpToolsEnabled = mcpToolsEnabled,
                isIncognito = true,
                isOnline = isOnline,
                imageOptions = imageOptions,
                followupGeneratedImages = if (latestImages.isEmpty()) previousGeneratedImages else emptyList(),
            )
            return INCOGNITO_THREAD_ID
        }

        val conversationId = existingConversationId?.takeIf {
            it.isNotBlank() && it != INCOGNITO_THREAD_ID && conversationDao.getById(it) != null
        } ?: run {
            val newId = UUID.randomUUID().toString()
            val draftFolder = workspaceController.consumeDraftFolder()
            conversationDao.upsert(
                ConversationEntity(
                    id = newId,
                    title = deriveThreadTitle(displayPrompt),
                    modelId = modelKey,
                    isPinned = false,
                    isIncognito = false,
                    attachedFolderUri = draftFolder?.treeUri,
                    attachedFolderName = draftFolder?.displayName,
                    attachedFolderReadOnly = draftFolder?.accessMode == FolderAccessMode.READ_ONLY,
                    attachedFolderTrusted = draftFolder?.isTrusted ?: false,
                    attachedFolderLoadAgentsMd = draftFolder?.loadAgentsMd ?: true,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            newId
        }

        // Persist lightweight attachment metadata + extracted text (omit large base64 from Room)
        val persistedAttachments = attachments.map { it.copy(base64Image = null) }
        val attachmentsJson = if (persistedAttachments.isNotEmpty()) {
            json.encodeToString(persistedAttachments)
        } else {
            null
        }

        val userMessage = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            role = "user",
            content = displayPrompt,
            attachmentsJson = attachmentsJson,
            createdAt = now,
        )
        messageDao.upsert(userMessage)
        conversationDao.updateModelAndTimestamp(conversationId, modelKey, now)

        val allDbMessages = messageDao.getByConversationSync(conversationId)
        val previousGeneratedImages = allDbMessages
            .asReversed()
            .firstOrNull { it.role == "assistant" && !it.generatedImagesJson.isNullOrBlank() }
            ?.let { decodeGeneratedImages(it.generatedImagesJson) }
            ?.takeLast(ImageGenerationPolicy.MAX_FOLLOWUP_CONTEXT_IMAGES)
            .orEmpty()

        val dbMessages = allDbMessages
            .filter { it.role == "user" || it.role == "assistant" }
            .filter { it.content.isNotBlank() || !it.attachmentsJson.isNullOrBlank() }

        val history = dbMessages.map { entity ->
            val entityAttachments = decodeAttachments(entity.attachmentsJson)
            val contentWithFiles = if (entityAttachments.isNotEmpty()) {
                AttachmentManager.formatAttachmentsForPrompt(entity.content, entityAttachments)
            } else {
                entity.content
            }
            LlmMessage(
                role = entity.role,
                content = contentWithFiles,
                images = if (entity.id == userMessage.id) latestImages else emptyList(),
            )
        }

        val assistantId = UUID.randomUUID().toString()
        messageDao.upsert(
            MessageEntity(
                id = assistantId,
                conversationId = conversationId,
                role = "assistant",
                content = "",
                status = "STREAMING",
                createdAt = now + 1,
            ),
        )

        launchStream(
            conversationId = conversationId,
            assistantMessageId = assistantId,
            llmMessages = history,
            modelKey = modelKey,
            modelDisplayName = modelDisplayName,
            systemPrompt = systemPrompt,
            extendedThinking = extendedThinking,
            mcpToolsEnabled = mcpToolsEnabled,
            isIncognito = false,
            isOnline = isOnline,
            imageOptions = imageOptions,
            followupGeneratedImages = if (latestImages.isEmpty()) previousGeneratedImages else emptyList(),
        )
        return conversationId
    }

    suspend fun regenerateLast(
        conversationId: String,
        modelKey: String,
        modelDisplayName: String,
        systemPrompt: String,
        extendedThinking: Boolean,
        mcpToolsEnabled: Boolean,
        isIncognito: Boolean,
        isOnline: Boolean,
        imageOptions: ImageGenerationOptions = ImageGenerationOptions(),
    ) {
        stopStreamingAndJoin()
        val now = System.currentTimeMillis()

        if (isIncognito) {
            val current = _incognitoMessages.value
            val droppedAssistant = current.lastOrNull()?.takeIf { it.role == "assistant" }
            if (droppedAssistant != null && droppedAssistant.generatedImages.isNotEmpty()) {
                generatedImageStore.deleteImages(droppedAssistant.generatedImages)
            }
            val trimmed = if (droppedAssistant != null) current.dropLast(1) else current
            if (trimmed.none { it.role == "user" }) return
            val previousGeneratedImages = trimmed
                .asReversed()
                .firstOrNull { it.role == "assistant" && it.generatedImages.isNotEmpty() }
                ?.generatedImages
                ?.takeLast(ImageGenerationPolicy.MAX_FOLLOWUP_CONTEXT_IMAGES)
                .orEmpty()
            val assistantId = UUID.randomUUID().toString()
            _incognitoMessages.value = trimmed + IncognitoMessage(
                id = assistantId,
                role = "assistant",
                content = "",
                createdAt = now,
            )
            val history = trimmed.map { msg ->
                val text = if (msg.attachments.isNotEmpty()) {
                    AttachmentManager.formatAttachmentsForPrompt(msg.content, msg.attachments)
                } else {
                    msg.content
                }
                LlmMessage(msg.role, text)
            }
            launchStream(
                conversationId = INCOGNITO_THREAD_ID,
                assistantMessageId = assistantId,
                llmMessages = history,
                modelKey = modelKey,
                modelDisplayName = modelDisplayName,
                systemPrompt = systemPrompt,
                extendedThinking = extendedThinking,
                mcpToolsEnabled = mcpToolsEnabled,
                isIncognito = true,
                isOnline = isOnline,
                imageOptions = imageOptions,
                followupGeneratedImages = previousGeneratedImages,
            )
            return
        }

        val existing = messageDao.getByConversationSync(conversationId)
        val last = existing.lastOrNull() ?: return
        if (last.role == "assistant") {
            val staleImages = decodeGeneratedImages(last.generatedImagesJson)
            if (staleImages.isNotEmpty()) {
                generatedImageStore.deleteImages(staleImages)
            }
            messageDao.deleteById(last.id)
        }
        val remaining = messageDao.getByConversationSync(conversationId)
        val previousGeneratedImages = remaining
            .asReversed()
            .firstOrNull { it.role == "assistant" && !it.generatedImagesJson.isNullOrBlank() }
            ?.let { decodeGeneratedImages(it.generatedImagesJson) }
            ?.takeLast(ImageGenerationPolicy.MAX_FOLLOWUP_CONTEXT_IMAGES)
            .orEmpty()
        val history = remaining
            .filter { it.role == "user" || it.role == "assistant" }
            .filter { it.content.isNotBlank() || !it.attachmentsJson.isNullOrBlank() }
            .map { entity ->
                val atts = decodeAttachments(entity.attachmentsJson)
                val text = if (atts.isNotEmpty()) {
                    AttachmentManager.formatAttachmentsForPrompt(entity.content, atts)
                } else {
                    entity.content
                }
                LlmMessage(entity.role, text)
            }
        if (history.isEmpty()) return

        val assistantId = UUID.randomUUID().toString()
        messageDao.upsert(
            MessageEntity(
                id = assistantId,
                conversationId = conversationId,
                role = "assistant",
                content = "",
                status = "STREAMING",
                createdAt = now,
            ),
        )
        conversationDao.updateModelAndTimestamp(conversationId, modelKey, now)

        launchStream(
            conversationId = conversationId,
            assistantMessageId = assistantId,
            llmMessages = history,
            modelKey = modelKey,
            modelDisplayName = modelDisplayName,
            systemPrompt = systemPrompt,
            extendedThinking = extendedThinking,
            mcpToolsEnabled = mcpToolsEnabled,
            isIncognito = false,
            isOnline = isOnline,
            imageOptions = imageOptions,
            followupGeneratedImages = previousGeneratedImages,
        )
    }

    suspend fun editAndBranch(
        conversationId: String,
        messageId: String,
        newPrompt: String,
        modelKey: String,
        modelDisplayName: String,
        systemPrompt: String,
        extendedThinking: Boolean,
        mcpToolsEnabled: Boolean,
        isIncognito: Boolean = false,
        isOnline: Boolean,
        imageOptions: ImageGenerationOptions = ImageGenerationOptions(),
    ) {
        stopStreamingAndJoin()
        if (isIncognito) {
            val current = _incognitoMessages.value
            val plan = StreamLifecyclePolicy.planIncognitoEdit(current, messageId) ?: return
            val droppedImages = current
                .drop(plan.preservedHistory.size)
                .flatMap { it.generatedImages }
            if (droppedImages.isNotEmpty()) {
                generatedImageStore.deleteImages(droppedImages)
            }
            _incognitoMessages.value = plan.preservedHistory
            sendMessage(
                existingConversationId = INCOGNITO_THREAD_ID,
                prompt = newPrompt,
                attachments = plan.editedMessage.attachments,
                modelKey = modelKey,
                modelDisplayName = modelDisplayName,
                systemPrompt = systemPrompt,
                extendedThinking = extendedThinking,
                mcpToolsEnabled = mcpToolsEnabled,
                isIncognito = true,
                isOnline = isOnline,
                imageOptions = imageOptions,
            )
            return
        }

        val target = messageDao.getById(messageId) ?: return
        val preservedAttachments = decodeAttachments(target.attachmentsJson)
        val prunedImages = messageDao.getFromTimestamp(conversationId, target.createdAt)
            .flatMap { decodeGeneratedImages(it.generatedImagesJson) }
        if (prunedImages.isNotEmpty()) {
            generatedImageStore.deleteImages(prunedImages)
        }
        messageDao.deleteFromTimestamp(conversationId, target.createdAt)
        sendMessage(
            existingConversationId = conversationId,
            prompt = newPrompt,
            attachments = preservedAttachments,
            modelKey = modelKey,
            modelDisplayName = modelDisplayName,
            systemPrompt = systemPrompt,
            extendedThinking = extendedThinking,
            mcpToolsEnabled = mcpToolsEnabled,
            isIncognito = false,
            isOnline = isOnline,
            imageOptions = imageOptions,
        )
    }

    private fun launchStream(
        conversationId: String,
        assistantMessageId: String,
        llmMessages: List<LlmMessage>,
        modelKey: String,
        modelDisplayName: String,
        systemPrompt: String,
        extendedThinking: Boolean,
        mcpToolsEnabled: Boolean,
        isIncognito: Boolean,
        isOnline: Boolean,
        imageOptions: ImageGenerationOptions = ImageGenerationOptions(),
        followupGeneratedImages: List<PersistedGeneratedImage> = emptyList(),
    ) {
        activeJob = appScope.launch {
            val startMs = System.currentTimeMillis()
            var thinkingStartMs: Long? = null
            var thinkingDurationSec: Int? = null
            val contentBuilder = StringBuilder()
            val thinkingBuilder = StringBuilder()
            val executedToolCalls = mutableListOf<PersistedToolCall>()
            var reportedOutputTokens = 0
            var lastPersistMs = 0L

            _activeStream.value = ActiveStreamState(
                conversationId = conversationId,
                assistantMessageId = assistantMessageId,
                modelDisplayName = modelDisplayName,
                isStreaming = true,
            )
            ChatStreamingService.start(appContext, conversationId, modelDisplayName)

            if (modelKey.isBlank()) {
                finalizeAssistantMessage(
                    conversationId = conversationId,
                    assistantMessageId = assistantMessageId,
                    content = "",
                    thinking = null,
                    thinkingSeconds = null,
                    toolCalls = emptyList(),
                    telemetry = "Setup required",
                    tokensPerSecond = null,
                    errorMessage = "No AI provider connected yet. Add OpenRouter (1-tap), Anthropic, Gemini, OpenAI, or any LiteLLM/Ollama endpoint to start chatting.",
                    errorActionType = ErrorActionType.OPEN_BYOK_PROVIDERS.name,
                    errorActionTarget = null,
                    isIncognito = isIncognito,
                )
                _activeStream.value = null
                return@launch
            }

            val currentSettings = settingsDataStore.settingsFlow.first()
            browserController.resetTurnStepCounter()
            val trimmedInputMessages = ContextBudgetEstimator.trimHistoryToTokenCap(
                messages = llmMessages,
                systemPrompt = systemPrompt,
                tokenCap = currentSettings.contextTokenCap,
            )

            val parsed = parseModelKey(modelKey)
            if (parsed.providerId == "local") {
                val localModel = localModelDao.getAllSync().firstOrNull { it.id == parsed.rawModelId }
                val filePath = localModel?.localFilePath
                if (localModel == null || !localModel.installed || filePath.isNullOrBlank()) {
                    finalizeAssistantMessage(
                        conversationId = conversationId,
                        assistantMessageId = assistantMessageId,
                        content = "",
                        thinking = null,
                        thinkingSeconds = null,
                        toolCalls = emptyList(),
                        telemetry = "Local · Not Installed",
                        tokensPerSecond = null,
                        errorMessage = "This on-device model is not downloaded yet. Download or import a .litertlm file in Local Models.",
                        errorActionType = ErrorActionType.OPEN_LOCAL_MODELS.name,
                        errorActionTarget = parsed.rawModelId,
                        isIncognito = isIncognito,
                    )
                    _activeStream.value = null
                    return@launch
                }

                var localError: String? = null
                var localErrorActionType: String? = null
                var localStopped = false

                try {
                    val attachedFolder = workspaceController.resolveFolderForSession(conversationId, isIncognito)
                    val localSystemPrompt = if (attachedFolder != null) {
                        val agentsMd = workspaceController.loadAgentsMdForSession(attachedFolder)
                        val folderNotice = WorkspacePathPolicy.buildNonToolModelWorkspaceNotice(
                            folder = attachedFolder,
                            agentsMd = agentsMd,
                        )
                        if (systemPrompt.isBlank()) folderNotice else "$systemPrompt\n\n$folderNotice"
                    } else {
                        systemPrompt
                    }
                    val localReq = LlmRequest(
                        modelId = localModel.id,
                        systemPrompt = localSystemPrompt,
                        messages = trimmedInputMessages,
                        extendedThinking = extendedThinking,
                    )
                    val requiredRamGb = com.webjected.agentmesh.data.local.llm.DeviceMemoryMonitor
                        .parseRamGbFromLabel(localModel.ramLabel)
                    liteRtLmClient.streamChat(localReq, filePath, requiredRamGb).collect { event ->
                        when (event) {
                            is LlmStreamEvent.ThinkingDelta -> {
                                val tStart = thinkingStartMs ?: System.currentTimeMillis().also { thinkingStartMs = it }
                                thinkingBuilder.append(event.text)
                                thinkingDurationSec = ((System.currentTimeMillis() - tStart) / 1000L).toInt().coerceAtLeast(1)
                                _activeStream.value = ActiveStreamState(
                                    conversationId = conversationId,
                                    assistantMessageId = assistantMessageId,
                                    modelDisplayName = modelDisplayName,
                                    content = contentBuilder.toString(),
                                    thinkingContent = thinkingBuilder.toString(),
                                    thinkingSeconds = thinkingDurationSec,
                                    isStreaming = true,
                                )
                            }
                            is LlmStreamEvent.ContentDelta -> {
                                contentBuilder.append(event.text)
                                _activeStream.value = ActiveStreamState(
                                    conversationId = conversationId,
                                    assistantMessageId = assistantMessageId,
                                    modelDisplayName = modelDisplayName,
                                    content = contentBuilder.toString(),
                                    thinkingContent = thinkingBuilder.toString(),
                                    thinkingSeconds = thinkingDurationSec,
                                    isStreaming = true,
                                )
                            }
                            is LlmStreamEvent.Error -> {
                                localError = event.message
                                localErrorActionType = event.actionType?.name
                            }
                            else -> Unit
                        }
                    }
                    if (localError == null && contentBuilder.isBlank() && thinkingBuilder.isBlank()) {
                        localError = appContext.getString(R.string.local_model_error_empty_response)
                        localErrorActionType = ErrorActionType.OPEN_MODEL_SELECTOR.name
                    }
                } catch (ce: CancellationException) {
                    localStopped = true
                } catch (_: OutOfMemoryError) {
                    liteRtLmClient.releaseEngine()
                    localError = appContext.getString(R.string.local_model_error_oom)
                    localErrorActionType = ErrorActionType.OPEN_MODEL_SELECTOR.name
                } catch (e: UnsatisfiedLinkError) {
                    liteRtLmClient.releaseEngine()
                    localError = e.message ?: appContext.getString(R.string.local_model_error_empty_response)
                    localErrorActionType = ErrorActionType.OPEN_MODEL_SELECTOR.name
                } catch (e: Exception) {
                    localError = e.message ?: "Unexpected local inference error."
                } finally {
                    val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
                    val estTokens = (contentBuilder.length + thinkingBuilder.length) / 4
                    val tokPerSec = if (estTokens > 0 && elapsedSec > 0.05f) estTokens / elapsedSec else null
                    val telemetry = buildString {
                        if (localStopped) append("Stopped · ")
                        if (tokPerSec != null) append("${"%.1f".format(tokPerSec)} tok/s · ")
                        val isCpuFallback = liteRtLmClient.runtimeStatus.value.backend ==
                            com.webjected.agentmesh.data.local.llm.LocalBackendStatus.CPU_FALLBACK
                        append(if (isCpuFallback) "Local (CPU fallback) · " else "Local · ")
                        append(modelDisplayName)
                    }
                    StreamLifecyclePolicy.finalizeNonCancellably {
                        finalizeAssistantMessage(
                            conversationId = conversationId,
                            assistantMessageId = assistantMessageId,
                            content = contentBuilder.toString(),
                            thinking = thinkingBuilder.toString().ifBlank { null },
                            thinkingSeconds = thinkingDurationSec,
                            toolCalls = emptyList(),
                            telemetry = telemetry,
                            tokensPerSecond = tokPerSec,
                            errorMessage = localError,
                            errorActionType = localErrorActionType,
                            errorActionTarget = null,
                            status = when {
                                localStopped -> "ABORTED"
                                localError != null -> "ERROR"
                                else -> "COMPLETED"
                            },
                            isIncognito = isIncognito,
                        )
                        _activeStream.update { StreamLifecyclePolicy.clearIfMatching(it, assistantMessageId) }
                        browserController.finishTurnIfIdle()
                    }
                }
                return@launch
            }

            if (!isOnline) {
                finalizeAssistantMessage(
                    conversationId = conversationId,
                    assistantMessageId = assistantMessageId,
                    content = "",
                    thinking = null,
                    thinkingSeconds = null,
                    toolCalls = emptyList(),
                    telemetry = "Offline",
                    tokensPerSecond = null,
                    errorMessage = "You're offline. Switch to an on-device local model or reconnect to use cloud providers.",
                    errorActionType = ErrorActionType.OPEN_MODEL_SELECTOR.name,
                    errorActionTarget = null,
                    isIncognito = isIncognito,
                )
                _activeStream.value = null
                return@launch
            }

            val provider = providerConfigDao.getById(parsed.providerId)
            if (provider == null) {
                finalizeAssistantMessage(
                    conversationId = conversationId,
                    assistantMessageId = assistantMessageId,
                    content = "",
                    thinking = null,
                    thinkingSeconds = null,
                    toolCalls = emptyList(),
                    telemetry = "Setup required",
                    tokensPerSecond = null,
                    errorMessage = "No active AI provider is configured. Connect OpenRouter in 1 tap or add a provider key.",
                    errorActionType = ErrorActionType.OPEN_BYOK_PROVIDERS.name,
                    errorActionTarget = "openrouter",
                    isIncognito = isIncognito,
                )
                _activeStream.value = null
                return@launch
            }

            val apiKey = keyVault.getSecret(KeyVaultKeys.providerApiKey(provider.id)).orEmpty()
            val host = runCatching { java.net.URI(provider.baseUrl).host.orEmpty() }.getOrDefault("")
            val isLocalProxy = com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
                .isAllowedCleartextHost(host)
            if (apiKey.isBlank() && !provider.supportsCustomBaseUrl && !isLocalProxy) {
                val configuredKeys = keyVault.observeConfiguredKeys().first()
                val anyProviderConnected = configuredKeys.any { it.startsWith("provider_api_key_") }
                val message = if (!anyProviderConnected) {
                    "You need a connected AI provider to start chatting. Sign in with OpenRouter in 1 tap (supports Claude, Gemini & GPT) or add an API key."
                } else {
                    "${provider.name.substringBefore(" (")} isn't connected yet. Connect it now or switch to another model."
                }
                finalizeAssistantMessage(
                    conversationId = conversationId,
                    assistantMessageId = assistantMessageId,
                    content = "",
                    thinking = null,
                    thinkingSeconds = null,
                    toolCalls = emptyList(),
                    telemetry = "Setup required",
                    tokensPerSecond = null,
                    errorMessage = message,
                    errorActionType = ErrorActionType.OPEN_BYOK_PROVIDERS.name,
                    errorActionTarget = if (!anyProviderConnected) "openrouter" else provider.id,
                    isIncognito = isIncognito,
                )
                _activeStream.value = null
                return@launch
            }

            val client = if (provider.providerType == "ANTHROPIC") anthropicClient else openAiClient
            val maxSteps = currentSettings.maxMcpSteps.coerceIn(1, 20)
            val discoveredImageModels = decodeDiscoveredImageModels(provider.imageCapableModelsJson)
            val resolvedImageCap = ImageGenerationPolicy.resolveCapability(
                providerId = provider.id,
                providerType = provider.providerType,
                baseUrl = provider.baseUrl,
                rawModelId = parsed.rawModelId,
                discoveredImageModels = discoveredImageModels,
            )
            val effectiveImageGeneration = resolvedImageCap.isImageCapable &&
                (imageOptions.enabled || !resolvedImageCap.supportsTextOutput)
            val isDedicatedImageOnlyModel = effectiveImageGeneration && !resolvedImageCap.supportsTextOutput

            val workingMessages = trimmedInputMessages.toMutableList()
            val generatedImages = mutableListOf<PersistedGeneratedImage>()
            var isGeneratingImage = effectiveImageGeneration
            var streamError: String? = null
            var streamErrorActionType: String? = null
            var streamErrorActionTarget: String? = null
            var wasStopped = false

            fun pushLiveStreamUpdate() {
                _activeStream.value = ActiveStreamState(
                    conversationId = conversationId,
                    assistantMessageId = assistantMessageId,
                    modelDisplayName = modelDisplayName,
                    content = contentBuilder.toString(),
                    thinkingContent = thinkingBuilder.toString(),
                    thinkingSeconds = thinkingDurationSec,
                    toolCalls = executedToolCalls.toList(),
                    generatedImages = generatedImages.toList(),
                    isGeneratingImage = isGeneratingImage && generatedImages.isEmpty(),
                    isStreaming = true,
                )
            }

            if (effectiveImageGeneration) {
                pushLiveStreamUpdate()
            }

            try {
                // Bounded conversational follow-up editing: if the user didn't attach a new photo
                // and is continuing a thread with an image-capable model, attach the latest
                // generated image as visual context for edits ("make it sunset").
                val latestUserIdx = workingMessages.indexOfLast { it.role == "user" }
                if (effectiveImageGeneration &&
                    latestUserIdx >= 0 &&
                    workingMessages[latestUserIdx].images.isEmpty() &&
                    followupGeneratedImages.isNotEmpty()
                ) {
                    val contextAttachments = followupGeneratedImages
                        .takeLast(ImageGenerationPolicy.MAX_FOLLOWUP_CONTEXT_IMAGES)
                        .mapNotNull { generatedImageStore.toLlmAttachment(it) }
                    if (contextAttachments.isNotEmpty()) {
                        val existingUser = workingMessages[latestUserIdx]
                        workingMessages[latestUserIdx] = existingUser.copy(images = contextAttachments)
                    }
                }

                // Dedicated image-only models (OpenAI Images API, Imagen, Flux) do not accept
                // MCP tool definitions; skip tool discovery so we never send unsupported tool schemas.
                val discovery = if (mcpToolsEnabled && !isDedicatedImageOnlyModel) {
                    runCatching { mcpManager.discoverActiveSession(allowRemote = isOnline) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(McpSessionDiscovery(emptyList(), emptyMap()))
                } else {
                    McpSessionDiscovery(emptyList(), emptyMap())
                }

                // An attached device folder explicitly opts this chat into folder tools and AGENTS.md
                // instructions even if the global MCP toggle is switched off.
                val attachedFolder = workspaceController.resolveFolderForSession(conversationId, isIncognito)
                val combinedTools = discovery.tools.toMutableList()
                val combinedInstructions = LinkedHashMap(discovery.serverInstructions)

                if (attachedFolder != null && !isDedicatedImageOnlyModel) {
                    val hasAccess = workspaceController.hasLiveAccess(attachedFolder)
                    val agentsMd = if (hasAccess) {
                        workspaceController.loadAgentsMdForSession(attachedFolder)
                    } else {
                        null
                    }
                    combinedInstructions["Attached Folder (${attachedFolder.displayName})"] =
                        WorkspacePathPolicy.buildWorkspaceSystemInstructions(
                            folder = attachedFolder,
                            agentsMd = agentsMd,
                            accessLost = !hasAccess,
                        )
                    if (hasAccess) {
                        combinedTools += attachedFolderMcpHandler.resolvedToolsFor(attachedFolder)
                    }
                }

                val activeTools = combinedTools.toList()
                val effectiveSystemPrompt = McpManager.appendServerInstructions(
                    baseSystemPrompt = systemPrompt,
                    instructionsByServer = combinedInstructions,
                )
                val toolByQualifiedName = activeTools.associateBy { it.definition.qualifiedName }
                val toolByRawName = activeTools.associateBy { it.definition.name }
                val llmToolDefs = if (isDedicatedImageOnlyModel) {
                    emptyList()
                } else {
                    activeTools.map {
                        LlmToolDefinition(
                            name = it.definition.qualifiedName,
                            description = "[${it.server.name}] ${it.definition.description}",
                            inputSchemaJson = it.definition.inputSchemaJson,
                        )
                    }
                }

                val providerNetOpts = ProviderNetworkOptions(
                    allowSelfSignedTls = provider.allowSelfSignedTls,
                    forceHttp11 = provider.forceHttp11,
                )

                val effectiveMaxSteps = if (
                    effectiveImageGeneration &&
                    resolvedImageCap.capability != ImageOutputCapability.OPENROUTER_CHAT_MODALITIES
                ) {
                    1
                } else {
                    maxSteps
                }

                for (step in 1..effectiveMaxSteps) {
                    val stepContent = StringBuilder()
                    val stepToolCalls = mutableListOf<LlmToolCall>()
                    var stepError = false

                    val openRouterModalities = if (effectiveImageGeneration) {
                        ImageGenerationPolicy.openRouterModalities(resolvedImageCap, imageOptions)
                    } else {
                        null
                    }

                    val request = LlmRequest(
                        modelId = parsed.rawModelId,
                        systemPrompt = effectiveSystemPrompt,
                        messages = workingMessages.toList(),
                        tools = llmToolDefs,
                        extendedThinking = extendedThinking,
                        modalities = openRouterModalities,
                        imageAspectRatio = if (openRouterModalities != null) imageOptions.aspectRatio.apiValue else null,
                    )

                    val latestUserMessage = workingMessages.lastOrNull { it.role == "user" }
                    val latestUserPrompt = latestUserMessage?.content.orEmpty()
                    val latestUserSourceImages = latestUserMessage?.images.orEmpty()

                    val eventFlow = when {
                        effectiveImageGeneration &&
                            resolvedImageCap.capability == ImageOutputCapability.OPENAI_IMAGES_API -> {
                            imageGenerationClient.generateOpenAiImage(
                                modelId = parsed.rawModelId,
                                prompt = latestUserPrompt,
                                sourceImages = latestUserSourceImages,
                                aspectRatio = imageOptions.aspectRatio,
                                baseUrl = provider.baseUrl,
                                apiKey = apiKey,
                                networkOptions = providerNetOpts,
                            )
                        }

                        effectiveImageGeneration &&
                            resolvedImageCap.capability == ImageOutputCapability.GEMINI_IMAGEN -> {
                            imageGenerationClient.generateGeminiImagen(
                                modelId = parsed.rawModelId,
                                prompt = latestUserPrompt,
                                aspectRatio = imageOptions.aspectRatio,
                                baseUrl = provider.baseUrl,
                                apiKey = apiKey,
                                networkOptions = providerNetOpts,
                            )
                        }

                        effectiveImageGeneration &&
                            resolvedImageCap.capability == ImageOutputCapability.GEMINI_NATIVE_IMAGE -> {
                            imageGenerationClient.generateGeminiNativeImage(
                                request = request,
                                aspectRatio = imageOptions.aspectRatio,
                                baseUrl = provider.baseUrl,
                                apiKey = apiKey,
                                networkOptions = providerNetOpts,
                            )
                        }

                        else -> {
                            client.streamChat(
                                request = request,
                                baseUrl = provider.baseUrl,
                                apiKey = apiKey,
                                networkOptions = providerNetOpts,
                            )
                        }
                    }

                    eventFlow.collect { event ->
                        when (event) {
                            is LlmStreamEvent.ThinkingDelta -> {
                                val tStart = thinkingStartMs ?: System.currentTimeMillis().also { thinkingStartMs = it }
                                thinkingBuilder.append(event.text)
                                thinkingDurationSec = ((System.currentTimeMillis() - tStart) / 1000L).toInt().coerceAtLeast(1)
                                pushLiveStreamUpdate()
                            }

                            is LlmStreamEvent.ContentDelta -> {
                                if (thinkingStartMs != null && thinkingDurationSec == null) {
                                    thinkingDurationSec = ((System.currentTimeMillis() - thinkingStartMs!!) / 1000L)
                                        .toInt().coerceAtLeast(1)
                                }
                                if (step > 1 && stepContent.isEmpty() && contentBuilder.isNotEmpty() && !contentBuilder.endsWith("\n\n")) {
                                    contentBuilder.append("\n\n")
                                }
                                stepContent.append(event.text)
                                contentBuilder.append(event.text)
                                pushLiveStreamUpdate()

                                val nowMs = System.currentTimeMillis()
                                if (!isIncognito && nowMs - lastPersistMs > 450L) {
                                    lastPersistMs = nowMs
                                    messageDao.updateContent(
                                        id = assistantMessageId,
                                        content = contentBuilder.toString(),
                                        thinkingContent = thinkingBuilder.toString().ifBlank { null },
                                        thinkingSeconds = thinkingDurationSec,
                                        toolCallsJson = encodeToolCalls(executedToolCalls),
                                        generatedImagesJson = encodeGeneratedImages(generatedImages),
                                        telemetry = "Streaming…",
                                        tokensPerSecond = null,
                                        errorMessage = null,
                                        status = "STREAMING",
                                    )
                                }
                            }

                            is LlmStreamEvent.ImageGenerated -> {
                                val materialized = imageGenerationClient.materializePayload(
                                    payload = event.payload,
                                    networkOptions = providerNetOpts,
                                )
                                materialized.onSuccess { (mime, bytes) ->
                                    val saved = runCatching {
                                        generatedImageStore.saveGeneratedImage(
                                            conversationId = conversationId,
                                            bytes = bytes,
                                            mimeType = mime,
                                            revisedPrompt = event.payload.revisedPrompt,
                                            isIncognito = isIncognito,
                                        )
                                    }.onFailure { if (it is CancellationException) throw it }
                                        .getOrNull()
                                    if (saved != null) {
                                        generatedImages += saved
                                        isGeneratingImage = false
                                        pushLiveStreamUpdate()
                                    }
                                }.onFailure { err ->
                                    if (err is CancellationException) throw err
                                    if (generatedImages.isEmpty() && contentBuilder.isEmpty()) {
                                        stepError = true
                                        streamError = err.message ?: "Failed to save generated image."
                                    }
                                }
                            }

                            is LlmStreamEvent.ToolCallRequested -> {
                                stepToolCalls += LlmToolCall(
                                    id = event.callId,
                                    name = event.toolName,
                                    argumentsJson = event.argumentsJson,
                                )
                            }

                            is LlmStreamEvent.Usage -> {
                                reportedOutputTokens += event.outputTokens
                            }

                            is LlmStreamEvent.Error -> {
                                stepError = true
                                if (attachedFolder != null &&
                                    WorkspacePathPolicy.isToolCallingUnsupportedError(event.httpCode, event.message)
                                ) {
                                    streamError = WorkspacePathPolicy.formatToolUnsupportedMessage(
                                        modelDisplayName = modelDisplayName,
                                        folderName = attachedFolder.displayName,
                                    )
                                    streamErrorActionType = ErrorActionType.OPEN_MODEL_SELECTOR.name
                                    streamErrorActionTarget = null
                                } else {
                                    streamError = event.message
                                    streamErrorActionType = event.actionType?.name
                                    streamErrorActionTarget = if (event.actionType == ErrorActionType.OPEN_BYOK_PROVIDERS) {
                                        provider.id
                                    } else {
                                        null
                                    }
                                }
                            }

                            is LlmStreamEvent.Completed -> Unit
                        }
                    }

                    if (stepError || stepToolCalls.isEmpty()) {
                        break
                    }

                    // Execute requested MCP tools for this step
                    val stepResults = mutableListOf<LlmToolResult>()
                    val threadAllowed = threadAllowedServers.getOrPut(conversationId) { mutableSetOf() }

                    for (call in stepToolCalls) {
                        val resolved = toolByQualifiedName[call.name] ?: toolByRawName[call.name]
                        if (resolved == null) {
                            val missingEntry = PersistedToolCall(
                                id = call.id,
                                serverId = "unknown",
                                serverUri = "mcp://unknown · ${call.name}",
                                toolName = call.name,
                                status = "ERROR",
                                argsJson = call.argumentsJson,
                                resultText = "Tool '${call.name}' is not available on any enabled MCP server.",
                            )
                            executedToolCalls += missingEntry
                            pushLiveStreamUpdate()
                            stepResults += LlmToolResult(
                                callId = call.id,
                                toolName = call.name,
                                content = missingEntry.resultText.orEmpty(),
                                isError = true,
                            )
                            continue
                        }

                        val permMode = McpServerPermissionMode.fromStored(resolved.server.permissionMode)
                        val needsApproval = McpManager.requiresApproval(
                            permissionMode = permMode,
                            tool = resolved.definition,
                            threadAllowedServerIds = threadAllowed,
                        )
                        val uriLabel = "${resolved.definition.serverUri} · ${resolved.definition.name}"

                        val entryIndex = executedToolCalls.size
                        executedToolCalls += PersistedToolCall(
                            id = call.id,
                            serverId = resolved.server.id,
                            serverUri = uriLabel,
                            toolName = resolved.definition.name,
                            status = if (needsApproval) "AWAITING_APPROVAL" else "RUNNING",
                            argsJson = call.argumentsJson,
                        )
                        pushLiveStreamUpdate()

                        if (needsApproval) {
                            val deferred = CompletableDeferred<ToolApprovalDecision>()
                            activeApprovalDeferred = deferred
                            val pending = PendingToolApproval(
                                callId = call.id,
                                conversationId = conversationId,
                                serverId = resolved.server.id,
                                serverName = resolved.server.name,
                                serverUri = uriLabel,
                                toolName = resolved.definition.name,
                                argumentsJson = call.argumentsJson,
                                isReadOnly = resolved.definition.annotations.readOnlyHint,
                                isDestructive = resolved.definition.annotations.destructiveHint,
                            )
                            _pendingApproval.value = pending
                            if (!isAppInForeground) {
                                notificationManager.showToolApprovalNotification(pending)
                            }
                            val decision = try {
                                deferred.await()
                            } finally {
                                activeApprovalDeferred = null
                                _pendingApproval.value = null
                                notificationManager.cancelToolApprovalNotification()
                            }

                            when (decision) {
                                ToolApprovalDecision.DENY -> {
                                    val deniedMsg = "Tool execution was denied by the user."
                                    executedToolCalls[entryIndex] = executedToolCalls[entryIndex].copy(
                                        status = "DENIED",
                                        resultText = deniedMsg,
                                    )
                                    pushLiveStreamUpdate()
                                    stepResults += LlmToolResult(
                                        callId = call.id,
                                        toolName = call.name,
                                        content = deniedMsg,
                                        isError = true,
                                    )
                                    continue
                                }
                                ToolApprovalDecision.ALWAYS_ALLOW_THREAD -> {
                                    threadAllowed += resolved.server.id
                                }
                                ToolApprovalDecision.APPROVE_ONCE -> Unit
                            }

                            executedToolCalls[entryIndex] = executedToolCalls[entryIndex].copy(status = "RUNNING")
                            pushLiveStreamUpdate()
                        }

                        val toolResult = when {
                            resolved.server.id == AttachedFolderMcpHandler.SERVER_ATTACHED_FOLDER &&
                                attachedFolder != null -> {
                                val res = attachedFolderMcpHandler.executeTool(
                                    folder = attachedFolder,
                                    toolName = resolved.definition.name,
                                    argumentsJson = call.argumentsJson,
                                )
                                if (!res.isError && resolved.definition.name in AttachedFolderMcpHandler.WRITE_TOOL_NAMES) {
                                    runCatching { workspaceController.refreshInspectionFor(attachedFolder) }
                                }
                                res
                            }
                            resolved.server.id == LocalMcpToolProvider.SERVER_DEVICE_BROWSER &&
                                !isAppInForeground -> {
                                com.webjected.agentmesh.data.mcp.McpToolCallResult(
                                    isError = true,
                                    contentText = BrowserGuardrails.buildRequiresForegroundJson(resolved.definition.name),
                                    durationMs = 0L,
                                )
                            }
                            else -> {
                                mcpManager.executeTool(resolved, call.argumentsJson)
                            }
                        }
                        executedToolCalls[entryIndex] = executedToolCalls[entryIndex].copy(
                            status = if (toolResult.isError) "ERROR" else "SUCCESS",
                            latencyMs = toolResult.durationMs,
                            resultText = toolResult.contentText,
                        )
                        pushLiveStreamUpdate()

                        stepResults += LlmToolResult(
                            callId = call.id,
                            toolName = call.name,
                            content = toolResult.contentText,
                            isError = toolResult.isError,
                        )
                    }

                    // Append assistant tool-use turn + user tool-results turn for next model pass
                    workingMessages += LlmMessage(
                        role = "assistant",
                        content = stepContent.toString(),
                        toolCalls = stepToolCalls,
                    )
                    workingMessages += LlmMessage(
                        role = "user",
                        content = "",
                        toolResults = stepResults,
                    )

                    if (step == maxSteps) {
                        if (contentBuilder.isNotEmpty()) contentBuilder.append("\n\n")
                        contentBuilder.append("*(Stopped after reaching the $maxSteps-step MCP tool limit.)*")
                    }
                }
            } catch (ce: CancellationException) {
                wasStopped = true
            } catch (_: OutOfMemoryError) {
                streamError = appContext.getString(R.string.local_model_error_oom)
            } catch (e: Exception) {
                streamError = e.message ?: "Unexpected streaming error"
            } finally {
                _pendingApproval.value = null
                activeApprovalDeferred = null
                val inlineExtracted = ImageGenerationPolicy.extractInlineDataUriImages(contentBuilder.toString())
                if (inlineExtracted.images.isNotEmpty()) {
                    inlineExtracted.images.forEach { payload ->
                        val bytes = payload.bytes ?: return@forEach
                        val saved = runCatching {
                            generatedImageStore.saveGeneratedImage(
                                conversationId = conversationId,
                                bytes = bytes,
                                mimeType = payload.mimeType,
                                revisedPrompt = payload.revisedPrompt,
                                isIncognito = isIncognito,
                            )
                        }.getOrNull()
                        if (saved != null) {
                            generatedImages += saved
                        }
                    }
                    contentBuilder.clear()
                    contentBuilder.append(inlineExtracted.cleanedText)
                }

                val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val elapsedSec = elapsedMs / 1000f
                val estTokens = reportedOutputTokens.takeIf { it > 0 }
                    ?: ((contentBuilder.length + thinkingBuilder.length) / 4)
                val tokPerSec = if (estTokens > 0 && elapsedSec > 0.05f) estTokens / elapsedSec else null

                val telemetry = buildString {
                    if (wasStopped) append("Stopped · ")
                    if (generatedImages.isNotEmpty()) {
                        append("${generatedImages.size} ")
                        append(if (generatedImages.size == 1) "image · " else "images · ")
                    }
                    if (executedToolCalls.isNotEmpty()) {
                        append("${executedToolCalls.size} MCP ")
                        append(if (executedToolCalls.size == 1) "call · " else "calls · ")
                    }
                    if (tokPerSec != null) {
                        append("${"%.1f".format(tokPerSec)} tok/s · ")
                    } else {
                        append("${"%.1f".format(elapsedSec)}s · ")
                    }
                    append("BYOK · ")
                    append(modelDisplayName)
                }

                StreamLifecyclePolicy.finalizeNonCancellably {
                    finalizeAssistantMessage(
                        conversationId = conversationId,
                        assistantMessageId = assistantMessageId,
                        content = contentBuilder.toString(),
                        thinking = thinkingBuilder.toString().ifBlank { null },
                        thinkingSeconds = thinkingDurationSec,
                        toolCalls = executedToolCalls.toList(),
                        generatedImages = generatedImages.toList(),
                        telemetry = telemetry,
                        tokensPerSecond = tokPerSec,
                        errorMessage = streamError,
                        errorActionType = streamErrorActionType,
                        errorActionTarget = streamErrorActionTarget,
                        status = when {
                            wasStopped -> "ABORTED"
                            streamError != null -> "ERROR"
                            else -> "COMPLETED"
                        },
                        isIncognito = isIncognito,
                    )
                    _activeStream.update { StreamLifecyclePolicy.clearIfMatching(it, assistantMessageId) }
                    browserController.finishTurnIfIdle()
                }
            }
        }
    }

    private suspend fun finalizeAssistantMessage(
        conversationId: String,
        assistantMessageId: String,
        content: String,
        thinking: String?,
        thinkingSeconds: Int?,
        toolCalls: List<PersistedToolCall>,
        generatedImages: List<PersistedGeneratedImage> = emptyList(),
        telemetry: String,
        tokensPerSecond: Float?,
        errorMessage: String?,
        errorActionType: String?,
        errorActionTarget: String?,
        status: String = if (errorMessage != null) "ERROR" else "COMPLETED",
        isIncognito: Boolean,
    ) {
        if (isIncognito) {
            _incognitoMessages.update { list ->
                list.map { msg ->
                    if (msg.id == assistantMessageId) {
                        msg.copy(
                            content = content,
                            thinkingContent = thinking,
                            thinkingSeconds = thinkingSeconds,
                            toolCalls = toolCalls,
                            generatedImages = generatedImages,
                            telemetry = telemetry,
                            errorMessage = errorMessage,
                            errorActionType = errorActionType,
                            errorActionTarget = errorActionTarget,
                            isStopped = status == "ABORTED",
                        )
                    } else {
                        msg
                    }
                }
            }
        } else {
            messageDao.updateContent(
                id = assistantMessageId,
                content = content,
                thinkingContent = thinking,
                thinkingSeconds = thinkingSeconds,
                toolCallsJson = encodeToolCalls(toolCalls),
                generatedImagesJson = encodeGeneratedImages(generatedImages),
                telemetry = telemetry,
                tokensPerSecond = tokensPerSecond,
                errorMessage = errorMessage,
                errorActionType = errorActionType,
                errorActionTarget = errorActionTarget,
                status = status,
            )
            conversationDao.updateModelAndTimestamp(
                id = conversationId,
                modelId = conversationDao.getById(conversationId)?.modelId.orEmpty(),
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun encodeToolCalls(calls: List<PersistedToolCall>): String? =
        if (calls.isEmpty()) null else json.encodeToString(calls)

    private fun encodeGeneratedImages(images: List<PersistedGeneratedImage>): String? =
        if (images.isEmpty()) null else json.encodeToString(images)

    private fun decodeGeneratedImages(raw: String?): List<PersistedGeneratedImage> =
        tolerantJson.decodeOrQuarantine(
            raw = raw,
            sourceTag = "messages.generatedImagesJson",
            fallback = emptyList(),
        )

    private fun decodeDiscoveredImageModels(raw: String?): List<DiscoveredImageModel> =
        tolerantJson.decodeOrQuarantine(
            raw = raw,
            sourceTag = "provider_configs.imageCapableModelsJson",
            fallback = emptyList(),
        )

    private fun decodeAttachments(raw: String?): List<PendingAttachment> =
        tolerantJson.decodeOrQuarantine(
            raw = raw,
            sourceTag = "messages.attachmentsJson",
            fallback = emptyList(),
        )

    data class ParsedModelKey(val providerId: String, val rawModelId: String)

    companion object {
        const val INCOGNITO_THREAD_ID = "__incognito__"

        fun parseModelKey(modelKey: String): ParsedModelKey {
            val idx = modelKey.indexOf("::")
            return if (idx > 0) {
                ParsedModelKey(
                    providerId = modelKey.substring(0, idx),
                    rawModelId = modelKey.substring(idx + 2),
                )
            } else {
                ParsedModelKey(providerId = "local", rawModelId = modelKey)
            }
        }

        fun buildModelKey(providerId: String, rawModelId: String): String =
            "$providerId::$rawModelId"

        fun deriveThreadTitle(prompt: String): String {
            val singleLine = prompt.replace(Regex("\\s+"), " ").trim()
            return if (singleLine.length <= 42) singleLine else singleLine.take(42).trimEnd() + "…"
        }
    }
}
