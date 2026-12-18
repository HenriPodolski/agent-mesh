package com.webjected.agentmesh

import com.webjected.agentmesh.data.attachments.AttachmentKind
import com.webjected.agentmesh.data.attachments.AttachmentManager
import com.webjected.agentmesh.data.attachments.ContextBudgetEstimator
import com.webjected.agentmesh.data.attachments.PendingAttachment
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.McpServerPermissionMode
import com.webjected.agentmesh.data.mcp.McpToolAnnotations
import com.webjected.agentmesh.data.mcp.McpToolDefinition
import com.webjected.agentmesh.data.mcp.StreamableHttpMcpTransport
import com.webjected.agentmesh.ui.components.markdown.MarkdownBlock
import com.webjected.agentmesh.ui.components.markdown.MarkdownParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpAndRichBlocksTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun mcpTransport_parsesSseWrappedJsonRpcAndToolsList() {
        val ssePayload = """
            event: message
            data: {"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"list_open_prs","description":"Lists open PRs","inputSchema":{"type":"object","properties":{"repo":{"type":"string"}}},"annotations":{"readOnlyHint":true,"destructiveHint":false}}]}}
        """.trimIndent()

        val extracted = StreamableHttpMcpTransport.extractJsonRpcFromSseBody(ssePayload)
        assertNotNull(extracted)

        val resultObj = StreamableHttpMcpTransport.unwrapJsonRpcResult(json, extracted!!)
        val tools = StreamableHttpMcpTransport.parseToolsList(
            resultObj = resultObj,
            serverId = "github",
            serverName = "GitHub",
            serverUri = "https://mcp.github.local/mcp",
        )
        assertEquals(1, tools.size)
        assertEquals("list_open_prs", tools.first().name)
        assertEquals("github__list_open_prs", tools.first().qualifiedName)
        assertTrue(tools.first().annotations.readOnlyHint)
        assertFalse(tools.first().annotations.destructiveHint)
    }

    @Test
    fun mcpTransport_resolvesRelativeLegacySseEndpoint() {
        assertEquals(
            "http://192.168.1.50:8080/messages?session_id=abc123",
            StreamableHttpMcpTransport.resolveRelativeEndpoint(
                sseUrl = "http://192.168.1.50:8080/sse",
                endpointData = "/messages?session_id=abc123",
            ),
        )
        assertEquals(
            "https://mcp.example.com/rpc",
            StreamableHttpMcpTransport.resolveRelativeEndpoint(
                sseUrl = "https://mcp.example.com/sse",
                endpointData = "https://mcp.example.com/rpc",
            ),
        )
    }

    @Test
    fun mcpTransport_parsesToolCallContentBlocks() {
        val rawResult = json.parseToJsonElement(
            """{"content":[{"type":"text","text":"Line 1"},{"type":"text","text":"Line 2"}],"isError":false}""",
        ).jsonObject
        val parsed = StreamableHttpMcpTransport.parseToolCallResult(rawResult, durationMs = 142L)
        assertFalse(parsed.isError)
        assertEquals(142L, parsed.durationMs)
        assertEquals("Line 1\n\nLine 2", parsed.contentText)
    }

    @Test
    fun mcpToolQualifiedName_sanitizesInvalidCharsAndRespectsLengthLimit() {
        val qualified = McpToolDefinition.buildQualifiedName(
            serverId = "my.remote:server/1",
            toolName = "query.records/v2@prod",
        )
        assertTrue(qualified.matches(Regex("^[a-zA-Z0-9_-]{1,64}$")))
    }

    @Test
    fun mcpManager_enforcesPermissionModesAndDestructiveGuards() {
        val readTool = McpToolDefinition(
            serverId = "app_sandbox_files",
            serverName = "App Sandbox Files",
            serverUri = "mcp://android.builtin/sandbox-files",
            name = "read_file",
            description = "Reads file",
            annotations = McpToolAnnotations(readOnlyHint = true, destructiveHint = false),
        )
        val writeTool = readTool.copy(
            name = "write_file",
            annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = false),
        )
        val deleteTool = readTool.copy(
            name = "delete_file",
            annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = true),
        )

        // AUTO_READ_ONLY: auto-approves read, prompts write & delete
        assertFalse(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, readTool, emptySet()))
        assertTrue(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, writeTool, emptySet()))
        assertTrue(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, deleteTool, emptySet()))

        // Thread allowlist skips non-destructive write, still guards destructive delete
        assertFalse(
            McpManager.requiresApproval(
                McpServerPermissionMode.AUTO_READ_ONLY,
                writeTool,
                setOf("app_sandbox_files"),
            ),
        )
        assertTrue(
            McpManager.requiresApproval(
                McpServerPermissionMode.AUTO_READ_ONLY,
                deleteTool,
                setOf("app_sandbox_files"),
            ),
        )

        // ALWAYS_ASK prompts even read-only
        assertTrue(McpManager.requiresApproval(McpServerPermissionMode.ALWAYS_ASK, readTool, emptySet()))

        // FULL_AUTO approves all
        assertFalse(McpManager.requiresApproval(McpServerPermissionMode.FULL_AUTO, deleteTool, emptySet()))
    }

    @Test
    fun localWebFetch_stripsHtmlAndExtractsTitle() {
        val html = """
            <html><head><title>Agent Mesh Docs</title><style>body{color:red}</style></head>
            <body><h1>Welcome</h1><script>alert(1)</script><p>Hello &amp; welcome.</p></body></html>
        """.trimIndent()
        assertEquals("Agent Mesh Docs", LocalMcpToolProvider.extractHtmlTitle(html))
        val text = LocalMcpToolProvider.stripHtmlToText(html)
        assertTrue(text.contains("Welcome"))
        assertTrue(text.contains("Hello & welcome."))
        assertFalse(text.contains("alert(1)"))
        assertFalse(text.contains("color:red"))
    }

    @Test
    fun markdownParser_parsesHeadingsTablesCodeListsAndBlockquotes() {
        val md = """
            # Release Summary

            Here is a quick status table:

            | Component | Status | Notes |
            | --- | --- | --- |
            | MCP Client | Ready | Streamable HTTP |
            | Tables | Ready | Expandable |

            - First bullet
            - Second bullet

            > Quiet Precision design system

            ```kotlin
            val ok = true
            ```
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertTrue(blocks.any { it is MarkdownBlock.HeadingBlock && it.level == 1 })
        val table = blocks.filterIsInstance<MarkdownBlock.TableData>().firstOrNull()
        assertNotNull(table)
        assertEquals(listOf("Component", "Status", "Notes"), table!!.headers)
        assertEquals(2, table.rows.size)
        assertEquals("MCP Client", table.rows[0][0])

        val code = blocks.filterIsInstance<MarkdownBlock.CodeBlock>().firstOrNull()
        assertNotNull(code)
        assertEquals("kotlin", code!!.language)
        assertEquals("val ok = true", code.code)

        assertTrue(blocks.any { it is MarkdownBlock.BulletListBlock && it.items.size == 2 })
        assertTrue(blocks.any { it is MarkdownBlock.BlockQuoteBlock })
    }

    @Test
    fun contextBudgetEstimator_triggersWarningAt80Percent() {
        // Local LiteRT-LM context window is 4096 tokens -> 80% is ~3277 tokens (~13,108 chars)
        val statusLow = ContextBudgetEstimator.estimate(
            systemPrompt = "You are helpful.",
            historyTexts = listOf("Hello"),
            draftText = "What time is it?",
            pendingAttachments = emptyList(),
            modelId = "local::qwen-2.5-1.5b-litert",
        )
        assertFalse(statusLow.isWarning)

        val statusHigh = ContextBudgetEstimator.estimate(
            systemPrompt = "You are helpful.",
            historyTexts = listOf("a".repeat(12_000)),
            draftText = "b".repeat(2_000),
            pendingAttachments = emptyList(),
            modelId = "local::qwen-2.5-1.5b-litert",
        )
        assertTrue(statusHigh.isWarning)
        assertTrue(statusHigh.usagePercent >= 80)
    }

    @Test
    fun attachmentManager_formatsExtractedDocumentBlocksForPrompt() {
        val att = PendingAttachment(
            id = "1",
            displayName = "spec.pdf",
            mimeType = "application/pdf",
            kind = AttachmentKind.PDF,
            extractedText = "Architecture overview",
            pageCount = 3,
        )
        val formatted = AttachmentManager.formatAttachmentsForPrompt("Summarize this", listOf(att))
        assertTrue(formatted.contains("Summarize this"))
        assertTrue(formatted.contains("<attached_file name=\"spec.pdf\" type=\"PDF · 3p\">"))
        assertTrue(formatted.contains("Architecture overview"))
    }
}
