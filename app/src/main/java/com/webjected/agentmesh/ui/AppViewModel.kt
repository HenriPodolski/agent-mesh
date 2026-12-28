package com.webjected.agentmesh.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.attachments.AttachmentManager
import com.webjected.agentmesh.data.attachments.ChatPhotoStore
import com.webjected.agentmesh.data.attachments.ContextBudgetEstimator
import com.webjected.agentmesh.data.attachments.PendingAttachment
import com.webjected.agentmesh.data.billing.TipJarBillingManager
import com.webjected.agentmesh.data.billing.TipJarState
import com.webjected.agentmesh.data.browser.BrowserSessionState
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.browser.DomainApprovalDecision
import com.webjected.agentmesh.data.chat.ActiveStreamState
import com.webjected.agentmesh.data.chat.ChatSessionManager
import com.webjected.agentmesh.data.chat.IncognitoMessage
import com.webjected.agentmesh.data.chat.InterruptedStreamCause
import com.webjected.agentmesh.data.chat.InterruptedStreamRecoveryPolicy
import com.webjected.agentmesh.data.chat.PersistedToolCall
import com.webjected.agentmesh.data.export.AutoBackupScheduler
import com.webjected.agentmesh.data.export.DataExportManager
import com.webjected.agentmesh.data.images.DiscoveredImageModel
import com.webjected.agentmesh.data.images.GeneratedImageStore
import com.webjected.agentmesh.data.images.GeneratedImagesStorageSummary
import com.webjected.agentmesh.data.images.ImageAspectRatio
import com.webjected.agentmesh.data.images.ImageGenerationOptions
import com.webjected.agentmesh.data.images.ImageGenerationPolicy
import com.webjected.agentmesh.data.images.PersistedGeneratedImage
import com.webjected.agentmesh.data.local.db.AgentMeshDatabase
import com.webjected.agentmesh.data.local.db.ConversationEntity
import com.webjected.agentmesh.data.local.db.DatabaseSeeder
import com.webjected.agentmesh.data.local.db.LocalModelEntity
import com.webjected.agentmesh.data.local.db.McpServerEntity
import com.webjected.agentmesh.data.local.db.MessageEntity
import com.webjected.agentmesh.data.local.db.ProviderConfigEntity
import com.webjected.agentmesh.data.local.db.ScheduledTaskEntity
import com.webjected.agentmesh.data.local.db.TaskRunLogEntity
import com.webjected.agentmesh.data.local.llm.DeviceMemoryMonitor
import com.webjected.agentmesh.data.local.llm.HuggingFaceDownloadAuth
import com.webjected.agentmesh.data.local.llm.LiteRtLmClient
import com.webjected.agentmesh.data.local.llm.LocalModelManager
import com.webjected.agentmesh.data.local.llm.ModelDownloadWorker
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.KeyVaultKeys
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.PendingToolApproval
import com.webjected.agentmesh.data.mcp.StreamableHttpMcpTransport
import com.webjected.agentmesh.data.mcp.ToolApprovalDecision
import com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
import com.webjected.agentmesh.data.network.LocalNetworkAccess
import com.webjected.agentmesh.data.network.NetworkMonitor
import com.webjected.agentmesh.data.remote.auth.OpenRouterAuthResult
import com.webjected.agentmesh.data.remote.auth.OpenRouterOAuthManager
import com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
import com.webjected.agentmesh.data.remote.llm.LlmProviderType
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import com.webjected.agentmesh.data.remote.llm.ProviderNetworkOptions
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import com.webjected.agentmesh.data.worker.TaskScheduler
import com.webjected.agentmesh.data.worker.TaskToolTraceRecord
import com.webjected.agentmesh.data.workspace.AttachedFolderMcpHandler
import com.webjected.agentmesh.data.workspace.ChatWorkspaceController
import com.webjected.agentmesh.data.workspace.FolderAccessMode
import com.webjected.agentmesh.data.workspace.WorkspaceControllerState
import com.webjected.agentmesh.data.workspace.WorkspacePathPolicy
import com.webjected.agentmesh.data.workspace.toAttachedFolderConfig
import com.webjected.agentmesh.ui.model.AppDestination
import com.webjected.agentmesh.ui.model.AppUiState
import com.webjected.agentmesh.ui.model.AttachmentChipUi
import com.webjected.agentmesh.ui.model.BackupPromptMode
import com.webjected.agentmesh.ui.model.ByokPreset
import com.webjected.agentmesh.ui.model.ByokProviderUi
import com.webjected.agentmesh.ui.model.ChatMessageUi
import com.webjected.agentmesh.ui.model.ChatThreadUi
import com.webjected.agentmesh.ui.model.ErrorAction
import com.webjected.agentmesh.data.model.ErrorActionType
import com.webjected.agentmesh.ui.model.GeneratedImageUi
import com.webjected.agentmesh.ui.model.HfAuthFeedback
import com.webjected.agentmesh.ui.model.McpFormFeedback
import com.webjected.agentmesh.ui.model.McpPermissionMode
import com.webjected.agentmesh.ui.model.McpServerUi
import com.webjected.agentmesh.ui.model.MessageRole
import com.webjected.agentmesh.ui.model.MockSeedData
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.model.ModelRuntime
import com.webjected.agentmesh.ui.model.ProviderFormFeedback
import com.webjected.agentmesh.ui.model.RelativeTimeFormatter
import com.webjected.agentmesh.ui.model.ScheduledTaskUi
import com.webjected.agentmesh.ui.model.TaskRunLogUi
import com.webjected.agentmesh.ui.model.TaskToolTraceUi
import com.webjected.agentmesh.ui.model.ThreadGroup
import com.webjected.agentmesh.ui.model.ToolCallStatus
import com.webjected.agentmesh.ui.model.ToolCallUi
import com.webjected.agentmesh.data.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

sealed interface AppUiEvent {
    data class Snackbar(val message: String) : AppUiEvent
    data class ShareText(val text: String, val subject: String = "Agent Mesh") : AppUiEvent
    data class ShareFile(val uri: Uri, val mimeType: String, val title: String) : AppUiEvent
    data class OpenUrl(val url: String) : AppUiEvent
}

private data class LocalUiOverrides(
    val destination: AppDestination = AppDestination.EMPTY_CHAT,
    val activeThreadId: String = "",
    val isIncognito: Boolean = false,
    val composerText: String = "",
    val pendingAttachments: List<PendingAttachment> = emptyList(),
    val drawerSearchQuery: String = "",
    val expandedThinkingIds: Set<String> = emptySet(),
    val expandedToolIds: Set<String> = emptySet(),
    val providerStatusNotes: Map<String, String> = emptyMap(),
    /** Part of the state so that texts built in the view model are rebuilt when the language changes. */
    val localeTags: String = "",
    val providerFormFeedback: ProviderFormFeedback = ProviderFormFeedback(),
    val mcpFormFeedback: McpFormFeedback = McpFormFeedback(),
    val runningTaskIds: Set<String> = emptySet(),
    val downloadingProgress: Map<String, Float> = emptyMap(),
    val localModelErrors: Map<String, String> = emptyMap(),
    val huggingFaceTokenDraft: String = "",
    val hfAuthFeedback: HfAuthFeedback = HfAuthFeedback(),
    val pendingSettingsSheet: String? = null,
    val highlightedProviderId: String? = null,
    val showModelSelectorSheet: Boolean = false,
    val imageGenerationOptions: ImageGenerationOptions = ImageGenerationOptions(),
    val generatedImagesSummary: GeneratedImagesStorageSummary = GeneratedImagesStorageSummary(),
    val pendingBackupPrompt: BackupPromptMode? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val appContext: Context,
    private val database: AgentMeshDatabase,
    private val keyVault: KeyVault,
    private val settingsDataStore: SettingsDataStore,
    private val networkMonitor: NetworkMonitor,
    private val openAiClient: OpenAiCompatibleLlmClient,
    private val endpointAutoDetector: EndpointAutoDetector,
    private val openRouterOAuthManager: OpenRouterOAuthManager,
    private val mcpManager: McpManager,
    private val attachmentManager: AttachmentManager,
    private val generatedImageStore: GeneratedImageStore,
    private val chatPhotoStore: ChatPhotoStore,
    private val taskScheduler: TaskScheduler,
    private val localModelManager: LocalModelManager,
    private val deviceMemoryMonitor: DeviceMemoryMonitor,
    private val liteRtLmClient: LiteRtLmClient,
    private val tipJarBillingManager: TipJarBillingManager,
    private val chatSessionManager: ChatSessionManager,
    val browserController: DeviceBrowserController,
    private val workspaceController: ChatWorkspaceController,
    private val dataExportManager: DataExportManager,
    private val autoBackupScheduler: AutoBackupScheduler,
    private val tolerantJson: TolerantJson,
    private val json: Json,
) : ViewModel() {

    private val initialThreadId: String = savedStateHandle.get<String>(STATE_KEY_THREAD_ID)
        ?.takeIf { it != ChatSessionManager.INCOGNITO_THREAD_ID }
        .orEmpty()

    private val initialDestination: AppDestination = savedStateHandle.get<String>(STATE_KEY_DESTINATION)
        ?.let { stored -> runCatching { AppDestination.valueOf(stored) }.getOrNull() }
        ?.let { dest ->
            if (dest == AppDestination.ACTIVE_CHAT && initialThreadId.isBlank()) {
                AppDestination.EMPTY_CHAT
            } else {
                dest
            }
        }
        ?: if (initialThreadId.isNotBlank()) AppDestination.ACTIVE_CHAT else AppDestination.EMPTY_CHAT

    private val initialComposerText: String = savedStateHandle.get<String>(STATE_KEY_COMPOSER_TEXT).orEmpty()

    private val localState = MutableStateFlow(
        LocalUiOverrides(
            destination = initialDestination,
            activeThreadId = initialThreadId,
            composerText = initialComposerText,
        ),
    )
    private val hfTokenSaveMutex = Mutex()
    private val reportedFailedDownloadWorkIds = mutableSetOf<UUID>()

    // A channel holds events raised before the UI collects them, e.g. a sign-in result right after a cold start.
    private val _events = Channel<AppUiEvent>(capacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: Flow<AppUiEvent> = _events.receiveAsFlow()

    /** Kept out of [uiState], which is computed on a background thread: a text field needs its own text back at once. */
    val composerText: Flow<String> = localState.map { it.composerText }.distinctUntilChanged()

    private val searchQueryFlow = MutableStateFlow("")
    private val activeThreadIdFlow = MutableStateFlow(initialThreadId)

    private val conversationsFlow = searchQueryFlow.flatMapLatest { raw ->
        val q = raw.trim()
        if (q.isEmpty()) {
            database.conversationDao().observeAll()
        } else {
            val ftsToken = q.replace(Regex("[^\\p{L}\\p{N}_ ]"), " ")
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .joinToString(" ") { "$it*" }
            if (ftsToken.isBlank()) {
                database.conversationDao().observeAll()
            } else {
                database.conversationDao().search(likeQuery = q, ftsQuery = ftsToken)
                    .catch { err ->
                        // A search the index cannot parse must not take the whole UI state down.
                        // Log only exception class name so user search queries never leak into logcat.
                        Log.w(TAG, "Chat search failed (${err::class.simpleName})")
                        emit(emptyList())
                    }
            }
        }
    }

    private val activeRoomMessagesFlow = activeThreadIdFlow.flatMapLatest { threadId ->
        if (threadId.isBlank() || threadId == ChatSessionManager.INCOGNITO_THREAD_ID) {
            flowOf(emptyList())
        } else {
            database.messageDao().observeByConversation(threadId)
        }
    }

    private val persistedConfigsFlow = combine(
        database.providerConfigDao().observeAll(),
        keyVault.observeConfiguredKeys(),
        database.mcpServerDao().observeAll(),
        database.localModelDao().observeAll(),
    ) { providers, configuredKeys, mcpServers, localModels ->
        PersistedConfigs(providers, configuredKeys, mcpServers, localModels)
    }

    private val tasksFlow = combine(
        database.scheduledTaskDao().observeAllTasks(),
        database.scheduledTaskDao().observeAllLogs(),
    ) { tasks, logs -> tasks to logs }

    private val liveChatFlow = combine(
        conversationsFlow,
        activeRoomMessagesFlow,
        chatSessionManager.activeStream,
        chatSessionManager.incognitoMessages,
        chatSessionManager.pendingApproval,
    ) { conversations, roomMessages, activeStream, incognitoMessages, pendingApproval ->
        LiveChatSnapshot(conversations, roomMessages, activeStream, incognitoMessages, pendingApproval)
    }

    val uiState: StateFlow<AppUiState> = combine(
        localState,
        settingsDataStore.settingsFlow,
        networkMonitor.isOnline,
        persistedConfigsFlow,
        combine(
            tasksFlow,
            liveChatFlow,
            tipJarBillingManager.state,
            liteRtLmClient.runtimeStatus,
            combine(
                tolerantJson.quarantinedCountFlow,
                browserController.state,
                workspaceController.state,
            ) { q, b, w -> Triple(q, b, w) },
        ) { tasksPair, chat, tipJar, localRuntime, extra ->
            RuntimeBundle(tasksPair, chat, tipJar, localRuntime, extra.first, extra.second, extra.third)
        },
    ) { local, settings, deviceOnline, configs, runtime ->
        val tasksPair = runtime.tasksPair
        val chat = runtime.chat
        val tipJar = runtime.tipJar
        val localRuntime = runtime.localRuntime
        val quarantinedCount = runtime.quarantinedCount
        val browserState = runtime.browserState
        val workspaceState = runtime.workspaceState
        val effectiveOffline = !deviceOnline || settings.simulateOfflineMode

        // Only surface providers that the user actually set up
        val configuredProviders = configs.providers.filter { entity ->
            val hasKey = configs.configuredKeys.contains(KeyVaultKeys.providerApiKey(entity.id))
            hasKey || entity.isVerified || entity.id.startsWith("custom_")
        }

        val memSnapshot = deviceMemoryMonitor.cachedSnapshot()
        val decodedProviderModels = configuredProviders.associate { entity ->
            entity.id to tolerantJson.decodeOrQuarantine<List<String>>(
                raw = entity.availableModelsJson,
                sourceTag = "provider_configs.availableModelsJson(${entity.id})",
                fallback = emptyList(),
            )
        }
        val models = buildModelOptions(
            providers = configuredProviders,
            decodedProviderModels = decodedProviderModels,
            configuredKeys = configs.configuredKeys,
            localModels = configs.localModels,
            downloadingProgress = local.downloadingProgress,
            localModelErrors = local.localModelErrors,
            availableRamGb = memSnapshot.availableRamGb,
            totalRamGb = memSnapshot.totalRamGb,
            simulateOffline = settings.simulateOfflineMode,
        )

        val resolvedModelId = resolveActiveModelId(
            requestedId = settings.activeModelId,
            models = models,
            effectiveOffline = effectiveOffline,
        )

        val byokProviders = configuredProviders.map { entity ->
            val hasKey = configs.configuredKeys.contains(KeyVaultKeys.providerApiKey(entity.id))
            val modelCount = decodedProviderModels[entity.id]?.size ?: 0
            ByokProviderUi(
                id = entity.id,
                name = entity.name,
                providerType = entity.providerType,
                baseUrl = entity.baseUrl,
                defaultBaseUrl = DatabaseSeeder.defaultBaseUrlFor(entity.id).ifBlank { entity.baseUrl },
                apiKey = if (hasKey) "••••••••••••••••" else "",
                isConnected = entity.isVerified,
                supportsCustomBaseUrl = entity.supportsCustomBaseUrl,
                hasStoredKey = hasKey,
                isTesting = local.providerFormFeedback.isBusy && local.highlightedProviderId == entity.id,
                modelCount = modelCount,
                statusDetail = local.providerStatusNotes[entity.id]
                    ?: entity.lastLatencyMs?.let { "$it ms" },
                supportsOAuthSignIn = entity.id == "openrouter",
                consoleKeyUrl = consoleKeyUrlFor(entity.id),
                allowSelfSignedTls = entity.allowSelfSignedTls,
                forceHttp11 = entity.forceHttp11,
            )
        }

        val mcpServers = configs.mcpServers.map { entity ->
            McpServerUi(
                id = entity.id,
                name = builtInServerName(entity),
                url = entity.url,
                toolCount = entity.toolCount,
                enabled = entity.enabled,
                isBuiltIn = entity.isBuiltIn,
                hasStoredToken = configs.configuredKeys.contains(KeyVaultKeys.mcpBearerToken(entity.id)),
                permissionMode = runCatching { McpPermissionMode.valueOf(entity.permissionMode) }
                    .getOrDefault(McpPermissionMode.AUTO_READ_ONLY),
            )
        }

        val threads = chat.conversations.map { conv ->
            ChatThreadUi(
                id = conv.id,
                title = conv.title,
                timeLabel = formatRelativeTime(conv.updatedAt),
                group = classifyThreadGroup(conv.updatedAt),
                isPinned = conv.isPinned,
                isScheduled = conv.sourceTaskId != null,
                attachedFolderName = conv.attachedFolderName,
                messages = emptyList(),
            )
        }

        val activeAttachedFolder = when {
            local.isIncognito -> workspaceState.incognitoFolder
            local.activeThreadId.isBlank() -> workspaceState.draftFolder
            else -> chat.conversations.firstOrNull { it.id == local.activeThreadId }?.toAttachedFolderConfig()
        }
        val matchingInspection = workspaceState.activeInspection?.takeIf {
            activeAttachedFolder != null && it.treeUri == activeAttachedFolder.treeUri
        }

        val activeMessages = if (local.isIncognito) {
            mapIncognitoMessages(
                messages = chat.incognitoMessages,
                stream = chat.activeStream,
                expandedThinkingIds = local.expandedThinkingIds,
                expandedToolIds = local.expandedToolIds,
            )
        } else {
            mapRoomMessages(
                messages = chat.roomMessages,
                stream = chat.activeStream,
                expandedThinkingIds = local.expandedThinkingIds,
                expandedToolIds = local.expandedToolIds,
            )
        }

        val logsByTask = tasksPair.second.groupBy { it.taskId }
        val tasks = tasksPair.first.map { task ->
            val latestLog = logsByTask[task.id]?.firstOrNull()
            mapTaskEntity(
                entity = task,
                latestLog = latestLog,
                isRunning = local.runningTaskIds.contains(task.id),
            )
        }

        val isStreamingCurrent = chat.activeStream?.isStreaming == true &&
            (
                (local.isIncognito && chat.activeStream.conversationId == ChatSessionManager.INCOGNITO_THREAD_ID) ||
                    (!local.isIncognito && chat.activeStream.conversationId == local.activeThreadId)
                )

        val currentPendingApproval = chat.pendingApproval?.takeIf { approval ->
            (local.isIncognito && approval.conversationId == ChatSessionManager.INCOGNITO_THREAD_ID) ||
                (!local.isIncognito && approval.conversationId == local.activeThreadId)
        }

        val attachmentChips = local.pendingAttachments.map { att ->
            AttachmentChipUi(
                id = att.id,
                name = att.displayName,
                mimeLabel = attachmentTypeLabel(att.shortBadge),
                previewUri = att.previewUri,
                previewBase64 = if (att.previewUri == null) att.base64Image else null,
            )
        }

        val contextBudget = ContextBudgetEstimator.estimate(
            systemPrompt = settings.defaultSystemPrompt,
            historyTexts = activeMessages.map { it.text },
            draftText = local.composerText,
            pendingAttachments = local.pendingAttachments,
            toolSchemaChars = if (settings.mcpToolsEnabled) mcpServers.filter { it.enabled }.sumOf { it.toolCount * 240 } else 0,
            modelId = resolvedModelId,
            configuredTokenCap = settings.contextTokenCap,
        )

        AppUiState(
            destination = local.destination,
            themeMode = settings.themeMode,
            dynamicColor = settings.dynamicColor,
            proseFontScale = settings.proseFontScale,
            offlineMode = effectiveOffline,
            simulateOfflineMode = settings.simulateOfflineMode,
            isDeviceOnline = deviceOnline,
            isIncognito = local.isIncognito,
            extendedThinkingEnabled = settings.extendedThinkingEnabled,
            mcpToolsEnabled = settings.mcpToolsEnabled,
            systemPrompt = settings.defaultSystemPrompt,
            contextTokenCap = settings.contextTokenCap,
            autoBackupEnabled = settings.autoBackupEnabled,
            autoBackupFolderLabel = settings.autoBackupFolderLabel,
            autoBackupMaxSnapshots = settings.autoBackupMaxSnapshots,
            autoBackupIncludeImages = settings.autoBackupIncludeImages,
            lastAutoBackupLabel = settings.lastAutoBackupAt
                .takeIf { it > 0L }
                ?.let(::formatRelativeTime)
                .orEmpty(),
            generatedImagesSummary = local.generatedImagesSummary,
            pendingBackupPrompt = local.pendingBackupPrompt,
            imageGenerationOptions = local.imageGenerationOptions,
            quarantinedRecordsCount = quarantinedCount,
            browserMaxSteps = settings.browserMaxSteps,
            browserPersistSessionCookies = settings.browserPersistSessionCookies,
            browserSessionState = browserState,
            activeModelId = resolvedModelId,
            activeThreadId = local.activeThreadId,
            isStreaming = isStreamingCurrent,
            composerText = local.composerText,
            pendingAttachments = attachmentChips,
            drawerSearchQuery = local.drawerSearchQuery,
            huggingFaceToken = local.huggingFaceTokenDraft,
            hfAuthFeedback = local.hfAuthFeedback,
            availableRamGb = memSnapshot.availableRamGb,
            totalRamGb = memSnapshot.totalRamGb,
            localRuntimeStatus = localRuntime,
            models = models,
            byokProviders = byokProviders,
            providerFormFeedback = local.providerFormFeedback,
            mcpServers = mcpServers,
            mcpFormFeedback = local.mcpFormFeedback,
            pendingApproval = currentPendingApproval,
            contextBudget = contextBudget,
            tipJarState = tipJar,
            threads = threads,
            activeMessages = activeMessages,
            tasks = tasks,
            starterPrompts = MockSeedData.starterPrompts,
            pendingSettingsSheet = local.pendingSettingsSheet,
            highlightedProviderId = local.highlightedProviderId,
            showModelSelectorSheet = local.showModelSelectorSheet,
            attachedFolder = activeAttachedFolder,
            attachedFolderInspection = matchingInspection,
            pendingFolderTrustPrompt = workspaceState.pendingTrustPrompt,
            showFolderInspectorSheet = workspaceState.showInspectorSheet && activeAttachedFolder != null,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState(
            isLoading = true,
            destination = AppDestination.EMPTY_CHAT,
            themeMode = ThemeMode.SYSTEM,
            models = emptyList(),
            byokProviders = emptyList(),
            threads = emptyList(),
            tasks = emptyList(),
        ),
    )

    init {
        viewModelScope.launch {
            localState
                .map { Triple(it.destination, if (it.isIncognito) "" else it.activeThreadId, if (it.isIncognito) "" else it.composerText) }
                .distinctUntilChanged()
                .collect { (dest, threadId, draft) ->
                    savedStateHandle[STATE_KEY_DESTINATION] = dest.name
                    savedStateHandle[STATE_KEY_THREAD_ID] = threadId
                    savedStateHandle[STATE_KEY_COMPOSER_TEXT] = draft.take(MAX_SAVED_DRAFT_CHARS)
                }
        }
        viewModelScope.launch {
            DatabaseSeeder.ensureSeeded(database, json)
            recoverInterruptedStreams()
            backfillCatalogDownloadUrls()
            cleanupUnconfiguredSeededProviders()
            val savedHf = keyVault.getSecret(KeyVaultKeys.HF_ACCESS_TOKEN).orEmpty()
            if (savedHf.isNotBlank()) {
                localState.update { it.copy(huggingFaceTokenDraft = savedHf) }
            }
            if (keyVault.consumeResetNotice()) {
                emitSnackbar(appContext.getString(R.string.error_keyvault_reset))
            }
        }
        viewModelScope.launch {
            openRouterOAuthManager.authCodes.collect { code ->
                completeOpenRouterOAuth(code)
            }
        }
        viewModelScope.launch {
            chatSessionManager.unreachableMcpServers.collect { server ->
                val text = if (server.hasCachedTools) {
                    R.string.mcp_server_unreachable_cached
                } else {
                    R.string.mcp_server_unreachable_no_tools
                }
                emitSnackbar(appContext.getString(text, server.name))
            }
        }
        observeWorkManagerProgress()
    }

    private suspend fun recoverInterruptedStreams() {
        val liveMessageId = chatSessionManager.activeStream.value?.assistantMessageId
        val interrupted = database.messageDao().getInterruptedStreamingMessages()
            .filterNot { it.id == liveMessageId }
        if (interrupted.isEmpty()) return
        val wasLowMemoryOrAnr = deviceMemoryMonitor.wasPreviousExitLowMemoryOrAnr()
        interrupted.forEach { msg ->
            val conversation = database.conversationDao().getById(msg.conversationId)
            val decision = InterruptedStreamRecoveryPolicy.classify(
                conversationModelId = conversation?.modelId,
                previousExitWasLowMemoryOrAnr = wasLowMemoryOrAnr,
            )
            val errorMessage = when (decision.cause) {
                InterruptedStreamCause.LOCAL_OR_LOW_MEMORY ->
                    appContext.getString(R.string.chat_interrupted_low_memory)
                InterruptedStreamCause.UNEXPECTED_TERMINATION ->
                    appContext.getString(R.string.chat_interrupted_generic)
            }
            val errorActionType = if (decision.suggestModelSwitch) {
                ErrorActionType.OPEN_MODEL_SELECTOR.name
            } else {
                null
            }
            database.messageDao().markInterruptedStreamRecovered(
                id = msg.id,
                status = decision.status,
                errorMessage = errorMessage,
                errorActionType = errorActionType,
            )
        }
    }

    private suspend fun backfillCatalogDownloadUrls() {
        val defaultsById = DatabaseSeeder.defaultLocalModels().associateBy { it.id }
        database.localModelDao().getAllSync().forEach { existing ->
            val defaultModel = defaultsById[existing.id] ?: return@forEach
            val defaultUrl = defaultModel.downloadUrl
            val needsUrlUpdate = !defaultUrl.isNullOrBlank() &&
                (existing.downloadUrl.isNullOrBlank() || (!existing.installed && existing.downloadUrl != defaultUrl))
            val needsMetadataUpdate = existing.quantization != defaultModel.quantization ||
                existing.ramLabel != defaultModel.ramLabel ||
                existing.name != defaultModel.name ||
                existing.shortName != defaultModel.shortName
            if (needsUrlUpdate || needsMetadataUpdate) {
                database.localModelDao().upsert(
                    existing.copy(
                        name = defaultModel.name,
                        shortName = defaultModel.shortName,
                        quantization = defaultModel.quantization,
                        ramLabel = defaultModel.ramLabel,
                        downloadUrl = if (needsUrlUpdate) defaultUrl else existing.downloadUrl,
                    ),
                )
            }
        }
    }

    private fun observeWorkManagerProgress() {
        val wm = WorkManager.getInstance(appContext)
        viewModelScope.launch {
            wm.getWorkInfosByTagFlow(ModelDownloadWorker.TAG_MODEL_DOWNLOAD).collect { infos ->
                val progressMap = mutableMapOf<String, Float>()
                val latestErrors = mutableMapOf<String, String>()
                infos.forEach { info ->
                    val modelTag = info.tags.firstOrNull { it.startsWith("model_id_") }
                        ?.removePrefix("model_id_") ?: return@forEach
                    when (info.state) {
                        WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING -> {
                            val p = info.progress.getFloat(ModelDownloadWorker.KEY_PROGRESS, 0.02f)
                            progressMap[modelTag] = p.coerceIn(0f, 0.99f)
                            latestErrors.remove(modelTag)
                        }
                        WorkInfo.State.SUCCEEDED -> {
                            latestErrors.remove(modelTag)
                        }
                        WorkInfo.State.FAILED -> {
                            val err = info.outputData.getString(ModelDownloadWorker.KEY_ERROR)
                            if (!err.isNullOrBlank()) {
                                latestErrors[modelTag] = err
                                if (reportedFailedDownloadWorkIds.add(info.id)) {
                                    emitSnackbar(err)
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                localState.update { current ->
                    val updatedErrors = current.localModelErrors.toMutableMap()
                    progressMap.keys.forEach { updatedErrors.remove(it) }
                    latestErrors.forEach { (id, err) -> updatedErrors[id] = err }
                    current.copy(
                        downloadingProgress = progressMap,
                        localModelErrors = updatedErrors,
                    )
                }
            }
        }
        viewModelScope.launch {
            wm.getWorkInfosByTagFlow(TaskScheduler.TAG_MANUAL_TASK).collect { infos ->
                val running = infos
                    .filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
                    .mapNotNull { info ->
                        info.tags.firstOrNull { it.startsWith("task_id_") }?.removePrefix("task_id_")
                    }
                    .toSet()
                localState.update { it.copy(runningTaskIds = running) }
            }
        }
    }

    private suspend fun cleanupUnconfiguredSeededProviders() {
        val keys = keyVault.observeConfiguredKeys().first()
        val legacyIds = setOf("openrouter", "anthropic", "gemini", "openai", "custom")
        database.providerConfigDao().getAllSync().forEach { provider ->
            val hasKey = keys.contains(KeyVaultKeys.providerApiKey(provider.id))
            if (provider.id in legacyIds && !hasKey && !provider.isVerified) {
                database.providerConfigDao().deleteById(provider.id)
            }
        }
    }

    // Actionable Error Recovery Pattern
    fun onLocaleChanged(localeTags: String) {
        localState.update { it.copy(localeTags = localeTags) }
    }

    fun handleErrorAction(action: ErrorAction) {
        when (action.type) {
            ErrorActionType.OPEN_BYOK_PROVIDERS -> {
                localState.update {
                    it.copy(
                        destination = AppDestination.SETTINGS,
                        pendingSettingsSheet = "BYOK",
                        highlightedProviderId = action.targetId,
                    )
                }
            }
            ErrorActionType.OPEN_MODEL_SELECTOR -> {
                localState.update { it.copy(showModelSelectorSheet = true) }
            }
            ErrorActionType.OPEN_LOCAL_MODELS -> {
                localState.update {
                    it.copy(
                        destination = AppDestination.SETTINGS,
                        pendingSettingsSheet = "LOCAL_MODELS",
                    )
                }
            }
            ErrorActionType.OPEN_MCP_SERVERS -> {
                localState.update {
                    it.copy(
                        destination = AppDestination.SETTINGS,
                        pendingSettingsSheet = "MCP",
                    )
                }
            }
        }
    }

    fun consumePendingSettingsSheet() {
        localState.update { it.copy(pendingSettingsSheet = null) }
    }

    fun setModelSelectorVisible(visible: Boolean) {
        if (visible && uiState.value.byokProviders.isEmpty() && uiState.value.models.none { it.installed }) {
            // Direct shortcut straight to BYOK setup if no provider or local model exists yet
            localState.update {
                it.copy(
                    destination = AppDestination.SETTINGS,
                    pendingSettingsSheet = "BYOK",
                )
            }
            return
        }
        localState.update { it.copy(showModelSelectorSheet = visible) }
    }

    fun clearProviderFormFeedback() {
        localState.update {
            it.copy(
                providerFormFeedback = ProviderFormFeedback(
                    closeFormNonce = it.providerFormFeedback.closeFormNonce,
                ),
            )
        }
    }

    // Unified Add / Edit Provider with Auto-Detection
    fun connectAndSaveProvider(
        existingId: String?,
        preset: ByokPreset,
        displayName: String,
        rawBaseUrl: String,
        newApiKey: String?,
        forcedProviderType: String?,
        customModelId: String?,
        allowSelfSignedTls: Boolean = false,
        forceHttp11: Boolean = false,
    ) {
        viewModelScope.launch {
            localState.update {
                it.copy(
                    providerFormFeedback = it.providerFormFeedback.copy(
                        isBusy = true,
                        errorMessage = null,
                    ),
                )
            }
            try {
                val targetId = existingId ?: if (preset.allowMultiple) {
                    "custom_${UUID.randomUUID().toString().take(8)}"
                } else {
                    preset.idPrefix
                }

                val existingEntity = database.providerConfigDao().getById(targetId)
                val effectiveBaseUrl = rawBaseUrl.trim().ifBlank { preset.defaultBaseUrl }
                val effectiveKey = when {
                    !newApiKey.isNullOrBlank() -> newApiKey.trim()
                    existingId != null -> keyVault.getSecret(KeyVaultKeys.providerApiKey(existingId)).orEmpty()
                    else -> ""
                }

                val forcedEnum = forcedProviderType
                    ?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { LlmProviderType.valueOf(it) }.getOrNull() }
                    ?: preset.fixedProtocol?.let { LlmProviderType.valueOf(it) }

                val netOptions = ProviderNetworkOptions(
                    allowSelfSignedTls = allowSelfSignedTls,
                    forceHttp11 = forceHttp11,
                )
                val detection = endpointAutoDetector.detectAndFetchModels(
                    rawBaseUrl = effectiveBaseUrl,
                    apiKey = effectiveKey,
                    forcedType = forcedEnum,
                    networkOptions = netOptions,
                )

                val cleanManualModel = customModelId?.trim().orEmpty()

                if (detection.success || cleanManualModel.isNotEmpty()) {
                    val existingModels = existingEntity?.availableModelsJson
                        ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
                        .orEmpty()

                    val combinedModels = buildList {
                        if (cleanManualModel.isNotEmpty()) add(cleanManualModel)
                        addAll(detection.modelIds)
                        if (isEmpty()) addAll(existingModels)
                    }.distinct()

                    val finalBaseUrl = detection.resolvedBaseUrl.ifBlank {
                        EndpointAutoDetector.normalizeInputUrl(effectiveBaseUrl)
                    }
                    val finalType = (forcedEnum ?: detection.providerType).name
                    val finalName = displayName.trim().ifBlank {
                        existingEntity?.name ?: if (preset == ByokPreset.CUSTOM) {
                            EndpointAutoDetector.suggestDisplayName(finalBaseUrl, detection.detectedLabel)
                        } else {
                            preset.title
                        }
                    }

                    if (!newApiKey.isNullOrBlank()) {
                        keyVault.setSecret(KeyVaultKeys.providerApiKey(targetId), newApiKey.trim())
                    }

                    val imageModelsJson = if (detection.imageCapableModels.isNotEmpty()) {
                        json.encodeToString(detection.imageCapableModels)
                    } else {
                        existingEntity?.imageCapableModelsJson ?: "[]"
                    }

                    database.providerConfigDao().upsert(
                        ProviderConfigEntity(
                            id = targetId,
                            name = finalName,
                            providerType = finalType,
                            baseUrl = finalBaseUrl,
                            availableModelsJson = json.encodeToString(combinedModels),
                            imageCapableModelsJson = imageModelsJson,
                            supportsCustomBaseUrl = preset == ByokPreset.CUSTOM || targetId.startsWith("custom_"),
                            isVerified = true,
                            lastLatencyMs = detection.latencyMs.takeIf { it > 0L },
                            sortOrder = existingEntity?.sortOrder ?: (database.providerConfigDao().getAllSync().size),
                            allowSelfSignedTls = allowSelfSignedTls,
                            forceHttp11 = forceHttp11,
                        ),
                    )

                    // Auto-activate if user had no active connected model or just added a manual model
                    val currentActive = uiState.value.activeModel
                    val currentParsed = ChatSessionManager.parseModelKey(currentActive.id)
                    val shouldActivate = combinedModels.isNotEmpty() && (
                        !currentActive.isConfigured ||
                            cleanManualModel.isNotEmpty() ||
                            (currentParsed.providerId == targetId && currentParsed.rawModelId !in combinedModels)
                        )
                    if (shouldActivate) {
                        settingsDataStore.setActiveModelId(
                            ChatSessionManager.buildModelKey(targetId, combinedModels.first()),
                        )
                    }

                    val note = if (detection.success) {
                        "${detection.detectedLabel} · ${detection.latencyMs} ms · ${AppText.get(R.string.label_models, combinedModels.size)}"
                    } else {
                        "${AppText.get(R.string.provider_manual_setup)} · ${AppText.get(R.string.label_models, combinedModels.size)}"
                    }
                    localState.update {
                        it.copy(
                            providerStatusNotes = it.providerStatusNotes + (targetId to note),
                            providerFormFeedback = ProviderFormFeedback(
                                isBusy = false,
                                errorMessage = null,
                                showManualFallback = false,
                                closeFormNonce = it.providerFormFeedback.closeFormNonce + 1,
                            ),
                        )
                    }
                    emitSnackbar(AppText.get(R.string.snack_provider_ready, finalName, note))
                } else {
                    // Detection failed: keep form open, display exact error inline, reveal manual fallback
                    localState.update {
                        it.copy(
                            providerFormFeedback = it.providerFormFeedback.copy(
                                isBusy = false,
                                errorMessage = detection.errorMessage ?: AppText.get(R.string.error_provider_connect),
                                showManualFallback = true,
                            ),
                        )
                    }
                }
            } finally {
                localState.update {
                    it.copy(providerFormFeedback = it.providerFormFeedback.copy(isBusy = false))
                }
            }
        }
    }

    fun deleteByokProvider(providerId: String) {
        viewModelScope.launch {
            keyVault.deleteSecret(KeyVaultKeys.providerApiKey(providerId))
            database.providerConfigDao().deleteById(providerId)
            localState.update {
                it.copy(
                    providerStatusNotes = it.providerStatusNotes - providerId,
                    providerFormFeedback = ProviderFormFeedback(
                        closeFormNonce = it.providerFormFeedback.closeFormNonce + 1,
                    ),
                )
            }
            emitSnackbar(AppText.get(R.string.snack_provider_removed))
        }
    }

    // One-Tap OpenRouter OAuth PKCE Sign-In
    fun startOpenRouterSignIn() {
        viewModelScope.launch {
            val url = openRouterOAuthManager.createAuthorizationUrlPersisted()
            _events.trySend(AppUiEvent.OpenUrl(url))
        }
    }

    private fun completeOpenRouterOAuth(code: String) {
        viewModelScope.launch {
            localState.update {
                it.copy(providerFormFeedback = it.providerFormFeedback.copy(isBusy = true, errorMessage = null))
            }
            try {
                when (val result = openRouterOAuthManager.exchangeCodeForApiKey(code)) {
                    is OpenRouterAuthResult.Success -> {
                        keyVault.setSecret(KeyVaultKeys.providerApiKey("openrouter"), result.apiKey)
                        val baseUrl = ByokPreset.OPENROUTER.defaultBaseUrl
                        val testResult = openAiClient.testConnectionAndFetchModels(baseUrl, result.apiKey)
                        val fetchedModels = if (testResult.success && testResult.modelIds.isNotEmpty()) {
                            testResult.modelIds
                        } else {
                            listOf("anthropic/claude-sonnet-4", "google/gemini-2.5-flash", "openai/gpt-4o-mini")
                        }
                        database.providerConfigDao().upsert(
                            ProviderConfigEntity(
                                id = "openrouter",
                                name = "OpenRouter",
                                providerType = "OPENAI_COMPATIBLE",
                                baseUrl = baseUrl,
                                availableModelsJson = json.encodeToString(fetchedModels),
                                imageCapableModelsJson = json.encodeToString(testResult.imageCapableModels),
                                supportsCustomBaseUrl = false,
                                isVerified = true,
                                lastLatencyMs = testResult.latencyMs,
                                sortOrder = 0,
                            ),
                        )
                        val preferred = fetchedModels.firstOrNull { it.contains("claude", true) }
                            ?: fetchedModels.first()
                        settingsDataStore.setActiveModelId(
                            ChatSessionManager.buildModelKey("openrouter", preferred),
                        )
                        localState.update {
                            it.copy(
                                providerStatusNotes = it.providerStatusNotes + (
                                    "openrouter" to "OpenRouter · ${testResult.latencyMs} ms · " +
                                        AppText.get(R.string.label_models, fetchedModels.size)
                                    ),
                                providerFormFeedback = ProviderFormFeedback(
                                    isBusy = false,
                                    closeFormNonce = it.providerFormFeedback.closeFormNonce + 1,
                                ),
                            )
                        }
                        emitSnackbar(AppText.get(R.string.snack_openrouter_ready, AppText.get(R.string.label_models, fetchedModels.size)))
                    }
                    is OpenRouterAuthResult.Failure -> {
                        localState.update {
                            it.copy(
                                providerFormFeedback = it.providerFormFeedback.copy(
                                    isBusy = false,
                                    errorMessage = result.message,
                                ),
                            )
                        }
                        emitSnackbar(result.message)
                    }
                }
            } finally {
                localState.update {
                    it.copy(providerFormFeedback = it.providerFormFeedback.copy(isBusy = false))
                }
            }
        }
    }

    fun openExternalUrl(url: String) {
        _events.trySend(AppUiEvent.OpenUrl(url))
    }

    fun navigateTo(destination: AppDestination) {
        localState.update { it.copy(destination = destination) }
    }

    fun startNewChat() {
        chatSessionManager.stopStreaming()
        viewModelScope.launch {
            if (localState.value.isIncognito) {
                chatSessionManager.clearIncognito()
                workspaceController.clearIncognitoFolder()
                launch(Dispatchers.IO) { attachmentManager.clearTempCameraCache() }
            } else {
                workspaceController.clearDraftFolder()
            }
        }
        activeThreadIdFlow.value = ""
        localState.update {
            it.copy(
                destination = AppDestination.EMPTY_CHAT,
                activeThreadId = "",
                composerText = "",
                pendingAttachments = emptyList(),
            )
        }
    }

    fun selectThread(threadId: String) {
        if (threadId == ChatSessionManager.INCOGNITO_THREAD_ID) {
            openIncognitoThread()
            return
        }
        activeThreadIdFlow.value = threadId
        localState.update {
            it.copy(
                isIncognito = false,
                activeThreadId = threadId,
                destination = AppDestination.ACTIVE_CHAT,
            )
        }
        viewModelScope.launch {
            val folder = database.conversationDao().getById(threadId)?.toAttachedFolderConfig()
            workspaceController.refreshInspectionFor(folder)
        }
    }

    /** Opened from a notification. The chat only lives in memory, so it may already be gone. */
    private fun openIncognitoThread() {
        if (chatSessionManager.incognitoMessages.value.isEmpty()) return
        activeThreadIdFlow.value = ChatSessionManager.INCOGNITO_THREAD_ID
        localState.update {
            it.copy(
                isIncognito = true,
                activeThreadId = ChatSessionManager.INCOGNITO_THREAD_ID,
                destination = AppDestination.ACTIVE_CHAT,
            )
        }
    }

    fun togglePinThread(threadId: String) {
        viewModelScope.launch {
            val current = database.conversationDao().getById(threadId) ?: return@launch
            database.conversationDao().setPinned(threadId, !current.isPinned)
        }
    }

    fun renameThread(threadId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            database.conversationDao().updateTitle(threadId, clean, System.currentTimeMillis())
            emitSnackbar(AppText.get(R.string.snack_thread_renamed))
        }
    }

    fun deleteThread(threadId: String) {
        viewModelScope.launch {
            if (chatSessionManager.activeStream.value?.conversationId == threadId) {
                chatSessionManager.stopStreaming()
            }
            val existingFolderUri = database.conversationDao().getById(threadId)?.attachedFolderUri
            database.conversationDao().deleteById(threadId)
            generatedImageStore.deleteConversationImages(threadId)
            chatPhotoStore.deleteConversation(threadId)
            workspaceController.onConversationDeleted(existingFolderUri)
            if (localState.value.activeThreadId == threadId) {
                activeThreadIdFlow.value = ""
                localState.update {
                    it.copy(
                        activeThreadId = "",
                        destination = AppDestination.EMPTY_CHAT,
                    )
                }
            }
            emitSnackbar(AppText.get(R.string.snack_thread_deleted))
        }
    }

    fun updateDrawerSearch(query: String) {
        searchQueryFlow.value = query
        localState.update { it.copy(drawerSearchQuery = query) }
    }

    fun updateComposerText(text: String) {
        localState.update { it.copy(composerText = text) }
    }

    fun openMcpSettings() {
        localState.update {
            it.copy(
                destination = AppDestination.SETTINGS,
                pendingSettingsSheet = "MCP",
            )
        }
    }

    fun resolveToolApproval(callId: String, decision: ToolApprovalDecision) {
        chatSessionManager.resolveToolApproval(callId, decision)
    }

    fun createTempCameraUri(): Uri = attachmentManager.createTempCameraUri()

    fun cleanupTempCameraUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            attachmentManager.deleteTempCameraUri(uri)
        }
    }

    fun addImageAttachment(uri: Uri) {
        viewModelScope.launch {
            attachmentManager.processImageUri(uri)
                .onSuccess { attachment ->
                    localState.update { it.copy(pendingAttachments = it.pendingAttachments + attachment) }
                }
                .onFailure { err ->
                    emitSnackbar(AppText.forError(err, R.string.error_attach_image))
                }
        }
    }

    fun addDocumentAttachment(uri: Uri) {
        viewModelScope.launch {
            attachmentManager.processDocumentUri(uri)
                .onSuccess { attachment ->
                    localState.update { it.copy(pendingAttachments = it.pendingAttachments + attachment) }
                    emitSnackbar(AppText.get(R.string.snack_attached, attachment.displayName))
                }
                .onFailure { err ->
                    emitSnackbar(AppText.forError(err, R.string.error_attach_file))
                }
        }
    }

    fun removeAttachment(attachmentId: String) {
        localState.update { state ->
            state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.id == attachmentId })
        }
    }

    fun onFolderPicked(uri: Uri, isReconnect: Boolean = false) {
        viewModelScope.launch {
            val snapshot = uiState.value
            workspaceController.onFolderPicked(
                treeUri = uri,
                isReconnect = isReconnect,
                currentFolder = snapshot.attachedFolder,
                conversationId = snapshot.activeThreadId.takeIf { it.isNotBlank() },
                isIncognito = snapshot.isIncognito,
            ).onSuccess { silentlyReconnected ->
                if (silentlyReconnected) {
                    emitSnackbar(AppText.get(R.string.snack_folder_restored))
                }
            }.onFailure { err ->
                emitSnackbar(AppText.forError(err, R.string.error_folder_access))
            }
        }
    }

    fun confirmFolderTrust(trust: Boolean) {
        viewModelScope.launch {
            val snapshot = uiState.value
            val convId = snapshot.activeThreadId.takeIf { it.isNotBlank() }
            val attached = workspaceController.confirmTrustDecision(
                trust = trust,
                conversationId = convId,
                isIncognito = snapshot.isIncognito,
            ) ?: return@launch
            val approvalThreadKey = if (snapshot.isIncognito) {
                ChatSessionManager.INCOGNITO_THREAD_ID
            } else {
                convId.orEmpty()
            }
            if (approvalThreadKey.isNotBlank()) {
                chatSessionManager.clearThreadServerApproval(
                    approvalThreadKey,
                    AttachedFolderMcpHandler.SERVER_ATTACHED_FOLDER,
                )
            }
            val modeLabel = folderModeLabel(attached.canWrite)
            val modelId = snapshot.activeModel.id
            if (modelId.isNotBlank() && !WorkspacePathPolicy.modelSupportsToolCalling(modelId)) {
                emitSnackbar(AppText.get(R.string.snack_folder_needs_tool_model, attached.displayName, modeLabel))
            } else {
                emitSnackbar(AppText.get(R.string.snack_folder_attached, attached.displayName, modeLabel))
            }
        }
    }

    fun cancelFolderTrust() {
        viewModelScope.launch { workspaceController.cancelTrustPrompt() }
    }

    fun openFolderInspector() {
        viewModelScope.launch {
            workspaceController.openInspector(uiState.value.attachedFolder)
        }
    }

    fun closeFolderInspector() {
        workspaceController.closeInspector()
    }

    fun setAttachedFolderAccessMode(mode: FolderAccessMode) {
        viewModelScope.launch {
            val snapshot = uiState.value
            val updated = workspaceController.setAccessMode(
                mode = mode,
                conversationId = snapshot.activeThreadId.takeIf { it.isNotBlank() },
                isIncognito = snapshot.isIncognito,
            ) ?: return@launch
            emitSnackbar("${updated.displayName}: ${folderModeLabel(updated.canWrite)}")
        }
    }

    fun setAttachedFolderLoadAgentsMd(enabled: Boolean) {
        viewModelScope.launch {
            val snapshot = uiState.value
            workspaceController.setLoadAgentsMd(
                enabled = enabled,
                conversationId = snapshot.activeThreadId.takeIf { it.isNotBlank() },
                isIncognito = snapshot.isIncognito,
            )
        }
    }

    fun detachAttachedFolder() {
        viewModelScope.launch {
            val snapshot = uiState.value
            val convId = snapshot.activeThreadId.takeIf { it.isNotBlank() }
            workspaceController.detachFolder(
                conversationId = convId,
                isIncognito = snapshot.isIncognito,
            )
            val approvalThreadKey = if (snapshot.isIncognito) {
                ChatSessionManager.INCOGNITO_THREAD_ID
            } else {
                convId.orEmpty()
            }
            if (approvalThreadKey.isNotBlank()) {
                chatSessionManager.clearThreadServerApproval(
                    approvalThreadKey,
                    AttachedFolderMcpHandler.SERVER_ATTACHED_FOLDER,
                )
            }
            emitSnackbar(AppText.get(R.string.snack_folder_detached))
        }
    }

    fun selectModel(modelId: String) {
        val state = uiState.value
        val model = state.models.firstOrNull { it.id == modelId } ?: return
        if (state.offlineMode && model.runtime == ModelRuntime.BYOK && !model.isReachableOffline) {
            emitSnackbar(AppText.get(R.string.snack_cloud_offline))
            return
        }
        if (model.runtime == ModelRuntime.LOCAL) {
            val mem = deviceMemoryMonitor.snapshot()
            val reqRam = DeviceMemoryMonitor.parseRamGbFromLabel(model.ramLabel.orEmpty())
            if (model.ramCompatibility == RamCompatibility.INSUFFICIENT &&
                DeviceMemoryMonitor.classifyCompatibility(reqRam, mem.availableRamGb, mem.totalRamGb) == RamCompatibility.INSUFFICIENT
            ) {
                emitSnackbar(appContext.getString(R.string.local_models_insufficient_ram_blocked))
                return
            }
        }
        viewModelScope.launch {
            settingsDataStore.setActiveModelId(modelId)
            emitSnackbar(AppText.get(R.string.snack_active_model, model.name, AppText.get(model.runtime.labelRes)))
        }
    }

    fun toggleExtendedThinking() {
        viewModelScope.launch {
            settingsDataStore.setExtendedThinking(!uiState.value.extendedThinkingEnabled)
        }
    }

    fun toggleMcpTools() {
        viewModelScope.launch {
            settingsDataStore.setMcpToolsEnabled(!uiState.value.mcpToolsEnabled)
        }
    }

    fun toggleIncognito() {
        val next = !localState.value.isIncognito
        chatSessionManager.clearIncognito()
        viewModelScope.launch { workspaceController.clearIncognitoFolder() }
        viewModelScope.launch(Dispatchers.IO) { attachmentManager.clearTempCameraCache() }
        activeThreadIdFlow.value = if (next) ChatSessionManager.INCOGNITO_THREAD_ID else ""
        localState.update {
            it.copy(
                isIncognito = next,
                activeThreadId = if (next) ChatSessionManager.INCOGNITO_THREAD_ID else "",
                destination = AppDestination.EMPTY_CHAT,
            )
        }
        emitSnackbar(AppText.get(if (next) R.string.snack_incognito_on else R.string.snack_incognito_off))
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsDataStore.setThemeMode(mode) }
    }

    fun toggleDynamicColor() {
        viewModelScope.launch { settingsDataStore.setDynamicColor(!uiState.value.dynamicColor) }
    }

    fun setProseFontScale(scale: Float) {
        viewModelScope.launch { settingsDataStore.setProseFontScale(scale) }
    }

    fun toggleSimulateOfflineMode() {
        val next = !uiState.value.simulateOfflineMode
        viewModelScope.launch {
            settingsDataStore.setSimulateOffline(next)
            emitSnackbar(AppText.get(if (next) R.string.snack_offline_sim_on else R.string.snack_offline_sim_off))
        }
    }

    fun updateSystemPrompt(prompt: String) {
        viewModelScope.launch {
            settingsDataStore.setDefaultSystemPrompt(prompt)
            emitSnackbar(AppText.get(R.string.snack_prompt_saved))
        }
    }

    fun setContextTokenCap(tokenCap: Int) {
        viewModelScope.launch {
            settingsDataStore.setContextTokenCap(tokenCap)
            val label = if (tokenCap == 0) AppText.get(R.string.status_auto) else "${tokenCap / 1024}K"
            emitSnackbar(AppText.get(R.string.snack_context_cap, label))
        }
    }

    fun toggleToolAccordion(messageId: String) {
        localState.update { state ->
            val next = if (messageId in state.expandedToolIds) {
                state.expandedToolIds - messageId
            } else {
                state.expandedToolIds + messageId
            }
            state.copy(expandedToolIds = next)
        }
    }

    fun toggleThinkingAccordion(messageId: String) {
        localState.update { state ->
            val next = if (messageId in state.expandedThinkingIds) {
                state.expandedThinkingIds - messageId
            } else {
                state.expandedThinkingIds + messageId
            }
            state.copy(expandedThinkingIds = next)
        }
    }

    /** Held here so that rotating the screen while Android's permission dialog is open does not lose the action. */
    private var afterLocalNetworkPrompt: (() -> Unit)? = null

    /**
     * Runs [action], first calling [askPermission] if it [contactsLocalNetwork] without permission.
     * The action also runs after a denial: the server may be reachable by VPN, and otherwise the error explains why.
     */
    fun runWithLocalNetwork(contactsLocalNetwork: Boolean, askPermission: () -> Unit, action: () -> Unit) {
        if (!contactsLocalNetwork || LocalNetworkAccess.isGranted(appContext)) {
            action()
        } else {
            afterLocalNetworkPrompt = action
            askPermission()
        }
    }

    fun onLocalNetworkPromptAnswered() {
        afterLocalNetworkPrompt?.invoke()
        afterLocalNetworkPrompt = null
    }

    /** Whether the next reply contacts a server at home or work: the active model's or an enabled MCP server. */
    fun chatUsesLocalNetwork(): Boolean {
        val state = uiState.value
        if (state.isStreaming) return false
        val providerId = ChatSessionManager.parseModelKey(state.activeModel.id).providerId
        return state.byokProviders.any { it.id == providerId && LocalNetworkAccess.isLocalNetworkUrl(it.baseUrl) } ||
            (state.mcpToolsEnabled && state.mcpServers.any { it.enabled && !it.isBuiltIn && LocalNetworkAccess.isLocalNetworkUrl(it.url) })
    }

    fun handleSendOrStop() {
        if (uiState.value.isStreaming) {
            chatSessionManager.stopStreaming()
            emitSnackbar(AppText.get(R.string.snack_generation_stopped))
            return
        }
        val text = localState.value.composerText.trim()
        if (text.isEmpty() && localState.value.pendingAttachments.isEmpty()) return
        sendMessage(text)
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val attachments = localState.value.pendingAttachments
        if (text.isEmpty() && attachments.isEmpty()) return
        val currentUi = uiState.value
        val model = currentUi.activeModel

        localState.update { it.copy(composerText = "", pendingAttachments = emptyList()) }

        viewModelScope.launch {
            val threadId = chatSessionManager.sendMessage(
                existingConversationId = if (currentUi.destination == AppDestination.EMPTY_CHAT) null else currentUi.activeThreadId,
                prompt = text,
                attachments = attachments,
                modelKey = model.id,
                modelDisplayName = model.shortName,
                systemPrompt = currentUi.systemPrompt,
                extendedThinking = currentUi.extendedThinkingEnabled,
                mcpToolsEnabled = currentUi.mcpToolsEnabled,
                isIncognito = currentUi.isIncognito,
                isOnline = !currentUi.offlineMode,
                imageOptions = currentUi.imageGenerationOptions,
            )
            activeThreadIdFlow.value = threadId
            localState.update {
                it.copy(
                    activeThreadId = threadId,
                    destination = AppDestination.ACTIVE_CHAT,
                )
            }
        }
    }

    fun setImageGenerationEnabled(enabled: Boolean) {
        localState.update {
            it.copy(imageGenerationOptions = it.imageGenerationOptions.copy(enabled = enabled))
        }
    }

    fun setImageAspectRatio(aspectRatio: ImageAspectRatio) {
        localState.update {
            it.copy(imageGenerationOptions = it.imageGenerationOptions.copy(aspectRatio = aspectRatio))
        }
    }

    fun saveGeneratedImage(image: PersistedGeneratedImage) {
        viewModelScope.launch {
            generatedImageStore.saveToGallery(image).fold(
                onSuccess = {
                    emitSnackbar(appContext.getString(com.webjected.agentmesh.R.string.image_saved_to_gallery))
                },
                onFailure = {
                    emitSnackbar(appContext.getString(com.webjected.agentmesh.R.string.image_save_failed))
                },
            )
        }
    }

    fun shareGeneratedImage(image: PersistedGeneratedImage) {
        viewModelScope.launch {
            generatedImageStore.prepareShareUri(image).fold(
                onSuccess = { (uri, mime) ->
                    _events.trySend(
                        AppUiEvent.ShareFile(
                            uri = uri,
                            mimeType = mime,
                            title = appContext.getString(com.webjected.agentmesh.R.string.image_share_chooser_title),
                        ),
                    )
                },
                onFailure = { err ->
                    emitSnackbar(err.message ?: appContext.getString(com.webjected.agentmesh.R.string.image_save_failed))
                },
            )
        }
    }

    fun regenerateLastResponse() {
        val currentUi = uiState.value
        val threadId = currentUi.activeThreadId
        if (threadId.isBlank()) return
        viewModelScope.launch {
            chatSessionManager.regenerateLast(
                conversationId = threadId,
                modelKey = currentUi.activeModel.id,
                modelDisplayName = currentUi.activeModel.shortName,
                systemPrompt = currentUi.systemPrompt,
                extendedThinking = currentUi.extendedThinkingEnabled,
                mcpToolsEnabled = currentUi.mcpToolsEnabled,
                isIncognito = currentUi.isIncognito,
                isOnline = !currentUi.offlineMode,
                imageOptions = currentUi.imageGenerationOptions,
            )
        }
    }

    fun editUserMessage(messageId: String, newPrompt: String) {
        val clean = newPrompt.trim()
        val currentUi = uiState.value
        if (clean.isEmpty() || currentUi.activeThreadId.isBlank()) return
        viewModelScope.launch {
            chatSessionManager.editAndBranch(
                conversationId = currentUi.activeThreadId,
                messageId = messageId,
                newPrompt = clean,
                modelKey = currentUi.activeModel.id,
                modelDisplayName = currentUi.activeModel.shortName,
                systemPrompt = currentUi.systemPrompt,
                extendedThinking = currentUi.extendedThinkingEnabled,
                mcpToolsEnabled = currentUi.mcpToolsEnabled,
                isIncognito = currentUi.isIncognito,
                isOnline = !currentUi.offlineMode,
                imageOptions = currentUi.imageGenerationOptions,
            )
        }
    }

    fun toggleMcpServer(serverId: String) {
        viewModelScope.launch {
            val current = database.mcpServerDao().getAllSync().firstOrNull { it.id == serverId } ?: return@launch
            database.mcpServerDao().setEnabled(serverId, !current.enabled)
        }
    }

    fun setMcpServerEnabled(serverId: String, enabled: Boolean) {
        viewModelScope.launch {
            database.mcpServerDao().setEnabled(serverId, enabled)
        }
    }

    fun clearMcpFormFeedback() {
        localState.update {
            it.copy(mcpFormFeedback = it.mcpFormFeedback.copy(isBusy = false, errorMessage = null))
        }
    }

    fun updateMcpPermissionMode(serverId: String, mode: McpPermissionMode) {
        viewModelScope.launch {
            val existing = database.mcpServerDao().getAllSync().firstOrNull { it.id == serverId } ?: return@launch
            database.mcpServerDao().upsert(existing.copy(permissionMode = mode.name))
            emitSnackbar("${builtInServerName(existing)}: ${AppText.get(mode.labelRes)}")
        }
    }

    fun saveRemoteMcpServer(
        existingId: String?,
        displayName: String,
        rawUrl: String,
        bearerToken: String?,
        permissionMode: McpPermissionMode,
    ) {
        viewModelScope.launch {
            localState.update {
                it.copy(mcpFormFeedback = it.mcpFormFeedback.copy(isBusy = true, errorMessage = null))
            }
            try {
                val targetId = existingId ?: "mcp_${UUID.randomUUID().toString().take(8)}"
                val normalizedUrl = StreamableHttpMcpTransport.normalizeMcpUrl(rawUrl)
                val effectiveToken = when {
                    !bearerToken.isNullOrBlank() -> bearerToken.trim()
                    existingId != null -> keyVault.getSecret(KeyVaultKeys.mcpBearerToken(existingId))
                    else -> null
                }
                val hostLabel = runCatching { java.net.URI(normalizedUrl).host.orEmpty() }
                    .getOrDefault("")
                    .ifBlank { "MCP Server" }
                val finalName = displayName.trim().ifBlank { hostLabel }

                val result = mcpManager.testRemoteServer(
                    serverId = targetId,
                    serverName = finalName,
                    rawUrl = normalizedUrl,
                    bearerToken = effectiveToken,
                )

                if (result.success) {
                    if (!bearerToken.isNullOrBlank()) {
                        keyVault.setSecret(KeyVaultKeys.mcpBearerToken(targetId), bearerToken.trim())
                    }
                    database.mcpServerDao().upsert(
                        McpServerEntity(
                            id = targetId,
                            name = finalName,
                            url = normalizedUrl,
                            toolCount = result.tools.size,
                            enabled = true,
                            isBuiltIn = false,
                            permissionMode = permissionMode.name,
                            cachedToolsJson = json.encodeToString(result.tools),
                            serverInstructions = result.instructions,
                        ),
                    )
                    localState.update {
                        it.copy(
                            mcpFormFeedback = McpFormFeedback(
                                isBusy = false,
                                errorMessage = null,
                                closeFormNonce = it.mcpFormFeedback.closeFormNonce + 1,
                            ),
                        )
                    }
                    emitSnackbar(AppText.get(R.string.snack_mcp_connected, finalName, result.protocolLabel))
                } else {
                    localState.update {
                        it.copy(
                            mcpFormFeedback = it.mcpFormFeedback.copy(
                                isBusy = false,
                                errorMessage = result.errorMessage ?: AppText.get(R.string.error_mcp_connect),
                            ),
                        )
                    }
                }
            } finally {
                localState.update {
                    it.copy(mcpFormFeedback = it.mcpFormFeedback.copy(isBusy = false))
                }
            }
        }
    }

    fun deleteMcpServer(serverId: String) {
        viewModelScope.launch {
            keyVault.deleteSecret(KeyVaultKeys.mcpBearerToken(serverId))
            database.mcpServerDao().deleteById(serverId)
            localState.update {
                it.copy(
                    mcpFormFeedback = McpFormFeedback(
                        closeFormNonce = it.mcpFormFeedback.closeFormNonce + 1,
                    ),
                )
            }
            emitSnackbar(AppText.get(R.string.snack_mcp_removed))
        }
    }

    fun updateHuggingFaceToken(token: String) {
        localState.update {
            it.copy(
                huggingFaceTokenDraft = token,
                hfAuthFeedback = HfAuthFeedback(),
                localModelErrors = emptyMap(),
            )
        }
        viewModelScope.launch {
            hfTokenSaveMutex.withLock {
                // Always persist the latest draft under mutex so rapid edits or clears never race.
                val latest = HuggingFaceDownloadAuth.normalizeToken(localState.value.huggingFaceTokenDraft)
                keyVault.setSecret(KeyVaultKeys.HF_ACCESS_TOKEN, latest)
            }
        }
    }

    fun verifyHuggingFaceAccess(modelId: String) {
        val rawId = ChatSessionManager.parseModelKey(modelId).rawModelId
        viewModelScope.launch {
            localState.update {
                it.copy(
                    hfAuthFeedback = HfAuthFeedback(isBusy = true, isSuccess = null, message = null),
                )
            }
            val token = HuggingFaceDownloadAuth.normalizeToken(localState.value.huggingFaceTokenDraft)
            hfTokenSaveMutex.withLock {
                keyVault.setSecret(KeyVaultKeys.HF_ACCESS_TOKEN, token)
            }
            val result = localModelManager.verifyHuggingFaceAccess(rawId, token)
            localState.update { current ->
                val nextErrors = current.localModelErrors.toMutableMap()
                if (result.isAuthorized) {
                    nextErrors.remove(rawId)
                }
                current.copy(
                    hfAuthFeedback = HfAuthFeedback(
                        isBusy = false,
                        isSuccess = result.isAuthorized,
                        message = result.message,
                    ),
                    localModelErrors = nextErrors,
                )
            }
        }
    }

    fun startLocalModelDownload(modelId: String) {
        val rawId = ChatSessionManager.parseModelKey(modelId).rawModelId
        if (localState.value.downloadingProgress.containsKey(rawId)) return
        val model = uiState.value.models.firstOrNull { it.id == modelId || ChatSessionManager.parseModelKey(it.id).rawModelId == rawId }
        if (model != null) {
            val mem = deviceMemoryMonitor.snapshot()
            val reqRam = DeviceMemoryMonitor.parseRamGbFromLabel(model.ramLabel.orEmpty())
            if (DeviceMemoryMonitor.classifyCompatibility(reqRam, mem.availableRamGb, mem.totalRamGb) == RamCompatibility.INSUFFICIENT) {
                emitSnackbar(appContext.getString(R.string.local_models_insufficient_ram_blocked))
                return
            }
        }
        localState.update { current ->
            current.copy(
                localModelErrors = current.localModelErrors - rawId,
                hfAuthFeedback = HfAuthFeedback(),
            )
        }
        viewModelScope.launch {
            // Ensure the normalized HF token is flushed to Tink KeyVault BEFORE WorkManager starts.
            hfTokenSaveMutex.withLock {
                val latest = HuggingFaceDownloadAuth.normalizeToken(localState.value.huggingFaceTokenDraft)
                if (latest.isNotBlank()) {
                    keyVault.setSecret(KeyVaultKeys.HF_ACCESS_TOKEN, latest)
                }
            }
            localModelManager.enqueueDownload(rawId)
            emitSnackbar(AppText.get(R.string.snack_download_started))
        }
    }

    fun cancelLocalModelDownload(modelId: String) {
        val rawId = ChatSessionManager.parseModelKey(modelId).rawModelId
        localModelManager.cancelDownload(rawId)
        emitSnackbar(AppText.get(R.string.download_cancelled))
    }

    fun importLocalModel(uri: Uri) {
        viewModelScope.launch {
            emitSnackbar(AppText.get(R.string.snack_importing_model))
            localModelManager.importLocalModelUri(uri)
                .onSuccess { model ->
                    settingsDataStore.setActiveModelId(ChatSessionManager.buildModelKey("local", model.id))
                    emitSnackbar(AppText.get(R.string.snack_imported, model.name, model.sizeLabel))
                }
                .onFailure { err ->
                    emitSnackbar(AppText.forError(err, R.string.import_failed))
                }
        }
    }

    fun deleteLocalModel(modelId: String) {
        val rawId = ChatSessionManager.parseModelKey(modelId).rawModelId
        viewModelScope.launch {
            if (uiState.value.isStreaming && uiState.value.activeModelId == modelId) {
                chatSessionManager.stopStreaming()
            }
            localModelManager.deleteInstalledModel(rawId)
            emitSnackbar(appContext.getString(R.string.local_models_deleted_snackbar))
        }
    }

    fun toggleTask(taskId: String) {
        viewModelScope.launch {
            val task = database.scheduledTaskDao().getTaskById(taskId) ?: return@launch
            val next = !task.isActive
            val updated = task.copy(isActive = next, lastRunStatus = if (next) "READY" else "PAUSED")
            database.scheduledTaskDao().upsertTask(updated)
            if (next) {
                taskScheduler.scheduleTask(updated)
                emitSnackbar(AppText.get(R.string.snack_task_scheduled, task.name))
            } else {
                taskScheduler.cancelScheduled(taskId)
                emitSnackbar(AppText.get(R.string.snack_task_paused, task.name))
            }
        }
    }

    fun runTaskNow(taskId: String) {
        if (taskId in localState.value.runningTaskIds) return
        viewModelScope.launch {
            val task = database.scheduledTaskDao().getTaskById(taskId) ?: return@launch
            taskScheduler.runNow(task)
            emitSnackbar(AppText.get(R.string.snack_task_running, task.name))
        }
    }

    fun saveTask(
        taskId: String? = null,
        title: String,
        prompt: String,
        scheduleSpec: TaskScheduleSpec,
        modelLabel: String,
        mcpServerIds: List<String>,
        requireCharging: Boolean,
        requireWifi: Boolean,
        deliveryMode: String = "NEW_THREAD",
        targetConversationId: String? = null,
    ) {
        viewModelScope.launch {
            val normalizedSpec = scheduleSpec.normalized().withStableHourlyAnchor()
            val resolvedModelKey = uiState.value.models
                .firstOrNull { it.name.equals(modelLabel, true) || it.shortName.equals(modelLabel, true) || it.id == modelLabel }
                ?.id
                ?: uiState.value.activeModelId.ifBlank { modelLabel }
            val normalizedDelivery = if (deliveryMode.equals("EXISTING_THREAD", ignoreCase = true)) {
                "EXISTING_THREAD"
            } else {
                "NEW_THREAD"
            }
            val existing = taskId?.let { database.scheduledTaskDao().getTaskById(it) }
            val entity = ScheduledTaskEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                name = title,
                prompt = prompt,
                modelId = resolvedModelKey,
                enabledMcpServerIdsJson = json.encodeToString(mcpServerIds),
                cadenceType = normalizedSpec.toLegacyCadenceType(),
                scheduleLabel = normalizedSpec.formatSummary(),
                triggerHour = normalizedSpec.hour,
                triggerMinute = normalizedSpec.minute,
                triggerDayOfWeek = normalizedSpec.daysOfWeek.firstOrNull() ?: normalizedSpec.dayOfMonth,
                scheduleConfigJson = normalizedSpec.toJson(json),
                requireUnmeteredWifi = requireWifi,
                requireCharging = requireCharging || resolvedModelKey.startsWith("local::"),
                deliveryMode = normalizedDelivery,
                targetConversationId = if (normalizedDelivery == "EXISTING_THREAD") {
                    targetConversationId ?: existing?.targetConversationId
                } else {
                    null
                },
                isActive = existing?.isActive ?: true,
                lastRunAt = existing?.lastRunAt,
                lastRunStatus = existing?.lastRunStatus ?: "READY",
            )
            database.scheduledTaskDao().upsertTask(entity)
            if (entity.isActive) {
                taskScheduler.scheduleTask(entity)
            } else {
                taskScheduler.cancelScheduled(entity.id)
            }
            emitSnackbar(AppText.get(if (existing != null) R.string.snack_task_updated else R.string.snack_task_scheduled, title))
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            val existing = database.scheduledTaskDao().getTaskById(taskId) ?: return@launch
            taskScheduler.cancelAllForTask(taskId)
            database.scheduledTaskDao().deleteTask(taskId)
            emitSnackbar(AppText.get(R.string.snack_task_deleted, existing.name))
        }
    }

    fun shareText(text: String) {
        _events.trySend(AppUiEvent.ShareText(text))
    }

    fun exportCurrentThreadMarkdown() {
        val threadId = localState.value.activeThreadId
        if (threadId.isBlank() || localState.value.isIncognito) {
            emitSnackbar(AppText.get(R.string.snack_export_needs_chat))
            return
        }
        viewModelScope.launch {
            val uri = dataExportManager.exportThreadAsMarkdown(threadId)
            if (uri != null) {
                _events.trySend(AppUiEvent.ShareFile(uri, "text/markdown", AppText.get(R.string.export_thread_title)))
            } else {
                emitSnackbar(AppText.get(R.string.export_thread_failed))
            }
        }
    }

    fun exportAllDataJson() {
        requestExportAllData()
    }

    fun requestExportAllData() {
        viewModelScope.launch {
            val summary = generatedImageStore.inspectStorageSummary()
            if (summary.hasImages) {
                localState.update {
                    it.copy(
                        generatedImagesSummary = summary,
                        pendingBackupPrompt = BackupPromptMode.MANUAL_EXPORT,
                    )
                }
            } else {
                performExportAllData(includeImages = false)
            }
        }
    }

    fun setAutoBackupIncludeImages(includeImages: Boolean) {
        viewModelScope.launch {
            settingsDataStore.setAutoBackupIncludeImages(includeImages)
        }
    }

    fun confirmBackupPrompt(includeImages: Boolean) {
        val mode = localState.value.pendingBackupPrompt ?: return
        localState.update { it.copy(pendingBackupPrompt = null) }
        viewModelScope.launch {
            when (mode) {
                BackupPromptMode.MANUAL_EXPORT -> performExportAllData(includeImages)
                BackupPromptMode.SAF_BACKUP_NOW -> performAutoBackupNow(includeImages)
            }
        }
    }

    fun dismissBackupPrompt() {
        localState.update { it.copy(pendingBackupPrompt = null) }
    }

    private suspend fun performExportAllData(includeImages: Boolean) {
        val (uri, mime) = dataExportManager.exportAllData(includeImages = includeImages)
        _events.trySend(AppUiEvent.ShareFile(uri, mime, AppText.get(R.string.export_backup_title)))
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = settingsDataStore.settingsFlow.first()
            if (enabled && current.autoBackupTreeUri.isBlank()) {
                emitSnackbar(AppText.get(R.string.snack_backup_choose_folder))
                return@launch
            }
            settingsDataStore.setAutoBackupEnabled(enabled)
            autoBackupScheduler.syncSchedule(
                enabled = enabled,
                hasFolder = current.autoBackupTreeUri.isNotBlank(),
            )
            emitSnackbar(
                AppText.get(if (enabled) R.string.snack_autobackup_on else R.string.snack_autobackup_off),
            )
        }
    }

    fun setAutoBackupFolder(treeUri: String, folderLabel: String) {
        viewModelScope.launch {
            settingsDataStore.setAutoBackupTree(treeUri, folderLabel)
            settingsDataStore.setAutoBackupEnabled(true)
            autoBackupScheduler.syncSchedule(enabled = true, hasFolder = true)
            emitSnackbar(AppText.get(R.string.snack_autobackup_folder, folderLabel))
        }
    }

    fun setAutoBackupMaxSnapshots(maxSnapshots: Int) {
        viewModelScope.launch {
            settingsDataStore.setAutoBackupMaxSnapshots(maxSnapshots)
            emitSnackbar(AppText.get(R.string.snack_autobackup_keep, maxSnapshots))
        }
    }

    fun runAutoBackupNow() {
        viewModelScope.launch {
            val current = settingsDataStore.settingsFlow.first()
            if (current.autoBackupTreeUri.isBlank()) {
                emitSnackbar(AppText.get(R.string.snack_backup_choose_folder))
                return@launch
            }
            val summary = generatedImageStore.inspectStorageSummary()
            if (summary.hasImages) {
                localState.update {
                    it.copy(
                        generatedImagesSummary = summary,
                        pendingBackupPrompt = BackupPromptMode.SAF_BACKUP_NOW,
                    )
                }
            } else {
                performAutoBackupNow(includeImages = false)
            }
        }
    }

    private suspend fun performAutoBackupNow(includeImages: Boolean) {
        val current = settingsDataStore.settingsFlow.first()
        if (current.autoBackupTreeUri.isBlank()) {
            emitSnackbar(AppText.get(R.string.snack_backup_choose_folder))
            return
        }
        val result = dataExportManager.createSafZipSnapshot(
            treeUri = current.autoBackupTreeUri.toUri(),
            maxSnapshots = current.autoBackupMaxSnapshots,
            includeImages = includeImages,
        )
        result.fold(
            onSuccess = { info ->
                val saved = AppText.get(R.string.snack_backup_saved, info.fileName)
                val pruned = AppText.get(R.string.snack_backup_pruned, info.prunedCount)
                emitSnackbar(if (info.prunedCount > 0) "$saved · $pruned" else saved)
            },
            onFailure = { err ->
                emitSnackbar(AppText.forError(err, R.string.backup_failed))
            },
        )
    }

    fun clearQuarantine() {
        tolerantJson.clearQuarantine()
        emitSnackbar(AppText.get(R.string.snack_quarantine_cleared))
    }

    fun openBrowserSheet() {
        browserController.openSheet()
    }

    fun hideBrowserSheet() {
        browserController.hideSheet()
    }

    fun takeOverBrowser() {
        browserController.takeOver()
    }

    fun resumeBrowserAgent() {
        browserController.resumeAgent()
    }

    fun stopAndCloseBrowser() {
        viewModelScope.launch {
            browserController.stopAndClose()
            emitSnackbar(AppText.get(R.string.snack_browser_closed))
        }
    }

    fun resolveBrowserDomainApproval(requestId: String, decision: DomainApprovalDecision) {
        browserController.resolveDomainApproval(requestId, decision)
    }

    fun setBrowserMaxSteps(maxSteps: Int) {
        viewModelScope.launch {
            settingsDataStore.setBrowserMaxSteps(maxSteps)
            emitSnackbar(AppText.get(R.string.snack_browser_step_cap, maxSteps))
        }
    }

    fun setBrowserPersistSessionCookies(persist: Boolean) {
        viewModelScope.launch {
            settingsDataStore.setBrowserPersistSessionCookies(persist)
            emitSnackbar(
                AppText.get(if (persist) R.string.snack_cookies_kept else R.string.snack_cookies_cleared),
            )
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            dataExportManager.clearCache()
            emitSnackbar(AppText.get(R.string.snack_cache_cleared))
        }
    }

    fun wipeAllLocalData() {
        viewModelScope.launch {
            chatSessionManager.stopAndClearIncognito()
            taskScheduler.cancelAll()
            browserController.wipeBrowsingData()
            workspaceController.clearDraftFolder()
            workspaceController.clearIncognitoFolder()
            dataExportManager.wipeAllLocalData()
            activeThreadIdFlow.value = ""
            localState.value = LocalUiOverrides(
                destination = AppDestination.EMPTY_CHAT,
                localeTags = localState.value.localeTags,
            )
            emitSnackbar(appContext.getString(R.string.settings_wipe_done))
        }
    }

    fun emitSnackbar(message: String) {
        _events.trySend(AppUiEvent.Snackbar(message))
    }

    fun refreshTipProducts() {
        tipJarBillingManager.refreshStoreProducts()
    }

    fun purchaseTip(activity: Activity?, productId: String) {
        if (activity == null) {
            emitSnackbar(AppText.get(R.string.tip_not_available_yet))
            return
        }
        val immediateMsg = tipJarBillingManager.launchTipPurchase(activity, productId)
        if (!immediateMsg.isNullOrBlank()) {
            emitSnackbar(immediateMsg)
        }
    }

    fun dismissTipThankYou() {
        tipJarBillingManager.clearThankYouBanner()
    }

    private fun consoleKeyUrlFor(providerId: String): String? = when (providerId) {
        "anthropic" -> ByokPreset.ANTHROPIC.consoleKeyUrl
        "gemini" -> ByokPreset.GEMINI.consoleKeyUrl
        "openai" -> ByokPreset.OPENAI.consoleKeyUrl
        "openrouter" -> ByokPreset.OPENROUTER.consoleKeyUrl
        else -> null
    }

    private fun buildModelOptions(
        providers: List<ProviderConfigEntity>,
        decodedProviderModels: Map<String, List<String>>,
        configuredKeys: Set<String>,
        localModels: List<LocalModelEntity>,
        downloadingProgress: Map<String, Float>,
        localModelErrors: Map<String, String>,
        availableRamGb: Float,
        totalRamGb: Float,
        simulateOffline: Boolean,
    ): List<ModelOptionUi> {
        val localItems = localModels.map { lm ->
            val progress = downloadingProgress[lm.id]
            val reqRam = DeviceMemoryMonitor.parseRamGbFromLabel(lm.ramLabel)
            // The loaded model already holds its RAM, so low free RAM says nothing about it.
            val compat = DeviceMemoryMonitor.classifyCompatibility(reqRam, availableRamGb, totalRamGb)
                .let { if (it == RamCompatibility.INSUFFICIENT && liteRtLmClient.isModelLoaded(lm.localFilePath)) RamCompatibility.TIGHT else it }
            ModelOptionUi(
                id = ChatSessionManager.buildModelKey("local", lm.id),
                name = lm.name,
                shortName = lm.shortName,
                runtime = ModelRuntime.LOCAL,
                provider = if (lm.provider.startsWith("Local Import")) {
                    AppText.get(R.string.model_source_import)
                } else {
                    lm.provider
                },
                quantization = lm.quantization,
                ramLabel = lm.ramLabel,
                speedOrLatency = if (lm.speedLabel == "On-device") AppText.get(R.string.runtime_on_device) else lm.speedLabel,
                sizeLabel = lm.sizeLabel,
                installed = lm.installed,
                isConfigured = lm.installed,
                isDownloading = progress != null,
                downloadProgress = progress ?: 0f,
                requiresAuth = lm.requiresAuth,
                authSourceLabel = lm.authSourceLabel,
                ramCompatibility = compat,
                repoPageUrl = HuggingFaceDownloadAuth.extractRepoPageUrl(lm.downloadUrl),
                downloadError = localModelErrors[lm.id],
            )
        }

        val cloudItems = providers.flatMap { provider ->
            val hasKey = configuredKeys.contains(KeyVaultKeys.providerApiKey(provider.id))
            val isProviderReady = provider.isVerified || hasKey
            val isReachableOffline = !simulateOffline &&
                HttpsEnforcementInterceptor.isAllowedCleartextUrl(provider.baseUrl)
            val modelIds = decodedProviderModels[provider.id]
                ?: tolerantJson.decodeOrQuarantine<List<String>>(
                    raw = provider.availableModelsJson,
                    sourceTag = "provider_configs.availableModelsJson(${provider.id})",
                    fallback = emptyList(),
                )
            val discoveredImageModels = tolerantJson.decodeOrQuarantine<List<DiscoveredImageModel>>(
                raw = provider.imageCapableModelsJson,
                sourceTag = "provider_configs.imageCapableModelsJson(${provider.id})",
                fallback = emptyList(),
            )
            val latencyText = provider.lastLatencyMs?.let { "$it ms" } ?: AppText.get(R.string.status_ready)
            modelIds.map { rawModelId ->
                val short = formatShortModelName(rawModelId)
                val resolvedImageCap = ImageGenerationPolicy.resolveCapability(
                    providerId = provider.id,
                    providerType = provider.providerType,
                    baseUrl = provider.baseUrl,
                    rawModelId = rawModelId,
                    discoveredImageModels = discoveredImageModels,
                )
                ModelOptionUi(
                    id = ChatSessionManager.buildModelKey(provider.id, rawModelId),
                    name = rawModelId,
                    shortName = short,
                    runtime = ModelRuntime.BYOK,
                    provider = provider.name,
                    speedOrLatency = latencyText,
                    installed = true,
                    isConfigured = isProviderReady,
                    supportsImageGeneration = resolvedImageCap.isImageCapable,
                    canToggleImageOutput = resolvedImageCap.canToggleImageOutput,
                    isReachableOffline = isReachableOffline,
                )
            }
        }

        return localItems + cloudItems
    }

    private fun mapRoomMessages(
        messages: List<MessageEntity>,
        stream: ActiveStreamState?,
        expandedThinkingIds: Set<String>,
        expandedToolIds: Set<String>,
    ): List<ChatMessageUi> = messages.map { entity ->
        val isLive = stream != null && stream.assistantMessageId == entity.id
        val attachments = decodeAttachmentChips(entity.id, entity.attachmentsJson)
        val persistedTools = if (isLive && stream.toolCalls.isNotEmpty()) {
            stream.toolCalls
        } else {
            decodeToolCalls(entity.toolCallsJson)
        }
        val mappedTools = persistedTools.map { tc ->
            toToolCallUi(tc, expanded = entity.id in expandedToolIds)
        }
        val persistedImages = if (isLive && stream.generatedImages.isNotEmpty()) {
            stream.generatedImages
        } else {
            decodeGeneratedImages(entity.generatedImagesJson)
        }
        val mappedImages = persistedImages.map { ref ->
            GeneratedImageUi(
                ref = ref,
                displayModel = generatedImageStore.resolveDisplayModel(ref),
            )
        }
        ChatMessageUi(
            id = entity.id,
            role = if (entity.role == "user") MessageRole.USER else MessageRole.ASSISTANT,
            text = if (isLive && stream.content.isNotEmpty()) stream.content else entity.content,
            attachments = attachments,
            generatedImages = mappedImages,
            isGeneratingImage = isLive && stream.isGeneratingImage,
            thinkingText = if (isLive && stream.thinkingContent.isNotEmpty()) {
                stream.thinkingContent
            } else {
                entity.thinkingContent
            },
            thinkingSeconds = if (isLive && stream.thinkingSeconds != null) {
                stream.thinkingSeconds
            } else {
                entity.thinkingSeconds
            },
            thinkingExpanded = entity.id in expandedThinkingIds,
            toolCalls = mappedTools,
            telemetry = entity.telemetry,
            errorMessage = entity.errorMessage,
            errorAction = ErrorAction.fromStored(entity.errorActionType, entity.errorActionTarget),
            isStopped = entity.status == "ABORTED" || (isLive && !stream.isStreaming),
        )
    }

    private fun mapIncognitoMessages(
        messages: List<IncognitoMessage>,
        stream: ActiveStreamState?,
        expandedThinkingIds: Set<String>,
        expandedToolIds: Set<String>,
    ): List<ChatMessageUi> = messages.map { msg ->
        val isLive = stream != null && stream.assistantMessageId == msg.id
        val persistedTools = if (isLive && stream.toolCalls.isNotEmpty()) stream.toolCalls else msg.toolCalls
        val persistedImages = if (isLive && stream.generatedImages.isNotEmpty()) {
            stream.generatedImages
        } else {
            msg.generatedImages
        }
        val mappedImages = persistedImages.map { ref ->
            GeneratedImageUi(
                ref = ref,
                displayModel = generatedImageStore.resolveDisplayModel(ref),
            )
        }
        ChatMessageUi(
            id = msg.id,
            role = if (msg.role == "user") MessageRole.USER else MessageRole.ASSISTANT,
            text = if (isLive && stream.content.isNotEmpty()) stream.content else msg.content,
            attachments = msg.attachments.map { att ->
                AttachmentChipUi(
                    id = att.id,
                    name = att.displayName,
                    mimeLabel = attachmentTypeLabel(att.shortBadge),
                    previewUri = att.previewUri,
                )
            },
            generatedImages = mappedImages,
            isGeneratingImage = isLive && stream.isGeneratingImage,
            thinkingText = if (isLive && stream.thinkingContent.isNotEmpty()) {
                stream.thinkingContent
            } else {
                msg.thinkingContent
            },
            thinkingSeconds = if (isLive && stream.thinkingSeconds != null) {
                stream.thinkingSeconds
            } else {
                msg.thinkingSeconds
            },
            thinkingExpanded = msg.id in expandedThinkingIds,
            toolCalls = persistedTools.map { toToolCallUi(it, expanded = msg.id in expandedToolIds) },
            telemetry = msg.telemetry,
            errorMessage = msg.errorMessage,
            errorAction = ErrorAction.fromStored(msg.errorActionType, msg.errorActionTarget),
            isStopped = msg.isStopped || (isLive && !stream.isStreaming),
        )
    }

    private fun decodeGeneratedImages(raw: String?): List<PersistedGeneratedImage> =
        tolerantJson.decodeOrQuarantine(
            raw = raw,
            sourceTag = "messages.generatedImagesJson",
            fallback = emptyList(),
        )

    private fun decodeAttachmentChips(messageId: String, raw: String?): List<AttachmentChipUi> {
        if (raw.isNullOrBlank()) return emptyList()
        val rich = runCatching { json.decodeFromString<List<PendingAttachment>>(raw) }.getOrNull()
        if (rich != null) {
            return rich.map { att ->
                AttachmentChipUi(
                    id = att.id,
                    name = att.displayName,
                    mimeLabel = attachmentTypeLabel(att.shortBadge),
                    previewUri = att.previewUri,
                )
            }
        }
        return runCatching { json.decodeFromString<List<String>>(raw) }
            .getOrDefault(emptyList())
            .mapIndexed { idx, encoded ->
                val parts = encoded.split("|")
                AttachmentChipUi(
                    id = "${messageId}_att_$idx",
                    name = parts.getOrElse(0) { encoded },
                    mimeLabel = attachmentTypeLabel(parts.getOrElse(1) { "FILE" }),
                )
            }
    }

    private fun decodeToolCalls(raw: String?): List<PersistedToolCall> =
        tolerantJson.decodeOrQuarantine(
            raw = raw,
            sourceTag = "messages.toolCallsJson",
            fallback = emptyList(),
        )

    private fun toToolCallUi(tc: PersistedToolCall, expanded: Boolean): ToolCallUi {
        val status = when (tc.status) {
            "AWAITING_APPROVAL" -> ToolCallStatus.AWAITING_APPROVAL
            "RUNNING" -> ToolCallStatus.RUNNING
            "SUCCESS" -> ToolCallStatus.SUCCESS
            "DENIED" -> ToolCallStatus.DENIED
            else -> ToolCallStatus.ERROR
        }
        return ToolCallUi(
            uri = tc.serverUri,
            status = status,
            latencyLabel = if (tc.latencyMs > 0L) "${tc.latencyMs} ms" else "",
            expanded = expanded,
            argsJson = tc.argsJson,
            resultJson = tc.resultText,
        )
    }

    private fun mapTaskEntity(
        entity: ScheduledTaskEntity,
        latestLog: TaskRunLogEntity?,
        isRunning: Boolean,
    ): ScheduledTaskUi {
        val mcpIds = tolerantJson.decodeOrQuarantine<List<String>>(
            raw = entity.enabledMcpServerIdsJson,
            sourceTag = "scheduled_tasks.enabledMcpServerIdsJson(${entity.id})",
            fallback = emptyList(),
        )
        val parsedTraces = latestLog?.toolTraceJson
            ?.let { raw ->
                tolerantJson.decodeOrQuarantine<List<TaskToolTraceRecord>>(
                    raw = raw,
                    sourceTag = "task_run_logs.toolTraceJson(${latestLog.id})",
                    fallback = emptyList(),
                )
            }
            .orEmpty()
            .map { rec ->
                TaskToolTraceUi(
                    toolUri = rec.toolUri,
                    latencyLabel = if (rec.latencyMs > 0L) "${rec.latencyMs} ms" else "—",
                    status = AppText.get(toolTraceStatusRes(rec.status)),
                )
            }
        val spec = TaskScheduleSpec.fromEntity(entity, json)
        return ScheduledTaskUi(
            id = entity.id,
            title = entity.name,
            prompt = entity.prompt,
            scheduleLabel = spec.formatSummary(),
            modelLabel = entity.modelId.substringAfter("::"),
            mcpServerIds = mcpIds,
            scheduleSpec = spec,
            nextRunLabel = if (entity.isActive) spec.formatNextRun() else AppText.get(R.string.status_paused),
            modelId = entity.modelId,
            requireWifi = entity.requireUnmeteredWifi,
            requireCharging = entity.requireCharging,
            deliveryMode = entity.deliveryMode,
            targetConversationId = entity.targetConversationId,
            isEnabled = entity.isActive,
            isRunning = isRunning || entity.lastRunStatus == "RUNNING",
            lastRunLabel = entity.lastRunAt?.let(::formatRelativeTime) ?: AppText.get(R.string.tasks_not_run_yet),
            lastStatus = entity.lastRunStatus ?: "READY",
            runLog = TaskRunLogUi(
                durationLabel = latestLog?.let { "${"%.1f".format(it.durationMs / 1000f)} s" } ?: "—",
                tokenCountLabel = latestLog?.takeIf { it.tokenCount > 0 }?.let { AppText.get(R.string.label_tokens, it.tokenCount) } ?: "—",
                calls = parsedTraces,
                summary = latestLog?.summary?.takeIf { it.isNotBlank() } ?: AppText.get(R.string.tasks_summary_empty),
                conversationId = latestLog?.conversationId,
            ),
        )
    }

    private fun folderModeLabel(canWrite: Boolean): String =
        AppText.get(if (canWrite) R.string.folder_inspector_mode_rw else R.string.folder_inspector_mode_ro)

    /** The badge is stored and sent to the model in English; only "IMAGE" and "FILE" are words, not formats. */
    private fun attachmentTypeLabel(badge: String): String =
        if (badge == "IMAGE") AppText.get(R.string.image_file_type) else badge

    private fun toolTraceStatusRes(status: String): Int = when (status.uppercase()) {
        "SUCCESS" -> R.string.status_success
        "DENIED" -> R.string.status_denied
        "BLOCKED" -> R.string.status_blocked
        "REQUIRES FOREGROUND" -> R.string.status_needs_foreground
        else -> R.string.status_error
    }

    /** Built-in servers are stored with an English name, which is also what the model reads. */
    private fun builtInServerName(server: McpServerEntity): String = when (server.id) {
        LocalMcpToolProvider.SERVER_DEVICE_TIME -> AppText.get(R.string.mcp_builtin_time)
        LocalMcpToolProvider.SERVER_SANDBOX_FILES -> AppText.get(R.string.mcp_builtin_files)
        LocalMcpToolProvider.SERVER_WEB_FETCH -> AppText.get(R.string.mcp_builtin_fetch)
        LocalMcpToolProvider.SERVER_CALENDAR -> AppText.get(R.string.mcp_builtin_calendar)
        LocalMcpToolProvider.SERVER_DEVICE_BROWSER -> AppText.get(R.string.mcp_builtin_browser)
        LocalMcpToolProvider.SERVER_PLANNED_TASKS -> AppText.get(R.string.nav_planned_tasks)
        else -> server.name
    }

    private fun formatShortModelName(rawModelId: String): String {
        val cleaned = rawModelId.substringAfterLast('/')
        return when {
            cleaned.startsWith("claude-sonnet-4") -> "Claude Sonnet 4"
            cleaned.startsWith("claude-3-7-sonnet") -> "Claude 3.7"
            cleaned.startsWith("claude-3-5-haiku") -> "Claude 3.5 Haiku"
            cleaned.startsWith("gemini-2.5-flash") -> "Gemini 2.5 Flash"
            cleaned.startsWith("gemini-2.5-pro") -> "Gemini 2.5 Pro"
            cleaned.length > 20 -> cleaned.take(19) + "…"
            else -> cleaned
        }
    }

    private fun classifyThreadGroup(epochMs: Long): ThreadGroup {
        val nowCal = Calendar.getInstance()
        val msgCal = Calendar.getInstance().apply { timeInMillis = epochMs }
        val sameYear = nowCal.get(Calendar.YEAR) == msgCal.get(Calendar.YEAR)
        val dayDiff = nowCal.get(Calendar.DAY_OF_YEAR) - msgCal.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && dayDiff <= 0 -> ThreadGroup.TODAY
            sameYear && dayDiff == 1 -> ThreadGroup.YESTERDAY
            else -> ThreadGroup.PREVIOUS_7_DAYS
        }
    }

    private fun formatRelativeTime(epochMs: Long): String = RelativeTimeFormatter.format(
        epochMs = epochMs,
        justNowLabel = appContext.getString(R.string.time_just_now),
        minutesAgoFormatter = { mins -> appContext.getString(R.string.time_minutes_ago, mins.toInt()) },
        dayFormatter = { millis ->
            DateUtils.formatDateTime(
                appContext,
                millis,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_MONTH,
            )
        },
    )

    private data class PersistedConfigs(
        val providers: List<ProviderConfigEntity>,
        val configuredKeys: Set<String>,
        val mcpServers: List<McpServerEntity>,
        val localModels: List<LocalModelEntity>,
    )

    private data class RuntimeBundle(
        val tasksPair: Pair<List<ScheduledTaskEntity>, List<TaskRunLogEntity>>,
        val chat: LiveChatSnapshot,
        val tipJar: TipJarState,
        val localRuntime: com.webjected.agentmesh.data.local.llm.LocalRuntimeStatus,
        val quarantinedCount: Int,
        val browserState: BrowserSessionState,
        val workspaceState: WorkspaceControllerState,
    )

    private data class LiveChatSnapshot(
        val conversations: List<ConversationEntity>,
        val roomMessages: List<MessageEntity>,
        val activeStream: ActiveStreamState?,
        val incognitoMessages: List<IncognitoMessage>,
        val pendingApproval: PendingToolApproval?,
    )

    internal companion object {
        private const val TAG = "AppViewModel"

        /**
         * Picks the model to use, starting from the user's choice. An on-device choice is never
         * replaced, even when it cannot run right now: moving a private chat to a cloud provider has
         * to be the user's decision, so the chat shows an error with a "Switch model" action instead.
         */
        fun resolveActiveModelId(
            requestedId: String,
            models: List<ModelOptionUi>,
            effectiveOffline: Boolean,
        ): String {
            val requestedProvider = ChatSessionManager.parseModelKey(requestedId).providerId
            if (requestedProvider == "local") return requestedId
            if (models.isEmpty()) return ""

            val requested = models.firstOrNull { it.id == requestedId }
            val isUsableLocal: (ModelOptionUi) -> Boolean = {
                it.runtime == ModelRuntime.LOCAL &&
                    it.installed &&
                    it.ramCompatibility != RamCompatibility.INSUFFICIENT
            }
            if (effectiveOffline && requested?.isReachableOffline != true) {
                models.firstOrNull(isUsableLocal)?.let { return it.id }
            }

            val configuredCloud = models.filter { it.runtime == ModelRuntime.BYOK && it.isConfigured }
            if (requested != null && (requested.isConfigured || configuredCloud.isEmpty())) {
                return requested.id
            }
            return configuredCloud.firstOrNull { ChatSessionManager.parseModelKey(it.id).providerId == requestedProvider }?.id
                ?: configuredCloud.firstOrNull()?.id
                ?: models.firstOrNull(isUsableLocal)?.id
                ?: ""
        }

        private const val STATE_KEY_DESTINATION = "vm_destination"
        private const val STATE_KEY_THREAD_ID = "vm_active_thread_id"
        private const val STATE_KEY_COMPOSER_TEXT = "vm_composer_text"

        // ponytail: saved state must stay well below the ~1 MB Binder limit, so only the start of a longer
        // draft survives process death. Store drafts in a file if that ever matters.
        private const val MAX_SAVED_DRAFT_CHARS = 100_000
    }
}
