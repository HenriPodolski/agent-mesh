package com.webjected.agentmesh.di

import android.content.Context
import androidx.room.Room
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.attachments.AttachmentManager
import com.webjected.agentmesh.data.attachments.ChatPhotoStore
import com.webjected.agentmesh.data.billing.TipJarBillingManager
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.chat.ChatSessionManager
import com.webjected.agentmesh.data.export.AutoBackupScheduler
import com.webjected.agentmesh.data.export.DataExportManager
import com.webjected.agentmesh.data.images.GeneratedImageStore
import com.webjected.agentmesh.data.local.db.AgentMeshDatabase
import com.webjected.agentmesh.data.local.db.ConversationDao
import com.webjected.agentmesh.data.local.db.LocalModelDao
import com.webjected.agentmesh.data.local.db.McpServerDao
import com.webjected.agentmesh.data.local.db.MessageDao
import com.webjected.agentmesh.data.local.db.ProviderConfigDao
import com.webjected.agentmesh.data.local.db.ScheduledTaskDao
import com.webjected.agentmesh.data.local.llm.DeviceMemoryMonitor
import com.webjected.agentmesh.data.local.llm.LiteRtLmClient
import com.webjected.agentmesh.data.local.llm.LocalModelManager
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.TinkKeyVault
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.PlannedTasksMcpHandler
import com.webjected.agentmesh.data.mcp.StreamableHttpMcpTransport
import com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
import com.webjected.agentmesh.data.network.NetworkMonitor
import com.webjected.agentmesh.data.network.RedirectGuardInterceptor
import com.webjected.agentmesh.data.remote.auth.OpenRouterOAuthManager
import com.webjected.agentmesh.data.remote.llm.AnthropicLlmClient
import com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
import com.webjected.agentmesh.data.remote.llm.ImageGenerationClient
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import com.webjected.agentmesh.data.worker.TaskNotificationManager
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
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Provides
    @Singleton
    fun provideTolerantJson(
        @ApplicationContext context: Context,
        json: Json,
    ): TolerantJson = TolerantJson(
        quarantineDir = File(context.filesDir, "quarantine"),
        json = json,
    )

    @Provides
    @Singleton
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(HttpsEnforcementInterceptor())
        // Application interceptors only see the first URL, so both rules are also applied to each redirect hop.
        .addNetworkInterceptor(HttpsEnforcementInterceptor())
        .addNetworkInterceptor(
            RedirectGuardInterceptor { host -> context.getString(R.string.network_redirect_blocked, host) },
        )
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // Required for long-lived SSE streams
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AgentMeshDatabase =
        Room.databaseBuilder(
            context,
            AgentMeshDatabase::class.java,
            "agent_mesh.db",
        )
            .addMigrations(
                AgentMeshDatabase.MIGRATION_1_2,
                AgentMeshDatabase.MIGRATION_2_3,
                AgentMeshDatabase.MIGRATION_3_4,
                AgentMeshDatabase.MIGRATION_4_5,
                AgentMeshDatabase.MIGRATION_5_6,
            )
            .build()

    @Provides
    fun provideConversationDao(db: AgentMeshDatabase): ConversationDao = db.conversationDao()

    @Provides
    fun provideMessageDao(db: AgentMeshDatabase): MessageDao = db.messageDao()

    @Provides
    fun provideScheduledTaskDao(db: AgentMeshDatabase): ScheduledTaskDao = db.scheduledTaskDao()

    @Provides
    fun provideProviderConfigDao(db: AgentMeshDatabase): ProviderConfigDao = db.providerConfigDao()

    @Provides
    fun provideMcpServerDao(db: AgentMeshDatabase): McpServerDao = db.mcpServerDao()

    @Provides
    fun provideLocalModelDao(db: AgentMeshDatabase): LocalModelDao = db.localModelDao()

    @Provides
    @Singleton
    fun provideKeyVault(@ApplicationContext context: Context): KeyVault = TinkKeyVault(context)

    @Provides
    @Singleton
    fun provideSettingsDataStore(@ApplicationContext context: Context): SettingsDataStore =
        SettingsDataStore(context)

    @Provides
    @Singleton
    fun provideNetworkMonitor(@ApplicationContext context: Context): NetworkMonitor =
        NetworkMonitor(context)

    @Provides
    @Singleton
    fun provideAnthropicClient(okHttpClient: OkHttpClient, json: Json): AnthropicLlmClient =
        AnthropicLlmClient(okHttpClient, json)

    @Provides
    @Singleton
    fun provideOpenAiClient(okHttpClient: OkHttpClient, json: Json): OpenAiCompatibleLlmClient =
        OpenAiCompatibleLlmClient(okHttpClient, json)

    @Provides
    @Singleton
    fun provideEndpointAutoDetector(
        openAiClient: OpenAiCompatibleLlmClient,
        anthropicClient: AnthropicLlmClient,
    ): EndpointAutoDetector = EndpointAutoDetector(openAiClient, anthropicClient)

    @Provides
    @Singleton
    fun provideOpenRouterOAuthManager(okHttpClient: OkHttpClient, json: Json): OpenRouterOAuthManager =
        OpenRouterOAuthManager(okHttpClient, json)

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
    fun provideAttachmentManager(
        @ApplicationContext context: Context,
    ): AttachmentManager = AttachmentManager(context)

    @Provides
    @Singleton
    fun provideDeviceMemoryMonitor(
        @ApplicationContext context: Context,
    ): DeviceMemoryMonitor = DeviceMemoryMonitor(context)

    @Provides
    @Singleton
    fun provideLiteRtLmClient(
        @ApplicationContext context: Context,
        memoryMonitor: DeviceMemoryMonitor,
    ): LiteRtLmClient = LiteRtLmClient(context, memoryMonitor)

    @Provides
    @Singleton
    fun provideLocalModelManager(
        @ApplicationContext context: Context,
        localModelDao: LocalModelDao,
        liteRtLmClient: LiteRtLmClient,
        okHttpClient: OkHttpClient,
    ): LocalModelManager = LocalModelManager(context, localModelDao, liteRtLmClient, okHttpClient)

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
    fun provideAutoBackupScheduler(
        @ApplicationContext context: Context,
    ): AutoBackupScheduler = AutoBackupScheduler(context)

    @Provides
    @Singleton
    fun provideTipJarBillingManager(
        @ApplicationContext context: Context,
    ): TipJarBillingManager = TipJarBillingManager(context)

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

    @Provides
    @Singleton
    fun provideGeneratedImageStore(
        @ApplicationContext context: Context,
    ): GeneratedImageStore = GeneratedImageStore(context)

    @Provides
    @Singleton
    fun provideChatPhotoStore(
        @ApplicationContext context: Context,
    ): ChatPhotoStore = ChatPhotoStore(context.filesDir)

    @Provides
    @Singleton
    fun provideImageGenerationClient(
        okHttpClient: OkHttpClient,
        json: Json,
    ): ImageGenerationClient = ImageGenerationClient(okHttpClient, json)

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

    @Provides
    @Singleton
    fun provideDataExportManager(
        @ApplicationContext context: Context,
        database: AgentMeshDatabase,
        keyVault: KeyVault,
        settingsDataStore: SettingsDataStore,
        generatedImageStore: GeneratedImageStore,
        chatPhotoStore: ChatPhotoStore,
        localModelManager: LocalModelManager,
        tolerantJson: TolerantJson,
        json: Json,
    ): DataExportManager = DataExportManager(
        context = context,
        database = database,
        keyVault = keyVault,
        settingsDataStore = settingsDataStore,
        generatedImageStore = generatedImageStore,
        chatPhotoStore = chatPhotoStore,
        localModelManager = localModelManager,
        tolerantJson = tolerantJson,
        json = json,
    )
}
