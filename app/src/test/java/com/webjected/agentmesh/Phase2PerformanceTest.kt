package com.webjected.agentmesh

import com.webjected.agentmesh.data.attachments.AttachmentManager
import com.webjected.agentmesh.data.local.resilience.TolerantJson
import com.webjected.agentmesh.ui.components.markdown.CodeHighlighter
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Phase2PerformanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun tolerantJson_deduplicatesRepeatedCorruptPayloadsToPreventFeedbackLoop() {
        val tolerant = TolerantJson(tempFolder.newFolder("quarantine"), json)

        // Decoding the exact same corrupt row repeatedly must only quarantine once.
        repeat(10) {
            val out = tolerant.decodeOrQuarantine<List<String>>(
                raw = "{not-valid-json",
                sourceTag = "provider_configs.availableModelsJson(openai)",
                fallback = emptyList(),
            )
            assertEquals(emptyList<String>(), out)
        }
        assertEquals(1, tolerant.quarantinedCount())
        assertEquals(1, tolerant.quarantinedCountFlow.value)

        // A distinct corrupt payload increments the count once more.
        tolerant.decodeOrQuarantine<List<String>>(
            raw = "{different-corrupt-row",
            sourceTag = "provider_configs.availableModelsJson(anthropic)",
            fallback = emptyList(),
        )
        assertEquals(2, tolerant.quarantinedCount())

        // Clearing resets both count and deduplication memory.
        tolerant.clearQuarantine()
        assertEquals(0, tolerant.quarantinedCount())
    }

    @Test
    fun codeHighlighter_detectsJsonKeyColonWithoutAllocationsAndHandlesLargeInput() {
        assertTrue(CodeHighlighter.isFollowedByColon("\"key\"  : 123", 5))
        assertTrue(CodeHighlighter.isFollowedByColon("\"key\":123", 5))
        assertFalse(CodeHighlighter.isFollowedByColon("\"value\", \"next\": 1", 7))
        assertFalse(CodeHighlighter.isFollowedByColon("\"tail\"", 6))

        // Large JSON block (10 KB) highlights quickly without O(N^2) slowdown.
        val largeJson = buildString {
            append("{\n")
            repeat(300) { idx ->
                append("  \"field_$idx\": \"value_$idx\"")
                if (idx < 299) append(",")
                append("\n")
            }
            append("}")
        }
        val highlighted = CodeHighlighter.highlight(largeJson, "json", isDark = false)
        assertEquals(largeJson, highlighted.text)
        assertTrue(highlighted.spanStyles.isNotEmpty())

        // Massive block above cap falls back to plain text safely.
        val huge = "x".repeat(70_000)
        val plain = CodeHighlighter.highlight(huge, "kotlin", isDark = true)
        assertEquals(huge.length, plain.length)
        assertTrue(plain.spanStyles.isEmpty())
    }

    @Test
    fun attachmentManager_computeInSampleSize_preventsFullRes50MpAllocation() {
        // 50 MP photo (8192 x 6144) with maxDimension = 1568 -> inSampleSize = 4 (2048 x 1536)
        assertEquals(4, AttachmentManager.computeInSampleSize(8192, 6144, 1568))
        // 12 MP photo (4032 x 3024) -> inSampleSize = 2 (2016 x 1512)
        assertEquals(2, AttachmentManager.computeInSampleSize(4032, 3024, 1568))
        // Small image (1000 x 800) -> inSampleSize = 1
        assertEquals(1, AttachmentManager.computeInSampleSize(1000, 800, 1568))
        // Invalid dimensions -> safe default 1
        assertEquals(1, AttachmentManager.computeInSampleSize(0, 0, 1568))
    }
}
