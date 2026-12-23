package com.webjected.agentmesh.data.workspace

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.db.ConversationDao
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.text.AppText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

@Immutable
data class WorkspaceControllerState(
    val draftFolder: AttachedFolderConfig? = null,
    val incognitoFolder: AttachedFolderConfig? = null,
    val pendingTrustPrompt: WorkspaceInspectionSummary? = null,
    val isInspectingFolder: Boolean = false,
    val activeInspection: WorkspaceInspectionSummary? = null,
    val showInspectorSheet: Boolean = false,
)

/**
 * Single-responsibility state holder for per-chat attached device folders:
 * - Manages upfront Workspace Trust prompts (`Trust & Read/Write` vs `Read-Only`).
 * - Coordinates Room persistence for saved threads and memory-only isolation for Draft & Incognito.
 * - Safely manages Android SAF persistable URI permissions without breaking shared chats or Auto-Backup.
 */
class ChatWorkspaceController(
    private val workspaceEngine: SafFolderWorkspaceEngine,
    private val conversationDao: ConversationDao,
    private val settingsDataStore: SettingsDataStore,
) {
    private val _state = MutableStateFlow(WorkspaceControllerState())
    val state: StateFlow<WorkspaceControllerState> = _state.asStateFlow()

    /**
     * Handles a folder URI returned by `ActivityResultContracts.OpenDocumentTree`.
     * Always inspects the folder (detecting `AGENTS.md`) and opens the Workspace Trust prompt
     * unless [isReconnect] re-grants permission for the exact same already-attached folder URI.
     */
    suspend fun onFolderPicked(
        treeUri: Uri,
        isReconnect: Boolean,
        currentFolder: AttachedFolderConfig?,
        conversationId: String?,
        isIncognito: Boolean,
    ): Result<Boolean> {
        _state.update { it.copy(isInspectingFolder = true) }
        return try {
            val granted = workspaceEngine.takePersistablePermission(treeUri)
            val uriStr = treeUri.toString()
            val summary = workspaceEngine.inspectFolder(uriStr)

            if (!granted && !summary.hasAccess) {
                return Result.failure(IllegalStateException(AppText.get(R.string.error_folder_access)))
            }

            // Silent reconnect is only allowed when the user re-authorized the exact same folder URI
            if (isReconnect && currentFolder != null && currentFolder.treeUri == uriStr) {
                val updated = currentFolder.copy(displayName = summary.displayName)
                persistOrStoreFolder(updated, conversationId, isIncognito)
                _state.update {
                    it.copy(
                        activeInspection = summary,
                        isInspectingFolder = false,
                    )
                }
                return Result.success(true)
            }

            _state.update {
                it.copy(
                    pendingTrustPrompt = summary,
                    isInspectingFolder = false,
                )
            }
            Result.success(false)
        } finally {
            _state.update { it.copy(isInspectingFolder = false) }
        }
    }

    /**
     * Finalizes the upfront Workspace Trust dialog decision.
     * - [trust] = true: attaches as Trusted Read & Write with `AGENTS.md` auto-loading enabled.
     * - [trust] = false: attaches in Restricted Read-Only mode with `AGENTS.md` auto-loading off.
     */
    suspend fun confirmTrustDecision(
        trust: Boolean,
        conversationId: String?,
        isIncognito: Boolean,
    ): AttachedFolderConfig? {
        val pending = _state.value.pendingTrustPrompt ?: return null
        val previousFolder = resolveActiveFolder(conversationId, isIncognito)

        val config = AttachedFolderConfig(
            treeUri = pending.treeUri,
            displayName = pending.displayName,
            accessMode = if (trust) FolderAccessMode.READ_WRITE else FolderAccessMode.READ_ONLY,
            isTrusted = trust,
            loadAgentsMd = trust,
        )

        persistOrStoreFolder(config, conversationId, isIncognito)
        _state.update {
            it.copy(
                pendingTrustPrompt = null,
                activeInspection = pending,
            )
        }

        if (previousFolder != null && previousFolder.treeUri != config.treeUri) {
            releasePermissionIfUnused(previousFolder.treeUri)
        }
        return config
    }

    suspend fun cancelTrustPrompt() {
        val pending = _state.value.pendingTrustPrompt ?: return
        _state.update { it.copy(pendingTrustPrompt = null) }
        releasePermissionIfUnused(pending.treeUri)
    }

    suspend fun setAccessMode(
        mode: FolderAccessMode,
        conversationId: String?,
        isIncognito: Boolean,
    ): AttachedFolderConfig? {
        val existing = resolveActiveFolder(conversationId, isIncognito) ?: return null
        val updated = when (mode) {
            FolderAccessMode.READ_WRITE -> existing.copy(
                accessMode = FolderAccessMode.READ_WRITE,
                isTrusted = true,
            )
            FolderAccessMode.READ_ONLY -> existing.copy(
                accessMode = FolderAccessMode.READ_ONLY,
                loadAgentsMd = false,
            )
        }
        persistOrStoreFolder(updated, conversationId, isIncognito)
        return updated
    }

    suspend fun setLoadAgentsMd(
        enabled: Boolean,
        conversationId: String?,
        isIncognito: Boolean,
    ): AttachedFolderConfig? {
        val existing = resolveActiveFolder(conversationId, isIncognito) ?: return null
        if (!existing.isTrusted && enabled) return existing
        val updated = existing.copy(loadAgentsMd = enabled)
        persistOrStoreFolder(updated, conversationId, isIncognito)
        return updated
    }

    suspend fun detachFolder(
        conversationId: String?,
        isIncognito: Boolean,
    ) {
        val previous = resolveActiveFolder(conversationId, isIncognito)
        persistOrStoreFolder(null, conversationId, isIncognito)
        _state.update {
            it.copy(
                showInspectorSheet = false,
                activeInspection = null,
            )
        }
        if (previous != null) {
            releasePermissionIfUnused(previous.treeUri)
        }
    }

    suspend fun openInspector(folder: AttachedFolderConfig?) {
        if (folder == null) return
        _state.update { it.copy(showInspectorSheet = true) }
        refreshInspectionFor(folder)
    }

    fun closeInspector() {
        _state.update { it.copy(showInspectorSheet = false) }
    }

    suspend fun refreshInspectionFor(folder: AttachedFolderConfig?) {
        if (folder == null) {
            _state.update { it.copy(activeInspection = null) }
            return
        }
        val summary = workspaceEngine.inspectFolder(folder.treeUri)
        _state.update { it.copy(activeInspection = summary) }
    }

    /**
     * Atomically retrieves and clears any pending Draft folder when a new persisted chat is created.
     */
    fun consumeDraftFolder(): AttachedFolderConfig? {
        val current = _state.value.draftFolder
        if (current != null) {
            _state.update { it.copy(draftFolder = null) }
        }
        return current
    }

    suspend fun clearDraftFolder() {
        val prev = _state.value.draftFolder
        _state.update {
            it.copy(
                draftFolder = null,
                activeInspection = null,
                showInspectorSheet = false,
            )
        }
        if (prev != null) {
            releasePermissionIfUnused(prev.treeUri)
        }
    }

    suspend fun clearIncognitoFolder() {
        val prev = _state.value.incognitoFolder
        _state.update {
            it.copy(
                incognitoFolder = null,
                activeInspection = null,
                showInspectorSheet = false,
            )
        }
        if (prev != null) {
            releasePermissionIfUnused(prev.treeUri)
        }
    }

    suspend fun onConversationDeleted(attachedFolderUri: String?) {
        if (!attachedFolderUri.isNullOrBlank()) {
            releasePermissionIfUnused(attachedFolderUri)
        }
    }

    suspend fun resolveFolderForSession(
        conversationId: String,
        isIncognito: Boolean,
    ): AttachedFolderConfig? {
        if (isIncognito) return _state.value.incognitoFolder
        if (conversationId.isBlank()) return _state.value.draftFolder
        return conversationDao.getById(conversationId)?.toAttachedFolderConfig()
    }

    suspend fun loadAgentsMdForSession(folder: AttachedFolderConfig): AgentsMdReadResult? {
        if (!folder.shouldLoadAgentsMd) return null
        return workspaceEngine.readAgentsMd(folder.treeUri)
    }

    fun hasLiveAccess(folder: AttachedFolderConfig): Boolean =
        workspaceEngine.hasPersistedAccess(folder.treeUri, requireWrite = false)

    private suspend fun resolveActiveFolder(
        conversationId: String?,
        isIncognito: Boolean,
    ): AttachedFolderConfig? {
        if (isIncognito) return _state.value.incognitoFolder
        val id = conversationId?.takeIf { it.isNotBlank() }
        if (id == null) return _state.value.draftFolder
        return conversationDao.getById(id)?.toAttachedFolderConfig()
    }

    private suspend fun persistOrStoreFolder(
        config: AttachedFolderConfig?,
        conversationId: String?,
        isIncognito: Boolean,
    ) {
        if (isIncognito) {
            _state.update { it.copy(incognitoFolder = config) }
            return
        }
        val id = conversationId?.takeIf { it.isNotBlank() }
        if (id == null) {
            _state.update { it.copy(draftFolder = config) }
            return
        }
        conversationDao.updateAttachedFolder(
            id = id,
            folderUri = config?.treeUri,
            folderName = config?.displayName,
            readOnly = config?.accessMode == FolderAccessMode.READ_ONLY,
            trusted = config?.isTrusted ?: false,
            loadAgentsMd = config?.loadAgentsMd ?: true,
            updatedAt = System.currentTimeMillis(),
        )
    }

    private suspend fun releasePermissionIfUnused(treeUriString: String) {
        val currentState = _state.value
        if (currentState.draftFolder?.treeUri == treeUriString) return
        if (currentState.incognitoFolder?.treeUri == treeUriString) return
        if (currentState.pendingTrustPrompt?.treeUri == treeUriString) return
        val dbRefs = conversationDao.countByAttachedFolderUri(treeUriString)
        if (dbRefs > 0) return
        val backupUri = runCatching { settingsDataStore.settingsFlow.first().autoBackupTreeUri }
            .getOrDefault("")
        if (backupUri == treeUriString) return
        workspaceEngine.releasePersistablePermission(treeUriString)
    }
}
