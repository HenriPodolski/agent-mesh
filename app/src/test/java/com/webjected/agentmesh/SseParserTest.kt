package com.webjected.agentmesh

import com.webjected.agentmesh.data.remote.llm.AnthropicSseParser
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import com.webjected.agentmesh.data.remote.llm.OpenAiSseParser
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SseParserTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Test
    fun anthropicParser_parsesThinkingTextToolCallAndUsage() {
        val parser = AnthropicSseParser(json)

        assertTrue(
            parser.parseEvent(
                "message_start",
                """{"type":"message_start","message":{"usage":{"input_tokens":120}}}""",
            ).isEmpty(),
        )

        val thinkingEvents = parser.parseEvent(
            "content_block_delta",
            """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"Checking PRs..."}}""",
        )
        assertEquals(listOf(LlmStreamEvent.ThinkingDelta("Checking PRs...")), thinkingEvents)

        val textEvents = parser.parseEvent(
            "content_block_delta",
            """{"type":"content_block_delta","delta":{"type":"text_delta","text":"Hello "}}""",
        )
        assertEquals(listOf(LlmStreamEvent.ContentDelta("Hello ")), textEvents)

        assertTrue(
            parser.parseEvent(
                "content_block_start",
                """{"type":"content_block_start","content_block":{"type":"tool_use","id":"toolu_1","name":"list_prs"}}""",
            ).isEmpty(),
        )
        assertTrue(
            parser.parseEvent(
                "content_block_delta",
                """{"type":"content_block_delta","delta":{"type":"input_json_delta","partial_json":"{\"repo\":"}}""",
            ).isEmpty(),
        )
        assertTrue(
            parser.parseEvent(
                "content_block_delta",
                """{"type":"content_block_delta","delta":{"type":"input_json_delta","partial_json":"\"mesh\"}"}}""",
            ).isEmpty(),
        )
        val toolStop = parser.parseEvent("content_block_stop", """{"type":"content_block_stop"}""")
        assertEquals(
            listOf(LlmStreamEvent.ToolCallRequested("toolu_1", "list_prs", """{"repo":"mesh"}""")),
            toolStop,
        )

        val usageEvents = parser.parseEvent(
            "message_delta",
            """{"type":"message_delta","usage":{"output_tokens":45}}""",
        )
        assertEquals(listOf(LlmStreamEvent.Usage(inputTokens = 120, outputTokens = 45)), usageEvents)

        val doneEvents = parser.parseEvent("message_stop", """{"type":"message_stop"}""")
        assertEquals(listOf(LlmStreamEvent.Completed()), doneEvents)
    }

    @Test
    fun anthropicParser_handlesInlineErrorEvent() {
        val parser = AnthropicSseParser(json)
        val events = parser.parseEvent(
            "error",
            """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""",
        )
        assertEquals(1, events.size)
        assertTrue(events.first() is LlmStreamEvent.Error)
        assertEquals("Overloaded", (events.first() as LlmStreamEvent.Error).message)
    }

    @Test
    fun openAiParser_parsesReasoningContentToolCallsAndDone() {
        val parser = OpenAiSseParser(json)

        val reasoning = parser.parseData(
            """{"choices":[{"delta":{"reasoning_content":"Step 1"}}]}""",
        )
        assertEquals(listOf(LlmStreamEvent.ThinkingDelta("Step 1")), reasoning)

        val content = parser.parseData(
            """{"choices":[{"delta":{"content":"World"}}]}""",
        )
        assertEquals(listOf(LlmStreamEvent.ContentDelta("World")), content)

        assertTrue(
            parser.parseData(
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_9","function":{"name":"get_time","arguments":"{\"tz\":"}}]}}]}""",
            ).isEmpty(),
        )
        assertTrue(
            parser.parseData(
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"UTC\"}"}}]}}]}""",
            ).isEmpty(),
        )

        val toolFlush = parser.parseData(
            """{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""",
        )
        assertEquals(
            listOf(LlmStreamEvent.ToolCallRequested("call_9", "get_time", """{"tz":"UTC"}""")),
            toolFlush,
        )

        val usage = parser.parseData(
            """{"choices":[],"usage":{"prompt_tokens":50,"completion_tokens":30}}""",
        )
        assertEquals(listOf(LlmStreamEvent.Usage(50, 30)), usage)

        val done = parser.parseData("[DONE]")
        assertEquals(listOf(LlmStreamEvent.Completed()), done)
    }

    @Test
    fun openAiModelExtraction_keepsAllModelsWithout40CapAndNormalizesPrefixes() {
        val entries = (1..120).joinToString(",") { idx ->
            """{"id":"models/test-model-$idx"}"""
        }
        val payload = """{"data":[$entries]}"""

        val ids = com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient.extractModelIds(json, payload)
        assertEquals(120, ids.size)
        assertEquals("test-model-1", ids.first())
        assertEquals("test-model-120", ids.last())

        val ollamaPayload = """{"models":[{"name":"qwen2.5:7b"},{"name":"llama3.2:latest"}]}"""
        val ollamaIds = com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient.extractModelIds(json, ollamaPayload)
        assertEquals(listOf("qwen2.5:7b", "llama3.2:latest"), ollamaIds)
    }
}
