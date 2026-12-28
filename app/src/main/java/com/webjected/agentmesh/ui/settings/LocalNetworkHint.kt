package com.webjected.agentmesh.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.network.LocalNetworkAccess
import com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector

/**
 * The hint below a server URL field. If [url] will trigger Android's permission dialog, whose own text
 * only speaks of "nearby devices", it explains that; otherwise it is [default].
 *
 * Returns an id instead of being composable: the field must not be recreated, and lose focus, while typing.
 */
@StringRes
internal fun serverUrlHint(context: Context, url: String, @StringRes default: Int): Int {
    val normalized = EndpointAutoDetector.normalizeInputUrl(url)
    // Without a dot or port this may be the start of a public name that is still being typed.
    val looksComplete = normalized.substringAfter("://").any { it == '.' || it == ':' }
    val willAsk = looksComplete && LocalNetworkAccess.isLocalNetworkUrl(normalized) && !LocalNetworkAccess.isGranted(context)
    return if (willAsk) R.string.local_network_permission_hint else default
}
