package com.webjected.agentmesh.ui.chat

/**
 * Immutable snapshot of chat list metrics used to decide whether auto-follow should snap
 * to the bottom anchor sentinel without fighting user scroll gestures or active animations.
 */
data class ChatScrollSnapshot(
    val messageCount: Int,
    val lastMessageContentKey: Int,
    val lastMessageToolCount: Int,
    val pendingApprovalId: String?,
    val canScrollForward: Boolean,
    val viewportEndOffset: Int,
    val autoFollow: Boolean,
    val isAnimatingJump: Boolean,
)

/**
 * Pure, framework-free scroll policy for [ActiveChatScreen].
 *
 * Why a bottom sentinel item: `LazyListState.scrollToItem(lastMessageIndex)` aligns the *top*
 * edge of the last message with the top of the viewport, leaving tall responses clipped below
 * the fold and snapping backward during token streaming. Targeting a 1.dp sentinel item at index
 * `messageCount` guarantees Compose clamps the viewport flush to the absolute bottom of the list.
 */
object ChatScrollPolicy {
    const val BOTTOM_ANCHOR_KEY: String = "__chat_bottom_anchor__"

    fun bottomAnchorIndex(messageCount: Int): Int = messageCount.coerceAtLeast(0)

    /**
     * In Compose `NestedScrollConnection.onPreScroll`, dragging a finger downward to scroll
     * upward toward earlier messages produces a positive `available.y`.
     */
    fun shouldPauseAutoFollowOnUserScroll(deltaY: Float): Boolean = deltaY > 0f

    fun shouldResumeAutoFollow(canScrollForward: Boolean): Boolean = !canScrollForward

    fun shouldSnapToBottom(snapshot: ChatScrollSnapshot): Boolean =
        snapshot.autoFollow &&
            !snapshot.isAnimatingJump &&
            snapshot.messageCount > 0 &&
            snapshot.canScrollForward
}
