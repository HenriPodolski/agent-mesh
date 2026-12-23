package com.webjected.agentmesh.data.local.llm

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

data class HuggingFaceAccessCheckResult(
    val isAuthorized: Boolean,
    val statusCode: Int,
    val message: String,
)

/**
 * Pure, JVM-testable Hugging Face authentication, redirect, and diagnostics policy
 * for downloading gated `.litertlm` model artifacts with classic or fine-grained tokens.
 */
object HuggingFaceDownloadAuth {

    const val USER_AGENT = "AgentMesh-Android/1.0"
    private const val MAX_REDIRECTS = 6

    private val PRESIGNED_QUERY_KEYS = setOf(
        "signature",
        "x-amz-signature",
        "policy",
        "key-pair-id",
        "x-goog-signature",
        "sig",
    )

    /**
     * Normalizes pasted tokens by stripping whitespace, embedded line breaks, and an accidental
     * leading `Bearer ` prefix.
     */
    fun normalizeToken(raw: String): String {
        val collapsed = raw
            .replace("\r", "")
            .replace("\n", "")
            .trim()
        return if (collapsed.startsWith("bearer ", ignoreCase = true)) {
            collapsed.substring(7).trim()
        } else {
            collapsed
        }
    }

    /**
     * Extracts `https://huggingface.co/<owner>/<repo>` from a Hugging Face `/resolve/` URL
     * so users can jump directly to the exact gated model card to accept its license.
     */
    fun extractRepoPageUrl(downloadUrl: String?): String? {
        val url = downloadUrl?.trim()?.toHttpUrlOrNull() ?: return null
        if (!url.host.equals("huggingface.co", ignoreCase = true)) return null
        val segments = url.pathSegments.filter { it.isNotBlank() }
        if (segments.size < 2) return null
        return "https://huggingface.co/${segments[0]}/${segments[1]}"
    }

    fun isPresignedUrl(url: HttpUrl): Boolean =
        url.queryParameterNames.any { it.lowercase() in PRESIGNED_QUERY_KEYS }

    /**
     * Decides whether to attach `Authorization: Bearer <token>` on a request or redirect hop:
     * - Never attaches auth on pre-signed CDN/S3/CloudFront URLs (they reject extra `Authorization` headers).
     * - Preserves auth across `huggingface.co`, `*.huggingface.co`, `hf.co`, and `*.hf.co` hops
     *   (OkHttp's default cross-host redirect handler strips `Authorization` on subdomain hops).
     * - Never leaks tokens to unrelated third-party hosts on redirects.
     */
    fun shouldAttachAuthHeader(
        url: HttpUrl,
        originalRequiresAuth: Boolean,
        isInitialRequest: Boolean,
    ): Boolean {
        if (isPresignedUrl(url)) return false
        val host = url.host.lowercase()
        val isHuggingFaceHost = host == "huggingface.co" ||
            host.endsWith(".huggingface.co") ||
            host == "hf.co" ||
            host.endsWith(".hf.co")
        if (isHuggingFaceHost) return true
        return isInitialRequest && originalRequiresAuth
    }

    /**
     * Executes a GET (or HEAD) download request while handling redirects manually so:
     * 1. `Authorization: Bearer` survives Hugging Face subdomain hops without leaking to pre-signed CDNs.
     * 2. `Range` headers for resumable downloads are forwarded to the final CDN hop.
     */
    fun executeWithAuthRedirects(
        client: OkHttpClient,
        initialUrl: String,
        token: String,
        requiresAuth: Boolean,
        rangeStartBytes: Long = 0L,
        method: String = "GET",
        maxRedirects: Int = MAX_REDIRECTS,
    ): Response {
        val cleanToken = normalizeToken(token)
        val noRedirectClient = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        var currentUrl = initialUrl.toHttpUrlOrNull()
            ?: throw IOException("Invalid download URL: $initialUrl")

        for (hop in 0..maxRedirects) {
            val reqBuilder = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", USER_AGENT)
            if (method == "HEAD") {
                reqBuilder.head()
            } else {
                reqBuilder.get()
                if (rangeStartBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$rangeStartBytes-")
                }
            }
            if (
                cleanToken.isNotBlank() &&
                shouldAttachAuthHeader(
                    url = currentUrl,
                    originalRequiresAuth = requiresAuth,
                    isInitialRequest = hop == 0,
                )
            ) {
                reqBuilder.header("Authorization", "Bearer $cleanToken")
            }

            val response = noRedirectClient.newCall(reqBuilder.build()).execute()
            val isRedirect = response.code in setOf(301, 302, 303, 307, 308)
            val location = response.header("Location")
            if (!isRedirect || location.isNullOrBlank()) {
                return response
            }

            val nextUrl = currentUrl.resolve(location)
            if (nextUrl == null) {
                return response
            }

            // For HEAD access checks, a redirect to a pre-signed CDN already proves auth & gated access succeeded.
            if (method == "HEAD" && isPresignedUrl(nextUrl)) {
                return response
            }

            response.close()
            if (hop == maxRedirects) {
                throw IOException("Too many redirects while downloading model.")
            }
            currentUrl = nextUrl
        }

        throw IOException("Too many redirects while downloading model.")
    }

    /**
     * Probes gated model access using `HEAD` with the user's token (works with fine-grained tokens
     * scoped strictly to gated repo reads, without requiring general account/whoami permissions).
     */
    fun verifyAccess(
        client: OkHttpClient,
        downloadUrl: String,
        rawToken: String,
    ): HuggingFaceAccessCheckResult {
        val cleanToken = normalizeToken(rawToken)
        if (cleanToken.isBlank()) {
            return HuggingFaceAccessCheckResult(
                isAuthorized = false,
                statusCode = 0,
                message = "Enter a Hugging Face access token first.",
            )
        }
        val repoPageUrl = extractRepoPageUrl(downloadUrl)
        return try {
            executeWithAuthRedirects(
                client = client,
                initialUrl = downloadUrl,
                token = cleanToken,
                requiresAuth = true,
                method = "HEAD",
            ).use { response ->
                val isSuccessOrRedirect = response.isSuccessful || response.code in setOf(301, 302, 303, 307, 308)
                if (isSuccessOrRedirect) {
                    HuggingFaceAccessCheckResult(
                        isAuthorized = true,
                        statusCode = response.code,
                        message = "Token verified — gated model access is granted.",
                    )
                } else {
                    val bodySnippet = runCatching { response.body.string().take(400) }.getOrNull()
                    HuggingFaceAccessCheckResult(
                        isAuthorized = false,
                        statusCode = response.code,
                        message = formatHttpError(
                            statusCode = response.code,
                            xErrorCode = response.header("X-Error-Code"),
                            xErrorMessage = response.header("X-Error-Message"),
                            bodySnippet = bodySnippet,
                            repoPageUrl = repoPageUrl,
                        ),
                    )
                }
            }
        } catch (t: Throwable) {
            HuggingFaceAccessCheckResult(
                isAuthorized = false,
                statusCode = 0,
                message = "Could not verify token: ${t.message ?: t::class.simpleName}",
            )
        }
    }

    fun formatHttpError(
        statusCode: Int,
        xErrorCode: String?,
        xErrorMessage: String?,
        bodySnippet: String?,
        repoPageUrl: String?,
    ): String {
        val rawDetail = xErrorMessage?.trim()?.takeIf { it.isNotBlank() }
            ?: bodySnippet?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("<") }
        val isGated = xErrorCode.equals("GatedRepo", ignoreCase = true) ||
            rawDetail?.contains("restricted", ignoreCase = true) == true ||
            rawDetail?.contains("authorized list", ignoreCase = true) == true ||
            rawDetail?.contains("gated", ignoreCase = true) == true

        return when (statusCode) {
            403 -> if (isGated) {
                val repoHint = repoPageUrl?.let { " at $it" }.orEmpty()
                "Access to this gated model is not authorized yet (HTTP 403). Accept the model license$repoHint and confirm your fine-grained token has 'Read access to contents of all public gated repos you can access'."
            } else {
                val detail = rawDetail?.let { " ($it)" }.orEmpty()
                "Hugging Face denied access (HTTP 403)$detail. Ensure your fine-grained token has 'Read access to contents of all public gated repos you can access' and you accepted the model license."
            }
            401 -> if (isGated) {
                "Hugging Face rejected authentication for this gated model (HTTP 401). Check that your token starts with hf_, is not revoked, and has gated repo read access."
            } else {
                val detail = rawDetail?.let { ": $it" }.orEmpty()
                "Hugging Face authentication failed (HTTP 401)$detail. Verify your token is valid and not revoked."
            }
            404 -> "Model file was not found on Hugging Face (HTTP 404)."
            else -> {
                val detail = rawDetail?.let { ": $it" }.orEmpty()
                "Download failed (HTTP $statusCode)$detail."
            }
        }
    }
}
