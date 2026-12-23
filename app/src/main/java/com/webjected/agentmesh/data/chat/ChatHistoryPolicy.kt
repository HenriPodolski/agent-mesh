package com.webjected.agentmesh.data.chat

import com.webjected.agentmesh.data.attachments.AttachmentKind
import com.webjected.agentmesh.data.attachments.AttachmentManager
import com.webjected.agentmesh.data.attachments.ChatPhotoStore
import com.webjected.agentmesh.data.attachments.PendingAttachment
import com.webjected.agentmesh.data.remote.llm.LlmMessage
import com.webjected.agentmesh.data.remote.llm.LlmRequest
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

internal data class ChatTurn(
    val role: String,
    val content: String,
    val attachments: List<PendingAttachment>,
)

/** Turns a stored conversation into the messages sent to a model. */
internal object ChatHistoryPolicy {

    /**
     * Only the most recent message with photos keeps them. That is enough for Regenerate, Edit and
     * "what about the leaves?" follow-ups, without paying for every photo of a long chat each time.
     */
    suspend fun toLlmMessages(
        turns: List<ChatTurn>,
        loadPhoto: suspend (PendingAttachment) -> PendingAttachment,
    ): List<LlmMessage> {
        val photoTurn = turns.indexOfLast { turn ->
            turn.role == "user" && turn.attachments.any { it.kind == AttachmentKind.IMAGE }
        }
        return turns.mapIndexed { index, turn ->
            LlmMessage(
                role = turn.role,
                content = AttachmentManager.formatAttachmentsForPrompt(turn.content, turn.attachments),
                images = if (index == photoTurn) {
                    ChatPhotoStore.toLlmImages(turn.attachments.map { loadPhoto(it) })
                } else {
                    emptyList()
                },
            )
        }
    }

    /**
     * Streams [request], and retries once without photos from earlier messages if the model rejects
     * images. Otherwise switching a photo chat to a text-only model would break every message.
     * A photo on the newest message is kept, so the user still learns that the model cannot see it.
     */
    fun streamDroppingRejectedOlderPhotos(
        request: LlmRequest,
        stream: (LlmRequest) -> Flow<LlmStreamEvent>,
    ): Flow<LlmStreamEvent> = flow {
        val newestUser = request.messages.indexOfLast { it.role == "user" && it.toolResults.isEmpty() }
        val hasOlderPhotos = request.messages.withIndex().any { (i, msg) -> i != newestUser && msg.images.isNotEmpty() }
        val newestHasPhoto = request.messages.getOrNull(newestUser)?.images?.isNotEmpty() == true
        var retry = false
        stream(request).collect { event ->
            if (event is LlmStreamEvent.Error && hasOlderPhotos && !newestHasPhoto && isImageRejection(event)) {
                retry = true
            } else if (!retry) {
                emit(event)
            }
        }
        if (retry) {
            emitAll(stream(request.copy(messages = request.messages.map { it.copy(images = emptyList()) })))
        }
    }

    private fun isImageRejection(error: LlmStreamEvent.Error): Boolean =
        error.httpCode in REJECTION_CODES &&
            IMAGE_WORDS.any { error.message.contains(it, ignoreCase = true) }

    private val REJECTION_CODES = setOf(400, 404, 415, 422, 500, 501)
    private val IMAGE_WORDS = listOf("image", "vision", "multimodal", "modalit")
}
