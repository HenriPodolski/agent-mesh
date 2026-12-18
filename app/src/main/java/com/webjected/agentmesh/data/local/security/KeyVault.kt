package com.webjected.agentmesh.data.local.security

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets

private val Context.keyVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "agent_mesh_key_vault",
)

object KeyVaultKeys {
    fun providerApiKey(providerId: String): String = "provider_api_key_$providerId"
    fun mcpBearerToken(serverId: String): String = "mcp_bearer_token_$serverId"
    const val HF_ACCESS_TOKEN = "hf_access_token"

    fun maskSecret(secret: String): String {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length <= 8) return "••••••••"
        val prefix = trimmed.take(6)
        val suffix = trimmed.takeLast(4)
        return "$prefix••••••••••••$suffix"
    }
}

interface KeyVault {
    suspend fun setSecret(key: String, plaintext: String)
    suspend fun getSecret(key: String): String?
    suspend fun deleteSecret(key: String)
    fun observeConfiguredKeys(): Flow<Set<String>>
    suspend fun clearAll()
}

class TinkKeyVault(
    private val context: Context,
) : KeyVault {

    private val aead: Aead by lazy { createAead() }

    private fun createAead(): Aead {
        AeadConfig.register()
        return AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override suspend fun setSecret(key: String, plaintext: String) = withContext(Dispatchers.IO) {
        val trimmed = plaintext.trim()
        if (trimmed.isEmpty()) {
            deleteSecret(key)
            return@withContext
        }
        val encrypted = aead.encrypt(
            trimmed.toByteArray(StandardCharsets.UTF_8),
            key.toByteArray(StandardCharsets.UTF_8),
        )
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        context.keyVaultDataStore.edit { prefs ->
            prefs[stringPreferencesKey(key)] = encoded
        }
    }

    override suspend fun getSecret(key: String): String? = withContext(Dispatchers.IO) {
        val encoded = context.keyVaultDataStore.data.first()[stringPreferencesKey(key)]
            ?: return@withContext null
        runCatching {
            val cipherBytes = Base64.decode(encoded, Base64.NO_WRAP)
            val plainBytes = aead.decrypt(cipherBytes, key.toByteArray(StandardCharsets.UTF_8))
            String(plainBytes, StandardCharsets.UTF_8)
        }.getOrNull()
    }

    override suspend fun deleteSecret(key: String) = withContext(Dispatchers.IO) {
        context.keyVaultDataStore.edit { prefs ->
            prefs.remove(stringPreferencesKey(key))
        }
        Unit
    }

    override fun observeConfiguredKeys(): Flow<Set<String>> =
        context.keyVaultDataStore.data.map { prefs ->
            prefs.asMap()
                .filterValues { value -> value is String && value.isNotEmpty() }
                .keys
                .map { it.name }
                .toSet()
        }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        context.keyVaultDataStore.edit { it.clear() }
        Unit
    }

    private companion object {
        const val KEYSET_NAME = "agent_mesh_master_keyset"
        const val PREF_FILE_NAME = "agent_mesh_tink_keyset"
        const val MASTER_KEY_URI = "android-keystore://agent_mesh_master_key"
    }
}
