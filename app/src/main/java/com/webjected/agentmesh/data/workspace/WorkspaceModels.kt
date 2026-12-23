package com.webjected.agentmesh.data.workspace

import androidx.compose.runtime.Immutable
import com.webjected.agentmesh.data.local.db.ConversationEntity

enum class FolderAccessMode {
    READ_WRITE,
    READ_ONLY,
}

/**
 * Immutable configuration for a device folder attached to a chat thread (or draft/incognito chat).
 *
 * Security invariant: write tools and automatic `AGENTS.md` loading are only enabled when
 * [isTrusted] is `true`. Untrusted folders are strictly constrained to Read-Only inspection.
 */
@Immutable
data class AttachedFolderConfig(
    val treeUri: String,
    val displayName: String,
    val accessMode: FolderAccessMode = FolderAccessMode.READ_ONLY,
    val isTrusted: Boolean = false,
    val loadAgentsMd: Boolean = false,
) {
    val canWrite: Boolean
        get() = isTrusted && accessMode == FolderAccessMode.READ_WRITE

    val shouldLoadAgentsMd: Boolean
        get() = isTrusted && loadAgentsMd
}

@Immutable
data class WorkspaceInspectionSummary(
    val treeUri: String,
    val displayName: String,
    val pathHint: String,
    val hasAccess: Boolean,
    val hasAgentsMd: Boolean = false,
    val agentsMdPreview: String? = null,
    val agentsMdBytes: Long = 0L,
    val topLevelCount: Int = 0,
)

data class AgentsMdReadResult(
    val found: Boolean,
    val content: String = "",
    val truncated: Boolean = false,
    val totalBytes: Long = 0L,
)

sealed interface FolderSearchReplaceOutcome {
    data class Success(
        val updatedContent: String,
        val replacementsCount: Int,
    ) : FolderSearchReplaceOutcome

    data class Failure(
        val reason: String,
    ) : FolderSearchReplaceOutcome
}

data class LineSliceResult(
    val content: String,
    val totalLines: Int,
    val startLine: Int,
    val endLine: Int,
    val truncated: Boolean,
)

fun ConversationEntity.toAttachedFolderConfig(): AttachedFolderConfig? {
    val uri = attachedFolderUri?.takeIf { it.isNotBlank() } ?: return null
    val name = attachedFolderName?.takeIf { it.isNotBlank() } ?: "Folder"
    val mode = if (attachedFolderReadOnly) FolderAccessMode.READ_ONLY else FolderAccessMode.READ_WRITE
    return AttachedFolderConfig(
        treeUri = uri,
        displayName = name,
        accessMode = mode,
        isTrusted = attachedFolderTrusted,
        loadAgentsMd = attachedFolderLoadAgentsMd,
    )
}
