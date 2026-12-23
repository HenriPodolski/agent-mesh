package com.webjected.agentmesh

import com.webjected.agentmesh.data.local.db.DatabaseSeeder
import com.webjected.agentmesh.data.local.llm.HuggingFaceDownloadAuth
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HuggingFaceDownloadAuthTest {

    @Before
    fun installTexts() = TestTexts.installEnglish()

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    @Test
    fun normalizeToken_trimsWhitespaceNewlinesAndBearerPrefix() {
        assertEquals("hf_abc123", HuggingFaceDownloadAuth.normalizeToken("  hf_abc123\n "))
        assertEquals("hf_abc123", HuggingFaceDownloadAuth.normalizeToken("Bearer hf_abc123"))
        assertEquals("hf_abc123", HuggingFaceDownloadAuth.normalizeToken("bearer   hf_abc123\r\n"))
        assertEquals("hf_abc123", HuggingFaceDownloadAuth.normalizeToken("hf_abc\n123"))
        assertEquals("", HuggingFaceDownloadAuth.normalizeToken("   \n\t  "))
    }

    @Test
    fun extractRepoPageUrl_parsesHuggingFaceResolveUrls() {
        assertEquals(
            "https://huggingface.co/litert-community/Gemma3-1B-IT",
            HuggingFaceDownloadAuth.extractRepoPageUrl(
                "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm",
            ),
        )
        assertEquals(
            "https://huggingface.co/litert-community/Llama-3.2-3B",
            HuggingFaceDownloadAuth.extractRepoPageUrl(
                "https://huggingface.co/litert-community/Llama-3.2-3B/resolve/main/llama3_2_3b_mixed_int4_gpu.litertlm",
            ),
        )
        assertNull(HuggingFaceDownloadAuth.extractRepoPageUrl("https://example.com/model.litertlm"))
    }

    @Test
    fun shouldAttachAuthHeader_preservesHfSubdomainsAndStripsOnPresignedAndThirdPartyUrls() {
        val hfMain = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/file.litertlm".toHttpUrl()
        val hfSubdomain = "https://cdn-lfs.huggingface.co/repos/gemma/file.litertlm".toHttpUrl()
        val hfBridge = "https://cas-bridge.xethub.hf.co/v1/file.litertlm".toHttpUrl()
        val presignedCdn = (
            "https://us.aws.cdn.hf.co/xet-bridge-us/abc/def?" +
                "Expires=1798014789&Policy=eyJ0ZXN0IjoxfQ&Signature=MEUCIQ&Key-Pair-Id=01KX"
            ).toHttpUrl()
        val presignedS3 = "https://bucket.s3.amazonaws.com/model?X-Amz-Signature=deadbeef".toHttpUrl()
        val randomHost = "https://cdn.example.com/model.litertlm".toHttpUrl()

        assertTrue(HuggingFaceDownloadAuth.shouldAttachAuthHeader(hfMain, originalRequiresAuth = true, isInitialRequest = true))
        assertTrue(HuggingFaceDownloadAuth.shouldAttachAuthHeader(hfSubdomain, originalRequiresAuth = true, isInitialRequest = false))
        assertTrue(HuggingFaceDownloadAuth.shouldAttachAuthHeader(hfBridge, originalRequiresAuth = true, isInitialRequest = false))
        assertFalse(HuggingFaceDownloadAuth.shouldAttachAuthHeader(presignedCdn, originalRequiresAuth = true, isInitialRequest = false))
        assertFalse(HuggingFaceDownloadAuth.shouldAttachAuthHeader(presignedS3, originalRequiresAuth = true, isInitialRequest = false))
        assertFalse(HuggingFaceDownloadAuth.shouldAttachAuthHeader(randomHost, originalRequiresAuth = true, isInitialRequest = false))
    }

    @Test
    fun formatHttpError_distinguishesGatedLicenseFromInvalidToken() {
        val gated403 = HuggingFaceDownloadAuth.formatHttpError(
            statusCode = 403,
            xErrorCode = "GatedRepo",
            xErrorMessage = "Access to model litert-community/Gemma3-1B-IT is restricted and you are not in the authorized list.",
            bodySnippet = null,
            repoPageUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT",
        )
        assertTrue(gated403.contains("403"))
        assertTrue(gated403.contains("license", ignoreCase = true))
        assertTrue(gated403.contains("gated", ignoreCase = true))

        val invalid401 = HuggingFaceDownloadAuth.formatHttpError(
            statusCode = 401,
            xErrorCode = null,
            xErrorMessage = "Invalid credentials in Authorization header",
            bodySnippet = null,
            repoPageUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT",
        )
        assertTrue(invalid401.contains("401"))
        assertTrue(invalid401.contains("Invalid credentials"))
    }

    @Test
    fun executeWithAuthRedirects_followsRedirectStrippingAuthOnPresignedTargetAndPreservingRange() {
        val hop1Auth = AtomicReference<String?>()
        val hop2Auth = AtomicReference<String?>()
        val hop2Range = AtomicReference<String?>()

        val server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val thread = Thread {
            runCatching {
                // Hop 1: initial gated request -> 302 to pre-signed URL
                server.accept().use { s1 ->
                    val headers1 = readRequestHeaders(s1)
                    hop1Auth.set(headers1["authorization"])
                    val writer = OutputStreamWriter(s1.getOutputStream(), Charsets.UTF_8)
                    writer.write(
                        "HTTP/1.1 302 Found\r\n" +
                            "Location: http://127.0.0.1:$port/cdn/model.litertlm?Signature=signed123&Expires=9999999\r\n" +
                            "Content-Length: 0\r\n" +
                            "Connection: close\r\n\r\n",
                    )
                    writer.flush()
                }
                // Hop 2: pre-signed CDN request -> 206 Partial Content
                server.accept().use { s2 ->
                    val headers2 = readRequestHeaders(s2)
                    hop2Auth.set(headers2["authorization"])
                    hop2Range.set(headers2["range"])
                    val writer = OutputStreamWriter(s2.getOutputStream(), Charsets.UTF_8)
                    writer.write(
                        "HTTP/1.1 206 Partial Content\r\n" +
                            "Content-Length: 4\r\n" +
                            "Connection: close\r\n\r\n" +
                            "DATA",
                    )
                    writer.flush()
                }
            }
        }.apply { start() }

        try {
            HuggingFaceDownloadAuth.executeWithAuthRedirects(
                client = okHttp,
                initialUrl = "http://127.0.0.1:$port/resolve/main/model.litertlm",
                token = "Bearer hf_test_finegrained_123",
                requiresAuth = true,
                rangeStartBytes = 100L,
            ).use { response ->
                assertEquals(206, response.code)
                assertEquals("DATA", response.body.string())
            }

            assertEquals("Bearer hf_test_finegrained_123", hop1Auth.get())
            assertNull("Must NOT forward Authorization header to pre-signed CDN URL", hop2Auth.get())
            assertEquals("bytes=100-", hop2Range.get())
        } finally {
            runCatching { server.close() }
            thread.join(2_000)
        }
    }

    @Test
    fun verifyAccess_acceptsRedirectAsGrantedAndSurfacesExact403GatedError() {
        val server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val thread = Thread {
            runCatching {
                // Request 1: valid fine-grained token -> 302 to CDN
                server.accept().use { s1 ->
                    readRequestHeaders(s1)
                    val writer = OutputStreamWriter(s1.getOutputStream(), Charsets.UTF_8)
                    writer.write(
                        "HTTP/1.1 302 Found\r\n" +
                            "Location: https://us.aws.cdn.hf.co/xet-bridge-us/file?Signature=abc\r\n" +
                            "Content-Length: 0\r\n" +
                            "Connection: close\r\n\r\n",
                    )
                    writer.flush()
                }
                // Request 2: missing license -> 403 GatedRepo
                server.accept().use { s2 ->
                    readRequestHeaders(s2)
                    val writer = OutputStreamWriter(s2.getOutputStream(), Charsets.UTF_8)
                    writer.write(
                        "HTTP/1.1 403 Forbidden\r\n" +
                            "X-Error-Code: GatedRepo\r\n" +
                            "X-Error-Message: Access to model litert-community/Gemma3-1B-IT is restricted.\r\n" +
                            "Content-Length: 0\r\n" +
                            "Connection: close\r\n\r\n",
                    )
                    writer.flush()
                }
            }
        }.apply { start() }

        try {
            val okResult = HuggingFaceDownloadAuth.verifyAccess(
                client = okHttp,
                downloadUrl = "http://127.0.0.1:$port/litert-community/Gemma3-1B-IT/resolve/main/model.litertlm",
                rawToken = "hf_valid_token",
            )
            assertTrue(okResult.isAuthorized)

            val deniedResult = HuggingFaceDownloadAuth.verifyAccess(
                client = okHttp,
                downloadUrl = "http://127.0.0.1:$port/litert-community/Gemma3-1B-IT/resolve/main/model.litertlm",
                rawToken = "hf_unlicensed_token",
            )
            assertFalse(deniedResult.isAuthorized)
            assertTrue(deniedResult.message.contains("403"))
            assertTrue(deniedResult.message.contains("license", ignoreCase = true))
        } finally {
            runCatching { server.close() }
            thread.join(2_000)
        }
    }

    @Test
    fun defaultLocalModels_useExistingLiteRtCommunityLlama32RepoUrl() {
        val llama = DatabaseSeeder.defaultLocalModels().first { it.id == "llama-3.2-3b-litert" }
        assertEquals(
            "https://huggingface.co/litert-community/Llama-3.2-3B/resolve/main/llama3_2_3b_mixed_int4_gpu.litertlm",
            llama.downloadUrl,
        )
    }

    private fun readRequestHeaders(socket: java.net.Socket): Map<String, String> {
        val reader = socket.getInputStream().bufferedReader()
        val headers = linkedMapOf<String, String>()
        // Skip request line
        reader.readLine()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }
        return headers
    }
}
