package com.webjected.agentmesh

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.webjected.agentmesh.data.chat.ChatSessionManager
import com.webjected.agentmesh.data.remote.auth.OpenRouterOAuthManager
import com.webjected.agentmesh.data.worker.TaskNotificationManager
import com.webjected.agentmesh.ui.AgentMeshApp
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var openRouterOAuthManager: OpenRouterOAuthManager

    @Inject
    lateinit var chatSessionManager: ChatSessionManager

    private var deepLinkConversationId by mutableStateOf<String?>(null)

    override fun onStart() {
        super.onStart()
        chatSessionManager.setAppInForeground(true)
    }

    override fun onStop() {
        super.onStop()
        chatSessionManager.setAppInForeground(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only process the launch intent on initial creation so configuration changes (e.g. rotation)
        // never replay consumed OAuth redirect codes or notification deep links.
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        enableEdgeToEdge()
        setContent {
            AgentMeshApp(
                deepLinkConversationId = deepLinkConversationId,
                onConsumeDeepLink = { deepLinkConversationId = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (openRouterOAuthManager.handleRedirectUri(intent.data)) {
            intent.data = null
        }
        val openConvId = intent.getStringExtra(TaskNotificationManager.EXTRA_OPEN_CONVERSATION_ID)
        if (!openConvId.isNullOrBlank()) {
            deepLinkConversationId = openConvId
            intent.removeExtra(TaskNotificationManager.EXTRA_OPEN_CONVERSATION_ID)
        }
    }
}
