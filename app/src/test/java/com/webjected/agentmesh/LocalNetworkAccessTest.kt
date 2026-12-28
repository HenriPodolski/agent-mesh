package com.webjected.agentmesh

import com.webjected.agentmesh.data.network.LocalNetworkAccess
import com.webjected.agentmesh.data.network.LocalNetworkPermissionInterceptor
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkAccessTest {

    @Test
    fun `asks only for servers in the local network`() {
        listOf("http://192.168.1.5:11434", "http://10.0.2.2:8765/v1", "https://nas.local", "http://ollama:11434")
            .forEach { assertTrue(it, LocalNetworkAccess.isLocalNetworkUrl(it)) }
        listOf("http://127.0.0.1:11434", "http://localhost", "http://[::1]:80", "http://100.100.1.2", "https://pc.tail1.ts.net", "https://openrouter.ai/api/v1", "")
            .forEach { assertFalse(it, LocalNetworkAccess.isLocalNetworkUrl(it)) }
    }

    @Test
    fun `a blocked local connection names the missing permission`() {
        val timeout = SocketTimeoutException("failed to connect to /192.168.1.5 (port 11434) after 5000ms")
        assertExplained("http://192.168.1.5:11434", timeout)
        assertExplained("http://nas.local", UnknownHostException("nas.local"))
        // A public name that points at a server at home.
        assertExplained("https://ollama.example.com", timeout, resolvesTo = "192.168.1.5")
    }

    @Test
    fun `other failures keep their own error`() {
        val timeout = SocketTimeoutException("failed to connect to /1.2.3.4 (port 443) after 5000ms")
        assertUnchanged("https://openrouter.ai", timeout, resolvesTo = "1.2.3.4")
        assertUnchanged("http://192.168.1.5", timeout, granted = true)
        assertUnchanged("http://192.168.1.5", SocketTimeoutException("Read timed out"))
        assertUnchanged("http://192.168.1.5", ConnectException("Connection refused"))
    }

    private fun assertExplained(url: String, failure: IOException, resolvesTo: String = "192.168.1.5") {
        val thrown = failWith(url, failure, resolvesTo, granted = false)
        assertNotSame(failure, thrown)
        assertEquals(IOException::class.java, thrown.javaClass)
        assertSame(failure, thrown.cause)
    }

    private fun assertUnchanged(url: String, failure: IOException, resolvesTo: String = "192.168.1.5", granted: Boolean = false) =
        assertSame(failure, failWith(url, failure, resolvesTo, granted))

    private fun failWith(url: String, failure: IOException, resolvesTo: String, granted: Boolean): IOException {
        val client = OkHttpClient.Builder()
            .addInterceptor(
                LocalNetworkPermissionInterceptor(resolve = { listOf(InetAddress.getByName(resolvesTo)) }) { granted },
            )
            .addInterceptor(Interceptor { throw failure })
            .build()
        return assertThrows(IOException::class.java) { client.newCall(Request.Builder().url(url).build()).execute() }
    }
}
