package com.webjected.agentmesh.data.chat

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.worker.TaskNotificationManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Lightweight ForegroundService (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`) active ONLY while
 * [ChatSessionManager] has an active LLM stream or pending MCP tool approval.
 * Keeps long-running streams alive when the user switches apps and automatically stops itself
 * once generation finishes, errors, or is cancelled.
 */
@AndroidEntryPoint
class ChatStreamingService : Service() {

    @Inject
    lateinit var chatSessionManager: ChatSessionManager

    @Inject
    lateinit var notificationManager: TaskNotificationManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_GENERATION) {
            chatSessionManager.stopStreaming()
            stopSelfSafely()
            return START_NOT_STICKY
        }

        val initialModel = intent?.getStringExtra(EXTRA_MODEL_NAME).orEmpty()
        val initialConvId = intent?.getStringExtra(EXTRA_CONVERSATION_ID)

        promoteForeground(
            notification = notificationManager.buildChatStreamingNotification(
                modelName = initialModel.ifBlank { "Agent Mesh" },
                statusText = AppText.get(R.string.chat_generating),
                conversationId = initialConvId,
                isAwaitingApproval = false,
            ),
        )

        if (observerJob == null) {
            observerJob = serviceScope.launch {
                combine(
                    chatSessionManager.activeStream,
                    chatSessionManager.pendingApproval,
                ) { stream, approval -> stream to approval }
                    .collect { (stream, approval) ->
                        if (stream == null && approval == null) {
                            stopSelfSafely()
                        } else if (approval != null) {
                            promoteForeground(
                                notification = notificationManager.buildChatStreamingNotification(
                                    modelName = approval.serverName,
                                    statusText = AppText.get(R.string.notif_approve_tool, approval.toolName),
                                    conversationId = approval.conversationId,
                                    isAwaitingApproval = true,
                                ),
                            )
                        } else if (stream != null) {
                            val activeTool = stream.toolCalls.lastOrNull { it.status == "RUNNING" }
                            val status = when {
                                activeTool != null -> AppText.get(R.string.notif_running_tool, activeTool.toolName)
                                stream.content.isNotBlank() -> AppText.get(R.string.label_tokens, stream.content.length / 4)
                                stream.thinkingContent.isNotBlank() -> AppText.get(R.string.export_reasoning) + "…"
                                else -> AppText.get(R.string.chat_generating)
                            }
                            promoteForeground(
                                notification = notificationManager.buildChatStreamingNotification(
                                    modelName = stream.modelDisplayName.ifBlank { "Agent Mesh" },
                                    statusText = status,
                                    conversationId = stream.conversationId,
                                    isAwaitingApproval = false,
                                ),
                            )
                        }
                    }
            }
        }

        return START_NOT_STICKY
    }

    private fun promoteForeground(notification: android.app.Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                TaskNotificationManager.NOTIFICATION_ID_CHAT_STREAMING,
                notification,
                fgsType,
            )
        }
    }

    private fun stopSelfSafely() {
        observerJob?.cancel()
        observerJob = null
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.webjected.agentmesh.action.START_CHAT_STREAM"
        const val ACTION_STOP_GENERATION = "com.webjected.agentmesh.action.STOP_CHAT_STREAM"
        const val EXTRA_MODEL_NAME = "extra_model_name"
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"

        fun start(context: Context, conversationId: String, modelDisplayName: String) {
            val intent = Intent(context, ChatStreamingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CONVERSATION_ID, conversationId)
                putExtra(EXTRA_MODEL_NAME, modelDisplayName)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
