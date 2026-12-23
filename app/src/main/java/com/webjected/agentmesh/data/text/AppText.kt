package com.webjected.agentmesh.data.text

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.webjected.agentmesh.R
import java.io.EOFException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import okhttp3.internal.http2.StreamResetException

/**
 * Translated texts for code outside composables (data layer, view model, workers, notifications).
 *
 * ponytail: global access instead of a constructor parameter in some 20 classes and pure helpers;
 * inject a [Source] if two languages are ever needed at the same time.
 */
object AppText {
    interface Source {
        fun string(@StringRes id: Int, args: Array<out Any>): String
        fun plural(@PluralsRes id: Int, count: Int, args: Array<out Any>): String
    }

    @Volatile
    private var source: Source? = null

    fun install(source: Source) {
        this.source = source
    }

    fun install(context: Context) {
        val app = context.applicationContext ?: context
        install(
            object : Source {
                // Resources are read on every call so a language change applies at once.
                override fun string(id: Int, args: Array<out Any>) =
                    if (args.isEmpty()) app.resources.getString(id) else app.resources.getString(id, *args)

                override fun plural(id: Int, count: Int, args: Array<out Any>) =
                    app.resources.getQuantityString(id, count, *args)
            },
        )
    }

    fun get(@StringRes id: Int, vararg args: Any): String =
        source?.string(id, args) ?: args.joinToString(" ")

    fun quantity(@PluralsRes id: Int, count: Int, vararg args: Any = arrayOf(count)): String =
        source?.plural(id, count, args) ?: args.joinToString(" ")

    /** Explains [error] to the user. System network errors only carry English developer messages. */
    fun forError(error: Throwable, @StringRes fallback: Int = R.string.error_unexpected): String = when {
        error is SocketTimeoutException -> get(R.string.error_timeout)
        error is UnknownHostException -> get(R.string.error_host_not_found)
        error is SSLHandshakeException || error is SSLPeerUnverifiedException || error is CertificateException ->
            get(R.string.error_insecure)
        error is SocketException || error is EOFException || error is StreamResetException || error.cause is EOFException ->
            get(R.string.error_connection)
        else -> error.message?.takeIf { it.isNotBlank() } ?: get(fallback)
    }
}
