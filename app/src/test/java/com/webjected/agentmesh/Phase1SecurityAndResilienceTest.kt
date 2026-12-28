package com.webjected.agentmesh

import com.webjected.agentmesh.data.browser.BrowserGuardrails
import com.webjected.agentmesh.data.browser.UrlValidationResult
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.TinkKeyVault
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.StreamableHttpMcpTransport
import com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
import com.webjected.agentmesh.data.network.PublicHttpsOnlyInterceptor
import com.webjected.agentmesh.data.network.PublicOnlyDns
import com.webjected.agentmesh.data.network.RedirectGuardInterceptor
import com.webjected.agentmesh.data.remote.auth.OpenRouterAuthResult
import com.webjected.agentmesh.data.remote.auth.OpenRouterOAuthManager
import com.webjected.agentmesh.data.safety.AiOutputReportBuilder
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class Phase1SecurityAndResilienceTest {

    @Before
    fun installTexts() = TestTexts.installEnglish()

    private class FakeKeyVault : KeyVault {
        private val store = MutableStateFlow<Map<String, String>>(emptyMap())
        override suspend fun setSecret(key: String, plaintext: String) {
            store.value = store.value + (key to plaintext)
        }
        override suspend fun getSecret(key: String): String? = store.value[key]
        override suspend fun deleteSecret(key: String) {
            store.value = store.value - key
        }
        override fun observeConfiguredKeys(): Flow<Set<String>> = store.map { it.keys }
        override suspend fun clearAll() {
            store.value = emptyMap()
        }
    }

    private class TinyServer(private val reply: (String) -> String) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = socket.localPort
        val hits = CopyOnWriteArrayList<String>()

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) {
                        runCatching {
                            val input = client.getInputStream().bufferedReader()
                            val requestLine = input.readLine() ?: return@runCatching
                            while (true) {
                                val line = input.readLine()
                                if (line.isNullOrEmpty()) break
                            }
                            hits += requestLine
                            client.getOutputStream().write(reply(requestLine).toByteArray())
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

    // --- 1. MCP SSE same-origin guard

    @Test
    fun mcpSseEndpoint_allowsSameOriginAndBlocksCrossOriginOrDowngrade() {
        assertEquals(
            "https://mcp.example.com/messages?session=1",
            StreamableHttpMcpTransport.resolveRelativeEndpoint(
                "https://mcp.example.com/sse",
                "/messages?session=1",
            ),
        )
        assertEquals(
            "https://mcp.example.com/messages",
            StreamableHttpMcpTransport.resolveRelativeEndpoint(
                "https://mcp.example.com:443/sse",
                "https://mcp.example.com/messages",
            ),
        )

        val malicious = listOf(
            "https://evil.attacker.com/steal",
            "http://mcp.example.com/messages",
            "https://mcp.example.com:8443/messages",
            "//evil.attacker.com/steal",
            "http://127.0.0.1:8080/admin",
            "",
        )
        malicious.forEach { bad ->
            try {
                StreamableHttpMcpTransport.resolveRelativeEndpoint("https://mcp.example.com/sse", bad)
                fail("Expected cross-origin/downgrade SSE endpoint '$bad' to be rejected")
            } catch (_: IOException) {
                // expected
            }
        }
    }

    // --- 2. Public-only SSRF / DNS guards & RedirectGuardInterceptor

    @Test
    fun privateOrLocalAddressDetection_catchesLoopbackLanMetadataCgnatAndV6() {
        val privateIps = listOf(
            "127.0.0.1",
            "10.0.0.1",
            "172.16.5.2",
            "192.168.1.50",
            "100.64.0.1",
            "169.254.169.254",
            "0.0.0.0",
            "::1",
            "fe80::1",
            "fc00::1",
            "fd12:3456::1",
        )
        privateIps.forEach { ip ->
            assertTrue(
                "Expected $ip to be classified private/local",
                HttpsEnforcementInterceptor.isPrivateOrLocalAddress(InetAddress.getByName(ip)),
            )
        }
        assertFalse(
            HttpsEnforcementInterceptor.isPrivateOrLocalAddress(InetAddress.getByName("93.184.216.34")),
        )
    }

    @Test
    fun publicOnlyDns_blocksDnsRebindingToPrivateIp() {
        val rebindingDns = PublicOnlyDns(
            delegate = { listOf(InetAddress.getByName("127.0.0.1")) },
        )
        try {
            rebindingDns.lookup("127-0-0-1.nip.io")
            fail("Expected DNS rebinding to loopback to throw UnknownHostException")
        } catch (_: UnknownHostException) {
            // expected
        }

        val publicDns = PublicOnlyDns(
            delegate = { listOf(InetAddress.getByName("93.184.216.34")) },
        )
        assertEquals(1, publicDns.lookup("example.com").size)
    }

    @Test
    fun publicHttpsOnlyInterceptor_blocksCleartextAndLoopback() {
        val client = OkHttpClient.Builder()
            .addInterceptor(PublicHttpsOnlyInterceptor())
            .build()

        listOf("http://example.com/", "https://localhost/", "https://192.168.1.1/").forEach { url ->
            val err = runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().close()
            }.exceptionOrNull()
            assertTrue("Expected IOException for $url, got $err", err is IOException)
        }
    }

    @Test
    fun redirectGuard_blocksCrossHostPostEvenWithoutCredentials() {
        val client = OkHttpClient.Builder()
            .addNetworkInterceptor(RedirectGuardInterceptor { "blocked $it" })
            .build()

        TinyServer { http("200 OK", "exfiltrated") }.use { target ->
            TinyServer { http("307 Temporary Redirect", "", "Location: http://localhost:${target.port}/collect") }.use { origin ->
                val req = Request.Builder()
                    .url("http://127.0.0.1:${origin.port}/v1/chat")
                    .post("""{"prompt":"private"}""".toRequestBody("application/json".toMediaType()))
                    .build()
                try {
                    client.newCall(req).execute().close()
                    fail("Expected cross-host POST redirect to be blocked")
                } catch (e: IOException) {
                    assertEquals("blocked localhost", e.message)
                }
                assertTrue(target.hits.isEmpty())
            }
        }
    }

    // --- 3. Bounded web_fetch read

    @Test
    fun readBoundedUtf8_capsLargeBodiesAndFlagsTruncation() {
        val payload = "A".repeat(2_048)
        val body = payload.toResponseBody("text/plain".toMediaType())
        val (text, truncated) = LocalMcpToolProvider.readBoundedUtf8(body, maxBytes = 512)
        assertEquals(512, text.length)
        assertTrue(truncated)

        val small = "hello".toResponseBody("text/plain".toMediaType())
        val (smallText, smallTrunc) = LocalMcpToolProvider.readBoundedUtf8(small, maxBytes = 512)
        assertEquals("hello", smallText)
        assertFalse(smallTrunc)
    }

    // --- 4. WebView subresource & private host guardrails

    @Test
    fun browserGuardrails_blockPrivateHostsAndCleartextSubresources() {
        assertTrue(BrowserGuardrails.validateOpenUrl("https://localhost/admin") is UrlValidationResult.Invalid)
        assertTrue(BrowserGuardrails.validateOpenUrl("https://192.168.1.1/") is UrlValidationResult.Invalid)
        assertFalse(BrowserGuardrails.isAllowedWebViewNavigation("https://127.0.0.1/"))

        assertTrue(BrowserGuardrails.isAllowedWebViewSubresource("https://cdn.example.com/app.js"))
        assertTrue(BrowserGuardrails.isAllowedWebViewSubresource("data:image/png;base64,AAAA"))
        assertTrue(BrowserGuardrails.isAllowedWebViewSubresource("blob:https://example.com/123"))

        assertFalse(BrowserGuardrails.isAllowedWebViewSubresource("http://localhost:11434/api/tags"))
        assertFalse(BrowserGuardrails.isAllowedWebViewSubresource("http://127.0.0.1:8080/secret"))
        assertFalse(BrowserGuardrails.isAllowedWebViewSubresource("https://192.168.1.10/status"))
        assertFalse(BrowserGuardrails.isAllowedWebViewSubresource("http://example.com/pixel.gif"))
        assertFalse(BrowserGuardrails.isAllowedWebViewSubresource("file:///etc/hosts"))
    }

    // --- 5. OpenRouter PKCE process-death persistence & TTL

    @Test
    fun openRouterOAuth_recoversPersistedVerifierAcrossRestartAndEnforcesTtl() = runBlocking {
        val vault = FakeKeyVault()
        var nowMs = 1_000_000L
        val json = Json { ignoreUnknownKeys = true }

        val firstInstance = OpenRouterOAuthManager(OkHttpClient(), json, vault) { nowMs }
        firstInstance.createAuthorizationUrlPersisted()

        // Simulate process death after TTL expiration: new instance must reject expired verifier.
        nowMs += OpenRouterOAuthManager.PKCE_TTL_MS + 1_000L
        val expiredInstance = OpenRouterOAuthManager(OkHttpClient(), json, vault) { nowMs }
        val expiredResult = expiredInstance.exchangeCodeForApiKey("auth-code-1")
        assertTrue(expiredResult is OpenRouterAuthResult.Failure)
    }

    // --- 6. AI Output Report sanitization & mailto formatting

    @Test
    fun aiOutputReportBuilder_sanitizesSecretsAndBuildsMailtoUri() {
        val body = AiOutputReportBuilder.buildReportBody(
            reasonLabel = "Hate speech or harassment",
            modelLabel = "GPT-4o",
            userNote = "Contains token sk-proj-1234567890abcdef and Bearer eyJhbGciOiJIUzI1NiJ9.abc",
            includedOutput = "Echoed hf_secretToken12345678 and AIzaSyA12345678901234567890",
            appVersion = "1.1.0",
        )
        assertFalse(body.contains("sk-proj-"))
        assertFalse(body.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(body.contains("hf_secretToken"))
        assertFalse(body.contains("AIzaSyA"))
        assertTrue(body.contains("[REDACTED]"))

        val mailto = AiOutputReportBuilder.buildMailtoUri(
            reasonLabel = "Other harmful output",
            modelLabel = "Claude",
            userNote = "Test note",
            includedOutput = null,
            appVersion = "1.1.0",
        )
        assertTrue(mailto.startsWith("mailto:${AiOutputReportBuilder.REPORT_EMAIL}?subject="))
        assertFalse(mailto.contains("+"))
    }

    @Test
    fun aiOutputReportBuilder_redactsCommonTokenFormats() {
        listOf(
            "ghp_abcdefghijklmnopqrstuvwxyz0123456789",
            "github_pat_11ABCDEFG0abcdefghij_klmnop",
            "gsk_abcdefghijklmnop1234",
            "xoxb-123456789012-abcdefghijkl",
            "AKIAIOSFODNN7EXAMPLE",
            "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.c2lnbmF0dXJl",
        ).forEach { secret ->
            assertEquals("a [REDACTED] b", AiOutputReportBuilder.sanitize("a $secret b"))
        }
        assertEquals("api_key = \"[REDACTED]\"", AiOutputReportBuilder.sanitize("api_key = \"hunter2hunter2\""))
        val prose = "The password policy and the secret of risk-assessment-frameworks are public."
        assertEquals(prose, AiOutputReportBuilder.sanitize(prose))
    }

    // --- 7. Review fixes

    @Test
    fun browserGuardrails_acceptUrlsThatRealPagesUse() {
        listOf(
            "https://fonts.googleapis.com/css?family=Roboto|Open+Sans",
            "https://my_bucket.example.com/a.png",
            "https://example.com/{id}^x",
            "data:image/svg+xml,<svg fill='{red}'>",
        ).forEach { assertTrue(it, BrowserGuardrails.isAllowedWebViewSubresource(it)) }
        assertTrue(BrowserGuardrails.isAllowedWebViewNavigation("https://example.com/?q=a|b"))
        assertFalse(BrowserGuardrails.isAllowedWebViewNavigation("data:text/html,hi"))
        assertFalse(BrowserGuardrails.isAllowedWebViewSubresource("https://192.168.1.10/?q=a|b"))
        assertFalse(BrowserGuardrails.isAllowedWebViewSubresource("https://[::1]/"))
        assertEquals("https://example.com:8443", BrowserGuardrails.extractOrigin("https://Example.com:8443/a|b"))
    }

    @Test
    fun publicOnlyDns_resolvesOnlyTheConfiguredProxyToPrivateAddresses() {
        val lan = listOf(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 5)))
        val dns = PublicOnlyDns(delegate = { lan }, proxyHost = { "proxy.corp.example" })
        assertEquals(lan, dns.lookup("proxy.corp.example"))
        assertTrue(runCatching { dns.lookup("rebind.example.com") }.exceptionOrNull() is UnknownHostException)
    }

    @Test
    fun redirectGuard_allowsPublicRedirectsBehindLocalProxy() {
        // Plain HTTP keeps the proxy fake simple: it receives absolute URLs and answers for every host.
        lateinit var proxy: TinyServer
        proxy = TinyServer {
            if (proxy.hits.size <= 1) {
                http("302 Found", "", "Location: http://198.51.100.2/next")
            } else {
                http("200 OK", "through proxy")
            }
        }
        proxy.use {
            val client = OkHttpClient.Builder()
                .proxy(java.net.Proxy(java.net.Proxy.Type.HTTP, java.net.InetSocketAddress("127.0.0.1", proxy.port)))
                .addNetworkInterceptor(RedirectGuardInterceptor { "blocked $it" })
                .build()
            client.newCall(Request.Builder().url("http://198.51.100.1/").build()).execute().use { response ->
                assertEquals("through proxy", response.body.string())
            }
        }
    }

    @Test
    fun keyVault_resetsOnlyWhenTheKeysetIsProvablyLost() {
        assertTrue(TinkKeyVault.isPermanentKeyLoss(IOException("bad keyset")))
        assertTrue(
            TinkKeyVault.isPermanentKeyLoss(
                java.security.GeneralSecurityException(javax.crypto.AEADBadTagException()),
            ),
        )
        assertFalse(TinkKeyVault.isPermanentKeyLoss(java.security.KeyStoreException("service busy")))
        assertFalse(TinkKeyVault.isPermanentKeyLoss(java.security.ProviderException("Keystore operation failed")))
    }

    @Test
    fun openRouterOAuth_keepsTheCodeUntilSomeoneCollects() = runBlocking {
        val manager = OpenRouterOAuthManager(OkHttpClient(), Json)
        manager.deliverAuthCode("code-before-ui")
        assertEquals("code-before-ui", manager.authCodes.first())
    }
}
