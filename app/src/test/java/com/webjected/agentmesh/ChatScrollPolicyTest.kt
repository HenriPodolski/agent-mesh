package com.webjected.agentmesh

import com.webjected.agentmesh.ui.chat.ChatScrollPolicy
import com.webjected.agentmesh.ui.chat.ChatScrollSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScrollPolicyTest {

    @Test
    fun bottomAnchorIndex_targetsSentinelPastLastMessage() {
        assertEquals(0, ChatScrollPolicy.bottomAnchorIndex(0))
        assertEquals(1, ChatScrollPolicy.bottomAnchorIndex(1))
        assertEquals(5, ChatScrollPolicy.bottomAnchorIndex(5))
    }

    @Test
    fun userScrollingUpAwayFromBottom_pausesAutoFollow() {
        // Positive deltaY in NestedScrollConnection means finger dragged downward -> scrolling content upward
        assertTrue(ChatScrollPolicy.shouldPauseAutoFollowOnUserScroll(deltaY = 12f))
        assertTrue(ChatScrollPolicy.shouldPauseAutoFollowOnUserScroll(deltaY = 0.5f))
        // Dragging finger upward (scrolling toward bottom) or stationary must NOT pause auto-follow
        assertFalse(ChatScrollPolicy.shouldPauseAutoFollowOnUserScroll(deltaY = 0f))
        assertFalse(ChatScrollPolicy.shouldPauseAutoFollowOnUserScroll(deltaY = -18f))
    }

    @Test
    fun shouldSnapToBottom_onlyWhenAutoFollowActiveAndScrollableAndNotAnimating() {
        val base = ChatScrollSnapshot(
            messageCount = 4,
            lastMessageContentKey = 120,
            lastMessageToolCount = 0,
            pendingApprovalId = null,
            canScrollForward = true,
            viewportEndOffset = 1800,
            autoFollow = true,
            isAnimatingJump = false,
        )

        assertTrue(ChatScrollPolicy.shouldSnapToBottom(base))
        assertFalse(ChatScrollPolicy.shouldSnapToBottom(base.copy(autoFollow = false)))
        assertFalse(ChatScrollPolicy.shouldSnapToBottom(base.copy(canScrollForward = false)))
        assertFalse(ChatScrollPolicy.shouldSnapToBottom(base.copy(isAnimatingJump = true)))
        assertFalse(ChatScrollPolicy.shouldSnapToBottom(base.copy(messageCount = 0)))
    }

    @Test
    fun shouldResumeAutoFollow_onlyWhenAtAbsoluteBottom() {
        assertTrue(ChatScrollPolicy.shouldResumeAutoFollow(canScrollForward = false))
        assertFalse(ChatScrollPolicy.shouldResumeAutoFollow(canScrollForward = true))
    }
}
