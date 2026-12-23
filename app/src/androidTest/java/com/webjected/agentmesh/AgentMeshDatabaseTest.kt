package com.webjected.agentmesh

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.webjected.agentmesh.data.local.db.AgentMeshDatabase
import com.webjected.agentmesh.data.local.db.ConversationEntity
import com.webjected.agentmesh.data.local.db.MessageEntity
import com.webjected.agentmesh.data.local.db.ScheduledTaskEntity
import com.webjected.agentmesh.data.local.db.TaskRunLogEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentMeshDatabaseTest {

    private lateinit var db: AgentMeshDatabase

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AgentMeshDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun ftsSearch_matchesMessageBodyAndCascadeDeletes() = runBlocking {
        val conv = ConversationEntity(
            id = "c1",
            title = "Architecture Review",
            modelId = "anthropic::claude-sonnet-4-20250514",
            createdAt = 1000L,
            updatedAt = 1000L,
        )
        db.conversationDao().upsert(conv)
        db.messageDao().upsert(
            MessageEntity(
                id = "m1",
                conversationId = "c1",
                role = "user",
                content = "Check Tink AES256 encryption with Room FTS4",
                createdAt = 1001L,
            ),
        )

        val searchResults = db.conversationDao().search(likeQuery = "Tink", ftsQuery = "Tink*").first()
        assertEquals(1, searchResults.size)
        assertEquals("c1", searchResults.first().id)

        db.conversationDao().deleteById("c1")
        val remainingMessages = db.messageDao().getByConversationSync("c1")
        assertTrue(remainingMessages.isEmpty())
    }

    @Test
    fun search_worksWhenSomeTitlesDoNotMatch() = runBlocking {
        fun conversation(id: String, title: String) =
            ConversationEntity(id = id, title = title, modelId = "m", createdAt = 1L, updatedAt = 1L)
        db.conversationDao().upsert(conversation("c1", "Holiday"))
        db.conversationDao().upsert(conversation("c2", "Recipes"))
        db.messageDao().upsert(
            MessageEntity(id = "m1", conversationId = "c2", role = "user", content = "holiday cookies", createdAt = 2L),
        )

        suspend fun find(q: String) = db.conversationDao().search(q, "$q*").first().map { it.id }.toSet()
        assertEquals(setOf("c1", "c2"), find("holi"))
        assertEquals(setOf("c2"), find("cook"))
        assertEquals(emptySet<String>(), find("zzz"))
    }

    @Test
    fun upsert_keepsMessagesAndRunHistory() = runBlocking {
        val conv = ConversationEntity(id = "c1", title = "A", modelId = "m", createdAt = 1L, updatedAt = 1L)
        db.conversationDao().upsert(conv)
        db.messageDao().upsert(
            MessageEntity(id = "m1", conversationId = "c1", role = "user", content = "hi", createdAt = 2L),
        )
        db.conversationDao().upsert(conv.copy(title = "B"))
        assertEquals(1, db.messageDao().getByConversationSync("c1").size)

        val task = ScheduledTaskEntity(
            id = "t1",
            name = "Task",
            prompt = "p",
            modelId = "m",
            enabledMcpServerIdsJson = "[]",
            cadenceType = "DAILY",
            scheduleLabel = "Daily",
            triggerHour = 8,
            triggerMinute = 0,
        )
        val dao = db.scheduledTaskDao()
        dao.upsertTask(task)
        dao.insertLog(
            TaskRunLogEntity(
                id = "l1",
                taskId = "t1",
                conversationId = null,
                triggerType = "MANUAL",
                status = "SUCCESS",
                durationMs = 1L,
                executedAt = 3L,
            ),
        )
        dao.upsertTask(task.copy(isActive = false))
        assertEquals(1, dao.observeAllLogs().first().size)
        assertEquals(false, dao.getTaskById("t1")?.isActive)
    }
}
