package com.webjected.agentmesh.data.network

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Enforces HTTPS for all public internet endpoints while permitting cleartext HTTP
 * strictly for loopback and RFC1918 private LAN hosts (e.g., local Ollama/vLLM/MCP servers).
 */
class HttpsEnforcementInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (url.scheme.equals("http", ignoreCase = true) && !isAllowedCleartextHost(url.host)) {
            throw IOException(
                "Cleartext HTTP blocked for public host '${url.host}'. Use HTTPS, or connect to a private LAN/localhost endpoint.",
            )
        }
        return chain.proceed(request)
    }

    companion object {
        fun isAllowedCleartextHost(rawHost: String): Boolean {
            val host = rawHost.trim().lowercase().removeSurrounding("[", "]")
            if (host.isEmpty()) return false
            if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "10.0.2.2") {
                return true
            }
            // Single-label local hostnames (e.g., "litellm", "ollama") and private LAN/Tailscale suffixes
            if (!host.contains('.')) return true
            if (
                host.endsWith(".local") ||
                host.endsWith(".lan") ||
                host.endsWith(".home") ||
                host.endsWith(".internal") ||
                host.endsWith(".localdomain") ||
                host.endsWith(".ts.net")
            ) {
                return true
            }

            val parts = host.split(".")
            if (parts.size == 4) {
                val octets = parts.mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }
                if (octets.size == 4) {
                    val (a, b) = octets[0] to octets[1]
                    if (a == 10) return true // 10.0.0.0/8
                    if (a == 172 && b in 16..31) return true // 172.16.0.0/12
                    if (a == 192 && b == 168) return true // 192.168.0.0/16
                    if (a == 100 && b in 64..127) return true // Tailscale / CGNAT 100.64.0.0/10
                }
            }
            return false
        }
    }
}
