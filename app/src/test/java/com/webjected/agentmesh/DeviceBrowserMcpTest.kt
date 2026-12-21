package com.webjected.agentmesh

import com.webjected.agentmesh.data.browser.BrowserGuardrails
import com.webjected.agentmesh.data.browser.UrlValidationResult
import com.webjected.agentmesh.data.local.db.DatabaseSeeder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceBrowserMcpTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun validateOpenUrlEnforcesHttpsAndBlocksUnsafeSchemes() {
        val valid = BrowserGuardrails.validateOpenUrl("https://docs.kotlinlang.org/api/")
        assertTrue(valid is UrlValidationResult.Valid)
        val ok = valid as UrlValidationResult.Valid
        assertEquals("https://docs.kotlinlang.org", ok.origin)
        assertEquals("docs.kotlinlang.org", ok.domain)

        val bare = BrowserGuardrails.validateOpenUrl("example.com/news")
        assertTrue(bare is UrlValidationResult.Valid)
        assertEquals("https://example.com", (bare as UrlValidationResult.Valid).origin)

        val blockedSchemes = listOf(
            "http://example.com",
            "intent://scan/#Intent;scheme=zxing;end",
            "tel:+15551234567",
            "mailto:agentmesh@webjected.com",
            "file:///etc/passwd",
            "content://com.android.contacts/data",
            "javascript:alert(1)",
            "data:text/html,<h1>x</h1>",
            "",
        )
        blockedSchemes.forEach { bad ->
            assertTrue(
                "Expected '$bad' to be rejected",
                BrowserGuardrails.validateOpenUrl(bad) is UrlValidationResult.Invalid,
            )
        }
    }

    @Test
    fun shouldOverrideUrlLoadingGuardBlocksExternalAndCleartextSchemes() {
        assertTrue(BrowserGuardrails.isAllowedWebViewNavigation("https://agentmesh.webjected.com/privacy"))
        assertFalse(BrowserGuardrails.isAllowedWebViewNavigation("http://agentmesh.webjected.com/"))
        assertFalse(BrowserGuardrails.isAllowedWebViewNavigation("intent://open"))
        assertFalse(BrowserGuardrails.isAllowedWebViewNavigation("tel:12345"))
        assertFalse(BrowserGuardrails.isAllowedWebViewNavigation("mailto:test@example.com"))
        assertFalse(BrowserGuardrails.isAllowedWebViewNavigation("file:///data/local/tmp"))
        assertFalse(BrowserGuardrails.isAllowedWebViewNavigation(null))
    }

    @Test
    fun sensitiveInputFieldDetectorBlocksPasswordsOtpAndPaymentFields() {
        assertTrue(
            BrowserGuardrails.isSensitiveInputField(
                inputType = "password",
                autocomplete = "",
                name = "q",
                id = "q",
                placeholder = "",
                ariaLabel = "",
            ),
        )
        assertTrue(
            BrowserGuardrails.isSensitiveInputField(
                inputType = "text",
                autocomplete = "cc-number",
                name = "field1",
                id = "field1",
                placeholder = "",
                ariaLabel = "",
            ),
        )
        assertTrue(
            BrowserGuardrails.isSensitiveInputField(
                inputType = "text",
                autocomplete = "one-time-code",
                name = "code",
                id = "code",
                placeholder = "",
                ariaLabel = "",
            ),
        )
        assertTrue(
            BrowserGuardrails.isSensitiveInputField(
                inputType = "text",
                autocomplete = "",
                name = "card_cvv",
                id = "",
                placeholder = "CVV",
                ariaLabel = "",
            ),
        )
        assertFalse(
            BrowserGuardrails.isSensitiveInputField(
                inputType = "search",
                autocomplete = "off",
                name = "q",
                id = "search-box",
                placeholder = "Search documentation",
                ariaLabel = "Search",
            ),
        )
    }

    @Test
    fun authAndCaptchaWallDetectionTriggersHardStop() {
        assertNotNull(
            BrowserGuardrails.detectAuthOrCaptchaGate(
                url = "https://example.com",
                title = "Example",
                visibleTextSample = "Welcome",
                hasPasswordInput = false,
                hasCaptchaWidget = true,
            ),
        )
        assertNotNull(
            BrowserGuardrails.detectAuthOrCaptchaGate(
                url = "https://example.com",
                title = "Just a moment...",
                visibleTextSample = "Verify you are human by completing the action below.",
                hasPasswordInput = false,
                hasCaptchaWidget = false,
            ),
        )
        assertNotNull(
            BrowserGuardrails.detectAuthOrCaptchaGate(
                url = "https://example.com/account",
                title = "Account",
                visibleTextSample = "Enter credentials",
                hasPasswordInput = true,
                hasCaptchaWidget = false,
            ),
        )
        assertNotNull(
            BrowserGuardrails.detectAuthOrCaptchaGate(
                url = "https://example.com/oauth/login",
                title = "Sign in to Example",
                visibleTextSample = "Continue with email",
                hasPasswordInput = false,
                hasCaptchaWidget = false,
            ),
        )
        assertNull(
            BrowserGuardrails.detectAuthOrCaptchaGate(
                url = "https://developer.android.com/compose",
                title = "Jetpack Compose — Android Developers",
                visibleTextSample = "Build better apps faster with Jetpack Compose.",
                hasPasswordInput = false,
                hasCaptchaWidget = false,
            ),
        )
    }

    @Test
    fun structuredGuardrailPayloadsMatchSpecContract() {
        val blocked = json.parseToJsonElement(
            BrowserGuardrails.buildUserActionRequiredJson("https://bank.example/login", "Password field detected"),
        ).jsonObject
        assertEquals("blocked", blocked["status"]?.jsonPrimitive?.content)
        assertEquals("user_action_required", blocked["reason"]?.jsonPrimitive?.content)
        assertEquals("https://bank.example/login", blocked["url"]?.jsonPrimitive?.content)

        val fg = json.parseToJsonElement(
            BrowserGuardrails.buildRequiresForegroundJson("browser_open"),
        ).jsonObject
        assertEquals("error", fg["status"]?.jsonPrimitive?.content)
        assertEquals("requires_foreground", fg["reason"]?.jsonPrimitive?.content)

        val stepCap = json.parseToJsonElement(
            BrowserGuardrails.buildStepLimitJson(10, "https://example.com"),
        ).jsonObject
        assertEquals("blocked", stepCap["status"]?.jsonPrimitive?.content)
        assertEquals("step_limit_reached", stepCap["reason"]?.jsonPrimitive?.content)
        assertEquals(10, stepCap["maxSteps"]?.jsonPrimitive?.int)
    }

    @Test
    fun defaultMcpServersSeedIncludesDeviceBrowser() {
        val browserServer = DatabaseSeeder.defaultMcpServers().firstOrNull { it.id == "device_browser" }
        assertNotNull("Expected device_browser in defaultMcpServers", browserServer)
        assertEquals("mcp://device.browser", browserServer?.url)
        assertEquals(5, browserServer?.toolCount)
        assertTrue(browserServer?.isBuiltIn == true)
        assertFalse(browserServer?.serverInstructions.isNullOrBlank())
    }

    @Test
    fun autoCloseAfterTurnClosesAgentSessionButPreservesUserTakeoverAndCurrentGate() {
        val inactive = com.webjected.agentmesh.data.browser.BrowserSessionState(isActive = false)
        assertFalse(
            com.webjected.agentmesh.data.browser.DeviceBrowserController.shouldAutoCloseAfterTurn(
                state = inactive,
                needsUserActionThisTurn = false,
            ),
        )

        val finishedAgent = com.webjected.agentmesh.data.browser.BrowserSessionState(
            isActive = true,
            currentDomain = "github.com",
            controlMode = com.webjected.agentmesh.data.browser.BrowserControlMode.AGENT,
        )
        assertTrue(
            com.webjected.agentmesh.data.browser.DeviceBrowserController.shouldAutoCloseAfterTurn(
                state = finishedAgent,
                needsUserActionThisTurn = false,
            ),
        )

        val userTakeover = finishedAgent.copy(
            controlMode = com.webjected.agentmesh.data.browser.BrowserControlMode.USER_TAKEOVER,
        )
        assertFalse(
            com.webjected.agentmesh.data.browser.DeviceBrowserController.shouldAutoCloseAfterTurn(
                state = userTakeover,
                needsUserActionThisTurn = false,
            ),
        )

        val currentTurnGate = finishedAgent.copy(
            controlMode = com.webjected.agentmesh.data.browser.BrowserControlMode.NEEDS_USER_ACTION,
        )
        assertFalse(
            com.webjected.agentmesh.data.browser.DeviceBrowserController.shouldAutoCloseAfterTurn(
                state = currentTurnGate,
                needsUserActionThisTurn = true,
            ),
        )
        assertTrue(
            com.webjected.agentmesh.data.browser.DeviceBrowserController.shouldAutoCloseAfterTurn(
                state = currentTurnGate,
                needsUserActionThisTurn = false,
            ),
        )
    }
}
