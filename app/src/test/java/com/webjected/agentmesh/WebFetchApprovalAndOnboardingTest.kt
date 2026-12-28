package com.webjected.agentmesh

import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.McpServerPermissionMode
import com.webjected.agentmesh.ui.model.AppUiState
import com.webjected.agentmesh.ui.model.ChatMessageUi
import com.webjected.agentmesh.ui.model.MessageRole
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.model.ModelRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebFetchApprovalAndOnboardingTest {

    @Test
    fun webFetchTools_askOnceOrStayAllowedForTheChatOrTask() {
        val webFetch = setOf(LocalMcpToolProvider.SERVER_WEB_FETCH)
        val tools = LocalMcpToolProvider.webFetchToolDefinitions()
        assertEquals(listOf("fetch_url", "fetch_json"), tools.map { it.name })

        tools.forEach { tool ->
            fun asks(mode: McpServerPermissionMode, allowed: Set<String>, headless: Boolean = false) =
                McpManager.requiresApproval(mode, tool, allowed, headlessMode = headless)

            assertFalse("${tool.name} must not be marked read-only", tool.annotations.readOnlyHint)
            assertTrue(asks(McpServerPermissionMode.AUTO_READ_ONLY, emptySet()))
            assertFalse(asks(McpServerPermissionMode.AUTO_READ_ONLY, webFetch))
            assertFalse(asks(McpServerPermissionMode.FULL_AUTO, emptySet()))
            // Background tasks: selecting the tool in the task is the approval.
            assertFalse(asks(McpServerPermissionMode.AUTO_READ_ONLY, webFetch, headless = true))
            assertTrue(asks(McpServerPermissionMode.ALWAYS_ASK, emptySet(), headless = true))
        }
    }

    @Test
    fun generatingModelLabel_isTheModelThatWroteTheReply() {
        fun label(telemetry: String) =
            ChatMessageUi(id = "m", role = MessageRole.ASSISTANT, text = "", telemetry = telemetry).generatingModelLabel
        assertEquals("Model A", label("Stopped · 12.0 tok/s · Cloud · Model A"))
        assertEquals("", label("Setup required"))
        assertEquals("", label(""))
    }

    @Test
    fun licenseCatalog_listsGpl3OrLaterAndMarksPlayBillingProprietary() {
        assertEquals("GPL-3.0-or-later", com.webjected.agentmesh.data.about.OpenSourceLicenseCatalog.APP_LICENSE_SPDX)
        val notice = com.webjected.agentmesh.data.about.OpenSourceLicenseCatalog.APP_LICENSE_NOTICE_TEXT
        assertTrue(notice.contains("GPL-3.0-or-later"))
        assertTrue(notice.contains("Irrevocability"))
        assertTrue(notice.contains("expressly excluded"))
        assertTrue(notice.contains("Section 7"))

        val billing = com.webjected.agentmesh.data.about.OpenSourceLicenseCatalog.entries
            .first { it.id == "play_billing" }
        assertFalse("Play Billing must not be listed as Apache-2.0", billing.licenseName.contains("Apache", ignoreCase = true))
        assertTrue("Play Billing must be marked proprietary", billing.licenseName.contains("Proprietary", ignoreCase = true))
        assertEquals("https://developer.android.com/studio/terms.html", billing.url)
    }

    @Test
    fun hasAvailableModel_isFalseWhenOnlyUninstalledLocalModelsExist() {
        val uninstalledLocal = ModelOptionUi(
            id = "local::qwen-2.5-1.5b-litert",
            name = "Qwen 2.5 1.5B Instruct",
            shortName = "Qwen 2.5 1.5B",
            runtime = ModelRuntime.LOCAL,
            provider = "LiteRT Community",
            speedOrLatency = "On-device",
            installed = false,
            isConfigured = false,
            requiresAuth = false,
            ramCompatibility = RamCompatibility.RECOMMENDED,
        )
        val emptyState = AppUiState(models = emptyList())
        val catalogOnlyState = AppUiState(models = listOf(uninstalledLocal))

        assertFalse(emptyState.hasAvailableModel)
        assertFalse(catalogOnlyState.hasAvailableModel)
        assertNull(emptyState.onboardingLocalModel)
        assertEquals(uninstalledLocal.id, catalogOnlyState.onboardingLocalModel?.id)
    }

    @Test
    fun hasAvailableModel_isTrueOnceLocalInstalledOrCloudConfigured() {
        val installedLocal = ModelOptionUi(
            id = "local::qwen-2.5-1.5b-litert",
            name = "Qwen 2.5 1.5B Instruct",
            shortName = "Qwen 2.5 1.5B",
            runtime = ModelRuntime.LOCAL,
            provider = "LiteRT Community",
            speedOrLatency = "On-device",
            installed = true,
            isConfigured = true,
        )
        val cloudModel = ModelOptionUi(
            id = "openrouter::anthropic/claude-sonnet-4",
            name = "anthropic/claude-sonnet-4",
            shortName = "claude-sonnet-4",
            runtime = ModelRuntime.BYOK,
            provider = "OpenRouter",
            speedOrLatency = "120 ms",
            installed = true,
            isConfigured = true,
        )

        assertTrue(AppUiState(models = listOf(installedLocal)).hasAvailableModel)
        assertTrue(AppUiState(models = listOf(cloudModel)).hasAvailableModel)
    }

    @Test
    fun onboardingLocalModel_prefersUngatedAlwaysDownloadableModel() {
        val gated = ModelOptionUi(
            id = "local::gemma-3-1b-litert",
            name = "Gemma 3 1B IT",
            shortName = "Gemma 3 1B",
            runtime = ModelRuntime.LOCAL,
            provider = "Hugging Face",
            speedOrLatency = "On-device",
            installed = false,
            isConfigured = false,
            requiresAuth = true,
        )
        val ungated = ModelOptionUi(
            id = "local::qwen-2.5-1.5b-litert",
            name = "Qwen 2.5 1.5B Instruct",
            shortName = "Qwen 2.5 1.5B",
            runtime = ModelRuntime.LOCAL,
            provider = "LiteRT Community",
            speedOrLatency = "On-device",
            installed = false,
            isConfigured = false,
            requiresAuth = false,
        )

        val state = AppUiState(models = listOf(gated, ungated))
        assertEquals(ungated.id, state.onboardingLocalModel?.id)
    }
}
