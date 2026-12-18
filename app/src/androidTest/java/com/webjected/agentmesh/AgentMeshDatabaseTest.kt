package com.webjected.agentmesh

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.webjected.agentmesh.data.local.db.AgentMeshDatabase
import com.webjected.agentmesh.data.local.db.ConversationEntity
import com.webjected.agentmesh.data.local.db.MessageEntity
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
}
