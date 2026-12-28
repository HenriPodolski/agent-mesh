package com.webjected.agentmesh

import com.webjected.agentmesh.data.chat.ChatSessionManager
import com.webjected.agentmesh.data.local.db.DatabaseSeeder
import com.webjected.agentmesh.data.local.security.KeyVaultKeys
import com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
import com.webjected.agentmesh.data.remote.auth.OpenRouterOAuthManager
import com.webjected.agentmesh.ui.model.AppUiState
import com.webjected.agentmesh.ui.model.ErrorAction
import com.webjected.agentmesh.data.model.ErrorActionType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppViewModelTest {

    @Test
    fun httpsEnforcement_allowsLoopbackAndPrivateLanOnly() {
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("localhost"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("127.0.0.1"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("10.0.2.2"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("192.168.1.42"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("10.0.0.12"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("172.16.5.9"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("ollama.local"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("litellm"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("proxy.lan"))
        assertTrue(HttpsEnforcementInterceptor.isAllowedCleartextHost("mybox.tail1234.ts.net"))

        assertFalse(HttpsEnforcementInterceptor.isAllowedCleartextHost("api.openai.com"))
        assertFalse(HttpsEnforcementInterceptor.isAllowedCleartextHost("api.anthropic.com"))
        assertFalse(HttpsEnforcementInterceptor.isAllowedCleartextHost("8.8.8.8"))
        assertFalse(HttpsEnforcementInterceptor.isAllowedCleartextHost("172.32.0.1"))
        assertFalse(HttpsEnforcementInterceptor.isAllowedCleartextHost("192.169.1.1"))
    }

    @Test
    fun modelKey_roundTripsProviderAndModelId() {
        val key = ChatSessionManager.buildModelKey("openrouter", "deepseek/deepseek-r1")
        val parsed = ChatSessionManager.parseModelKey(key)
        assertEquals("openrouter", parsed.providerId)
        assertEquals("deepseek/deepseek-r1", parsed.rawModelId)
    }

    @Test
    fun keyMasking_hidesSecretMiddle() {
        val masked = KeyVaultKeys.maskSecret("sk-ant-api03-secretvalue123456789x2A")
        assertTrue(masked.startsWith("sk-ant"))
        assertTrue(masked.endsWith("9x2A"))
        assertFalse(masked.contains("secretvalue"))
    }

    @Test
    fun defaultUiState_disablesDynamicColorToPreserveGlacierPalette() {
        val state = AppUiState()
        assertFalse(state.dynamicColor)
        assertEquals(1.0f, state.proseFontScale)
    }

    @Test
    fun databaseSeeder_seedsProvidersIncludingOpenRouterAndGemini() {
        val json = Json { encodeDefaults = true }
        val providers = DatabaseSeeder.defaultProviders(json)
        val mcps = DatabaseSeeder.defaultMcpServers()
        val locals = DatabaseSeeder.defaultLocalModels()

        assertEquals(5, providers.size)
        assertEquals("openrouter", providers.first().id)
        assertTrue(providers.any { it.providerType == "ANTHROPIC" })
        assertTrue(providers.any { it.id == "gemini" && it.baseUrl.contains("generativelanguage.googleapis.com") })
        assertTrue(providers.any { it.supportsCustomBaseUrl })
        assertEquals(6, mcps.size)
        assertTrue(mcps.any { it.id == "device_browser" && it.url == "mcp://device.browser" })
        assertTrue(mcps.any { it.id == "planned_tasks" && it.url == "mcp://android.builtin/planned-tasks" })
        assertTrue(locals.any { !it.requiresAuth })
        assertTrue(locals.any { it.requiresAuth && it.authSourceLabel == "Hugging Face" })
    }

    @Test
    fun openRouterOAuth_buildsValidPkceS256Url() {
        val verifier = OpenRouterOAuthManager.generateCodeVerifier()
        assertTrue(verifier.length >= 43)
        assertFalse(verifier.contains("="))

        val challenge = OpenRouterOAuthManager.deriveS256Challenge(verifier)
        assertTrue(challenge.isNotBlank())
        assertFalse(challenge.contains("="))

        val url = OpenRouterOAuthManager.buildAuthorizationUrl(
            callbackUrl = OpenRouterOAuthManager.CALLBACK_URI,
            codeChallenge = challenge,
        )
        assertTrue(url.startsWith("https://openrouter.ai/auth?"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("agentmesh%3A%2F%2Foauth%2Fopenrouter"))
    }

    @Test
    fun errorAction_restoresFromStoredValues() {
        val action = ErrorAction.fromStored(ErrorActionType.OPEN_BYOK_PROVIDERS.name, "openrouter")
        assertNotNull(action)
        assertEquals(ErrorActionType.OPEN_BYOK_PROVIDERS, action?.type)
        assertEquals(R.string.error_action_connect_provider, action?.labelRes)
        assertEquals("openrouter", action?.targetId)
    }

    @Test
    fun resolveActiveModel_prefersConnectedAnthropicOverUnconfiguredOpenRouter() {
        val models = listOf(
            com.webjected.agentmesh.ui.model.ModelOptionUi(
                id = "openrouter::anthropic/claude-sonnet-4",
                name = "anthropic/claude-sonnet-4",
                runtime = com.webjected.agentmesh.ui.model.ModelRuntime.BYOK,
                provider = "OpenRouter",
                speedOrLatency = "Not connected",
                isConfigured = false,
            ),
            com.webjected.agentmesh.ui.model.ModelOptionUi(
                id = "anthropic::claude-sonnet-4-5-20250929",
                name = "claude-sonnet-4-5-20250929",
                runtime = com.webjected.agentmesh.ui.model.ModelRuntime.BYOK,
                provider = "Anthropic",
                speedOrLatency = "180ms",
                isConfigured = true,
            ),
        )

        // Even when the previously saved default model ID is stale/missing, never fall back to unconfigured OpenRouter
        val resolved = com.webjected.agentmesh.ui.AppViewModel.resolveActiveModelId(
            requestedId = "anthropic::claude-sonnet-4-20250514",
            models = models,
            effectiveOffline = false,
        )
        assertEquals("anthropic::claude-sonnet-4-5-20250929", resolved)
    }

    @Test
    fun openAiBaseUrlSanitization_stripsEndpointSuffixes() {
        assertEquals(
            "https://litellm.example.com/v1",
            com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
                .sanitizeOpenAiBaseUrl("https://litellm.example.com/v1/chat/completions/"),
        )
        assertEquals(
            "http://litellm:4000",
            com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
                .sanitizeOpenAiBaseUrl("http://litellm:4000/models"),
        )
    }

    @Test
    fun endpointAutoDetector_normalizesUrlsWithSmartScheme() {
        assertEquals(
            "http://192.168.1.42:4000",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .normalizeInputUrl("192.168.1.42:4000/"),
        )
        assertEquals(
            "http://litellm:4000",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .normalizeInputUrl("litellm:4000"),
        )
        assertEquals(
            "https://proxy.example.com/v1",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .normalizeInputUrl("proxy.example.com/v1/"),
        )
        assertEquals(
            "",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .normalizeInputUrl("   "),
        )
    }

    @Test
    fun endpointAutoDetector_identifiesKnownHostsAndCustomLabels() {
        val anthropic = com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
            .detectKnownHost("https://api.anthropic.com/v1")
        assertEquals(
            com.webjected.agentmesh.data.remote.llm.LlmProviderType.ANTHROPIC to "Anthropic",
            anthropic,
        )

        val openRouter = com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
            .detectKnownHost("https://openrouter.ai/api/v1")
        assertEquals(
            com.webjected.agentmesh.data.remote.llm.LlmProviderType.OPENAI_COMPATIBLE to "OpenRouter",
            openRouter,
        )

        val gemini = com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
            .detectKnownHost("https://generativelanguage.googleapis.com/v1beta/openai")
        assertEquals(
            com.webjected.agentmesh.data.remote.llm.LlmProviderType.OPENAI_COMPATIBLE to "Google Gemini",
            gemini,
        )

        val openAi = com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
            .detectKnownHost("https://api.openai.com/v1")
        assertEquals(
            com.webjected.agentmesh.data.remote.llm.LlmProviderType.OPENAI_COMPATIBLE to "OpenAI",
            openAi,
        )

        assertNull(
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .detectKnownHost("https://litellm.myhome.dev/v1"),
        )

        assertEquals(
            "LiteLLM",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .inferCustomLabel(
                    "http://litellm:4000/v1",
                    com.webjected.agentmesh.data.remote.llm.LlmProviderType.OPENAI_COMPATIBLE,
                ),
        )
        assertEquals(
            "Ollama",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .inferCustomLabel(
                    "http://192.168.1.50:11434/v1",
                    com.webjected.agentmesh.data.remote.llm.LlmProviderType.OPENAI_COMPATIBLE,
                ),
        )
        assertEquals(
            "vLLM",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .inferCustomLabel(
                    "https://vllm.internal.company.com/v1",
                    com.webjected.agentmesh.data.remote.llm.LlmProviderType.OPENAI_COMPATIBLE,
                ),
        )
        assertEquals(
            "Anthropic-Compatible",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .inferCustomLabel(
                    "https://gateway.example.com",
                    com.webjected.agentmesh.data.remote.llm.LlmProviderType.ANTHROPIC,
                ),
        )
        assertEquals(
            "LiteLLM (litellm.example.com)",
            com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
                .suggestDisplayName("https://litellm.example.com/v1", "LiteLLM"),
        )
    }
}
