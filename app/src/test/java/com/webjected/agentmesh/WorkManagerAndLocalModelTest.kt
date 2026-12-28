package com.webjected.agentmesh

import androidx.work.NetworkType
import com.webjected.agentmesh.data.about.OpenSourceLicenseCatalog
import com.webjected.agentmesh.data.billing.TipJarBillingManager
import com.webjected.agentmesh.data.local.db.DatabaseSeeder
import com.webjected.agentmesh.data.local.llm.DeviceMemoryMonitor
import com.webjected.agentmesh.data.local.llm.ModelDownloadWorker
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.data.mcp.McpManager
import com.webjected.agentmesh.data.mcp.McpServerPermissionMode
import com.webjected.agentmesh.data.mcp.McpToolAnnotations
import com.webjected.agentmesh.data.mcp.McpToolDefinition
import com.webjected.agentmesh.data.worker.TaskScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class WorkManagerAndLocalModelTest {

    @Test
    fun taskScheduler_computesNextDailyAndWeekdayDelays() {
        // Friday 2026-12-18 at 10:00 UTC -> next 08:00 DAILY is Saturday 08:00 (22h)
        val fridayMorning = ZonedDateTime.of(2026, 12, 18, 10, 0, 0, 0, ZoneOffset.UTC)
            .toInstant().toEpochMilli()

        val dailyDelayMs = TaskScheduler.computeInitialDelayMillis(
            cadenceType = "DAILY",
            triggerHour = 8,
            triggerMinute = 0,
            triggerDayOfWeek = null,
            nowMillis = fridayMorning,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(22L * 3600L * 1000L, dailyDelayMs)

        // Next 08:00 WEEKDAYS skips Sat/Sun -> Monday 08:00 (70h)
        val weekdayDelayMs = TaskScheduler.computeInitialDelayMillis(
            cadenceType = "WEEKDAYS",
            triggerHour = 8,
            triggerMinute = 0,
            triggerDayOfWeek = null,
            nowMillis = fridayMorning,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(70L * 3600L * 1000L, weekdayDelayMs)
    }

    @Test
    fun taskScheduler_buildsConstraintsCorrectlyForLocalVsCloud() {
        val localNoWifi = TaskScheduler.buildConstraints(
            requireUnmeteredWifi = false,
            requireCharging = true,
            isLocalModel = true,
        )
        assertEquals(NetworkType.NOT_REQUIRED, localNoWifi.requiredNetworkType)
        assertTrue(localNoWifi.requiresCharging())

        val cloudWifi = TaskScheduler.buildConstraints(
            requireUnmeteredWifi = true,
            requireCharging = false,
            isLocalModel = false,
        )
        assertEquals(NetworkType.UNMETERED, cloudWifi.requiredNetworkType)
        assertFalse(cloudWifi.requiresCharging())
    }

    @Test
    fun deviceMemoryMonitor_parsesRamLabelsAndClassifiesCompatibility() {
        assertEquals(1.4f, DeviceMemoryMonitor.parseRamGbFromLabel("1.4 GB RAM"), 0.01f)
        assertEquals(2.0f, DeviceMemoryMonitor.parseRamGbFromLabel("2.0 GB RAM"), 0.01f)
        assertEquals(2.2f, DeviceMemoryMonitor.parseRamGbFromLabel("2.2 GB RAM"), 0.01f)

        assertEquals(
            RamCompatibility.RECOMMENDED,
            DeviceMemoryMonitor.classifyCompatibility(requiredRamGb = 2.0f, availableRamGb = 3.0f, totalRamGb = 8.0f),
        )
        assertEquals(
            RamCompatibility.TIGHT,
            DeviceMemoryMonitor.classifyCompatibility(requiredRamGb = 2.2f, availableRamGb = 2.0f, totalRamGb = 6.0f),
        )
        // Low-RAM tablet (2.5 GB usable RAM, e.g. Samsung Tab A8) must block Qwen 2.5 1.5B Q8 (2.0 GB RAM)
        assertEquals(
            RamCompatibility.INSUFFICIENT,
            DeviceMemoryMonitor.classifyCompatibility(requiredRamGb = 2.0f, availableRamGb = 1.2f, totalRamGb = 2.5f),
        )
        assertEquals(
            RamCompatibility.INSUFFICIENT,
            DeviceMemoryMonitor.classifyCompatibility(requiredRamGb = 3.5f, availableRamGb = 1.2f, totalRamGb = 4.0f),
        )
        assertEquals(DeviceMemoryMonitor.RECOMMENDED_MAX_TOKENS, DeviceMemoryMonitor.maxTokensFor(RamCompatibility.RECOMMENDED))
        assertEquals(DeviceMemoryMonitor.TIGHT_RAM_MAX_TOKENS, DeviceMemoryMonitor.maxTokensFor(RamCompatibility.TIGHT))
    }

    @Test
    fun localModelCatalog_hasDownloadUrlsAndGatedAuthFlags() {
        val models = DatabaseSeeder.defaultLocalModels()
        assertTrue(models.all { it.downloadUrl?.endsWith(".litertlm") == true })
        assertTrue(models.any { !it.requiresAuth })
        assertTrue(models.any { it.requiresAuth && it.authSourceLabel == "Hugging Face" })
        val qwen = models.first { it.id == "qwen-2.5-1.5b-litert" }
        assertEquals("Q8", qwen.quantization)
        assertEquals("2.0 GB RAM", qwen.ramLabel)
        assertEquals("10.0 MB", ModelDownloadWorker.formatMb(10L * 1024L * 1024L))
    }

    @Test
    fun headlessMcpPolicy_allowsReadOnlyAndBlocksUnapprovedDestructive() {
        val readTool = McpToolDefinition(
            serverId = "device_time",
            serverName = "Device Time",
            serverUri = "mcp://android.builtin/time",
            name = "get_current_time",
            description = "Gets time",
            annotations = McpToolAnnotations(readOnlyHint = true, destructiveHint = false),
        )
        val deleteTool = readTool.copy(
            serverId = "app_sandbox_files",
            name = "delete_file",
            annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = true),
        )

        assertFalse(
            McpManager.requiresApproval(
                permissionMode = McpServerPermissionMode.AUTO_READ_ONLY,
                tool = readTool,
                threadAllowedServerIds = emptySet(),
                headlessMode = true,
            ),
        )
        assertTrue(
            McpManager.requiresApproval(
                permissionMode = McpServerPermissionMode.AUTO_READ_ONLY,
                tool = deleteTool,
                threadAllowedServerIds = emptySet(),
                headlessMode = true,
            ),
        )
        assertFalse(
            McpManager.requiresApproval(
                permissionMode = McpServerPermissionMode.FULL_AUTO,
                tool = deleteTool,
                threadAllowedServerIds = emptySet(),
                headlessMode = true,
            ),
        )
    }

    @Test
    fun tipJarCatalog_definesThreeConsumableTiersAndMergesFallbackPrices() {
        val merged = TipJarBillingManager.mergeProductCatalog(
            tiers = TipJarBillingManager.DEFAULT_TIERS,
            storeDetails = emptyList(),
        )
        assertEquals(3, merged.size)
        assertEquals(TipJarBillingManager.PRODUCT_TIP_COFFEE, merged[0].productId)
        assertEquals(TipJarBillingManager.PRODUCT_TIP_LUNCH, merged[1].productId)
        assertEquals(TipJarBillingManager.PRODUCT_TIP_SUPPORTER, merged[2].productId)
        assertTrue(
            merged.all {
                it.formattedPrice == TipJarBillingManager.PRICE_UNAVAILABLE_PLACEHOLDER &&
                    !it.isAvailableInPlayStore
            },
        )
    }

    @Test
    fun openSourceLicensesCatalog_coversCoreLibrariesAndBundledFonts() {
        val entries = OpenSourceLicenseCatalog.entries
        assertTrue(entries.size >= 14)
        assertTrue(entries.any { it.id == "play_billing" && it.licenseName == "Proprietary (Android SDK License)" })
        assertTrue(entries.any { it.id == "commonmark" && it.licenseName == "BSD-2-Clause" })
        assertTrue(entries.any { it.id == "jetbrains_mono" && it.licenseName == "SIL OFL 1.1" })
        assertTrue(entries.all { it.licenseText.isNotBlank() && it.url.startsWith("https://") })
    }
}
