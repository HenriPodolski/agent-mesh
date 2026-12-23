package com.webjected.agentmesh.data.remote.auth

import android.net.Uri
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

sealed interface OpenRouterAuthResult {
    data class Success(val apiKey: String) : OpenRouterAuthResult
    data class Failure(val message: String) : OpenRouterAuthResult
}

/**
 * Implements OpenRouter's official RFC 7636 OAuth PKCE flow for native mobile apps.
 * One-tap browser sign-in returns a user-scoped `sk-or-v1-...` key without manual copy/pasting.
 */
class OpenRouterOAuthManager(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    @Volatile
    private var pendingCodeVerifier: String? = null

    private val _authCodes = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val authCodes: SharedFlow<String> = _authCodes.asSharedFlow()

    fun createAuthorizationUrl(): String {
        val verifier = generateCodeVerifier()
        pendingCodeVerifier = verifier
        val challenge = deriveS256Challenge(verifier)
        return buildAuthorizationUrl(
            callbackUrl = CALLBACK_URI,
            codeChallenge = challenge,
        )
    }

    fun handleRedirectUri(uri: Uri?): Boolean {
        if (uri == null) return false
        if (!uri.scheme.equals(CALLBACK_SCHEME, ignoreCase = true)) return false
        if (!uri.host.equals(CALLBACK_HOST, ignoreCase = true)) return false
        val code = uri.getQueryParameter("code")?.takeIf { it.isNotBlank() } ?: return false
        _authCodes.tryEmit(code)
        return true
    }

    suspend fun exchangeCodeForApiKey(code: String): OpenRouterAuthResult = withContext(Dispatchers.IO) {
        val verifier = pendingCodeVerifier
            ?: return@withContext OpenRouterAuthResult.Failure(AppText.get(R.string.error_signin_expired))

        val bodyJson = buildJsonObject {
            put("code", code)
            put("code_verifier", verifier)
            put("code_challenge_method", "S256")
        }.toString()

        val request = Request.Builder()
            .url(EXCHANGE_ENDPOINT)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            okHttpClient.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (!response.isSuccessful) {
                    val err = runCatching {
                        json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                    }.getOrNull() ?: AppText.get(R.string.error_signin_failed)
                    return@withContext OpenRouterAuthResult.Failure(err)
                }

                val key = runCatching {
                    json.parseToJsonElement(raw).jsonObject["key"]?.jsonPrimitive?.contentOrNull
                }.getOrNull()

                if (key.isNullOrBlank()) {
                    OpenRouterAuthResult.Failure(AppText.get(R.string.error_signin_failed))
                } else {
                    pendingCodeVerifier = null
                    OpenRouterAuthResult.Success(key)
                }
            }
        } catch (e: Exception) {
            OpenRouterAuthResult.Failure(AppText.forError(e, R.string.error_signin_failed))
        }
    }

    companion object {
        const val CALLBACK_SCHEME = "agentmesh"
        const val CALLBACK_HOST = "oauth"
        const val CALLBACK_URI = "$CALLBACK_SCHEME://$CALLBACK_HOST/openrouter"
        private const val AUTH_BASE_URL = "https://openrouter.ai/auth"
        private const val EXCHANGE_ENDPOINT = "https://openrouter.ai/api/v1/auth/keys"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun generateCodeVerifier(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return base64UrlNoPadding(bytes)
        }

        fun deriveS256Challenge(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.toByteArray(Charsets.US_ASCII))
            return base64UrlNoPadding(digest)
        }

        fun buildAuthorizationUrl(callbackUrl: String, codeChallenge: String): String {
            val encodedCallback = java.net.URLEncoder.encode(callbackUrl, "UTF-8")
            val encodedChallenge = java.net.URLEncoder.encode(codeChallenge, "UTF-8")
            return "$AUTH_BASE_URL?callback_url=$encodedCallback&code_challenge=$encodedChallenge&code_challenge_method=S256"
        }

        private fun base64UrlNoPadding(bytes: ByteArray): String =
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
