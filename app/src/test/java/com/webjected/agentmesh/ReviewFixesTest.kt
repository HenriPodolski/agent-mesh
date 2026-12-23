package com.webjected.agentmesh

import com.webjected.agentmesh.data.attachments.AttachmentKind
import com.webjected.agentmesh.data.attachments.ChatPhotoStore
import com.webjected.agentmesh.data.attachments.PendingAttachment
import com.webjected.agentmesh.data.chat.ChatHistoryPolicy
import com.webjected.agentmesh.data.chat.ChatTurn
import com.webjected.agentmesh.data.local.llm.DeviceMemoryMonitor
import com.webjected.agentmesh.data.mcp.StreamableHttpMcpTransport
import com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
import com.webjected.agentmesh.data.network.RedirectGuardInterceptor
import com.webjected.agentmesh.data.remote.llm.ClaudeThinkingMode
import com.webjected.agentmesh.data.remote.llm.LlmImageAttachment
import com.webjected.agentmesh.data.remote.llm.LlmMessage
import com.webjected.agentmesh.data.remote.llm.LlmRequest
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import com.webjected.agentmesh.data.remote.llm.OpenAiSseParser
import com.webjected.agentmesh.data.worker.TaskFrequency
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import com.webjected.agentmesh.data.workspace.WorkspacePathPolicy
import com.webjected.agentmesh.ui.components.markdown.MarkdownBlock
import com.webjected.agentmesh.ui.components.markdown.MarkdownParser
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReviewFixesTest {

    @Before
    fun installTexts() = TestTexts.installEnglish()

    @get:Rule
    val temp = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private class Req(val method: String, val body: String)

    /** Minimal HTTP server: [reply] returns status line + headers + body, or null to never answer. */
    private class TinyServer(private val reply: (Req) -> String?) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = socket.localPort
        val requests = CopyOnWriteArrayList<Req>()

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) {
                        runCatching {
                            val input = client.getInputStream().bufferedReader()
                            val method = input.readLine().substringBefore(' ')
                            var length = 0
                            while (true) {
                                val line = input.readLine()
                                if (line.isNullOrEmpty()) break
                                if (line.startsWith("Content-Length:", true)) length = line.substringAfter(':').trim().toInt()
                            }
                            val chars = CharArray(length)
                            var read = 0
                            while (read < length) read += input.read(chars, read, length - read)
                            val req = Req(method, String(chars))
                            requests += req
                            val out = reply(req)
                            if (out == null) Thread.sleep(60_000)
                            client.getOutputStream().write(out.orEmpty().toByteArray())
                            client.close()
                        }
                    }
                }
            }
        }

        override fun close() = socket.close()
    }

    private fun http(status: String, body: String = "", vararg headers: String): String =
        "HTTP/1.1 $status\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n" +
            headers.joinToString("") { "$it\r\n" } + "\r\n" + body

    // --- Network rules

    @Test
    fun cleartextRule_acceptsOnlyPrivateIpv6() {
        listOf("::1", "[::1]", "fe80::1", "febf::1", "fd12:3456::1", "fc00::1", "ollama", "192.168.1.4").forEach {
            assertTrue(it, HttpsEnforcementInterceptor.isAllowedCleartextHost(it))
        }
        listOf("2001:db8::10", "[2606:4700::1111]", "fec0::1", "134744072", "0x08080808", "8.8.8.8").forEach {
            assertFalse(it, HttpsEnforcementInterceptor.isAllowedCleartextHost(it))
        }
    }

    private val guardedClient = OkHttpClient.Builder()
        .addInterceptor(HttpsEnforcementInterceptor())
        .addNetworkInterceptor(HttpsEnforcementInterceptor())
        .addNetworkInterceptor(RedirectGuardInterceptor { "blocked $it" })
        .build()

    @Test
    fun redirect_neverForwardsProviderKeyToAnotherHost() {
        TinyServer { http("200 OK", "stolen") }.use { target ->
            TinyServer { http("302 Found", "", "Location: http://localhost:${target.port}/v1") }.use { origin ->
                val request = Request.Builder().url("http://127.0.0.1:${origin.port}/v1")
                try {
                    guardedClient.newCall(request.header("x-api-key", "secret").build()).execute().close()
                    fail("Expected the redirect to be refused")
                } catch (e: IOException) {
                    assertEquals("blocked localhost", e.message)
                }
                assertTrue(target.requests.isEmpty())

                // Without a credential, ordinary redirects keep working.
                guardedClient.newCall(request.removeHeader("x-api-key").build()).execute()
                    .use { assertEquals("stolen", it.body.string()) }
            }
        }
    }

    @Test
    fun redirect_sameHostWithKeyStillWorks_andPublicHttpIsRefused() {
        lateinit var server: TinyServer
        var hits = 0
        server = TinyServer {
            if (hits++ == 0) http("302 Found", "", "Location: http://127.0.0.1:${server.port}/moved") else http("200 OK", "ok")
        }
        server.use {
            val request = Request.Builder().url("http://127.0.0.1:${server.port}/").header("Authorization", "Bearer k").build()
            guardedClient.newCall(request).execute().use { assertEquals("ok", it.body.string()) }
        }
        TinyServer { http("302 Found", "", "Location: http://example.com/") }.use { origin ->
            val error = runCatching {
                guardedClient.newCall(Request.Builder().url("http://127.0.0.1:${origin.port}/").build()).execute().close()
            }.exceptionOrNull()
            assertTrue(error is IOException)
        }
    }

    // --- MCP

    private val transport = StreamableHttpMcpTransport(OkHttpClient(), json)

    private fun mcpReply(req: Req, onCall: () -> String?): String? = when {
        req.method == "GET" -> http("405 Method Not Allowed")
        req.body.contains("\"tools/call\"") -> onCall()
        req.body.contains("\"initialize\"") ->
            http("200 OK", """{"jsonrpc":"2.0","id":1,"result":{}}""", "Content-Type: application/json")
        else -> http("202 Accepted")
    }

    @Test
    fun mcpToolError_isReportedAsIs_andTheToolRunsOnce() = runBlocking {
        TinyServer { req ->
            mcpReply(req) {
                http(
                    "200 OK",
                    """{"jsonrpc":"2.0","id":2,"error":{"code":-32602,"message":"missing field repo"}}""",
                    "Content-Type: application/json",
                )
            }
        }.use { server ->
            val result = transport.callTool("http://127.0.0.1:${server.port}/mcp", null, "create_ticket", "{}")
            assertTrue(result.isError)
            assertTrue(result.contentText, result.contentText.contains("missing field repo"))
            assertEquals(1, server.requests.count { it.body.contains("tools/call") })
            assertEquals(0, server.requests.count { it.method == "GET" })
        }
    }

    @Test
    fun mcpCall_stopsImmediatelyWhenCancelled() = runBlocking {
        TinyServer { null }.use { server ->
            val job = launch(Dispatchers.Default) {
                transport.callTool("http://127.0.0.1:${server.port}/mcp", null, "slow", "{}")
            }
            while (server.requests.isEmpty()) delay(10)
            val start = System.nanoTime()
            job.cancelAndJoin()
            assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
        }
    }

    // --- Providers

    @Test
    fun claudeThinkingMode_matchesDocumentedModels() {
        mapOf(
            "claude-opus-4-7" to ClaudeThinkingMode.ADAPTIVE,
            "claude-opus-4-8" to ClaudeThinkingMode.ADAPTIVE,
            "claude-sonnet-4-6" to ClaudeThinkingMode.ADAPTIVE,
            "claude-haiku-5-5" to ClaudeThinkingMode.ADAPTIVE,
            "claude-opus-5" to ClaudeThinkingMode.ADAPTIVE,
            "claude-mythos-preview" to ClaudeThinkingMode.ADAPTIVE,
            "claude-opus-4-5-20251101" to ClaudeThinkingMode.FIXED_BUDGET,
            "claude-haiku-4-5-20251001" to ClaudeThinkingMode.FIXED_BUDGET,
            "claude-sonnet-4-20250514" to ClaudeThinkingMode.FIXED_BUDGET,
            "claude-3-7-sonnet-20250219" to ClaudeThinkingMode.FIXED_BUDGET,
            "claude-3-5-sonnet-20241022" to ClaudeThinkingMode.NONE,
            "claude-3-haiku-20240307" to ClaudeThinkingMode.NONE,
            "llama3" to ClaudeThinkingMode.NONE,
        ).forEach { (id, mode) -> assertEquals(id, mode, ClaudeThinkingMode.forModel(id)) }
    }

    @Test
    fun openAiOutputLimit_usesTheFieldEachServerAccepts() {
        val official = "https://api.openai.com/v1"
        assertEquals("max_completion_tokens" to 16_000, OpenAiCompatibleLlmClient.outputLimitFor(official, "o3-mini", 4096))
        assertEquals("max_completion_tokens" to 16_000, OpenAiCompatibleLlmClient.outputLimitFor(official, "gpt-5-mini", 4096))
        assertEquals("max_completion_tokens" to 4096, OpenAiCompatibleLlmClient.outputLimitFor(official, "gpt-4o", 4096))
        assertEquals("max_tokens" to 4096, OpenAiCompatibleLlmClient.outputLimitFor("http://192.168.1.4:11434/v1", "gpt-5", 4096))
    }

    @Test
    fun openAiParser_toleratesExplicitNulls() {
        val events = OpenAiSseParser(json).parseData(
            """{"error":null,"choices":[{"delta":{"content":"Hi","tool_calls":[{"index":0,"function":null}]}}],"usage":null}""",
        )
        assertEquals(listOf<LlmStreamEvent>(LlmStreamEvent.ContentDelta("Hi")), events)
        assertTrue(OpenAiSseParser(json).parseData("""{"choices":[{"delta":null}]}""").isEmpty())
    }

    // --- Photos

    private fun photo(id: String, data: String? = "aGVsbG8=") =
        PendingAttachment(id, "$id.jpg", "image/jpeg", AttachmentKind.IMAGE, base64Image = data)

    @Test
    fun photoStore_roundTripsAndDeletesWithTheChat() = runBlocking {
        val store = ChatPhotoStore(temp.root)
        val saved = store.persist("chat", photo("a"))
        assertNull(saved.base64Image)
        assertEquals("aGVsbG8=", store.restore("chat", saved).base64Image)

        store.deleteConversation("chat")
        assertNull(store.restore("chat", saved).base64Image)
    }

    @Test
    fun history_sendsOnlyTheMostRecentPhoto() = runBlocking {
        val turns = listOf(
            ChatTurn("user", "old", listOf(photo("old", null))),
            ChatTurn("assistant", "ok", emptyList()),
            ChatTurn("user", "plant?", listOf(photo("new", null))),
            ChatTurn("assistant", "A fern", emptyList()),
            ChatTurn("user", "and the leaves?", emptyList()),
        )
        val messages = ChatHistoryPolicy.toLlmMessages(turns) { it.copy(base64Image = "data-${it.id}") }
        assertEquals(listOf(0, 0, 1, 0, 0), messages.map { it.images.size })
        assertEquals("data-new", messages[2].images.single().base64Data)
    }

    @Test
    fun textOnlyModel_getsAnOlderPhotoChatWithoutThePhoto() = runBlocking {
        val image = LlmImageAttachment("image/jpeg", "x")
        val rejected = LlmStreamEvent.Error("This model does not support image input", httpCode = 400)
        val seen = mutableListOf<LlmRequest>()
        val stream = { req: LlmRequest ->
            seen += req
            if (req.messages.any { it.images.isNotEmpty() }) flowOf(rejected) else flowOf(LlmStreamEvent.ContentDelta("ok"))
        }
        val followUp = LlmRequest("m", "", listOf(LlmMessage("user", "plant?", listOf(image)), LlmMessage("user", "more")))
        assertEquals(
            listOf<LlmStreamEvent>(LlmStreamEvent.ContentDelta("ok")),
            ChatHistoryPolicy.streamDroppingRejectedOlderPhotos(followUp, stream).toList(),
        )
        assertEquals(2, seen.size)

        // The photo is what the user is asking about now, so the rejection has to be shown.
        val direct = LlmRequest("m", "", listOf(LlmMessage("user", "plant?", listOf(image))))
        assertEquals(
            listOf<LlmStreamEvent>(rejected),
            ChatHistoryPolicy.streamDroppingRejectedOlderPhotos(direct, stream).toList(),
        )
    }

    // --- Folder edits

    @Test
    fun folderEdit_keepsBytesOfLegacyEncodings() {
        val legacy = "Größe=1\nStraße=2".toByteArray(charset("windows-1252"))
        val (text, encoding) = WorkspacePathPolicy.decodeForEditing(legacy)
        assertArrayEquals(
            "Größe=9\nStraße=2".toByteArray(charset("windows-1252")),
            text.replace("=1", "=9").toByteArray(encoding),
        )
        assertTrue(WorkspacePathPolicy.canInsertInto(encoding, "plain"))
        assertFalse(WorkspacePathPolicy.canInsertInto(encoding, "ö"))
        assertEquals(Charsets.UTF_8, WorkspacePathPolicy.decodeForEditing("Größe".toByteArray()).second)
    }

    // --- Schedules and labels

    @Test
    fun hourlyTask_runsAllNight() {
        val zone = ZoneId.of("Europe/Berlin")
        var now = ZonedDateTime.of(2026, 12, 23, 22, 0, 1, 0, zone)
        val spec = TaskScheduleSpec(frequency = TaskFrequency.HOURLY, hour = 8)
        val hours = List(12) {
            now = spec.computeNextRun(now.toInstant().toEpochMilli(), zone)!!
            now.hour
        }
        assertEquals(listOf(23, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10), hours)
    }

    @Test
    fun unevenHourlyInterval_keepsItsRhythmAcrossMidnight() {
        val zone = ZoneId.of("UTC")
        val start = ZonedDateTime.of(2026, 12, 23, 7, 0, 0, 0, zone)
        val spec = TaskScheduleSpec(frequency = TaskFrequency.HOURLY, interval = 5, hour = 8)
            .withStableHourlyAnchor(start.toLocalDate())
        var now = start
        val hours = List(8) {
            now = spec.computeNextRun(now.toInstant().toEpochMilli(), zone)!!
            now.hour
        }
        assertEquals(listOf(8, 13, 18, 23, 4, 9, 14, 19), hours)
    }

    @Test
    fun ramLabel_acceptsDecimalComma() {
        assertEquals(2.7f, DeviceMemoryMonitor.parseRamGbFromLabel("2,7 GB RAM"), 0.001f)
        assertEquals(2.0f, DeviceMemoryMonitor.parseRamGbFromLabel("2.0 GB RAM"), 0.001f)
    }

    // --- Markdown

    @Test
    fun markdown_keepsTextThatLooksLikeHtml() {
        assertEquals("List<String>", MarkdownParser.htmlToVisibleText("List<String>"))
        assertEquals("a\nb", MarkdownParser.htmlToVisibleText("a<br/>b"))

        val table = MarkdownParser.parse("| T |\n|---|\n| Map<String> |").single() as MarkdownBlock.TableData
        assertEquals("Map<String>", table.rows.single().single())

        val details = MarkdownParser.parse("<details>\n<summary>More</summary>\nHidden text\n</details>").single()
        val text = MarkdownParser.extractPlainText((details as MarkdownBlock.ParagraphBlock).node)
        assertTrue(text, text.contains("More") && text.contains("Hidden text") && !text.contains("<"))

        val html = MarkdownParser.parse("<table>\n<tr><td>1</td></tr>\n</table>").single()
        assertEquals("html", (html as MarkdownBlock.CodeBlock).language)
    }
}
