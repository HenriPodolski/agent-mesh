package com.webjected.agentmesh.data.chat

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Pure, JVM-testable lifecycle and branching helpers for [ChatSessionManager] streams.
 */
object StreamLifecyclePolicy {

    data class IncognitoEditPlan(
        val preservedHistory: List<IncognitoMessage>,
        val editedMessage: IncognitoMessage,
    )

    /**
     * Executes stream finalization (Room / incognito persistence and active stream cleanup)
     * in [NonCancellable] context so stopping a stream never aborts DB persistence or leaves
     * `activeStream` stuck in streaming mode.
     */
    suspend fun finalizeNonCancellably(block: suspend () -> Unit) {
        withContext(NonCancellable) {
            block()
        }
    }

    /**
     * Immediately flips `isStreaming` to `false` on stop while retaining partial content
     * until finalization commits to Room/state, preventing UI flicker.
     */
    fun markStopping(current: ActiveStreamState?): ActiveStreamState? =
        current?.copy(isStreaming = false)

    /**
     * Clears [current] only when it belongs to [assistantMessageId], preventing an older
     * cancelled coroutine's `finally` block from wiping out a newly launched turn.
     */
    fun clearIfMatching(
        current: ActiveStreamState?,
        assistantMessageId: String,
    ): ActiveStreamState? = if (current?.assistantMessageId == assistantMessageId) null else current

    fun planIncognitoEdit(
        messages: List<IncognitoMessage>,
        targetMessageId: String,
    ): IncognitoEditPlan? {
        val index = messages.indexOfFirst { it.id == targetMessageId }
        if (index < 0) return null
        return IncognitoEditPlan(
            preservedHistory = messages.take(index),
            editedMessage = messages[index],
        )
    }
}
