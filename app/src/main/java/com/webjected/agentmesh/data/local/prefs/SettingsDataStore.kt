package com.webjected.agentmesh.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "agent_mesh_settings",
)

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val proseFontScale: Float = 1.0f,
    val activeModelId: String = "anthropic::claude-sonnet-4-20250514",
    val extendedThinkingEnabled: Boolean = true,
    val mcpToolsEnabled: Boolean = true,
    val simulateOfflineMode: Boolean = false,
    val offlineAutoFallback: Boolean = true,
    /** The prompt the user wrote; null while they use the built-in one. */
    val customSystemPrompt: String? = null,
    val maxMcpSteps: Int = 8,
    val contextTokenCap: Int = 0, // 0 = Auto (model limit)
    val autoBackupEnabled: Boolean = false,
    val autoBackupTreeUri: String = "",
    val autoBackupFolderLabel: String = "",
    val autoBackupMaxSnapshots: Int = 5,
    val autoBackupIncludeImages: Boolean = false,
    val lastAutoBackupAt: Long = 0L,
    val browserMaxSteps: Int = 10,
    val browserPersistSessionCookies: Boolean = false,
) {
    /** Read on every access, so the built-in prompt follows the app language. */
    val defaultSystemPrompt: String
        get() = customSystemPrompt ?: AppText.get(R.string.default_system_prompt)

    internal companion object {
        /** Older versions stored this built-in text as if the user had written it. */
        const val LEGACY_DEFAULT_SYSTEM_PROMPT =
            "You are Agent Mesh, a concise, accurate Android AI assistant. Format responses cleanly with GitHub Flavored Markdown when helpful."
    }
}

class SettingsDataStore(
    private val context: Context,
) {
    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[KEY_THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: false,
            proseFontScale = (prefs[KEY_PROSE_FONT_SCALE] ?: 1.0f).coerceIn(0.9f, 1.3f),
            activeModelId = prefs[KEY_ACTIVE_MODEL_ID] ?: "anthropic::claude-sonnet-4-20250514",
            extendedThinkingEnabled = prefs[KEY_EXTENDED_THINKING] ?: true,
            mcpToolsEnabled = prefs[KEY_MCP_TOOLS] ?: true,
            simulateOfflineMode = prefs[KEY_SIMULATE_OFFLINE] ?: false,
            offlineAutoFallback = prefs[KEY_OFFLINE_FALLBACK] ?: true,
            customSystemPrompt = prefs[KEY_SYSTEM_PROMPT]
                ?.takeUnless { it.isBlank() || it == UserSettings.LEGACY_DEFAULT_SYSTEM_PROMPT },
            maxMcpSteps = (prefs[KEY_MAX_MCP_STEPS] ?: 8).coerceIn(1, 20),
            contextTokenCap = (prefs[KEY_CONTEXT_TOKEN_CAP] ?: 0).coerceAtLeast(0),
            autoBackupEnabled = prefs[KEY_AUTO_BACKUP_ENABLED] ?: false,
            autoBackupTreeUri = prefs[KEY_AUTO_BACKUP_TREE_URI] ?: "",
            autoBackupFolderLabel = prefs[KEY_AUTO_BACKUP_FOLDER_LABEL] ?: "",
            autoBackupMaxSnapshots = (prefs[KEY_AUTO_BACKUP_MAX_SNAPSHOTS] ?: 5).coerceIn(1, 20),
            autoBackupIncludeImages = prefs[KEY_AUTO_BACKUP_INCLUDE_IMAGES] ?: false,
            lastAutoBackupAt = prefs[KEY_LAST_AUTO_BACKUP_AT] ?: 0L,
            browserMaxSteps = (prefs[KEY_BROWSER_MAX_STEPS] ?: 10).coerceIn(1, 30),
            browserPersistSessionCookies = prefs[KEY_BROWSER_PERSIST_COOKIES] ?: false,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setProseFontScale(scale: Float) {
        context.settingsDataStore.edit { it[KEY_PROSE_FONT_SCALE] = scale.coerceIn(0.9f, 1.3f) }
    }

    suspend fun setActiveModelId(modelId: String) {
        context.settingsDataStore.edit { it[KEY_ACTIVE_MODEL_ID] = modelId }
    }

    suspend fun setExtendedThinking(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_EXTENDED_THINKING] = enabled }
    }

    suspend fun setMcpToolsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_MCP_TOOLS] = enabled }
    }

    suspend fun setSimulateOffline(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_SIMULATE_OFFLINE] = enabled }
    }

    suspend fun setDefaultSystemPrompt(prompt: String) {
        context.settingsDataStore.edit {
            val custom = prompt.trim()
            if (custom.isEmpty() || custom == AppText.get(R.string.default_system_prompt)) {
                it.remove(KEY_SYSTEM_PROMPT)
            } else {
                it[KEY_SYSTEM_PROMPT] = custom
            }
        }
    }

    suspend fun setContextTokenCap(tokenCap: Int) {
        context.settingsDataStore.edit {
            it[KEY_CONTEXT_TOKEN_CAP] = tokenCap.coerceAtLeast(0)
        }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_AUTO_BACKUP_ENABLED] = enabled }
    }

    suspend fun setAutoBackupTree(treeUri: String, folderLabel: String) {
        context.settingsDataStore.edit {
            it[KEY_AUTO_BACKUP_TREE_URI] = treeUri
            it[KEY_AUTO_BACKUP_FOLDER_LABEL] = folderLabel
        }
    }

    suspend fun setAutoBackupMaxSnapshots(maxSnapshots: Int) {
        context.settingsDataStore.edit {
            it[KEY_AUTO_BACKUP_MAX_SNAPSHOTS] = maxSnapshots.coerceIn(1, 20)
        }
    }

    suspend fun setAutoBackupIncludeImages(includeImages: Boolean) {
        context.settingsDataStore.edit {
            it[KEY_AUTO_BACKUP_INCLUDE_IMAGES] = includeImages
        }
    }

    suspend fun setLastAutoBackupAt(epochMs: Long) {
        context.settingsDataStore.edit {
            it[KEY_LAST_AUTO_BACKUP_AT] = epochMs
        }
    }

    suspend fun setBrowserMaxSteps(maxSteps: Int) {
        context.settingsDataStore.edit {
            it[KEY_BROWSER_MAX_STEPS] = maxSteps.coerceIn(1, 30)
        }
    }

    suspend fun setBrowserPersistSessionCookies(persist: Boolean) {
        context.settingsDataStore.edit {
            it[KEY_BROWSER_PERSIST_COOKIES] = persist
        }
    }

    suspend fun clearAll() {
        context.settingsDataStore.edit { it.clear() }
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_PROSE_FONT_SCALE = floatPreferencesKey("prose_font_scale")
        val KEY_ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
        val KEY_EXTENDED_THINKING = booleanPreferencesKey("extended_thinking")
        val KEY_MCP_TOOLS = booleanPreferencesKey("mcp_tools_enabled")
        val KEY_SIMULATE_OFFLINE = booleanPreferencesKey("simulate_offline")
        val KEY_OFFLINE_FALLBACK = booleanPreferencesKey("offline_auto_fallback")
        val KEY_SYSTEM_PROMPT = stringPreferencesKey("default_system_prompt")
        val KEY_MAX_MCP_STEPS = intPreferencesKey("max_mcp_steps")
        val KEY_CONTEXT_TOKEN_CAP = intPreferencesKey("context_token_cap")
        val KEY_AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val KEY_AUTO_BACKUP_TREE_URI = stringPreferencesKey("auto_backup_tree_uri")
        val KEY_AUTO_BACKUP_FOLDER_LABEL = stringPreferencesKey("auto_backup_folder_label")
        val KEY_AUTO_BACKUP_MAX_SNAPSHOTS = intPreferencesKey("auto_backup_max_snapshots")
        val KEY_AUTO_BACKUP_INCLUDE_IMAGES = booleanPreferencesKey("auto_backup_include_images")
        val KEY_LAST_AUTO_BACKUP_AT = longPreferencesKey("last_auto_backup_at")
        val KEY_BROWSER_MAX_STEPS = intPreferencesKey("browser_max_steps")
        val KEY_BROWSER_PERSIST_COOKIES = booleanPreferencesKey("browser_persist_session_cookies")
    }
}
