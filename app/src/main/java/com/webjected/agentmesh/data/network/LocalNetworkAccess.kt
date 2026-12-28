package com.webjected.agentmesh.data.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import java.io.IOException
import java.net.InetAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.Response

/** Since Android 17, apps may only contact devices on the local network with a runtime permission. */
object LocalNetworkAccess {

    /** Older versions have no such permission, and asking them about it would report it as denied. */
    fun isGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Whether the user should be asked before contacting [host]. This device itself needs no permission,
     * and Tailscale hosts are reached through a VPN, so neither is worth a prompt.
     */
    fun isLocalNetworkHost(host: String): Boolean {
        val name = host.trim().lowercase().removeSurrounding("[", "]")
        val isThisDevice = name == "localhost" || name == "::1" || name.startsWith("127.")
        return !isThisDevice && !name.endsWith(".ts.net") && !name.startsWith("100.") &&
            HttpsEnforcementInterceptor.isAllowedCleartextHost(name)
    }

    fun isLocalNetworkUrl(url: String): Boolean =
        isLocalNetworkHost(runCatching { java.net.URI(url.trim()).host.orEmpty() }.getOrDefault(""))
}

/**
 * Android reports a blocked local connection only as a timeout. While the permission is missing, this
 * gives up sooner and names the real cause. The attempt is still made, because a VPN may reach the host.
 */
class LocalNetworkPermissionInterceptor(
    private val resolve: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
    private val isGranted: () -> Boolean,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (isGranted()) return chain.proceed(request)
        val isLocalHost = LocalNetworkAccess.isLocalNetworkHost(request.url.host)
        val attempt = if (isLocalHost) {
            chain.withConnectTimeout(BLOCKED_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } else {
            chain
        }
        return try {
            attempt.proceed(request)
        } catch (e: IOException) {
            if (!chain.call().isCanceled() && couldNotConnect(e) && (isLocalHost || resolvesToLocalNetwork(request.url.host))) {
                throw IOException(AppText.get(R.string.error_local_network_permission), e)
            }
            throw e
        }
    }

    /** A refused connection or a slow answer means the server was reached, so the permission is not the cause. */
    private fun couldNotConnect(e: IOException): Boolean {
        val messages = generateSequence<Throwable>(e) { it.cause }.take(MAX_CAUSES).map { it.message.orEmpty() }.toList()
        return when (e) {
            is UnknownHostException -> true
            is SocketTimeoutException -> messages.any { it.contains("connect", ignoreCase = true) }
            is SocketException -> messages.none {
                it.contains("refused", ignoreCase = true) || it.contains("reset", ignoreCase = true)
            }
            else -> false
        }
    }

    /** Covers a public name, such as `https://ollama.example.com`, that points at a server at home. */
    private fun resolvesToLocalNetwork(host: String): Boolean =
        runCatching { resolve(host) }.getOrDefault(emptyList()).any {
            !it.isLoopbackAddress && !it.isAnyLocalAddress && HttpsEnforcementInterceptor.isPrivateOrLocalAddress(it)
        }

    private companion object {
        const val BLOCKED_CONNECT_TIMEOUT_SECONDS = 5
        const val MAX_CAUSES = 5
    }
}
