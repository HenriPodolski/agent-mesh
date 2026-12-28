package com.webjected.agentmesh.ui.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.attachments.ContextBudgetStatus
import com.webjected.agentmesh.data.billing.TipJarState
import com.webjected.agentmesh.data.browser.BrowserSessionState
import com.webjected.agentmesh.data.images.GeneratedImagesStorageSummary
import com.webjected.agentmesh.data.images.ImageGenerationOptions
import com.webjected.agentmesh.data.images.PersistedGeneratedImage
import com.webjected.agentmesh.data.local.llm.LocalRuntimeStatus
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.data.mcp.PendingToolApproval
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import com.webjected.agentmesh.data.workspace.AttachedFolderConfig
import com.webjected.agentmesh.data.workspace.WorkspaceInspectionSummary
import com.webjected.agentmesh.data.workspace.WorkspacePathPolicy
import com.webjected.agentmesh.data.model.ThemeMode

enum class AppDestination {
    EMPTY_CHAT,
    ACTIVE_CHAT,
    PLANNED_TASKS,
    SETTINGS,
    ABOUT,
}

enum class ModelRuntime(@param:StringRes val labelRes: Int) {
    LOCAL(R.string.runtime_local),
    BYOK(R.string.runtime_byok),
}

enum class ToolCallStatus(@param:StringRes val labelRes: Int) {
    AWAITING_APPROVAL(R.string.status_approval_needed),
    RUNNING(R.string.tasks_running),
    SUCCESS(R.string.status_success),
    ERROR(R.string.status_error),
    DENIED(R.string.status_denied),
}

enum class MessageRole {
    USER,
    ASSISTANT,
}

enum class ThreadGroup {
    PINNED,
    TODAY,
    YESTERDAY,
    PREVIOUS_7_DAYS,
}

enum class McpPermissionMode(@param:StringRes val labelRes: Int) {
    AUTO_READ_ONLY(R.string.mcp_policy_readonly),
    ALWAYS_ASK(R.string.mcp_policy_always_ask),
    FULL_AUTO(R.string.mcp_policy_full_auto),
}

enum class ByokPreset(
    val idPrefix: String,
    val title: String,
    @param:StringRes val subtitleRes: Int,
    val defaultBaseUrl: String,
    val consoleKeyUrl: String?,
    val fixedProtocol: String?, // null means auto-detect
    val allowMultiple: Boolean = false,
) {
    OPENROUTER(
        idPrefix = "openrouter",
        title = "OpenRouter",
        subtitleRes = R.string.preset_openrouter_sub,
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        consoleKeyUrl = "https://openrouter.ai/settings/keys",
        fixedProtocol = "OPENAI_COMPATIBLE",
    ),
    CUSTOM(
        idPrefix = "custom",
        title = "",
        subtitleRes = R.string.preset_custom_sub,
        defaultBaseUrl = "",
        consoleKeyUrl = null,
        fixedProtocol = null,
        allowMultiple = true,
    ),
    ANTHROPIC(
        idPrefix = "anthropic",
        title = "Anthropic",
        subtitleRes = R.string.preset_anthropic_sub,
        defaultBaseUrl = "https://api.anthropic.com/v1",
        consoleKeyUrl = "https://console.anthropic.com/settings/keys",
        fixedProtocol = "ANTHROPIC",
    ),
    GEMINI(
        idPrefix = "gemini",
        title = "Google Gemini (AI Studio)",
        subtitleRes = R.string.preset_gemini_sub,
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        consoleKeyUrl = "https://aistudio.google.com/apikey",
        fixedProtocol = "OPENAI_COMPATIBLE",
    ),
    OPENAI(
        idPrefix = "openai",
        title = "OpenAI",
        subtitleRes = R.string.preset_openai_sub,
        defaultBaseUrl = "https://api.openai.com/v1",
        consoleKeyUrl = "https://platform.openai.com/api-keys",
        fixedProtocol = "OPENAI_COMPATIBLE",
    ),
    ;

    /** Presets are titled with their brand name, except the user's own endpoint. */
    fun displayTitle(): String = title.ifEmpty { AppText.get(R.string.preset_custom_title) }
}

@Immutable
data class ModelOptionUi(
    val id: String,
    val name: String,
    val shortName: String = name,
    val runtime: ModelRuntime,
    val provider: String,
    val quantization: String? = null,
    val ramLabel: String? = null,
    val speedOrLatency: String,
    val sizeLabel: String? = null,
    val installed: Boolean = true,
    val isConfigured: Boolean = true,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val requiresAuth: Boolean = false,
    val authSourceLabel: String? = null,
    val ramCompatibility: RamCompatibility? = null,
    val repoPageUrl: String? = null,
    val downloadError: String? = null,
    val supportsImageGeneration: Boolean = false,
    val canToggleImageOutput: Boolean = false,
    /** Served from this device or the local network, so it works without internet access. */
    val isReachableOffline: Boolean = false,
)

@Immutable
data class HfAuthFeedback(
    val isBusy: Boolean = false,
    val isSuccess: Boolean? = null,
    val message: String? = null,
)

@Immutable
data class ByokProviderUi(
    val id: String,
    val name: String,
    val providerType: String = "OPENAI_COMPATIBLE",
    val baseUrl: String,
    val defaultBaseUrl: String = baseUrl,
    val apiKey: String = "",
    val isConnected: Boolean = false,
    val supportsCustomBaseUrl: Boolean = false,
    val hasStoredKey: Boolean = false,
    val isTesting: Boolean = false,
    val modelCount: Int = 0,
    val statusDetail: String? = null,
    val lastError: String? = null,
    val supportsOAuthSignIn: Boolean = false,
    val consoleKeyUrl: String? = null,
    val allowSelfSignedTls: Boolean = false,
    val forceHttp11: Boolean = false,
) {
    @Composable
    fun protocolLabel(): String =
        if (providerType == "ANTHROPIC") "Anthropic" else stringResource(R.string.byok_openai_compat)

    @Composable
    fun statusLabel(): String = when {
        isTesting -> stringResource(R.string.byok_detecting)
        isConnected && modelCount > 0 -> stringResource(R.string.label_models, modelCount)
        isConnected -> stringResource(R.string.byok_connected)
        hasStoredKey -> stringResource(R.string.byok_key_saved)
        else -> stringResource(R.string.byok_configured)
    }
}

@Immutable
data class ProviderFormFeedback(
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val showManualFallback: Boolean = false,
    val closeFormNonce: Int = 0,
)

@Immutable
data class McpFormFeedback(
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val closeFormNonce: Int = 0,
)

@Immutable
data class McpServerUi(
    val id: String,
    val name: String,
    val url: String,
    val toolCount: Int,
    val enabled: Boolean,
    val isBuiltIn: Boolean = false,
    val hasStoredToken: Boolean = false,
    val permissionMode: McpPermissionMode = McpPermissionMode.AUTO_READ_ONLY,
)

@Immutable
data class AttachmentChipUi(
    val id: String,
    val name: String,
    val mimeLabel: String,
    val previewUri: String? = null,
    val previewBase64: String? = null,
)

@Immutable
data class ToolCallUi(
    val uri: String,
    val status: ToolCallStatus,
    val latencyLabel: String = "",
    val expanded: Boolean = false,
    val argsJson: String,
    val resultJson: String? = null,
)

@Immutable
data class CodeBlockUi(
    val language: String,
    val code: String,
)

@Immutable
data class GeneratedImageUi(
    val ref: PersistedGeneratedImage,
    val displayModel: Any? = null,
) {
    val id: String get() = ref.id
    val width: Int get() = ref.width
    val height: Int get() = ref.height
    val revisedPrompt: String? get() = ref.revisedPrompt
}

enum class BackupPromptMode {
    MANUAL_EXPORT,
    SAF_BACKUP_NOW,
}

@Immutable
data class ChatMessageUi(
    val id: String,
    val role: MessageRole,
    val text: String,
    val attachments: List<AttachmentChipUi> = emptyList(),
    val generatedImages: List<GeneratedImageUi> = emptyList(),
    val isGeneratingImage: Boolean = false,
    val thinkingText: String? = null,
    val thinkingSeconds: Int? = null,
    val thinkingExpanded: Boolean = false,
    val toolCall: ToolCallUi? = null,
    val toolCalls: List<ToolCallUi> = emptyList(),
    val codeBlock: CodeBlockUi? = null,
    val telemetry: String = "",
    val errorMessage: String? = null,
    val errorAction: ErrorAction? = null,
    val isStopped: Boolean = false,
) {
    val allToolCalls: List<ToolCallUi>
        get() = toolCalls.ifEmpty { listOfNotNull(toolCall) }

    /** The model that wrote this reply (always the last telemetry part), or blank if unknown. */
    val generatingModelLabel: String
        get() = telemetry.substringAfterLast(" · ", missingDelimiterValue = "")
}

@Immutable
data class ChatThreadUi(
    val id: String,
    val title: String,
    val timeLabel: String,
    val group: ThreadGroup,
    val isPinned: Boolean = false,
    val isScheduled: Boolean = false,
    val attachedFolderName: String? = null,
    val messages: List<ChatMessageUi>,
)

@Immutable
data class TaskToolTraceUi(
    val toolUri: String,
    val latencyLabel: String,
    val status: String,
)

@Immutable
data class TaskRunLogUi(
    val durationLabel: String,
    val tokenCountLabel: String,
    val calls: List<TaskToolTraceUi>,
    val summary: String,
    val conversationId: String? = null,
)

@Immutable
data class ScheduledTaskUi(
    val id: String,
    val title: String,
    val prompt: String,
    val scheduleLabel: String,
    val modelLabel: String,
    val mcpServerIds: List<String>,
    val scheduleSpec: TaskScheduleSpec = TaskScheduleSpec(),
    val nextRunLabel: String = "",
    val modelId: String = "",
    val requireWifi: Boolean = true,
    val requireCharging: Boolean = false,
    val deliveryMode: String = "NEW_THREAD",
    val targetConversationId: String? = null,
    val isEnabled: Boolean = true,
    val isRunning: Boolean = false,
    val lastRunLabel: String,
    /** Raw run status (SUCCESS, FAILED, RUNNING, PAUSED, READY); translate only when showing it. */
    val lastStatus: String,
    val runLog: TaskRunLogUi,
)

@Immutable
data class StarterPromptUi(
    val label: String,
    val prompt: String,
)

@Immutable
data class AppUiState(
    /** True until the first real state arrives; the lists are still empty then, which says nothing about setup. */
    val isLoading: Boolean = false,
    val destination: AppDestination = AppDestination.ACTIVE_CHAT,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val dynamicColor: Boolean = false,
    val proseFontScale: Float = 1.0f,
    val offlineMode: Boolean = false,
    val simulateOfflineMode: Boolean = false,
    val isDeviceOnline: Boolean = true,
    val isIncognito: Boolean = false,
    val extendedThinkingEnabled: Boolean = true,
    val mcpToolsEnabled: Boolean = true,
    val systemPrompt: String = "",
    val contextTokenCap: Int = 0,
    val autoBackupEnabled: Boolean = false,
    val autoBackupFolderLabel: String = "",
    val autoBackupMaxSnapshots: Int = 5,
    val autoBackupIncludeImages: Boolean = false,
    val lastAutoBackupLabel: String = "",
    val generatedImagesSummary: GeneratedImagesStorageSummary = GeneratedImagesStorageSummary(),
    val pendingBackupPrompt: BackupPromptMode? = null,
    val imageGenerationOptions: ImageGenerationOptions = ImageGenerationOptions(),
    val quarantinedRecordsCount: Int = 0,
    val browserMaxSteps: Int = 10,
    val browserPersistSessionCookies: Boolean = false,
    val browserSessionState: BrowserSessionState = BrowserSessionState(),
    val activeModelId: String = "claude-3-7",
    val activeThreadId: String = "t1",
    val isStreaming: Boolean = false,
    val composerText: String = "",
    val pendingAttachments: List<AttachmentChipUi> = emptyList(),
    val drawerSearchQuery: String = "",
    val huggingFaceToken: String = "",
    val hfAuthFeedback: HfAuthFeedback = HfAuthFeedback(),
    val availableRamGb: Float = 2.4f,
    val totalRamGb: Float = 8.0f,
    val localRuntimeStatus: LocalRuntimeStatus = LocalRuntimeStatus(),
    val models: List<ModelOptionUi> = MockSeedData.models,
    val byokProviders: List<ByokProviderUi> = MockSeedData.byokProviders,
    val providerFormFeedback: ProviderFormFeedback = ProviderFormFeedback(),
    val mcpServers: List<McpServerUi> = MockSeedData.mcpServers,
    val mcpFormFeedback: McpFormFeedback = McpFormFeedback(),
    val pendingApproval: PendingToolApproval? = null,
    val contextBudget: ContextBudgetStatus? = null,
    val tipJarState: TipJarState = TipJarState(),
    val threads: List<ChatThreadUi> = MockSeedData.threads,
    val activeMessages: List<ChatMessageUi> = emptyList(),
    val tasks: List<ScheduledTaskUi> = MockSeedData.tasks,
    val starterPrompts: List<StarterPromptUi> = MockSeedData.starterPrompts,
    val pendingSettingsSheet: String? = null,
    val highlightedProviderId: String? = null,
    val showModelSelectorSheet: Boolean = false,
    val attachedFolder: AttachedFolderConfig? = null,
    val attachedFolderInspection: WorkspaceInspectionSummary? = null,
    val pendingFolderTrustPrompt: WorkspaceInspectionSummary? = null,
    val showFolderInspectorSheet: Boolean = false,
) {
    val activeModel: ModelOptionUi
        get() = models.firstOrNull { it.id == activeModelId }
            // Never substitute a cloud model for a missing on-device one.
            ?: models.firstOrNull { it.isConfigured }?.takeUnless { activeModelId.startsWith("local::") }
            ?: ModelOptionUi(
                id = "",
                name = AppText.get(R.string.no_provider_title),
                shortName = AppText.get(R.string.no_provider_short),
                runtime = ModelRuntime.BYOK,
                provider = AppText.get(R.string.no_provider_sub),
                speedOrLatency = AppText.get(R.string.setup_required),
                installed = false,
                isConfigured = false,
            )

    val hasAvailableModel: Boolean
        get() = models.any { it.isConfigured && (it.runtime != ModelRuntime.LOCAL || it.installed) }

    val onboardingLocalModel: ModelOptionUi?
        get() = models.firstOrNull {
            it.runtime == ModelRuntime.LOCAL && !it.installed && !it.requiresAuth
        } ?: models.firstOrNull {
            it.runtime == ModelRuntime.LOCAL && !it.installed
        }

    val activeThread: ChatThreadUi?
        get() = threads.firstOrNull { it.id == activeThreadId }

    val displayedMessages: List<ChatMessageUi>
        get() = activeMessages.ifEmpty { activeThread?.messages.orEmpty() }

    val enabledMcpCount: Int
        get() = mcpServers.count { it.enabled }

    val activeTaskCount: Int
        get() = tasks.count { it.isEnabled }

    val showFolderModelSwitchBanner: Boolean
        get() = attachedFolder != null &&
            activeModel.id.isNotBlank() &&
            !WorkspacePathPolicy.modelSupportsToolCalling(activeModel.id)
}
