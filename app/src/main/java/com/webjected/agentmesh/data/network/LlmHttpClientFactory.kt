package com.webjected.agentmesh.data.network

import android.annotation.SuppressLint
import com.webjected.agentmesh.data.remote.llm.ProviderNetworkOptions
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.URI
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Derives a per-provider [OkHttpClient] honoring optional:
 * - [ProviderNetworkOptions.forceHttp11]: forces HTTP/1.1 for long-context reverse proxies.
 * - [ProviderNetworkOptions.allowSelfSignedTls]: permits self-signed TLS certificates
 *   strictly for private LAN / loopback / Tailscale hosts (never weakens public internet TLS).
 */
object LlmHttpClientFactory {

    fun resolveClient(
        baseClient: OkHttpClient,
        baseUrl: String,
        options: ProviderNetworkOptions,
    ): OkHttpClient {
        if (!options.forceHttp11 && !options.allowSelfSignedTls) {
            return baseClient
        }

        val host = runCatching { URI(baseUrl).host.orEmpty() }.getOrDefault("")
        val applySelfSigned = options.allowSelfSignedTls &&
            HttpsEnforcementInterceptor.isAllowedCleartextHost(host)

        if (!options.forceHttp11 && !applySelfSigned) {
            return baseClient
        }

        val builder = baseClient.newBuilder()
        if (options.forceHttp11) {
            builder.protocols(listOf(Protocol.HTTP_1_1))
        }
        if (applySelfSigned) {
            applyLanSelfSignedTls(builder, host)
        }
        return builder.build()
    }

    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private fun applyLanSelfSignedTls(builder: OkHttpClient.Builder, expectedHost: String) {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) {
                    throw java.security.cert.CertificateException("Empty server certificate chain")
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }
        builder.sslSocketFactory(sslContext.socketFactory, trustManager)
        builder.hostnameVerifier { hostname, _ ->
            hostname.equals(expectedHost, ignoreCase = true) &&
                HttpsEnforcementInterceptor.isAllowedCleartextHost(hostname)
        }
    }
}
