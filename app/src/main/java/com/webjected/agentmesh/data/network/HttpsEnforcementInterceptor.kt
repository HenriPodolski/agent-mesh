package com.webjected.agentmesh.data.network

import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import okhttp3.Dns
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

        /**
         * Returns true if [address] resolves to loopback, private LAN, link-local, CGNAT/Tailscale,
         * unique-local IPv6, multicast, or unspecified (`0.0.0.0` / `::`) ranges.
         */
        fun isPrivateOrLocalAddress(address: InetAddress): Boolean {
            if (
                address.isAnyLocalAddress ||
                address.isLoopbackAddress ||
                address.isLinkLocalAddress ||
                address.isSiteLocalAddress ||
                address.isMulticastAddress
            ) {
                return true
            }
            val bytes = address.address
            if (address is Inet4Address && bytes.size == 4) {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                if (b0 == 0) return true // 0.0.0.0/8
                if (b0 == 100 && b1 in 64..127) return true // 100.64.0.0/10 CGNAT / Tailscale
                if (b0 == 169 && b1 == 254) return true // 169.254.0.0/16 link-local / cloud metadata
                if (b0 == 198 && (b1 == 18 || b1 == 19)) return true // 198.18.0.0/15 benchmark
                if (b0 >= 240) return true // reserved / broadcast
            }
            if (address is Inet6Address && bytes.size == 16) {
                val firstByte = bytes[0].toInt() and 0xFF
                if ((firstByte and 0xFE) == 0xFC) return true // fc00::/7 unique local
                // Check IPv4-mapped IPv6 addresses (::ffff:a.b.c.d)
                val isV4Mapped = (0 until 10).all { bytes[it] == 0.toByte() } &&
                    bytes[10] == 0xFF.toByte() &&
                    bytes[11] == 0xFF.toByte()
                if (isV4Mapped) {
                    val v4 = InetAddress.getByAddress(bytes.copyOfRange(12, 16))
                    return isPrivateOrLocalAddress(v4)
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
 * Whether the current hop's target is a private or local address; `false` before a connection exists.
 * Behind a proxy the socket only shows the proxy (often a LAN address), so the target is looked up
 * instead. A failed lookup is allowed: many proxied networks do not resolve public names locally.
 */
private fun Interceptor.Chain.isTargetAddressPrivate(): Boolean {
    val connection = connection() ?: return false
    val addresses = if (connection.route().proxy.type() == Proxy.Type.DIRECT) {
        listOfNotNull(connection.socket().inetAddress)
    } else {
        try {
            InetAddress.getAllByName(request().url.host).toList()
        } catch (_: UnknownHostException) {
            emptyList()
        }
    }
    return addresses.any(HttpsEnforcementInterceptor::isPrivateOrLocalAddress)
}

/**
 * Strict public-internet HTTPS guard for untrusted model-driven fetches (e.g. `web_fetch`).
 * Rejects non-HTTPS schemes and all local/loopback/LAN/Tailscale hostnames and resolved IPs
 * across initial requests and redirect hops.
 */
class PublicHttpsOnlyInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (!url.isHttps) {
            throw IOException("Blocked non-HTTPS request to ${url.host}. Only public HTTPS URLs are permitted.")
        }
        if (HttpsEnforcementInterceptor.isAllowedCleartextHost(url.host)) {
            throw IOException("Blocked request to private or local host '${url.host}'.")
        }
        if (chain.isTargetAddressPrivate()) {
            throw IOException("Blocked request resolving to a private or local network address (${url.host}).")
        }
        return chain.proceed(chain.request())
    }
}

/**
 * DNS resolver wrapper that rejects hostnames resolving to loopback, link-local, RFC1918,
 * CGNAT/Tailscale, or unique-local IPv6 addresses to block SSRF and DNS rebinding.
 */
class PublicOnlyDns(
    private val delegate: Dns = Dns.SYSTEM,
    /** Android publishes the active network's proxy here; OkHttp resolves that host through this class too. */
    private val proxyHost: () -> String? = { System.getProperty("https.proxyHost") },
) : Dns {

    override fun lookup(hostname: String): List<InetAddress> {
        if (hostname.equals(proxyHost(), ignoreCase = true)) return delegate.lookup(hostname)
        if (HttpsEnforcementInterceptor.isAllowedCleartextHost(hostname)) {
            throw UnknownHostException("Blocked private or local host: $hostname")
        }
        val addresses = delegate.lookup(hostname)
        if (addresses.any { HttpsEnforcementInterceptor.isPrivateOrLocalAddress(it) }) {
            throw UnknownHostException("Blocked host resolving to private/local IP: $hostname")
        }
        return addresses
    }
}

/**
 * Network interceptor (runs once per redirect hop) that refuses:
 * 1. Any HTTPS -> HTTP scheme downgrade.
 * 2. Any cross-host redirect carrying credential headers OR originating from a POST request
 *    (preventing key leaks and private prompt body replays).
 * 3. Any redirect from a public internet host into a private/loopback/LAN host or IP (SSRF).
 */
class RedirectGuardInterceptor(
    private val blockedMessage: (host: String) -> String,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val origin = chain.call().request()
        val hop = chain.request().url
        val leavesHost = !hop.host.equals(origin.url.host, ignoreCase = true)
        val losesTls = origin.url.isHttps && !hop.isHttps

        if (losesTls) {
            throw IOException(blockedMessage(hop.host))
        }

        if (leavesHost) {
            val hasCredentials = CREDENTIAL_HEADERS.any { origin.header(it) != null }
            val isPost = origin.method.equals("POST", ignoreCase = true)
            if (hasCredentials || isPost) {
                throw IOException(blockedMessage(hop.host))
            }
            val originIsPublic = !HttpsEnforcementInterceptor.isAllowedCleartextHost(origin.url.host)
            val hopIsPrivate = HttpsEnforcementInterceptor.isAllowedCleartextHost(hop.host) ||
                chain.isTargetAddressPrivate()
            if (originIsPublic && hopIsPrivate) {
                throw IOException(blockedMessage(hop.host))
            }
        }
        return chain.proceed(chain.request())
    }

    private companion object {
        val CREDENTIAL_HEADERS = listOf("Authorization", "x-api-key", "x-goog-api-key")
    }
}
