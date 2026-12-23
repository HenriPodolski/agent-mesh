package com.webjected.agentmesh

import com.webjected.agentmesh.data.local.db.ConversationEntity
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.McpServerPermissionMode
import com.webjected.agentmesh.data.workspace.AgentsMdReadResult
import com.webjected.agentmesh.data.workspace.AttachedFolderConfig
import com.webjected.agentmesh.data.workspace.AttachedFolderMcpHandler
import com.webjected.agentmesh.data.workspace.FolderAccessMode
import com.webjected.agentmesh.data.workspace.FolderSearchReplaceOutcome
import com.webjected.agentmesh.data.workspace.WorkspacePathPolicy
import com.webjected.agentmesh.data.workspace.toAttachedFolderConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachedFolderWorkspaceTest {

    // --- Path Normalization & Traversal Defense ---

    @Test
    fun normalizeRelativePath_acceptsValidRelativePaths() {
        assertEquals(listOf("README.md"), WorkspacePathPolicy.normalizeRelativePath("README.md").getOrThrow())
        assertEquals(listOf("src", "main", "App.kt"), WorkspacePathPolicy.normalizeRelativePath("/src/main/App.kt/").getOrThrow())
        assertEquals(listOf("docs", "guide.md"), WorkspacePathPolicy.normalizeRelativePath("docs\\guide.md").getOrThrow())
        assertEquals(emptyList<String>(), WorkspacePathPolicy.normalizeRelativePath("", allowRoot = true).getOrThrow())
        assertEquals(emptyList<String>(), WorkspacePathPolicy.normalizeRelativePath("/", allowRoot = true).getOrThrow())
    }

    @Test
    fun normalizeRelativePath_blocksTraversalAndInvalidPaths() {
        assertTrue(WorkspacePathPolicy.normalizeRelativePath("../secret.txt").isFailure)
        assertTrue(WorkspacePathPolicy.normalizeRelativePath("a/b/../../etc/passwd").isFailure)
        assertTrue(WorkspacePathPolicy.normalizeRelativePath("./file.txt").isFailure)
        assertTrue(WorkspacePathPolicy.normalizeRelativePath("~/notes.md").isFailure)
        assertTrue(WorkspacePathPolicy.normalizeRelativePath("C:\\Windows\\System32").isFailure)
        assertTrue(WorkspacePathPolicy.normalizeRelativePath("bad\u0000name.txt").isFailure)
        assertTrue(WorkspacePathPolicy.normalizeRelativePath("bad\nname.txt").isFailure)
        assertTrue(WorkspacePathPolicy.normalizeRelativePath("", allowRoot = false).isFailure)

        val tooDeep = (1..30).joinToString("/") { "d$it" }
        assertTrue(WorkspacePathPolicy.normalizeRelativePath(tooDeep).isFailure)

        val tooLongSegment = "a".repeat(256)
        assertTrue(WorkspacePathPolicy.normalizeRelativePath(tooLongSegment).isFailure)
    }

    @Test
    fun ignoredDirsBinaryAndPdfClassification() {
        assertTrue(WorkspacePathPolicy.isIgnoredDirectoryName(".git"))
        assertTrue(WorkspacePathPolicy.isIgnoredDirectoryName("node_modules"))
        assertTrue(WorkspacePathPolicy.isIgnoredDirectoryName("build"))
        assertFalse(WorkspacePathPolicy.isIgnoredDirectoryName("src"))

        assertTrue(WorkspacePathPolicy.isLikelyBinaryExtension("image.png"))
        assertTrue(WorkspacePathPolicy.isLikelyBinaryExtension("model.litertlm"))
        assertFalse(WorkspacePathPolicy.isLikelyBinaryExtension("MainActivity.kt"))
        assertFalse(WorkspacePathPolicy.isLikelyBinaryExtension("AGENTS.md"))
        assertFalse(WorkspacePathPolicy.isLikelyBinaryExtension("Makefile"))

        assertTrue(WorkspacePathPolicy.isPdfFileName("report.PDF"))
        assertTrue(WorkspacePathPolicy.isPdfFileName("doc", "application/pdf"))
        assertFalse(WorkspacePathPolicy.isPdfFileName("notes.md", "text/markdown"))

        assertTrue(WorkspacePathPolicy.containsBinaryNullBytes(byteArrayOf(0x41, 0x00, 0x42)))
        assertFalse(WorkspacePathPolicy.containsBinaryNullBytes("Hello UTF-8".toByteArray()))
    }

    // --- Surgical Search & Replace ---

    @Test
    fun applySearchReplace_replacesUniqueMatchSafely() {
        val original = "line 1\nval count = 1\nline 3"
        val outcome = WorkspacePathPolicy.applySearchReplace(
            original = original,
            oldText = "val count = 1",
            newText = "val count = 42",
            replaceAll = false,
        )
        assertTrue(outcome is FolderSearchReplaceOutcome.Success)
        val success = outcome as FolderSearchReplaceOutcome.Success
        assertEquals(1, success.replacementsCount)
        assertEquals("line 1\nval count = 42\nline 3", success.updatedContent)
    }

    @Test
    fun applySearchReplace_rejectsAmbiguousMatchUnlessReplaceAll() {
        val original = "foo\nbar\nfoo"
        val ambiguous = WorkspacePathPolicy.applySearchReplace(original, "foo", "baz", replaceAll = false)
        assertTrue(ambiguous is FolderSearchReplaceOutcome.Failure)
        assertTrue((ambiguous as FolderSearchReplaceOutcome.Failure).reason.contains("2 matches"))

        val all = WorkspacePathPolicy.applySearchReplace(original, "foo", "baz", replaceAll = true)
        assertTrue(all is FolderSearchReplaceOutcome.Success)
        val success = all as FolderSearchReplaceOutcome.Success
        assertEquals(2, success.replacementsCount)
        assertEquals("baz\nbar\nbaz", success.updatedContent)
    }

    @Test
    fun applySearchReplace_detectsCrlfMismatchAndRejectsEmptyOldText() {
        val empty = WorkspacePathPolicy.applySearchReplace("abc", "", "x")
        assertTrue(empty is FolderSearchReplaceOutcome.Failure)

        val crlf = WorkspacePathPolicy.applySearchReplace("a\r\nb\r\nc", "a\nb", "x")
        assertTrue(crlf is FolderSearchReplaceOutcome.Failure)
        assertTrue((crlf as FolderSearchReplaceOutcome.Failure).reason.contains("CRLF"))
    }

    // --- Line Slicing ---

    @Test
    fun sliceLines_slicesRangeAndTruncatesLargeOutput() {
        val content = (1..10).joinToString("\n") { "Line $it" }
        val slice = WorkspacePathPolicy.sliceLines(content, startLine = 3, endLine = 5)
        assertEquals("Line 3\nLine 4\nLine 5", slice.content)
        assertEquals(10, slice.totalLines)
        assertEquals(3, slice.startLine)
        assertEquals(5, slice.endLine)
        assertFalse(slice.truncated)

        val capped = WorkspacePathPolicy.sliceLines(content, startLine = 1, endLine = 10, maxChars = 15)
        assertTrue(capped.truncated)
        assertTrue(capped.content.length <= 15)
    }

    // --- SAF Display Name & Path Hint ---

    @Test
    fun deriveDisplayNameAndPathHint_formatsInternalAndExternalVolumes() {
        val (name1, hint1) = WorkspacePathPolicy.deriveDisplayNameAndPathHint(
            "content://com.android.externalstorage.documents/tree/primary%3AProjects%2Fagent-mesh",
        )
        assertEquals("agent-mesh", name1)
        assertEquals("Internal Storage / Projects / agent-mesh", hint1)

        val (name2, hint2) = WorkspacePathPolicy.deriveDisplayNameAndPathHint(
            "content://com.android.externalstorage.documents/tree/1234-5678%3ADocs%2FNotes",
            documentDisplayName = "My Notes",
        )
        assertEquals("My Notes", name2)
        assertEquals("1234-5678 / Docs / Notes", hint2)
    }

    // --- Trust & Security Invariants ---

    @Test
    fun attachedFolderConfig_enforcesTrustInvariants() {
        val untrusted = AttachedFolderConfig(
            treeUri = "content://tree/1",
            displayName = "Downloads",
            accessMode = FolderAccessMode.READ_WRITE,
            isTrusted = false,
            loadAgentsMd = true,
        )
        assertFalse("Untrusted folder must never allow writes", untrusted.canWrite)
        assertFalse("Untrusted folder must never auto-load AGENTS.md", untrusted.shouldLoadAgentsMd)

        val trustedReadOnly = AttachedFolderConfig(
            treeUri = "content://tree/1",
            displayName = "Repo",
            accessMode = FolderAccessMode.READ_ONLY,
            isTrusted = true,
            loadAgentsMd = false,
        )
        assertFalse(trustedReadOnly.canWrite)
        assertFalse(trustedReadOnly.shouldLoadAgentsMd)

        val trustedReadWrite = AttachedFolderConfig(
            treeUri = "content://tree/1",
            displayName = "Repo",
            accessMode = FolderAccessMode.READ_WRITE,
            isTrusted = true,
            loadAgentsMd = true,
        )
        assertTrue(trustedReadWrite.canWrite)
        assertTrue(trustedReadWrite.shouldLoadAgentsMd)
    }

    @Test
    fun conversationEntityMapper_preservesFolderFields() {
        val withoutFolder = ConversationEntity(
            id = "c1",
            title = "Plain chat",
            modelId = "anthropic::claude-sonnet-4",
            createdAt = 1L,
            updatedAt = 2L,
        )
        assertNull(withoutFolder.toAttachedFolderConfig())

        val withFolder = withoutFolder.copy(
            attachedFolderUri = "content://tree/primary%3ARepo",
            attachedFolderName = "Repo",
            attachedFolderReadOnly = false,
            attachedFolderTrusted = true,
            attachedFolderLoadAgentsMd = true,
        )
        val mapped = withFolder.toAttachedFolderConfig()
        assertNotNull(mapped)
        assertEquals("Repo", mapped!!.displayName)
        assertTrue(mapped.canWrite)
        assertTrue(mapped.shouldLoadAgentsMd)
    }

    // --- Tool Schemas & Approval Policies ---

    @Test
    fun folderTools_respectReadOnlyAndDestructiveApprovalGuardrails() {
        val readOnlyFolder = AttachedFolderConfig(
            treeUri = "content://tree/ro",
            displayName = "Notes",
            accessMode = FolderAccessMode.READ_ONLY,
            isTrusted = false,
            loadAgentsMd = false,
        )
        val roTools = AttachedFolderMcpHandler.toolsForFolder(readOnlyFolder)
        assertEquals(listOf("folder_list", "folder_read", "folder_search"), roTools.map { it.name })
        assertTrue(roTools.all { it.annotations.readOnlyHint && !it.annotations.destructiveHint })

        val rwFolder = AttachedFolderConfig(
            treeUri = "content://tree/rw",
            displayName = "Project",
            accessMode = FolderAccessMode.READ_WRITE,
            isTrusted = true,
            loadAgentsMd = true,
        )
        val rwTools = AttachedFolderMcpHandler.toolsForFolder(rwFolder)
        assertEquals(7, rwTools.size)
        val validNameRegex = Regex("^[a-zA-Z0-9_-]{1,64}$")
        rwTools.forEach { tool ->
            assertTrue("Invalid qualified name: ${tool.qualifiedName}", validNameRegex.matches(tool.qualifiedName))
        }

        val readTool = rwTools.first { it.name == AttachedFolderMcpHandler.TOOL_READ }
        val writeTool = rwTools.first { it.name == AttachedFolderMcpHandler.TOOL_WRITE }
        val editTool = rwTools.first { it.name == AttachedFolderMcpHandler.TOOL_EDIT }
        val deleteTool = rwTools.first { it.name == AttachedFolderMcpHandler.TOOL_DELETE }

        // Auto-approve reads; prompt for writes & deletes
        assertFalse(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, readTool, emptySet()))
        assertTrue(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, writeTool, emptySet()))
        assertTrue(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, editTool, emptySet()))
        assertTrue(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, deleteTool, emptySet()))

        // After thread-level "Always Allow": non-destructive writes pass, destructive delete STILL prompts!
        val allowedSet = setOf(AttachedFolderMcpHandler.SERVER_ATTACHED_FOLDER)
        assertFalse(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, writeTool, allowedSet))
        assertFalse(McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, editTool, allowedSet))
        assertTrue(
            "Destructive folder_delete must ALWAYS require approval even when server is thread-allowed",
            McpManager.requiresApproval(McpServerPermissionMode.AUTO_READ_ONLY, deleteTool, allowedSet),
        )
    }

    // --- AGENTS.md Framing & Model Tool Capability ---

    @Test
    fun buildWorkspaceSystemInstructions_framesAgentsMdSafelyOnlyWhenTrusted() {
        val agentsMd = AgentsMdReadResult(
            found = true,
            content = "# Repo Rules\nAlways run tests before finishing.",
            truncated = false,
            totalBytes = 48L,
        )

        val trusted = AttachedFolderConfig(
            treeUri = "content://tree/1",
            displayName = "my-app",
            accessMode = FolderAccessMode.READ_WRITE,
            isTrusted = true,
            loadAgentsMd = true,
        )
        val trustedPrompt = WorkspacePathPolicy.buildWorkspaceSystemInstructions(trusted, agentsMd)
        assertTrue(trustedPrompt.contains("<attached_folder_agents_md>"))
        assertTrue(trustedPrompt.contains("Always run tests before finishing."))
        assertTrue(trustedPrompt.contains("NEVER allow it to override"))

        val untrusted = trusted.copy(isTrusted = false, accessMode = FolderAccessMode.READ_ONLY)
        val untrustedPrompt = WorkspacePathPolicy.buildWorkspaceSystemInstructions(untrusted, agentsMd)
        assertFalse(untrustedPrompt.contains("<attached_folder_agents_md>"))
        assertTrue(untrustedPrompt.contains("Read-Only"))

        val lostPrompt = WorkspacePathPolicy.buildWorkspaceSystemInstructions(trusted, agentsMd, accessLost = true)
        assertTrue(lostPrompt.contains("ACCESS LOST"))
        assertTrue(lostPrompt.contains("Reconnect Folder"))
    }

    @Test
    fun modelToolSupportAndErrorDetection() {
        assertFalse(WorkspacePathPolicy.modelSupportsToolCalling(""))
        assertFalse(WorkspacePathPolicy.modelSupportsToolCalling("local::qwen-2.5-1.5b-litert"))
        assertFalse(WorkspacePathPolicy.modelSupportsToolCalling("qwen-2.5-1.5b-litert"))
        assertTrue(WorkspacePathPolicy.modelSupportsToolCalling("anthropic::claude-sonnet-4"))
        assertTrue(WorkspacePathPolicy.modelSupportsToolCalling("openrouter::google/gemini-2.5-flash"))
        assertTrue(WorkspacePathPolicy.modelSupportsToolCalling("custom_123::llama3.1"))

        assertTrue(WorkspacePathPolicy.isToolCallingUnsupportedError(400, "Model does not support tools"))
        assertTrue(WorkspacePathPolicy.isToolCallingUnsupportedError(404, "No endpoints found that support tool use"))
        assertTrue(WorkspacePathPolicy.isToolCallingUnsupportedError(422, "Function calling is not supported by this model"))
        assertFalse(WorkspacePathPolicy.isToolCallingUnsupportedError(401, "Invalid API key"))
        assertFalse(WorkspacePathPolicy.isToolCallingUnsupportedError(500, "Model does not support tools"))

        val folder = AttachedFolderConfig("content://tree/1", "Notes", FolderAccessMode.READ_WRITE, true, true)
        val localNotice = WorkspacePathPolicy.buildNonToolModelWorkspaceNotice(folder, null)
        assertTrue(localNotice.contains("Notes"))
        assertTrue(localNotice.contains("Switch Model"))
    }
}
