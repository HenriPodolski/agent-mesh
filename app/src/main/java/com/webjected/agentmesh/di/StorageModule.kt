package com.webjected.agentmesh.di

import android.content.Context
import androidx.room.Room
import com.webjected.agentmesh.data.attachments.AttachmentManager
import com.webjected.agentmesh.data.attachments.ChatPhotoStore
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
import com.webjected.agentmesh.data.local.llm.LocalModelManager
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.TinkKeyVault
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {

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
    fun provideAttachmentManager(@ApplicationContext context: Context): AttachmentManager =
        AttachmentManager(context)

    @Provides
    @Singleton
    fun provideGeneratedImageStore(@ApplicationContext context: Context): GeneratedImageStore =
        GeneratedImageStore(context)

    @Provides
    @Singleton
    fun provideChatPhotoStore(@ApplicationContext context: Context): ChatPhotoStore =
        ChatPhotoStore(context.filesDir)

    @Provides
    @Singleton
    fun provideAutoBackupScheduler(@ApplicationContext context: Context): AutoBackupScheduler =
        AutoBackupScheduler(context)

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
