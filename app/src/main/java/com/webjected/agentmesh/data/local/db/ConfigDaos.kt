package com.webjected.agentmesh.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderConfigDao {

    @Query("SELECT * FROM provider_configs ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<ProviderConfigEntity>>

    @Query("SELECT * FROM provider_configs ORDER BY sortOrder ASC")
    suspend fun getAllSync(): List<ProviderConfigEntity>

    @Query("SELECT * FROM provider_configs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProviderConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: ProviderConfigEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(configs: List<ProviderConfigEntity>)

    @Query("UPDATE provider_configs SET baseUrl = :baseUrl WHERE id = :id")
    suspend fun updateBaseUrl(id: String, baseUrl: String)

    @Query(
        """
        UPDATE provider_configs
        SET isVerified = :isVerified,
            availableModelsJson = :modelsJson,
            imageCapableModelsJson = :imageCapableModelsJson,
            lastLatencyMs = :latencyMs
        WHERE id = :id
        """,
    )
    suspend fun updateVerification(
        id: String,
        isVerified: Boolean,
        modelsJson: String,
        imageCapableModelsJson: String = "[]",
        latencyMs: Long?,
    )

    @Query("DELETE FROM provider_configs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM provider_configs")
    suspend fun deleteAll()
}

@Dao
interface McpServerDao {

    @Query("SELECT * FROM mcp_servers ORDER BY isBuiltIn DESC, name ASC")
    fun observeAll(): Flow<List<McpServerEntity>>

    @Query("SELECT * FROM mcp_servers")
    suspend fun getAllSync(): List<McpServerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(server: McpServerEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(servers: List<McpServerEntity>)

    @Query("UPDATE mcp_servers SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    /** Touches only what discovery learned, so a late refresh cannot undo an edit made meanwhile. */
    @Query(
        """
        UPDATE mcp_servers
        SET toolCount = :toolCount, cachedToolsJson = :cachedToolsJson, serverInstructions = :serverInstructions
        WHERE id = :id AND url = :url
        """,
    )
    suspend fun updateDiscovery(
        id: String,
        url: String,
        toolCount: Int,
        cachedToolsJson: String,
        serverInstructions: String?,
    )

    @Query("DELETE FROM mcp_servers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM mcp_servers")
    suspend fun deleteAll()
}

@Dao
interface LocalModelDao {

    @Query("SELECT * FROM local_models ORDER BY installed DESC, name ASC")
    fun observeAll(): Flow<List<LocalModelEntity>>

    @Query("SELECT * FROM local_models")
    suspend fun getAllSync(): List<LocalModelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: LocalModelEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(models: List<LocalModelEntity>)

    @Query("UPDATE local_models SET installed = :installed, localFilePath = :path WHERE id = :id")
    suspend fun setInstalled(id: String, installed: Boolean, path: String?)

    @Query("DELETE FROM local_models")
    suspend fun deleteAll()
}
