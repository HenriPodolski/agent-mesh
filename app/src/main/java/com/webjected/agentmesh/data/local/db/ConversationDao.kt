package com.webjected.agentmesh.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {

    @Query(
        """
        SELECT * FROM conversations
        WHERE isIncognito = 0
        ORDER BY isPinned DESC, updatedAt DESC
        """,
    )
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query(
        """
        SELECT DISTINCT c.* FROM conversations c
        LEFT JOIN messages m ON m.conversationId = c.id
        LEFT JOIN messages_fts fts ON m.rowid = fts.rowid
        WHERE c.isIncognito = 0
          AND (c.title LIKE '%' || :likeQuery || '%' OR fts.content MATCH :ftsQuery)
        ORDER BY c.isPinned DESC, c.updatedAt DESC
        """,
    )
    fun search(likeQuery: String, ftsQuery: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE isIncognito = 0 ORDER BY updatedAt DESC")
    suspend fun getAllSync(): List<ConversationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conversation: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTitle(id: String, title: String, updatedAt: Long)

    @Query("UPDATE conversations SET isPinned = :isPinned WHERE id = :id")
    suspend fun setPinned(id: String, isPinned: Boolean)

    @Query("UPDATE conversations SET modelId = :modelId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateModelAndTimestamp(id: String, modelId: String, updatedAt: Long)

    @Query(
        """
        UPDATE conversations
        SET attachedFolderUri = :folderUri,
            attachedFolderName = :folderName,
            attachedFolderReadOnly = :readOnly,
            attachedFolderTrusted = :trusted,
            attachedFolderLoadAgentsMd = :loadAgentsMd,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateAttachedFolder(
        id: String,
        folderUri: String?,
        folderName: String?,
        readOnly: Boolean,
        trusted: Boolean,
        loadAgentsMd: Boolean,
        updatedAt: Long,
    )

    @Query("SELECT COUNT(*) FROM conversations WHERE attachedFolderUri = :folderUri")
    suspend fun countByAttachedFolderUri(folderUri: String): Int

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()
}
