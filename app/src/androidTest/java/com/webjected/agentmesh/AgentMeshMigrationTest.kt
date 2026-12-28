package com.webjected.agentmesh

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.webjected.agentmesh.data.local.db.AgentMeshDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Validates every incremental Room schema migration (1->2, 2->3, 3->4, 4->5, 5->6)
 * as well as the full 1->6 upgrade chain against exported schemas in `app/schemas`.
 */
@RunWith(AndroidJUnit4::class)
class AgentMeshMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        databaseClass = AgentMeshDatabase::class.java,
    )

    private fun seedV1Data(dbName: String) {
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                """
                INSERT INTO conversations (id, title, modelId, isPinned, isIncognito, sourceTaskId, createdAt, updatedAt)
                VALUES ('c1', 'Legacy Chat', 'openai::gpt-4o-mini', 1, 0, NULL, 1000, 2000)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO messages (id, conversationId, role, content, thinkingContent, thinkingSeconds, toolCallsJson, attachmentsJson, telemetry, tokensPerSecond, errorMessage, createdAt)
                VALUES ('m1', 'c1', 'assistant', 'Hello from v1', NULL, NULL, NULL, NULL, '42 tok', 18.5, NULL, 1500)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO scheduled_tasks (id, name, prompt, modelId, enabledMcpServerIdsJson, cadenceType, scheduleLabel, triggerHour, triggerMinute, triggerDayOfWeek, requireUnmeteredWifi, requireCharging, isActive, lastRunAt, lastRunStatus)
                VALUES ('t1', 'Morning Digest', 'Summarize updates', 'openai::gpt-4o-mini', '[]', 'DAILY', 'Daily at 08:00', 8, 0, NULL, 1, 0, 1, NULL, NULL)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO provider_configs (id, name, providerType, baseUrl, availableModelsJson, supportsCustomBaseUrl, isVerified, lastLatencyMs, sortOrder)
                VALUES ('openai', 'OpenAI', 'OPENAI_COMPATIBLE', 'https://api.openai.com/v1', '["gpt-4o-mini"]', 0, 1, 120, 0)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO mcp_servers (id, name, url, toolCount, enabled, isBuiltIn, permissionMode, cachedToolsJson)
                VALUES ('device_time', 'Device Time', 'mcp://android.builtin/time', 1, 1, 1, 'AUTO_READ_ONLY', '[]')
                """.trimIndent(),
            )
            close()
        }
    }

    @Test
    fun migrate1To2_addsErrorActionColumnsAndPreservesMessages() {
        val dbName = "migration-test-1-2"
        seedV1Data(dbName)

        val db = helper.runMigrationsAndValidate(dbName, 2, true, AgentMeshDatabase.MIGRATION_1_2)
        db.query("SELECT content, errorActionType, errorActionTarget FROM messages WHERE id = 'm1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Hello from v1", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
        }
        db.close()
    }

    @Test
    fun migrate2To3_appliesExpectedDefaultsAcrossTables() {
        val dbName = "migration-test-2-3"
        seedV1Data(dbName)
        helper.runMigrationsAndValidate(dbName, 2, true, AgentMeshDatabase.MIGRATION_1_2).close()

        val db = helper.runMigrationsAndValidate(dbName, 3, true, AgentMeshDatabase.MIGRATION_2_3)
        db.query("SELECT status FROM messages WHERE id = 'm1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("COMPLETED", c.getString(0))
        }
        db.query("SELECT deliveryMode, targetConversationId FROM scheduled_tasks WHERE id = 't1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("NEW_THREAD", c.getString(0))
            assertTrue(c.isNull(1))
        }
        db.query("SELECT allowSelfSignedTls, forceHttp11 FROM provider_configs WHERE id = 'openai'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertEquals(0, c.getInt(1))
        }
        db.query("SELECT serverInstructions FROM mcp_servers WHERE id = 'device_time'").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
        }
        db.close()
    }

    @Test
    fun migrate3To4_addsScheduleConfigJsonColumn() {
        val dbName = "migration-test-3-4"
        seedV1Data(dbName)
        helper.runMigrationsAndValidate(
            dbName,
            3,
            true,
            AgentMeshDatabase.MIGRATION_1_2,
            AgentMeshDatabase.MIGRATION_2_3,
        ).close()

        val db = helper.runMigrationsAndValidate(dbName, 4, true, AgentMeshDatabase.MIGRATION_3_4)
        db.query("SELECT name, scheduleConfigJson FROM scheduled_tasks WHERE id = 't1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Morning Digest", c.getString(0))
            assertTrue(c.isNull(1))
        }
        db.close()
    }

    @Test
    fun migrate4To5_addsAttachedFolderColumnsWithSafeDefaults() {
        val dbName = "migration-test-4-5"
        seedV1Data(dbName)
        helper.runMigrationsAndValidate(
            dbName,
            4,
            true,
            AgentMeshDatabase.MIGRATION_1_2,
            AgentMeshDatabase.MIGRATION_2_3,
            AgentMeshDatabase.MIGRATION_3_4,
        ).close()

        val db = helper.runMigrationsAndValidate(dbName, 5, true, AgentMeshDatabase.MIGRATION_4_5)
        db.query(
            """
            SELECT attachedFolderUri, attachedFolderName, attachedFolderReadOnly, attachedFolderTrusted, attachedFolderLoadAgentsMd
            FROM conversations WHERE id = 'c1'
            """.trimIndent(),
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
            assertTrue(c.isNull(1))
            assertEquals(0, c.getInt(2))
            assertEquals(0, c.getInt(3))
            assertEquals(1, c.getInt(4))
        }
        db.close()
    }

    @Test
    fun migrate5To6_addsGeneratedImagesAndImageCapableModelsColumns() {
        val dbName = "migration-test-5-6"
        seedV1Data(dbName)
        helper.runMigrationsAndValidate(
            dbName,
            5,
            true,
            AgentMeshDatabase.MIGRATION_1_2,
            AgentMeshDatabase.MIGRATION_2_3,
            AgentMeshDatabase.MIGRATION_3_4,
            AgentMeshDatabase.MIGRATION_4_5,
        ).close()

        val db = helper.runMigrationsAndValidate(dbName, 6, true, AgentMeshDatabase.MIGRATION_5_6)
        db.query("SELECT generatedImagesJson FROM messages WHERE id = 'm1'").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
        }
        db.query("SELECT imageCapableModelsJson FROM provider_configs WHERE id = 'openai'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("[]", c.getString(0))
        }
        db.close()
    }

    @Test
    fun migrateAll_1To6_opensCleanlyWithRoomDaos() = runBlocking {
        val dbName = "migration-test-all-1-6"
        seedV1Data(dbName)

        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val roomDb = Room.databaseBuilder(appContext, AgentMeshDatabase::class.java, dbName)
            .addMigrations(
                AgentMeshDatabase.MIGRATION_1_2,
                AgentMeshDatabase.MIGRATION_2_3,
                AgentMeshDatabase.MIGRATION_3_4,
                AgentMeshDatabase.MIGRATION_4_5,
                AgentMeshDatabase.MIGRATION_5_6,
            )
            .build()

        try {
            val conv = roomDb.conversationDao().getById("c1")
            assertEquals("Legacy Chat", conv?.title)
            assertTrue(conv?.isPinned == true)
            assertNull(conv?.attachedFolderUri)
            assertFalse(conv?.attachedFolderReadOnly == true)
            assertTrue(conv?.attachedFolderLoadAgentsMd == true)

            val msgs = roomDb.messageDao().getByConversationSync("c1")
            assertEquals(1, msgs.size)
            assertEquals("Hello from v1", msgs.first().content)
            assertEquals("COMPLETED", msgs.first().status)
            assertNull(msgs.first().generatedImagesJson)

            val task = roomDb.scheduledTaskDao().getTaskById("t1")
            assertEquals("Morning Digest", task?.name)
            assertEquals("NEW_THREAD", task?.deliveryMode)
            assertNull(task?.scheduleConfigJson)

            val providers = roomDb.providerConfigDao().observeAll().first()
            assertEquals(1, providers.size)
            assertEquals("[]", providers.first().imageCapableModelsJson)
            assertFalse(providers.first().allowSelfSignedTls)
            assertFalse(providers.first().forceHttp11)

            val servers = roomDb.mcpServerDao().observeAll().first()
            assertEquals(1, servers.size)
            assertNull(servers.first().serverInstructions)
        } finally {
            roomDb.close()
            appContext.deleteDatabase(dbName)
        }
    }
}
