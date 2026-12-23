package com.webjected.agentmesh.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        MessageFtsEntity::class,
        ScheduledTaskEntity::class,
        TaskRunLogEntity::class,
        ProviderConfigEntity::class,
        McpServerEntity::class,
        LocalModelEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class AgentMeshDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun scheduledTaskDao(): ScheduledTaskDao
    abstract fun providerConfigDao(): ProviderConfigDao
    abstract fun mcpServerDao(): McpServerDao
    abstract fun localModelDao(): LocalModelDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN errorActionType TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN errorActionTarget TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETED'")
                db.execSQL("ALTER TABLE scheduled_tasks ADD COLUMN deliveryMode TEXT NOT NULL DEFAULT 'NEW_THREAD'")
                db.execSQL("ALTER TABLE scheduled_tasks ADD COLUMN targetConversationId TEXT")
                db.execSQL("ALTER TABLE provider_configs ADD COLUMN allowSelfSignedTls INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE provider_configs ADD COLUMN forceHttp11 INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mcp_servers ADD COLUMN serverInstructions TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scheduled_tasks ADD COLUMN scheduleConfigJson TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN attachedFolderUri TEXT")
                db.execSQL("ALTER TABLE conversations ADD COLUMN attachedFolderName TEXT")
                db.execSQL("ALTER TABLE conversations ADD COLUMN attachedFolderReadOnly INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN attachedFolderTrusted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN attachedFolderLoadAgentsMd INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN generatedImagesJson TEXT")
                db.execSQL("ALTER TABLE provider_configs ADD COLUMN imageCapableModelsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }
    }
}

object DatabaseSeeder {

    suspend fun ensureSeeded(db: AgentMeshDatabase, @Suppress("UNUSED_PARAMETER") json: Json) {
        // Only seed MCP servers & local model catalog; BYOK providers are added explicitly by the user
        db.mcpServerDao().insertAllIgnore(defaultMcpServers())
        db.localModelDao().insertAllIgnore(defaultLocalModels())
    }

    fun defaultBaseUrlFor(providerId: String): String = when (providerId) {
        "openrouter" -> "https://openrouter.ai/api/v1"
        "anthropic" -> "https://api.anthropic.com/v1"
        "gemini" -> "https://generativelanguage.googleapis.com/v1beta/openai"
        "openai" -> "https://api.openai.com/v1"
        "custom" -> "http://192.168.1.42:11434/v1"
        else -> ""
    }

    fun defaultProviders(json: Json): List<ProviderConfigEntity> = listOf(
        ProviderConfigEntity(
            id = "openrouter",
            name = "OpenRouter (1-Tap Login · All Models)",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://openrouter.ai/api/v1",
            availableModelsJson = json.encodeToString(
                listOf(
                    "anthropic/claude-sonnet-4",
                    "google/gemini-2.5-flash",
                    "openai/gpt-4o-mini",
                    "deepseek/deepseek-r1",
                ),
            ),
            supportsCustomBaseUrl = false,
            sortOrder = 0,
        ),
        ProviderConfigEntity(
            id = "anthropic",
            name = "Anthropic (Claude API)",
            providerType = "ANTHROPIC",
            baseUrl = "https://api.anthropic.com/v1",
            availableModelsJson = json.encodeToString(
                listOf(
                    "claude-sonnet-4-20250514",
                    "claude-3-7-sonnet-20250219",
                    "claude-3-5-haiku-20241022",
                ),
            ),
            supportsCustomBaseUrl = false,
            sortOrder = 1,
        ),
        ProviderConfigEntity(
            id = "gemini",
            name = "Google Gemini (AI Studio)",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            availableModelsJson = json.encodeToString(
                listOf(
                    "gemini-2.5-flash",
                    "gemini-2.5-pro",
                ),
            ),
            supportsCustomBaseUrl = false,
            sortOrder = 2,
        ),
        ProviderConfigEntity(
            id = "openai",
            name = "OpenAI",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://api.openai.com/v1",
            availableModelsJson = json.encodeToString(
                listOf(
                    "gpt-4o-mini",
                    "gpt-4o",
                    "o3-mini",
                ),
            ),
            supportsCustomBaseUrl = false,
            sortOrder = 3,
        ),
        ProviderConfigEntity(
            id = "custom",
            name = "Custom OpenAI-Compatible (LiteLLM / Ollama / vLLM)",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "http://192.168.1.42:11434/v1",
            availableModelsJson = json.encodeToString(
                listOf(
                    "qwen2.5:7b",
                    "llama3.2:latest",
                ),
            ),
            supportsCustomBaseUrl = true,
            sortOrder = 4,
        ),
    )

    fun defaultMcpServers(): List<McpServerEntity> = listOf(
        McpServerEntity(
            id = "device_time",
            name = "Device Time & Utilities",
            url = "mcp://android.builtin/time",
            toolCount = 1,
            enabled = true,
            isBuiltIn = true,
            permissionMode = "AUTO_READ_ONLY",
        ),
        McpServerEntity(
            id = "app_sandbox_files",
            name = "App Sandbox Files",
            url = "mcp://android.builtin/sandbox-files",
            toolCount = 4,
            enabled = true,
            isBuiltIn = true,
            permissionMode = "AUTO_READ_ONLY",
        ),
        McpServerEntity(
            id = "web_fetch",
            name = "Web Fetch",
            url = "mcp://android.builtin/web-fetch",
            toolCount = 2,
            enabled = true,
            isBuiltIn = true,
            permissionMode = "AUTO_READ_ONLY",
        ),
        McpServerEntity(
            id = "calendar_read",
            name = "Android Calendar",
            url = "mcp://android.builtin/calendar",
            toolCount = 2,
            enabled = false,
            isBuiltIn = true,
            permissionMode = "AUTO_READ_ONLY",
        ),
        McpServerEntity(
            id = "device_browser",
            name = "Local Browser",
            url = "mcp://device.browser",
            toolCount = 5,
            enabled = true,
            isBuiltIn = true,
            permissionMode = "AUTO_READ_ONLY",
            serverInstructions = "Use mcp://device.browser for interactive web browsing when the user asks you to open, inspect, click, or fill web pages. Always call browser_read_dom after browser_open to get element refs (e1, e2, ...). If any tool returns status='blocked' with reason='user_action_required' (CAPTCHA, login wall, or sensitive password/payment input), STOP immediately and ask the user to tap 'Take Over' in the browser sheet, complete the step manually, and tap 'Resume Agent'.",
        ),
        McpServerEntity(
            id = "planned_tasks",
            name = "Planned Tasks",
            url = "mcp://android.builtin/planned-tasks",
            toolCount = 5,
            enabled = true,
            isBuiltIn = true,
            permissionMode = "AUTO_READ_ONLY",
            serverInstructions = "Use mcp://android.builtin/planned-tasks whenever the user asks to create, schedule, list, update, pause, resume, or delete background Planned Tasks. Call list_available_mcp_servers first if the task needs specific MCP tools so you pass their exact server IDs. Call get_current_time first if the user uses relative dates (e.g. 'tomorrow', 'next Monday'). Express recurrences with frequency (ONCE, HOURLY, DAILY, WEEKLY, MONTHLY, MANUAL), interval (>= 1, e.g. 2 for every second week), daysOfWeek (1=Mon..7=Sun for WEEKLY), dayOfMonth (1..31 for MONTHLY), hour (0..23), minute (0..59), startDate (YYYY-MM-DD), and optional endDate (YYYY-MM-DD).",
        ),
    )

    fun defaultLocalModels(): List<LocalModelEntity> = listOf(
        LocalModelEntity(
            id = "qwen-2.5-1.5b-litert",
            name = "Qwen 2.5 1.5B Instruct",
            shortName = "Qwen 2.5 1.5B",
            provider = "LiteRT Community · Ungated",
            quantization = "INT4",
            ramLabel = "1.4 GB RAM",
            speedLabel = "On-device",
            sizeLabel = "1.1 GB",
            installed = false,
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            requiresAuth = false,
            compatibilityLabel = "Recommended",
        ),
        LocalModelEntity(
            id = "gemma-3-1b-litert",
            name = "Gemma 3 1B IT",
            shortName = "Gemma 3 1B",
            provider = "Hugging Face · LiteRT-LM",
            quantization = "INT4",
            ramLabel = "1.2 GB RAM",
            speedLabel = "On-device",
            sizeLabel = "0.7 GB",
            installed = false,
            downloadUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm",
            requiresAuth = true,
            authSourceLabel = "Hugging Face",
            compatibilityLabel = "Recommended",
        ),
        LocalModelEntity(
            id = "llama-3.2-3b-litert",
            name = "Llama 3.2 3B",
            shortName = "Llama 3.2 3B",
            provider = "Hugging Face · LiteRT-LM",
            quantization = "INT4",
            ramLabel = "2.2 GB RAM",
            speedLabel = "On-device",
            sizeLabel = "1.9 GB",
            installed = false,
            downloadUrl = "https://huggingface.co/litert-community/Llama-3.2-3B/resolve/main/llama3_2_3b_mixed_int4_gpu.litertlm",
            requiresAuth = true,
            authSourceLabel = "Hugging Face",
            compatibilityLabel = "Compatible",
        ),
    )
}
