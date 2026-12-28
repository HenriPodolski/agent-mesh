package com.webjected.agentmesh.di

import android.content.Context
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.local.db.ConversationDao
import com.webjected.agentmesh.data.local.db.McpServerDao
import com.webjected.agentmesh.data.local.db.ScheduledTaskDao
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.PlannedTasksMcpHandler
import com.webjected.agentmesh.data.mcp.StreamableHttpMcpTransport
import com.webjected.agentmesh.data.worker.TaskScheduler
import com.webjected.agentmesh.data.workspace.AttachedFolderMcpHandler
import com.webjected.agentmesh.data.workspace.ChatWorkspaceController
import com.webjected.agentmesh.data.workspace.SafFolderWorkspaceEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object McpAndToolsModule {

    @Provides
    @Singleton
    fun provideStreamableHttpMcpTransport(
        okHttpClient: OkHttpClient,
        json: Json,
    ): StreamableHttpMcpTransport = StreamableHttpMcpTransport(okHttpClient, json)

    @Provides
    @Singleton
    fun provideDeviceBrowserController(
        @ApplicationContext context: Context,
        settingsDataStore: SettingsDataStore,
        json: Json,
    ): DeviceBrowserController = DeviceBrowserController(context, settingsDataStore, json)

    @Provides
    @Singleton
    fun providePlannedTasksMcpHandler(
        scheduledTaskDao: ScheduledTaskDao,
        mcpServerDao: McpServerDao,
        settingsDataStore: SettingsDataStore,
        taskScheduler: TaskScheduler,
        json: Json,
    ): PlannedTasksMcpHandler = PlannedTasksMcpHandler(
        scheduledTaskDao = scheduledTaskDao,
        mcpServerDao = mcpServerDao,
        settingsDataStore = settingsDataStore,
        taskScheduler = taskScheduler,
        json = json,
    )

    @Provides
    @Singleton
    fun provideLocalMcpToolProvider(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
        browserController: DeviceBrowserController,
        plannedTasksHandler: PlannedTasksMcpHandler,
        json: Json,
    ): LocalMcpToolProvider = LocalMcpToolProvider(
        context = context,
        okHttpClient = okHttpClient,
        browserController = browserController,
        plannedTasksHandler = plannedTasksHandler,
        json = json,
    )

    @Provides
    @Singleton
    fun provideMcpManager(
        mcpServerDao: McpServerDao,
        keyVault: KeyVault,
        localProvider: LocalMcpToolProvider,
        remoteTransport: StreamableHttpMcpTransport,
        tolerantJson: TolerantJson,
        json: Json,
    ): McpManager = McpManager(
        mcpServerDao = mcpServerDao,
        keyVault = keyVault,
        localProvider = localProvider,
        remoteTransport = remoteTransport,
        tolerantJson = tolerantJson,
        json = json,
    )

    @Provides
    @Singleton
    fun provideSafFolderWorkspaceEngine(
        @ApplicationContext context: Context,
    ): SafFolderWorkspaceEngine = SafFolderWorkspaceEngine(context)

    @Provides
    @Singleton
    fun provideAttachedFolderMcpHandler(
        workspaceEngine: SafFolderWorkspaceEngine,
        json: Json,
    ): AttachedFolderMcpHandler = AttachedFolderMcpHandler(workspaceEngine, json)

    @Provides
    @Singleton
    fun provideChatWorkspaceController(
        workspaceEngine: SafFolderWorkspaceEngine,
        conversationDao: ConversationDao,
        settingsDataStore: SettingsDataStore,
    ): ChatWorkspaceController = ChatWorkspaceController(
        workspaceEngine = workspaceEngine,
        conversationDao = conversationDao,
        settingsDataStore = settingsDataStore,
    )
}
