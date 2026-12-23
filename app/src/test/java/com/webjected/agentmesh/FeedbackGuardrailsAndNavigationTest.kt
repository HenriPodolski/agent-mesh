package com.webjected.agentmesh

import com.webjected.agentmesh.data.chat.InterruptedStreamCause
import com.webjected.agentmesh.data.chat.InterruptedStreamRecoveryPolicy
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.ui.AppViewModel
import com.webjected.agentmesh.ui.model.AppBackNavigationPolicy
import com.webjected.agentmesh.ui.model.AppDestination
import com.webjected.agentmesh.ui.model.BackNavigationAction
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.model.ModelRuntime
import com.webjected.agentmesh.ui.model.RelativeTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FeedbackGuardrailsAndNavigationTest {

    @Test
    fun interruptedStreamRecovery_marksLocalModelAsLowMemoryAndSuggestsSwitch() {
        val decision = InterruptedStreamRecoveryPolicy.classify(
            conversationModelId = "local::qwen-2.5-1.5b-litert",
            previousExitWasLowMemoryOrAnr = false,
        )
        assertEquals(InterruptedStreamCause.LOCAL_OR_LOW_MEMORY, decision.cause)
        assertEquals("ERROR", decision.status)
        assertTrue(decision.suggestModelSwitch)
    }

    @Test
    fun interruptedStreamRecovery_marksCloudModelWithLowMemoryExitAsLowMemory() {
        val decision = InterruptedStreamRecoveryPolicy.classify(
            conversationModelId = "openrouter::anthropic/claude-sonnet-4",
            previousExitWasLowMemoryOrAnr = true,
        )
        assertEquals(InterruptedStreamCause.LOCAL_OR_LOW_MEMORY, decision.cause)
        assertTrue(decision.suggestModelSwitch)
    }

    @Test
    fun interruptedStreamRecovery_marksCloudModelNormalExitAsGenericInterruption() {
        val decision = InterruptedStreamRecoveryPolicy.classify(
            conversationModelId = "openrouter::anthropic/claude-sonnet-4",
            previousExitWasLowMemoryOrAnr = false,
        )
        assertEquals(InterruptedStreamCause.UNEXPECTED_TERMINATION, decision.cause)
        assertEquals("ERROR", decision.status)
        assertFalse(decision.suggestModelSwitch)
    }

    @Test
    fun relativeTimeFormatter_usesLocalizedLabelsForSubHourDurations() {
        val now = 1_750_000_000_000L
        assertEquals(
            "Gerade eben",
            RelativeTimeFormatter.format(
                epochMs = now - 15_000L,
                nowMs = now,
                justNowLabel = "Gerade eben",
                minutesAgoFormatter = { mins -> "vor $mins Min." },
                locale = Locale.GERMANY,
            ),
        )
        assertEquals(
            "vor 3 Min.",
            RelativeTimeFormatter.format(
                epochMs = now - 3 * 60_000L,
                nowMs = now,
                justNowLabel = "Gerade eben",
                minutesAgoFormatter = { mins -> "vor $mins Min." },
                locale = Locale.GERMANY,
            ),
        )
        // Future clock skew clamps safely to "just now"
        assertEquals(
            "Just now",
            RelativeTimeFormatter.format(
                epochMs = now + 5_000L,
                nowMs = now,
                justNowLabel = "Just now",
                minutesAgoFormatter = { mins -> "${mins}m ago" },
                locale = Locale.US,
            ),
        )
    }

    @Test
    fun backNavigationPolicy_handlesDrawerAndSecondaryDestinations() {
        assertEquals(
            BackNavigationAction.CloseDrawer,
            AppBackNavigationPolicy.resolve(
                isDrawerOpen = true,
                destination = AppDestination.PLANNED_TASKS,
                activeThreadId = "thread-1",
            ),
        )
        assertEquals(
            BackNavigationAction.NavigateTo(AppDestination.ACTIVE_CHAT),
            AppBackNavigationPolicy.resolve(
                isDrawerOpen = false,
                destination = AppDestination.PLANNED_TASKS,
                activeThreadId = "thread-1",
            ),
        )
        assertEquals(
            BackNavigationAction.NavigateTo(AppDestination.EMPTY_CHAT),
            AppBackNavigationPolicy.resolve(
                isDrawerOpen = false,
                destination = AppDestination.PLANNED_TASKS,
                activeThreadId = "",
            ),
        )
        assertEquals(
            BackNavigationAction.NavigateTo(AppDestination.EMPTY_CHAT),
            AppBackNavigationPolicy.resolve(
                isDrawerOpen = false,
                destination = AppDestination.SETTINGS,
                activeThreadId = "",
            ),
        )
        assertEquals(
            BackNavigationAction.NavigateTo(AppDestination.ACTIVE_CHAT),
            AppBackNavigationPolicy.resolve(
                isDrawerOpen = false,
                destination = AppDestination.ABOUT,
                activeThreadId = "thread-2",
            ),
        )
        assertEquals(
            BackNavigationAction.ExitApp,
            AppBackNavigationPolicy.resolve(
                isDrawerOpen = false,
                destination = AppDestination.ACTIVE_CHAT,
                activeThreadId = "thread-2",
            ),
        )
        assertEquals(
            BackNavigationAction.ExitApp,
            AppBackNavigationPolicy.resolve(
                isDrawerOpen = false,
                destination = AppDestination.EMPTY_CHAT,
                activeThreadId = "",
            ),
        )
    }

    @Test
    fun resolveActiveModelId_skipsInsufficientRamLocalModels() {
        val insufficientLocal = ModelOptionUi(
            id = "local::qwen-2.5-1.5b-litert",
            name = "Qwen 2.5 1.5B Instruct",
            runtime = ModelRuntime.LOCAL,
            provider = "LiteRT Community",
            speedOrLatency = "On-device",
            installed = true,
            isConfigured = true,
            ramCompatibility = RamCompatibility.INSUFFICIENT,
        )
        val tightLocal = ModelOptionUi(
            id = "local::gemma-3-1b-litert",
            name = "Gemma 3 1B IT",
            runtime = ModelRuntime.LOCAL,
            provider = "Hugging Face",
            speedOrLatency = "On-device",
            installed = true,
            isConfigured = true,
            ramCompatibility = RamCompatibility.TIGHT,
        )

        val resolvedOffline = AppViewModel.resolveActiveModelId(
            requestedId = insufficientLocal.id,
            models = listOf(insufficientLocal, tightLocal),
            effectiveOffline = true,
        )
        assertEquals(tightLocal.id, resolvedOffline)

        val resolvedNoUsable = AppViewModel.resolveActiveModelId(
            requestedId = insufficientLocal.id,
            models = listOf(insufficientLocal),
            effectiveOffline = true,
        )
        assertEquals("", resolvedNoUsable)
    }
}
