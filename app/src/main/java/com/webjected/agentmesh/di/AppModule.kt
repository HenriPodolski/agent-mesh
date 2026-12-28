package com.webjected.agentmesh.di

import android.content.Context
import com.webjected.agentmesh.data.attachments.ChatPhotoStore
import com.webjected.agentmesh.data.billing.TipJarBillingManager
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.chat.ChatSessionManager
import com.webjected.agentmesh.data.images.GeneratedImageStore
import com.webjected.agentmesh.data.local.db.ConversationDao
import com.webjected.agentmesh.data.local.db.LocalModelDao
import com.webjected.agentmesh.data.local.db.MessageDao
import com.webjected.agentmesh.data.local.db.ProviderConfigDao
import com.webjected.agentmesh.data.local.llm.LiteRtLmClient
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.remote.llm.AnthropicLlmClient
import com.webjected.agentmesh.data.remote.llm.ImageGenerationClient
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import com.webjected.agentmesh.data.worker.TaskNotificationManager
import com.webjected.agentmesh.data.worker.TaskScheduler
import com.webjected.agentmesh.data.workspace.AttachedFolderMcpHandler
import com.webjected.agentmesh.data.workspace.ChatWorkspaceController
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

/**
 * Application-level orchestration bindings (chat session coordinator, scheduling, billing).
 * Focused infrastructure bindings live in [StorageModule], [NetworkAndLlmModule], and [McpAndToolsModule].
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideTaskNotificationManager(
        @ApplicationContext context: Context,
    ): TaskNotificationManager = TaskNotificationManager(context)

    @Provides
    @Singleton
    fun provideTaskScheduler(
        @ApplicationContext context: Context,
        json: Json,
    ): TaskScheduler = TaskScheduler(context, json)

    @Provides
    @Singleton
    fun provideTipJarBillingManager(
        @ApplicationContext context: Context,
    ): TipJarBillingManager = TipJarBillingManager(context)

    @Provides
    @Singleton
    fun provideChatSessionManager(
        @ApplicationContext context: Context,
        conversationDao: ConversationDao,
        messageDao: MessageDao,
        providerConfigDao: ProviderConfigDao,
        localModelDao: LocalModelDao,
        keyVault: KeyVault,
        settingsDataStore: SettingsDataStore,
        mcpManager: McpManager,
        anthropicClient: AnthropicLlmClient,
        openAiClient: OpenAiCompatibleLlmClient,
        imageGenerationClient: ImageGenerationClient,
        generatedImageStore: GeneratedImageStore,
        chatPhotoStore: ChatPhotoStore,
        liteRtLmClient: LiteRtLmClient,
        notificationManager: TaskNotificationManager,
        browserController: DeviceBrowserController,
        workspaceController: ChatWorkspaceController,
        attachedFolderMcpHandler: AttachedFolderMcpHandler,
        tolerantJson: TolerantJson,
        json: Json,
    ): ChatSessionManager = ChatSessionManager(
        appContext = context,
        conversationDao = conversationDao,
        messageDao = messageDao,
        providerConfigDao = providerConfigDao,
        localModelDao = localModelDao,
        keyVault = keyVault,
        settingsDataStore = settingsDataStore,
        mcpManager = mcpManager,
        anthropicClient = anthropicClient,
        openAiClient = openAiClient,
        imageGenerationClient = imageGenerationClient,
        generatedImageStore = generatedImageStore,
        chatPhotoStore = chatPhotoStore,
        liteRtLmClient = liteRtLmClient,
        notificationManager = notificationManager,
        browserController = browserController,
        workspaceController = workspaceController,
        attachedFolderMcpHandler = attachedFolderMcpHandler,
        tolerantJson = tolerantJson,
        json = json,
    )
}
