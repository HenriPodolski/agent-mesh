package com.webjected.agentmesh.data.mcp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.webjected.agentmesh.data.chat.ChatSessionManager
import com.webjected.agentmesh.data.worker.TaskNotificationManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Handles Approve / Deny actions tapped directly from the high-priority MCP Tool Approval
 * notification when Agent Mesh is backgrounded.
 */
@AndroidEntryPoint
class McpApprovalActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var chatSessionManager: ChatSessionManager

    @Inject
    lateinit var notificationManager: TaskNotificationManager

    override fun onReceive(context: Context, intent: Intent) {
        val callId = intent.getStringExtra(EXTRA_CALL_ID)?.takeIf { it.isNotBlank() } ?: return
        val decision = when (intent.action) {
            ACTION_APPROVE -> ToolApprovalDecision.APPROVE_ONCE
            ACTION_DENY -> ToolApprovalDecision.DENY
            else -> return
        }
        chatSessionManager.resolveToolApproval(callId, decision)
        notificationManager.cancelToolApprovalNotification()
    }

    companion object {
        const val ACTION_APPROVE = "com.webjected.agentmesh.action.MCP_APPROVE_TOOL"
        const val ACTION_DENY = "com.webjected.agentmesh.action.MCP_DENY_TOOL"
        const val EXTRA_CALL_ID = "extra_mcp_call_id"
    }
}
