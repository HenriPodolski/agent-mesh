package com.webjected.agentmesh

import com.webjected.agentmesh.data.local.db.DatabaseSeeder
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.worker.TaskFrequency
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TaskScheduleAndMcpTest {

    @Before
    fun installTexts() = TestTexts.installEnglish()

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun weeklyEveryTwoWeeks_monAndWed_skipsOffWeekAccurately() {
        // Tuesday Dec 22, 2026 at 14:30 UTC; anchor week is Mon Dec 21, 2026
        val spec = TaskScheduleSpec(
            frequency = TaskFrequency.WEEKLY,
            interval = 2,
            hour = 9,
            minute = 0,
            daysOfWeek = listOf(1, 3), // Mon & Wed
            startDateIso = "2026-12-22",
        )

        val tuesdayAfternoon = ZonedDateTime.of(2026, 12, 22, 14, 30, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        val firstRun = spec.computeNextRun(tuesdayAfternoon, ZoneOffset.UTC)
        assertEquals(ZonedDateTime.of(2026, 12, 23, 9, 0, 0, 0, ZoneOffset.UTC), firstRun)

        // Right after Wed Dec 23 runs -> skips week of Dec 28 -> Mon Jan 4, 2027
        val afterWed = ZonedDateTime.of(2026, 12, 23, 9, 1, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        val secondRun = spec.computeNextRun(afterWed, ZoneOffset.UTC)
        assertEquals(ZonedDateTime.of(2027, 1, 4, 9, 0, 0, 0, ZoneOffset.UTC), secondRun)

        // Right after Mon Jan 4 runs -> same active week -> Wed Jan 6, 2027
        val afterMon = ZonedDateTime.of(2027, 1, 4, 9, 1, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        val thirdRun = spec.computeNextRun(afterMon, ZoneOffset.UTC)
        assertEquals(ZonedDateTime.of(2027, 1, 6, 9, 0, 0, 0, ZoneOffset.UTC), thirdRun)

        assertEquals("Mon, Wed · Every 2 weeks · 09:00", spec.formatSummary(Locale.US))
    }

    @Test
    fun onceSchedule_firesAtExactDateAndReturnsNullWhenPast() {
        val spec = TaskScheduleSpec(
            frequency = TaskFrequency.ONCE,
            hour = 14,
            minute = 45,
            startDateIso = "2026-12-28",
        )
        val before = ZonedDateTime.of(2026, 12, 22, 10, 0, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        assertEquals(
            ZonedDateTime.of(2026, 12, 28, 14, 45, 0, 0, ZoneOffset.UTC),
            spec.computeNextRun(before, ZoneOffset.UTC),
        )

        val after = ZonedDateTime.of(2026, 12, 28, 14, 46, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        assertNull(spec.computeNextRun(after, ZoneOffset.UTC))
        assertEquals("Once · Dec 28, 2026 · 14:45", spec.formatSummary(Locale.US))
    }

    @Test
    fun monthlySchedule_clamps31stOnShortMonthsAndRespectsInterval() {
        val spec = TaskScheduleSpec(
            frequency = TaskFrequency.MONTHLY,
            interval = 1,
            hour = 10,
            minute = 15,
            dayOfMonth = 31,
            startDateIso = "2027-01-31",
        )
        // After Jan 31, 2027 10:15 -> Feb 2027 has 28 days -> Feb 28, 2027 10:15
        val afterJan = ZonedDateTime.of(2027, 1, 31, 10, 16, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        assertEquals(
            ZonedDateTime.of(2027, 2, 28, 10, 15, 0, 0, ZoneOffset.UTC),
            spec.computeNextRun(afterJan, ZoneOffset.UTC),
        )
        assertEquals("Monthly · day 31 · 10:15", spec.formatSummary(Locale.US))
    }

    @Test
    fun dailyIntervalAndEndDate_stopsAfterInclusiveEndDate() {
        val spec = TaskScheduleSpec(
            frequency = TaskFrequency.DAILY,
            interval = 3,
            hour = 8,
            minute = 0,
            startDateIso = "2026-12-22",
            endDateIso = "2026-12-25",
        )
        val dec22AfterRun = ZonedDateTime.of(2026, 12, 22, 9, 0, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        assertEquals(
            ZonedDateTime.of(2026, 12, 25, 8, 0, 0, 0, ZoneOffset.UTC),
            spec.computeNextRun(dec22AfterRun, ZoneOffset.UTC),
        )

        val dec25AfterRun = ZonedDateTime.of(2026, 12, 25, 9, 0, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        assertNull(spec.computeNextRun(dec25AfterRun, ZoneOffset.UTC))
    }

    @Test
    fun hourlyInterval_advancesByConfiguredHourStep() {
        val spec = TaskScheduleSpec(
            frequency = TaskFrequency.HOURLY,
            interval = 3,
            hour = 6,
            minute = 30,
            startDateIso = "2026-12-22",
        )
        val now = ZonedDateTime.of(2026, 12, 22, 10, 0, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        // Anchor 06:30 -> +3h = 09:30 -> +6h = 12:30
        assertEquals(
            ZonedDateTime.of(2026, 12, 22, 12, 30, 0, 0, ZoneOffset.UTC),
            spec.computeNextRun(now, ZoneOffset.UTC),
        )
    }

    @Test
    fun jsonRoundTripAndDayTokenParsing_workCleanly() {
        val original = TaskScheduleSpec(
            frequency = TaskFrequency.WEEKLY,
            interval = 2,
            hour = 18,
            minute = 30,
            daysOfWeek = listOf(1, 3, 5),
            startDateIso = LocalDate.of(2026, 12, 22).toString(),
        )
        val encoded = original.toJson(json)
        val decoded = TaskScheduleSpec.fromJsonOrNull(encoded, json)
        assertEquals(original, decoded)

        assertEquals(1, TaskScheduleSpec.parseDayOfWeekToken("1"))
        assertEquals(1, TaskScheduleSpec.parseDayOfWeekToken("Monday"))
        assertEquals(3, TaskScheduleSpec.parseDayOfWeekToken("wed"))
        assertEquals(7, TaskScheduleSpec.parseDayOfWeekToken("Sun"))
        assertNull(TaskScheduleSpec.parseDayOfWeekToken("invalid"))
    }

    @Test
    fun plannedTasksMcpServer_isSeededEnabledWithLlmInstructions() {
        val seeded = DatabaseSeeder.defaultMcpServers()
        val server = seeded.firstOrNull { it.id == LocalMcpToolProvider.SERVER_PLANNED_TASKS }
        assertNotNull(server)
        assertTrue(server!!.enabled)
        assertTrue(server.isBuiltIn)
        assertEquals("Planned Tasks", server.name)
        assertEquals(5, server.toolCount)
        assertTrue(LocalMcpToolProvider.SERVER_PLANNED_TASKS in LocalMcpToolProvider.BUILT_IN_SERVER_IDS)

        val instructions = server.serverInstructions
        assertNotNull(instructions)
        assertTrue(instructions!!.contains("planned-tasks"))

        val prompt = McpManager.appendServerInstructions(
            baseSystemPrompt = "Base prompt",
            instructionsByServer = mapOf(server.name to instructions),
        )
        assertTrue(prompt.contains("[Planned Tasks]"))
        assertTrue(prompt.contains("create"))
    }
}
