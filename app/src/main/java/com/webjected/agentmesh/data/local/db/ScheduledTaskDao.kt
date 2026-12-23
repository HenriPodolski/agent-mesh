package com.webjected.agentmesh.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduledTaskDao {

    @Query("SELECT * FROM scheduled_tasks ORDER BY isActive DESC, name ASC")
    fun observeAllTasks(): Flow<List<ScheduledTaskEntity>>

    @Query("SELECT * FROM scheduled_tasks ORDER BY name ASC")
    suspend fun getAllTasksSync(): List<ScheduledTaskEntity>

    @Query("SELECT * FROM scheduled_tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: String): ScheduledTaskEntity?

    // Not REPLACE: that deletes the old row first and cascades to its run history.
    @Upsert
    suspend fun upsertTask(task: ScheduledTaskEntity)

    @Query("UPDATE scheduled_tasks SET isActive = :isActive, lastRunStatus = :status WHERE id = :id")
    suspend fun setActive(id: String, isActive: Boolean, status: String?)

    @Query("UPDATE scheduled_tasks SET lastRunAt = :lastRunAt, lastRunStatus = :status WHERE id = :id")
    suspend fun updateRunStatus(id: String, lastRunAt: Long, status: String)

    @Query("UPDATE scheduled_tasks SET targetConversationId = :conversationId WHERE id = :id")
    suspend fun setTargetConversation(id: String, conversationId: String)

    @Query("DELETE FROM scheduled_tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    @Query("DELETE FROM scheduled_tasks")
    suspend fun deleteAllTasks()

    @Query("SELECT * FROM task_run_logs ORDER BY executedAt DESC")
    fun observeAllLogs(): Flow<List<TaskRunLogEntity>>

    @Query("SELECT * FROM task_run_logs WHERE taskId = :taskId ORDER BY executedAt DESC LIMIT 20")
    fun observeLogsForTask(taskId: String): Flow<List<TaskRunLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: TaskRunLogEntity)

    @Query("DELETE FROM task_run_logs")
    suspend fun deleteAllLogs()
}
