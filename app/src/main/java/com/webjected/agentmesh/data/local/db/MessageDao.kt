package com.webjected.agentmesh.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    fun observeByConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    suspend fun getByConversationSync(conversationId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Query(
        """
        UPDATE messages
        SET content = :content,
            thinkingContent = :thinkingContent,
            thinkingSeconds = :thinkingSeconds,
            toolCallsJson = :toolCallsJson,
            generatedImagesJson = :generatedImagesJson,
            telemetry = :telemetry,
            tokensPerSecond = :tokensPerSecond,
            errorMessage = :errorMessage,
            errorActionType = :errorActionType,
            errorActionTarget = :errorActionTarget,
            status = :status
        WHERE id = :id
        """,
    )
    suspend fun updateContent(
        id: String,
        content: String,
        thinkingContent: String?,
        thinkingSeconds: Int?,
        toolCallsJson: String? = null,
        generatedImagesJson: String? = null,
        telemetry: String,
        tokensPerSecond: Float?,
        errorMessage: String?,
        errorActionType: String? = null,
        errorActionTarget: String? = null,
        status: String = "COMPLETED",
    )

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND createdAt >= :fromTimestamp")
    suspend fun getFromTimestamp(conversationId: String, fromTimestamp: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE status = 'STREAMING'")
    suspend fun getInterruptedStreamingMessages(): List<MessageEntity>

    @Query(
        """
        UPDATE messages
        SET status = :status,
            errorMessage = :errorMessage,
            errorActionType = :errorActionType,
            errorActionTarget = :errorActionTarget
        WHERE id = :id
        """,
    )
    suspend fun markInterruptedStreamRecovered(
        id: String,
        status: String,
        errorMessage: String,
        errorActionType: String?,
        errorActionTarget: String? = null,
    )

    @Query("UPDATE messages SET status = 'ABORTED' WHERE status = 'STREAMING'")
    suspend fun markInterruptedStreamsAborted()

    @Query("DELETE FROM messages WHERE conversationId = :conversationId AND createdAt >= :fromTimestamp")
    suspend fun deleteFromTimestamp(conversationId: String, fromTimestamp: Long)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM messages")
    suspend fun deleteAll()
}
