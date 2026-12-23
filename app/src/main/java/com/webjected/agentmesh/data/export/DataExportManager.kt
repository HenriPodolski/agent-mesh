package com.webjected.agentmesh.data.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.attachments.ChatPhotoStore
import com.webjected.agentmesh.data.images.GeneratedImageStore
import com.webjected.agentmesh.data.images.PersistedGeneratedImage
import com.webjected.agentmesh.data.local.db.AgentMeshDatabase
import com.webjected.agentmesh.data.local.db.DatabaseSeeder
import com.webjected.agentmesh.data.local.llm.LocalModelManager
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.text.AppText
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class BackupSnapshotResult(
    val fileName: String,
    val prunedCount: Int,
)

@Serializable
private data class ExportArchive(
    val exportedAt: String,
    val conversations: List<ExportConversation>,
    val tasks: List<ExportTask>,
)

@Serializable
private data class ExportConversation(
    val id: String,
    val title: String,
    val modelId: String,
    val isPinned: Boolean,
    val createdAt: Long,
    val messages: List<ExportMessage>,
)

@Serializable
private data class ExportGeneratedImage(
    val id: String,
    val mimeType: String,
    val width: Int = 0,
    val height: Int = 0,
    val revisedPrompt: String? = null,
    val archivePath: String? = null,
)

@Serializable
private data class ExportMessage(
    val role: String,
    val content: String,
    val thinkingContent: String? = null,
    val generatedImages: List<ExportGeneratedImage> = emptyList(),
    val telemetry: String = "",
    val createdAt: Long,
)

@Serializable
private data class ExportTask(
    val id: String,
    val name: String,
    val prompt: String,
    val scheduleLabel: String,
    val modelId: String,
    val deliveryMode: String = "NEW_THREAD",
    val isActive: Boolean,
)

class DataExportManager(
    private val context: Context,
    private val database: AgentMeshDatabase,
    private val keyVault: KeyVault,
    private val settingsDataStore: SettingsDataStore,
    private val generatedImageStore: GeneratedImageStore,
    private val chatPhotoStore: ChatPhotoStore,
    private val localModelManager: LocalModelManager,
    private val tolerantJson: TolerantJson,
    private val json: Json,
) {
    private val prettyJson = Json(json) { prettyPrint = true }

    private val exportDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    suspend fun exportThreadAsMarkdown(conversationId: String): Uri? = withContext(Dispatchers.IO) {
        val conv = database.conversationDao().getById(conversationId) ?: return@withContext null
        val messages = database.messageDao().getByConversationSync(conversationId)
        val markdown = buildString {
            appendLine("# ${conv.title}")
            appendLine()
            appendLine("- **${AppText.get(R.string.export_model)}:** `${conv.modelId}`")
            appendLine("- **${AppText.get(R.string.export_date)}:** ${formatIso(System.currentTimeMillis())}")
            appendLine()
            appendLine("---")
            appendLine()
            messages.forEach { msg ->
                val heading = "## " + AppText.get(if (msg.role == "user") R.string.export_user else R.string.export_assistant)
                appendLine(heading)
                if (!msg.thinkingContent.isNullOrBlank()) {
                    appendLine()
                    appendLine("<details><summary>${AppText.get(R.string.export_reasoning)}</summary>")
                    appendLine()
                    appendLine(msg.thinkingContent)
                    appendLine()
                    appendLine("</details>")
                }
                appendLine()
                appendLine(msg.content)
                val genImages = decodeGeneratedImages(msg.generatedImagesJson)
                genImages.forEach { img ->
                    val fileName = img.relativePath.substringAfterLast('/').ifBlank { "${img.id}.png" }
                    appendLine()
                    if (!img.revisedPrompt.isNullOrBlank()) {
                        appendLine("> *${AppText.get(R.string.export_image)}:* `$fileName` — ${img.revisedPrompt}")
                    } else {
                        appendLine("> *${AppText.get(R.string.export_image)}:* `$fileName`")
                    }
                }
                if (msg.telemetry.isNotBlank()) {
                    appendLine()
                    appendLine("> *${msg.telemetry}*")
                }
                appendLine()
            }
        }
        val safeName = conv.title.replace(Regex("[^a-zA-Z0-9_-]+"), "_").take(36).ifBlank { "thread" }
        val file = File(exportDir, "${safeName}.md")
        file.writeText(markdown)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun serializeBackupJson(includeImages: Boolean = false): String = withContext(Dispatchers.IO) {
        val conversations = database.conversationDao().getAllSync().map { conv ->
            val messages = database.messageDao().getByConversationSync(conv.id).map { msg ->
                val genImages = decodeGeneratedImages(msg.generatedImagesJson).map { img ->
                    val hasDiskFile = includeImages && generatedImageStore.resolveStoredFile(img)?.isFile == true
                    ExportGeneratedImage(
                        id = img.id,
                        mimeType = img.mimeType,
                        width = img.width,
                        height = img.height,
                        revisedPrompt = img.revisedPrompt,
                        archivePath = if (hasDiskFile) "images/${img.relativePath}" else null,
                    )
                }
                ExportMessage(
                    role = msg.role,
                    content = msg.content,
                    thinkingContent = msg.thinkingContent,
                    generatedImages = genImages,
                    telemetry = msg.telemetry,
                    createdAt = msg.createdAt,
                )
            }
            ExportConversation(
                id = conv.id,
                title = conv.title,
                modelId = conv.modelId,
                isPinned = conv.isPinned,
                createdAt = conv.createdAt,
                messages = messages,
            )
        }
        val tasks = database.scheduledTaskDao().getAllTasksSync().map { task ->
            ExportTask(
                id = task.id,
                name = task.name,
                prompt = task.prompt,
                scheduleLabel = task.scheduleLabel,
                modelId = task.modelId,
                deliveryMode = task.deliveryMode,
                isActive = task.isActive,
            )
        }
        val archive = ExportArchive(
            exportedAt = formatIso(System.currentTimeMillis()),
            conversations = conversations,
            tasks = tasks,
        )
        prettyJson.encodeToString(archive)
    }

    suspend fun exportAllAsJson(): Uri = exportAllData(includeImages = false).first

    /**
     * Exports all local data. When [includeImages] is true, bundles `backup.json` and generated
     * image files into `agent-mesh-backup.zip`; otherwise writes lightweight `agent-mesh-backup.json`.
     */
    suspend fun exportAllData(includeImages: Boolean = false): Pair<Uri, String> = withContext(Dispatchers.IO) {
        val serialized = serializeBackupJson(includeImages = includeImages)
        if (!includeImages) {
            val file = File(exportDir, "agent-mesh-backup.json")
            file.writeText(serialized)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            return@withContext uri to "application/json"
        }

        val zipFile = File(exportDir, "agent-mesh-backup.zip")
        zipFile.outputStream().use { rawOut ->
            writeBackupZip(
                outputStream = rawOut,
                jsonPayload = serialized,
                includeImages = true,
            )
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        uri to "application/zip"
    }

    /**
     * Writes a timestamped `.zip` snapshot containing `backup.json` (and optionally generated
     * images under `images/`) into a persisted SAF folder tree and prunes older snapshots beyond
     * [maxSnapshots].
     */
    suspend fun createSafZipSnapshot(
        treeUri: Uri,
        maxSnapshots: Int,
        includeImages: Boolean = false,
    ): Result<BackupSnapshotResult> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "agentmesh_backup_$stamp.zip"

            val jsonPayload = serializeBackupJson(includeImages = includeImages)
            val createdUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                "application/zip",
                fileName,
            ) ?: error(AppText.get(R.string.backup_failed))

            resolver.openOutputStream(createdUri)?.use { rawOut ->
                writeBackupZip(
                    outputStream = rawOut,
                    jsonPayload = jsonPayload,
                    includeImages = includeImages,
                )
            } ?: error(AppText.get(R.string.backup_failed))

            // Enumerate managed snapshots in the SAF directory and prune beyond rolling maxSnapshots
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val existingByName = mutableMapOf<String, Uri>()
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    if (idIdx < 0 || nameIdx < 0) continue
                    val docId = cursor.getString(idIdx) ?: continue
                    val displayName = cursor.getString(nameIdx) ?: continue
                    if (AutoBackupRetention.isManagedSnapshot(displayName)) {
                        existingByName[displayName] = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
            }

            val toDelete = AutoBackupRetention.filesToPrune(existingByName.keys.toList(), maxSnapshots)
            var pruned = 0
            toDelete.forEach { name ->
                val uri = existingByName[name] ?: return@forEach
                if (runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)) {
                    pruned++
                }
            }

            settingsDataStore.setLastAutoBackupAt(System.currentTimeMillis())
            BackupSnapshotResult(fileName = fileName, prunedCount = pruned)
        }
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        exportDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    suspend fun wipeAllLocalData() = withContext(Dispatchers.IO) {
        database.messageDao().deleteAll()
        database.conversationDao().deleteAll()
        database.scheduledTaskDao().deleteAllLogs()
        database.scheduledTaskDao().deleteAllTasks()
        database.providerConfigDao().deleteAll()
        database.mcpServerDao().deleteAll()
        database.localModelDao().deleteAll()
        keyVault.clearAll()
        settingsDataStore.clearAll()
        tolerantJson.clearQuarantine()
        generatedImageStore.clearAllPersistedImages()
        chatPhotoStore.clearAll()
        localModelManager.deleteAllModelFiles()
        File(context.filesDir, LocalMcpToolProvider.SANDBOX_DIR).deleteRecursively()
        // Exports, camera captures, shared images and image-loader thumbnails all live here.
        // Folders are kept because open caches do not recreate them.
        context.cacheDir.walkBottomUp().filter { it.isFile }.forEach { it.delete() }
        context.contentResolver.persistedUriPermissions.forEach { grant ->
            val flags = (if (grant.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (grant.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            runCatching { context.contentResolver.releasePersistableUriPermission(grant.uri, flags) }
        }
        DatabaseSeeder.ensureSeeded(database, json)
    }

    private suspend fun writeBackupZip(
        outputStream: java.io.OutputStream,
        jsonPayload: String,
        includeImages: Boolean,
    ) {
        ZipOutputStream(outputStream).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(jsonPayload.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            if (includeImages) {
                val addedEntries = hashSetOf<String>()
                database.conversationDao().getAllSync().forEach { conv ->
                    database.messageDao().getByConversationSync(conv.id).forEach { msg ->
                        decodeGeneratedImages(msg.generatedImagesJson).forEach { img ->
                            val file = generatedImageStore.resolveStoredFile(img)
                            if (file != null && file.isFile) {
                                val entryName = "images/${img.relativePath}"
                                if (addedEntries.add(entryName)) {
                                    zip.putNextEntry(ZipEntry(entryName))
                                    file.inputStream().use { input -> input.copyTo(zip) }
                                    zip.closeEntry()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun decodeGeneratedImages(raw: String?): List<PersistedGeneratedImage> =
        tolerantJson.decodeOrQuarantine(
            raw = raw,
            sourceTag = "messages.generatedImagesJson",
            fallback = emptyList(),
        )

    private fun formatIso(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(epochMs))
}
