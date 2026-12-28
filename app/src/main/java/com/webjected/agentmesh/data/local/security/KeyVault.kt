package com.webjected.agentmesh.data.local.security

import android.content.Context
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.util.Base64
import android.util.Log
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
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.keyVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "agent_mesh_key_vault",
)

object KeyVaultKeys {
    fun providerApiKey(providerId: String): String = "provider_api_key_$providerId"
    fun mcpBearerToken(serverId: String): String = "mcp_bearer_token_$serverId"
    const val HF_ACCESS_TOKEN = "hf_access_token"
    const val OPENROUTER_PKCE_VERIFIER = "openrouter_pkce_verifier"
    const val OPENROUTER_PKCE_CREATED_AT = "openrouter_pkce_created_at"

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

    /**
     * Returns true once if the underlying encrypted keyset had to be reset due to Android Keystore
     * invalidation or corruption so the UI can prompt the user to re-enter saved API keys.
     */
    fun consumeResetNotice(): Boolean = false
}

class TinkKeyVault(
    private val context: Context,
) : KeyVault {

    private val resetDueToCorruption = AtomicBoolean(false)
    private val aeadLock = Any()
    @Volatile
    private var cachedAead: Aead? = null

    private suspend fun getOrCreateAead(): Aead {
        cachedAead?.let { return it }
        var recoveredFromCorruption = false
        val instance = synchronized(aeadLock) {
            cachedAead?.let { return@synchronized it }
            try {
                buildAeadWithRetry()
            } catch (e: Exception) {
                if (!isPermanentKeyLoss(e) && !isMasterKeyMissing()) throw e
                Log.w(TAG, "Keystore/Tink keyset lost (${e::class.simpleName}); resetting keyset")
                recoveredFromCorruption = true
                resetCorruptedKeyset()
                buildAead()
            }.also { cachedAead = it }
        }
        if (recoveredFromCorruption) {
            runCatching { context.keyVaultDataStore.edit { it.clear() } }
            resetDueToCorruption.set(true)
        }
        return instance
    }

    /** The Keystore service can fail briefly (after boot, under load), so one failure proves nothing. */
    private fun buildAeadWithRetry(): Aead = try {
        buildAead()
    } catch (e: Exception) {
        if (isPermanentKeyLoss(e)) throw e
        Thread.sleep(KEYSTORE_RETRY_DELAY_MS)
        buildAead()
    }

    private fun isMasterKeyMissing(): Boolean = runCatching {
        !KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(MASTER_KEY_ALIAS)
    }.getOrDefault(false)

    private fun buildAead(): Aead {
        AeadConfig.register()
        return AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun resetCorruptedKeyset() {
        runCatching {
            context.getSharedPreferences(PREF_FILE_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            if (ks.containsAlias(MASTER_KEY_ALIAS)) {
                ks.deleteEntry(MASTER_KEY_ALIAS)
            }
        }
    }

    override fun consumeResetNotice(): Boolean = resetDueToCorruption.getAndSet(false)

    override suspend fun setSecret(key: String, plaintext: String) = withContext(Dispatchers.IO) {
        val trimmed = plaintext.trim()
        if (trimmed.isEmpty()) {
            deleteSecret(key)
            return@withContext
        }
        val aead = getOrCreateAead()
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
        try {
            val aead = getOrCreateAead()
            val cipherBytes = Base64.decode(encoded, Base64.NO_WRAP)
            val plainBytes = aead.decrypt(cipherBytes, key.toByteArray(StandardCharsets.UTF_8))
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Could not read a stored secret (${e::class.simpleName})")
            null
        }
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
        // Also drops a keyset the Keystore can no longer open, so a full wipe always repairs the vault.
        synchronized(aeadLock) {
            cachedAead = null
            resetCorruptedKeyset()
        }
    }

    internal companion object {
        /**
         * Whether [error] proves that the stored keyset can never be opened again. Anything else may be
         * temporary, and resetting then would destroy every saved API key.
         */
        fun isPermanentKeyLoss(error: Throwable): Boolean =
            error is IOException || // Tink could not parse the stored keyset.
                generateSequence(error) { it.cause }.take(8).any {
                    it is AEADBadTagException || it is KeyPermanentlyInvalidatedException
                }

        private const val KEYSTORE_RETRY_DELAY_MS = 250L
        private const val TAG = "TinkKeyVault"
        private const val KEYSET_NAME = "agent_mesh_master_keyset"
        private const val PREF_FILE_NAME = "agent_mesh_tink_keyset"
        private const val MASTER_KEY_ALIAS = "agent_mesh_master_key"
        private const val MASTER_KEY_URI = "android-keystore://$MASTER_KEY_ALIAS"
    }
}
