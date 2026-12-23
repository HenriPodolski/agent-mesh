package com.webjected.agentmesh

import com.webjected.agentmesh.data.chat.ActiveStreamState
import com.webjected.agentmesh.data.chat.IncognitoMessage
import com.webjected.agentmesh.data.chat.StreamLifecyclePolicy
import com.webjected.agentmesh.data.remote.llm.AnthropicLlmClient
import com.webjected.agentmesh.data.remote.llm.LlmMessage
import com.webjected.agentmesh.data.remote.llm.LlmRequest
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class StreamCancellationTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build()

    @Test
    fun openAiStream_cancelsImmediatelyWhenBlockedReadingNextSseChunk() = runBlocking {
        val releaseServer = CountDownLatch(1)
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            runCatching {
                server.accept().use { socket ->
                    // Consume HTTP request headers
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
                    writer.write(
                        "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: text/event-stream\r\n" +
                            "Connection: close\r\n\r\n" +
                            "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n",
                    )
                    writer.flush()
                    // Hold socket open simulating a slow/stalled LLM stream
                    releaseServer.await(10, TimeUnit.SECONDS)
                }
            }
        }.apply { start() }

        try {
            val client = OpenAiCompatibleLlmClient(okHttp, json)
            val firstTokenReceived = CompletableDeferred<String>()
            val job = launch(Dispatchers.IO) {
                client.streamChat(
                    request = LlmRequest(
                        modelId = "gpt-4o-mini",
                        systemPrompt = "",
                        messages = listOf(LlmMessage("user", "Hi")),
                    ),
                    baseUrl = "http://127.0.0.1:${server.localPort}/v1",
                    apiKey = "test-key",
                ).collect { event ->
                    if (event is LlmStreamEvent.ContentDelta) {
                        firstTokenReceived.complete(event.text)
                    }
                }
            }

            assertEquals("Hello", withTimeout(3_000) { firstTokenReceived.await() })
            job.cancel()
            // Must abort the blocked OkHttp socket read immediately, not hang for 10s
            withTimeout(1_500) { job.join() }
            assertTrue(job.isCancelled)
        } finally {
            releaseServer.countDown()
            runCatching { server.close() }
            serverThread.join(1_000)
        }
    }

    @Test
    fun anthropicStream_cancelsImmediatelyWhenBlockedWaitingForFirstByte() = runBlocking {
        val releaseServer = CountDownLatch(1)
        val requestAccepted = CompletableDeferred<Unit>()
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            runCatching {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    requestAccepted.complete(Unit)
                    // Hold before sending response headers (simulating slow TTFT)
                    releaseServer.await(10, TimeUnit.SECONDS)
                }
            }
        }.apply { start() }

        try {
            val client = AnthropicLlmClient(okHttp, json)
            val job = launch(Dispatchers.IO) {
                client.streamChat(
                    request = LlmRequest(
                        modelId = "claude-sonnet-4-20250514",
                        systemPrompt = "",
                        messages = listOf(LlmMessage("user", "Hi")),
                    ),
                    baseUrl = "http://127.0.0.1:${server.localPort}/v1",
                    apiKey = "test-key",
                ).collect { }
            }

            withTimeout(3_000) { requestAccepted.await() }
            job.cancel()
            withTimeout(1_500) { job.join() }
            assertTrue(job.isCancelled)
        } finally {
            releaseServer.countDown()
            runCatching { server.close() }
            serverThread.join(1_000)
        }
    }

    @Test
    fun streamLifecyclePolicy_finalizesSuspendingPersistenceInsideCancelledCoroutine() = runBlocking {
        var persisted = false
        var cleared = false

        val job = launch {
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                StreamLifecyclePolicy.finalizeNonCancellably {
                    kotlinx.coroutines.delay(25)
                    persisted = true
                    cleared = true
                }
            }
        }

        kotlinx.coroutines.delay(20)
        job.cancel()
        withTimeout(1_000) { job.join() }

        assertTrue("Suspending DB finalization must complete even after cancellation", persisted)
        assertTrue("Active stream cleanup must complete even after cancellation", cleared)
    }

    @Test
    fun streamLifecyclePolicy_markStoppedPreservesPartialContentAndClearGuardsRace() {
        val streaming = ActiveStreamState(
            conversationId = "c1",
            assistantMessageId = "a1",
            content = "Partial reply",
            isStreaming = true,
        )
        val stopped = StreamLifecyclePolicy.markStopping(streaming)
        assertNotNull(stopped)
        assertFalse(stopped!!.isStreaming)
        assertEquals("Partial reply", stopped.content)

        // Clearing for the old assistant ID must NOT wipe a brand new stream
        val newerStream = ActiveStreamState(
            conversationId = "c1",
            assistantMessageId = "a2",
            content = "",
            isStreaming = true,
        )
        assertEquals(newerStream, StreamLifecyclePolicy.clearIfMatching(newerStream, "a1"))
        assertNull(StreamLifecyclePolicy.clearIfMatching(newerStream, "a2"))
    }

    @Test
    fun streamLifecyclePolicy_trimsIncognitoMessagesForEditAndBranch() {
        val m1 = IncognitoMessage(id = "u1", role = "user", content = "First", createdAt = 1L)
        val m2 = IncognitoMessage(id = "a1", role = "assistant", content = "Reply 1", createdAt = 2L)
        val m3 = IncognitoMessage(id = "u2", role = "user", content = "Second", createdAt = 3L)
        val m4 = IncognitoMessage(id = "a2", role = "assistant", content = "Partial", isStopped = true, createdAt = 4L)

        val plan = StreamLifecyclePolicy.planIncognitoEdit(listOf(m1, m2, m3, m4), targetMessageId = "u2")
        assertNotNull(plan)
        assertEquals(listOf(m1, m2), plan!!.preservedHistory)
        assertEquals(m3, plan.editedMessage)

        assertNull(StreamLifecyclePolicy.planIncognitoEdit(listOf(m1, m2), targetMessageId = "missing"))
    }
}
