package com.webjected.agentmesh.ui.model

import androidx.compose.runtime.Immutable
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.data.attachments.ContextBudgetStatus
import com.webjected.agentmesh.data.billing.TipJarState
import com.webjected.agentmesh.data.browser.BrowserSessionState
import com.webjected.agentmesh.data.images.GeneratedImagesStorageSummary
import com.webjected.agentmesh.data.images.ImageGenerationOptions
import com.webjected.agentmesh.data.images.PersistedGeneratedImage
import com.webjected.agentmesh.data.local.llm.LocalRuntimeStatus
import com.webjected.agentmesh.data.mcp.PendingToolApproval
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import com.webjected.agentmesh.data.workspace.AttachedFolderConfig
import com.webjected.agentmesh.data.workspace.WorkspaceInspectionSummary
import com.webjected.agentmesh.data.workspace.WorkspacePathPolicy
import com.webjected.agentmesh.ui.theme.ThemeMode

enum class AppDestination {
    EMPTY_CHAT,
    ACTIVE_CHAT,
    PLANNED_TASKS,
    SETTINGS,
    ABOUT,
}

enum class ModelRuntime(val label: String) {
    LOCAL("Local"),
    BYOK("BYOK"),
}

enum class ToolCallStatus(val label: String) {
    AWAITING_APPROVAL("Approval Needed"),
    RUNNING("Running"),
    SUCCESS("Success"),
    ERROR("Error"),
    DENIED("Denied"),
}

enum class MessageRole {
    USER,
    ASSISTANT,
}

enum class ThreadGroup(val title: String) {
    PINNED("Pinned"),
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    PREVIOUS_7_DAYS("Previous 7 Days"),
}

enum class McpPermissionMode(val label: String) {
    AUTO_READ_ONLY("Auto-Approve Read-Only"),
    ALWAYS_ASK("Always Ask"),
    FULL_AUTO("Full Auto"),
}

enum class ByokPreset(
    val idPrefix: String,
    val title: String,
    val subtitle: String,
    val defaultBaseUrl: String,
    val consoleKeyUrl: String?,
    val fixedProtocol: String?, // null means auto-detect
    val allowMultiple: Boolean = false,
) {
    OPENROUTER(
        idPrefix = "openrouter",
        title = "OpenRouter",
        subtitle = "1-tap sign-in · Claude, Gemini, GPT & DeepSeek",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        consoleKeyUrl = "https://openrouter.ai/settings/keys",
        fixedProtocol = "OPENAI_COMPATIBLE",
    ),
    CUSTOM(
        idPrefix = "custom",
        title = "Custom Endpoint",
        subtitle = "Auto-detects LiteLLM, Ollama, vLLM & Anthropic proxies",
        defaultBaseUrl = "",
        consoleKeyUrl = null,
        fixedProtocol = null,
        allowMultiple = true,
    ),
    ANTHROPIC(
        idPrefix = "anthropic",
        title = "Anthropic",
        subtitle = "Direct Claude Messages API",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        consoleKeyUrl = "https://console.anthropic.com/settings/keys",
        fixedProtocol = "ANTHROPIC",
    ),
    GEMINI(
        idPrefix = "gemini",
        title = "Google Gemini (AI Studio)",
        subtitle = "Gemini API · Supports Google AI Pro credits",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        consoleKeyUrl = "https://aistudio.google.com/apikey",
        fixedProtocol = "OPENAI_COMPATIBLE",
    ),
    OPENAI(
        idPrefix = "openai",
        title = "OpenAI",
        subtitle = "Direct OpenAI API",
        defaultBaseUrl = "https://api.openai.com/v1",
        consoleKeyUrl = "https://platform.openai.com/api-keys",
        fixedProtocol = "OPENAI_COMPATIBLE",
    ),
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
    val protocolLabel: String
        get() = if (providerType == "ANTHROPIC") "Anthropic" else "OpenAI-Compat"

    val statusLabel: String
        get() = when {
            isTesting -> "Detecting…"
            isConnected && modelCount > 0 -> "$modelCount models"
            isConnected -> "Connected"
            hasStoredKey -> "Key saved"
            else -> "Configured"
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
                name = "No Provider Connected",
                shortName = "Connect AI",
                runtime = ModelRuntime.BYOK,
                provider = "Tap to add provider",
                speedOrLatency = "Setup",
                installed = false,
                isConfigured = false,
            )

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
