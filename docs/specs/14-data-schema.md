# Core Data Schema (Room v6 & SettingsDataStore)

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Room Database (`AgentMeshDatabase`)

* **Current Schema Version:** **v6** (`exportSchema = true`, exported JSON schemas in `app/schemas/`).
* **Migration Policy:** Strictly non-destructive explicit migrations (`MIGRATION_1_2` → `MIGRATION_2_3` → `MIGRATION_3_4` → `MIGRATION_4_5` → `MIGRATION_5_6`); never uses destructive fallback in production.
* **Boundary Hygiene:** Room entities are mapped at repository/domain boundaries and never leaked directly into leaf UI composables.

### 1.1 Tables & Entities (`Entities.kt`)

```kotlin
@Entity(
    tableName = "conversations",
    indices = [
        Index(value = ["isPinned", "updatedAt"]),
        Index(value = ["sourceTaskId"]),
    ],
)
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val modelId: String,
    val isPinned: Boolean = false,
    val isIncognito: Boolean = false,
    val sourceTaskId: String? = null,
    val attachedFolderUri: String? = null,
    val attachedFolderName: String? = null,
    val attachedFolderReadOnly: Boolean = false,
    val attachedFolderTrusted: Boolean = false,
    val attachedFolderLoadAgentsMd: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["conversationId", "createdAt"]),
    ],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String, // "user" | "assistant" | "tool"
    val content: String,
    val thinkingContent: String? = null,
    val thinkingSeconds: Int? = null,
    val toolCallsJson: String? = null,
    val attachmentsJson: String? = null,
    val generatedImagesJson: String? = null,
    val telemetry: String = "",
    val tokensPerSecond: Float? = null,
    val errorMessage: String? = null,
    val errorActionType: String? = null,
    val errorActionTarget: String? = null,
    val status: String = "COMPLETED", // "STREAMING" | "COMPLETED" | "ABORTED" | "ERROR"
    val createdAt: Long,
)

@Fts4(contentEntity = MessageEntity::class)
@Entity(tableName = "messages_fts")
data class MessageFtsEntity(
    @ColumnInfo(name = "content")
    val content: String,
)

@Entity(tableName = "scheduled_tasks")
data class ScheduledTaskEntity(
    @PrimaryKey val id: String,
    val name: String,
    val prompt: String,
    val modelId: String,
    val enabledMcpServerIdsJson: String,
    val cadenceType: String, // "ONCE" | "HOURLY" | "DAILY" | "WEEKDAYS" | "WEEKLY" | "MONTHLY" | "MANUAL"
    val scheduleLabel: String,
    val triggerHour: Int,
    val triggerMinute: Int,
    val triggerDayOfWeek: Int? = null,
    val scheduleConfigJson: String? = null,
    val requireUnmeteredWifi: Boolean = true,
    val requireCharging: Boolean = false,
    val isActive: Boolean = true,
    val deliveryMode: String = "NEW_THREAD", // "NEW_THREAD" | "EXISTING_THREAD"
    val targetConversationId: String? = null,
    val lastRunAt: Long? = null,
    val lastRunStatus: String? = null, // "SUCCESS" | "FAILED" | "RUNNING" | "PAUSED"
)

@Entity(
    tableName = "task_run_logs",
    foreignKeys = [
        ForeignKey(
            entity = ScheduledTaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["taskId", "executedAt"]),
    ],
)
data class TaskRunLogEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val conversationId: String?,
    val triggerType: String, // "SCHEDULED" | "MANUAL"
    val status: String, // "SUCCESS" | "FAILED"
    val durationMs: Long,
    val tokenCount: Int = 0,
    val toolTraceJson: String? = null,
    val summary: String = "",
    val errorMessage: String? = null,
    val executedAt: Long,
)

@Entity(tableName = "provider_configs")
data class ProviderConfigEntity(
    @PrimaryKey val id: String,
    val name: String,
    val providerType: String, // "ANTHROPIC" | "OPENAI_COMPATIBLE"
    val baseUrl: String,
    val availableModelsJson: String = "[]",
    val imageCapableModelsJson: String = "[]",
    val supportsCustomBaseUrl: Boolean = false,
    val isVerified: Boolean = false,
    val lastLatencyMs: Long? = null,
    val sortOrder: Int = 0,
    val allowSelfSignedTls: Boolean = false,
    val forceHttp11: Boolean = false,
)

@Entity(tableName = "mcp_servers")
data class McpServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val toolCount: Int = 0,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val permissionMode: String = "AUTO_READ_ONLY", // "AUTO_READ_ONLY" | "ALWAYS_ASK" | "FULL_AUTO"
    val cachedToolsJson: String = "[]",
    val serverInstructions: String? = null,
)

@Entity(tableName = "local_models")
data class LocalModelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val shortName: String,
    val provider: String,
    val quantization: String,
    val ramLabel: String,
    val speedLabel: String,
    val sizeLabel: String,
    val installed: Boolean = false,
    val localFilePath: String? = null,
    val downloadUrl: String? = null,
    val requiresAuth: Boolean = false,
    val authSourceLabel: String? = null,
    val compatibilityLabel: String = "Compatible",
)
```

### 1.2 Migration History

| Migration | Schema Changes |
| :--- | :--- |
| `1 → 2` | Adds `messages.errorActionType` and `messages.errorActionTarget`. |
| `2 → 3` | Adds `messages.status`, `scheduled_tasks.deliveryMode`, `scheduled_tasks.targetConversationId`, `provider_configs.allowSelfSignedTls`, `provider_configs.forceHttp11`, and `mcp_servers.serverInstructions`. |
| `3 → 4` | Adds `scheduled_tasks.scheduleConfigJson` (supporting `ONCE`, `MONTHLY`, `MANUAL`, custom intervals, start/end dates). |
| `4 → 5` | Adds `conversations.attachedFolderUri`, `attachedFolderName`, `attachedFolderReadOnly`, `attachedFolderTrusted`, `attachedFolderLoadAgentsMd`. |
| `5 → 6` | Adds `messages.generatedImagesJson` and `provider_configs.imageCapableModelsJson`. |

---

## 2. Preferences (`SettingsDataStore`)

Persisted in Preferences DataStore (`agent_mesh_settings`):

| Key / Field | Type | Default | Description |
| :--- | :--- | :--- | :--- |
| `themeMode` | `ThemeMode` | `SYSTEM` | `SYSTEM`, `LIGHT`, or `DARK`. |
| `dynamicColor` | `Boolean` | `false` | Opt-in Material You Dynamic Color. |
| `proseFontScale` | `Float` | `1.0f` | Chat prose scale (`0.9f..1.3f`). |
| `activeModelId` | `String` | `"anthropic::claude-sonnet-4-20250514"` | Currently active model identifier. |
| `extendedThinkingEnabled` | `Boolean` | `true` | Enables reasoning tokens on capable models. |
| `mcpToolsEnabled` | `Boolean` | `true` | Global toggle for remote/built-in MCP tools (attached folder stays active per chat). |
| `simulateOfflineMode` | `Boolean` | `false` | Forces offline routing behavior. |
| `offlineAutoFallback` | `Boolean` | `true` | Enables automatic offline fallback guidance/routing. |
| `customSystemPrompt` | `String?` | `null` | User-authored system prompt (`null` resolves dynamically to localized built-in default). |
| `maxMcpSteps` | `Int` | `8` | Max agentic MCP tool steps per turn (`1..20`). |
| `contextTokenCap` | `Int` | `0` | Per-chat token cap (`0 = Auto` model limit). |
| `autoBackupEnabled` | `Boolean` | `false` | Enables periodic automatic SAF backups. |
| `autoBackupTreeUri` | `String` | `""` | SAF tree URI for automatic backups. |
| `autoBackupFolderLabel` | `String` | `""` | Human-readable label for the backup folder. |
| `autoBackupMaxSnapshots` | `Int` | `5` | Rolling snapshot retention count (`1..20`). |
| `autoBackupIncludeImages` | `Boolean` | `false` | Whether automatic backups bundle generated images. |
| `lastAutoBackupAt` | `Long` | `0L` | Epoch timestamp of last successful automatic backup. |
| `browserMaxSteps` | `Int` | `10` | Max `mcp://device.browser` tool steps per turn (`1..30`). |
| `browserPersistSessionCookies` | `Boolean` | `false` | Opt-in session cookie persistence for the in-app WebView browser (always ignored in Incognito). |
