package com.webjected.agentmesh.data.attachments

import com.webjected.agentmesh.data.remote.llm.LlmImageAttachment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Base64

/**
 * Keeps the already downscaled copy of photos attached to saved chats in app-private storage, so
 * Regenerate, Edit and follow-up questions can send them again. Room only holds the metadata.
 * Never used for incognito chats, whose photos stay in memory.
 */
class ChatPhotoStore(filesDir: File) {
    private val rootDir = File(filesDir, CHAT_PHOTOS_DIR)

    /** Stores the photo and returns metadata without the image bytes, ready for Room. */
    suspend fun persist(conversationId: String, attachment: PendingAttachment): PendingAttachment =
        withContext(Dispatchers.IO) {
            val metadata = attachment.copy(base64Image = null)
            if (attachment.kind != AttachmentKind.IMAGE || attachment.base64Image.isNullOrBlank()) {
                return@withContext metadata
            }
            val file = fileFor(conversationId, attachment.id)
            try {
                file.parentFile?.mkdirs()
                file.writeBytes(Base64.getMimeDecoder().decode(attachment.base64Image))
                // The picker's URI stops working after a restart; the stored copy does not.
                metadata.copy(previewUri = "file://${file.absolutePath}")
            } catch (_: IOException) {
                // Storage full: the photo is still sent now, it just cannot be sent again later.
                file.delete()
                metadata
            }
        }

    /** Restores the image bytes from memory or disk; returns the attachment unchanged if neither has them. */
    suspend fun restore(conversationId: String, attachment: PendingAttachment): PendingAttachment =
        withContext(Dispatchers.IO) {
            if (attachment.kind != AttachmentKind.IMAGE || !attachment.base64Image.isNullOrBlank()) {
                return@withContext attachment
            }
            val file = fileFor(conversationId, attachment.id)
            if (!file.isFile) return@withContext attachment
            try {
                attachment.copy(base64Image = Base64.getEncoder().encodeToString(file.readBytes()))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: IOException) {
                attachment
            }
        }

    suspend fun delete(conversationId: String, attachments: List<PendingAttachment>) = withContext(Dispatchers.IO) {
        attachments.filter { it.kind == AttachmentKind.IMAGE }
            .forEach { fileFor(conversationId, it.id).delete() }
    }

    suspend fun deleteConversation(conversationId: String) = withContext(Dispatchers.IO) {
        if (conversationId.isNotBlank()) File(rootDir, safe(conversationId)).deleteRecursively()
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) { rootDir.deleteRecursively() }

    private fun fileFor(conversationId: String, attachmentId: String) =
        File(File(rootDir, safe(conversationId)), "${safe(attachmentId)}.jpg")

    private fun safe(raw: String) = raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64).ifBlank { "_" }

    companion object {
        const val CHAT_PHOTOS_DIR = "chat_photos"

        fun toLlmImages(attachments: List<PendingAttachment>): List<LlmImageAttachment> = attachments
            .filter { it.kind == AttachmentKind.IMAGE && !it.base64Image.isNullOrBlank() }
            .map { LlmImageAttachment(mimeType = it.mimeType, base64Data = it.base64Image.orEmpty()) }
    }
}
