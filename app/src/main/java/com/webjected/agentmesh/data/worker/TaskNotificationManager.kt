package com.webjected.agentmesh.data.worker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.webjected.agentmesh.MainActivity
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.chat.ChatStreamingService
import com.webjected.agentmesh.data.mcp.McpApprovalActionReceiver
import com.webjected.agentmesh.data.mcp.PendingToolApproval
import com.webjected.agentmesh.data.text.AppText

class TaskNotificationManager(
    private val context: Context,
) {
    init {
        ensureChannels()
    }

    fun ensureChannels() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_TASK_RESULTS,
                AppText.get(R.string.channel_task_results),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = AppText.get(R.string.channel_task_results_desc)
            },
            NotificationChannel(
                CHANNEL_TASK_RUNNING,
                AppText.get(R.string.channel_task_running),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = AppText.get(R.string.channel_task_running_desc)
            },
            NotificationChannel(
                CHANNEL_MODEL_DOWNLOADS,
                AppText.get(R.string.channel_downloads),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = AppText.get(R.string.channel_downloads_desc)
            },
            NotificationChannel(
                CHANNEL_CHAT_STREAMING,
                AppText.get(R.string.channel_chat),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = AppText.get(R.string.channel_chat_desc)
                setSound(null, null)
                enableVibration(false)
            },
            NotificationChannel(
                CHANNEL_MCP_APPROVALS,
                AppText.get(R.string.channel_approvals),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = AppText.get(R.string.channel_approvals_desc)
            },
        )
        nm.createNotificationChannels(channels)
    }

    fun buildChatStreamingNotification(
        modelName: String,
        statusText: String,
        conversationId: String?,
        isAwaitingApproval: Boolean,
    ): Notification {
        ensureChannels()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!conversationId.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_CONVERSATION_ID, conversationId)
            }
        }
        val openPending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_CHAT_STREAMING,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(context, ChatStreamingService::class.java).apply {
            action = ChatStreamingService.ACTION_STOP_GENERATION
        }
        val stopPending = PendingIntent.getService(
            context,
            NOTIFICATION_ID_CHAT_STREAMING + 1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val shortChip = AppText.get(if (isAwaitingApproval) R.string.action_approve else R.string.notif_chip_writing)
        val builder = NotificationCompat.Builder(context, CHANNEL_CHAT_STREAMING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(if (isAwaitingApproval) AppText.get(R.string.notif_approval_title, modelName) else modelName)
            .setContentText(statusText)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(!isAwaitingApproval)
            .setOnlyAlertOnce(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(shortChip)
            .setContentIntent(openPending)
            .addAction(0, AppText.get(R.string.action_stop), stopPending)
            .setProgress(0, 0, !isAwaitingApproval)

        return builder.build()
    }

    fun showToolApprovalNotification(approval: PendingToolApproval) {
        ensureChannels()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CONVERSATION_ID, approval.conversationId)
        }
        val openPending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_MCP_APPROVAL,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val approveIntent = Intent(context, McpApprovalActionReceiver::class.java).apply {
            action = McpApprovalActionReceiver.ACTION_APPROVE
            putExtra(McpApprovalActionReceiver.EXTRA_CALL_ID, approval.callId)
        }
        val approvePending = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID_MCP_APPROVAL + 1,
            approveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val denyIntent = Intent(context, McpApprovalActionReceiver::class.java).apply {
            action = McpApprovalActionReceiver.ACTION_DENY
            putExtra(McpApprovalActionReceiver.EXTRA_CALL_ID, approval.callId)
        }
        val denyPending = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID_MCP_APPROVAL + 2,
            denyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (approval.isDestructive) {
            AppText.get(R.string.notif_approve_destructive)
        } else {
            AppText.get(R.string.notif_approve_tool, approval.toolName)
        }
        val body = "${approval.serverName} · ${approval.argumentsJson.take(180)}"

        val notification = NotificationCompat.Builder(context, CHANNEL_MCP_APPROVALS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(false)
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, AppText.get(R.string.action_approve), approvePending)
            .addAction(0, AppText.get(R.string.action_deny), denyPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_MCP_APPROVAL, notification)
        }
    }

    fun cancelToolApprovalNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_MCP_APPROVAL)
        }
    }

    fun buildTaskRunningNotification(taskName: String): Notification {
        ensureChannels()
        return NotificationCompat.Builder(context, CHANNEL_TASK_RUNNING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(AppText.get(R.string.notif_task_running))
            .setContentText(taskName)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .build()
    }

    fun buildModelDownloadNotification(
        modelName: String,
        progressPercent: Int,
        detail: String = "",
    ): Notification {
        ensureChannels()
        val indeterminate = progressPercent < 0
        return NotificationCompat.Builder(context, CHANNEL_MODEL_DOWNLOADS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(AppText.get(R.string.notif_downloading, modelName))
            .setContentText(
                detail.ifBlank {
                    if (indeterminate) AppText.get(R.string.download_connecting) else "$progressPercent%"
                },
            )
            .setOngoing(true)
            .setSilent(true)
            .setProgress(100, progressPercent.coerceIn(0, 100), indeterminate)
            .build()
    }

    fun showTaskResultNotification(
        taskId: String,
        taskName: String,
        summary: String,
        isError: Boolean,
        conversationId: String?,
    ) {
        ensureChannels()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!conversationId.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_CONVERSATION_ID, conversationId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            taskId.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (isError) AppText.get(R.string.notif_task_failed, taskName) else taskName
        val notification = NotificationCompat.Builder(context, CHANNEL_TASK_RESULTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(summary.take(160))
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary.take(600)))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(
                NOTIFICATION_RESULT_BASE + (taskId.hashCode() and 0x0FFF),
                notification,
            )
        }
    }

    fun showBrowserRequiresForegroundNotification(
        taskId: String,
        taskName: String,
    ) {
        ensureChannels()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (taskId + "_fg_browser").hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = AppText.get(R.string.notif_browser_body, taskName)
        val notification = NotificationCompat.Builder(context, CHANNEL_TASK_RESULTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(AppText.get(R.string.notif_browser_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(
                NOTIFICATION_BROWSER_FG_BASE + (taskId.hashCode() and 0x0FFF),
                notification,
            )
        }
    }

    companion object {
        const val CHANNEL_TASK_RESULTS = "agent_mesh_task_results"
        const val CHANNEL_TASK_RUNNING = "agent_mesh_task_running"
        const val CHANNEL_MODEL_DOWNLOADS = "agent_mesh_model_downloads"
        const val CHANNEL_CHAT_STREAMING = "agent_mesh_chat_streaming"
        const val CHANNEL_MCP_APPROVALS = "agent_mesh_mcp_approvals"

        const val EXTRA_OPEN_CONVERSATION_ID = "extra_open_conversation_id"

        const val NOTIFICATION_ID_CHAT_STREAMING = 4050
        const val NOTIFICATION_ID_MCP_APPROVAL = 4060
        const val NOTIFICATION_ID_TASK_RUNNING = 4100
        const val NOTIFICATION_ID_MODEL_DOWNLOAD = 4200
        private const val NOTIFICATION_RESULT_BASE = 5000
        private const val NOTIFICATION_BROWSER_FG_BASE = 6000
    }
}
