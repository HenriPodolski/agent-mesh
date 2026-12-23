package com.webjected.agentmesh.data.network

import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Response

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
                AppText.get(R.string.error_https_required, url.host),
            )
        }
        return chain.proceed(request)
    }

    companion object {
        /** Whether [url] points at this device or the local network, so it needs no internet connection. */
        fun isAllowedCleartextUrl(url: String): Boolean =
            isAllowedCleartextHost(runCatching { java.net.URI(url.trim()).host.orEmpty() }.getOrDefault(""))

        fun isAllowedCleartextHost(rawHost: String): Boolean {
            val host = rawHost.trim().lowercase().removeSurrounding("[", "]")
            if (host.isEmpty()) return false
            if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "10.0.2.2") {
                return true
            }
            if (host.contains(':')) return isPrivateIpv6(host)
            // Single-label local hostnames (e.g., "litellm", "ollama") and private LAN/Tailscale suffixes.
            // Bare numbers are excluded because resolvers read them as public IPv4 addresses.
            if (!host.contains('.')) return host.toLongOrNull() == null && !host.startsWith("0x")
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

        /** Link-local `fe80::/10` and unique-local `fc00::/7`; loopback is handled by the caller. */
        private fun isPrivateIpv6(host: String): Boolean {
            val first = host.substringBefore(':').toIntOrNull(16) ?: return false
            return (first and 0xffc0) == 0xfe80 || (first and 0xfe00) == 0xfc00
        }
    }
}

/**
 * Network interceptor (runs once per redirect hop) that refuses to replay a request carrying a
 * credential to a different host, or from HTTPS down to HTTP. OkHttp only strips `Authorization`
 * on such hops, so provider key headers and the conversation body would otherwise be forwarded.
 */
class RedirectGuardInterceptor(
    private val blockedMessage: (host: String) -> String,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val origin = chain.call().request()
        val hop = chain.request().url
        val leavesHost = !hop.host.equals(origin.url.host, ignoreCase = true)
        val losesTls = origin.url.isHttps && !hop.isHttps
        if ((leavesHost || losesTls) && CREDENTIAL_HEADERS.any { origin.header(it) != null }) {
            throw IOException(blockedMessage(hop.host))
        }
        return chain.proceed(chain.request())
    }

    private companion object {
        val CREDENTIAL_HEADERS = listOf("Authorization", "x-api-key", "x-goog-api-key")
    }
}
