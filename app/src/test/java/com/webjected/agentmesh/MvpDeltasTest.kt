package com.webjected.agentmesh

import com.webjected.agentmesh.data.attachments.ContextBudgetEstimator
import com.webjected.agentmesh.data.export.AutoBackupRetention
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.network.LlmHttpClientFactory
import com.webjected.agentmesh.data.remote.llm.LlmMessage
import com.webjected.agentmesh.data.remote.llm.ProviderNetworkOptions
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MvpDeltasTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Test
    fun contextCapTrimsOldestMessagesWhileKeepingLatest() {
        val messages = listOf(
            LlmMessage("user", "A".repeat(2000)),
            LlmMessage("assistant", "B".repeat(2000)),
            LlmMessage("user", "C".repeat(2000)),
            LlmMessage("assistant", "D".repeat(2000)),
            LlmMessage("user", "Latest question"),
        )
        // Token cap = 1200 tokens (~4800 chars minus system prompt) -> oldest turns trimmed, latest preserved
        val trimmed = ContextBudgetEstimator.trimHistoryToTokenCap(
            messages = messages,
            systemPrompt = "You are helpful.",
            tokenCap = 1200,
        )
        assertTrue("Expected history to be trimmed", trimmed.size < messages.size)
        assertEquals("Latest question", trimmed.last().content)

        // Token cap = 0 (Auto) leaves history untouched
        val untrimmed = ContextBudgetEstimator.trimHistoryToTokenCap(
            messages = messages,
            systemPrompt = "You are helpful.",
            tokenCap = 0,
        )
        assertEquals(messages.size, untrimmed.size)

        // Configured token cap overrides model context window in ContextBudgetStatus
        val status = ContextBudgetEstimator.estimate(
            systemPrompt = "Sys",
            historyTexts = listOf("X".repeat(16_000)),
            draftText = "",
            pendingAttachments = emptyList(),
            toolSchemaChars = 0,
            modelId = "anthropic::claude-sonnet-4-20250514",
            configuredTokenCap = 4096,
        )
        assertEquals(4096, status.maxContextTokens)
        assertTrue(status.isWarning)
    }

    @Test
    fun llmHttpClientFactoryRespectsHttp11AndRestrictsSelfSignedTlsToLan() {
        val base = OkHttpClient()

        // Default options return base client untouched
        val defaultResolved = LlmHttpClientFactory.resolveClient(
            baseClient = base,
            baseUrl = "https://api.openai.com/v1",
            options = ProviderNetworkOptions(),
        )
        assertSame(base, defaultResolved)

        // Force HTTP/1.1 pins protocols to [HTTP_1_1]
        val http11Client = LlmHttpClientFactory.resolveClient(
            baseClient = base,
            baseUrl = "https://api.openai.com/v1",
            options = ProviderNetworkOptions(forceHttp11 = true),
        )
        assertEquals(listOf(Protocol.HTTP_1_1), http11Client.protocols)

        // Self-signed TLS is ignored for public hosts (returns base client)
        val publicSelfSigned = LlmHttpClientFactory.resolveClient(
            baseClient = base,
            baseUrl = "https://api.anthropic.com",
            options = ProviderNetworkOptions(allowSelfSignedTls = true),
        )
        assertSame(base, publicSelfSigned)

        // Self-signed TLS is applied for private LAN hosts
        val lanSelfSigned = LlmHttpClientFactory.resolveClient(
            baseClient = base,
            baseUrl = "https://192.168.1.42:8443/v1",
            options = ProviderNetworkOptions(allowSelfSignedTls = true),
        )
        assertFalse(lanSelfSigned === base)
    }

    @Test
    fun mcpManagerAppendsServerInstructionsCleanly() {
        val base = "You are Agent Mesh."
        assertEquals(base, McpManager.appendServerInstructions(base, emptyMap()))

        val combined = McpManager.appendServerInstructions(
            baseSystemPrompt = base,
            instructionsByServer = linkedMapOf(
                "GitHub MCP" to "Always inspect open PRs before creating new issues.",
                "Empty Server" to "   ",
            ),
        )
        assertTrue(combined.contains("You are Agent Mesh."))
        assertTrue(combined.contains("MCP Server Instructions:"))
        assertTrue(combined.contains("- [GitHub MCP]: Always inspect open PRs before creating new issues."))
        assertFalse(combined.contains("Empty Server"))
    }

    @Test
    fun tolerantJsonQuarantinesMalformedPayloadsWithoutCrashing() {
        val tolerant = TolerantJson(tempFolder.newFolder("quarantine"), json)
        assertEquals(0, tolerant.quarantinedCount())

        // Valid JSON decodes cleanly with 0 quarantine entries
        val valid = tolerant.decodeOrQuarantine<List<String>>(
            raw = """["claude-sonnet-4","gpt-4o"]""",
            sourceTag = "test.valid",
            fallback = emptyList(),
        )
        assertEquals(listOf("claude-sonnet-4", "gpt-4o"), valid)
        assertEquals(0, tolerant.quarantinedCount())

        // Corrupt JSON returns fallback and records quarantine entry
        val fallback = tolerant.decodeOrQuarantine<List<String>>(
            raw = """[{"broken": true""",
            sourceTag = "messages.toolCallsJson",
            fallback = listOf("safe-default"),
        )
        assertEquals(listOf("safe-default"), fallback)
        assertEquals(1, tolerant.quarantinedCount())
        assertEquals(1, tolerant.quarantinedCountFlow.value)

        tolerant.clearQuarantine()
        assertEquals(0, tolerant.quarantinedCount())
    }

    @Test
    fun autoBackupRetentionPrunesOnlyOldestManagedSnapshots() {
        val files = listOf(
            "agentmesh_backup_20261215_080000.zip",
            "agentmesh_backup_20261218_080000.zip",
            "agentmesh_backup_20261216_080000.zip",
            "agentmesh_backup_20261217_080000.zip",
            "unrelated_notes.zip",
            "readme.txt",
        )
        val toPrune = AutoBackupRetention.filesToPrune(files, maxSnapshots = 2)
        assertEquals(
            listOf(
                "agentmesh_backup_20261216_080000.zip",
                "agentmesh_backup_20261215_080000.zip",
            ),
            toPrune,
        )
        assertFalse(toPrune.contains("unrelated_notes.zip"))
        assertFalse(toPrune.contains("readme.txt"))
    }
}
