package com.webjected.agentmesh.data.browser

import com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

sealed interface UrlValidationResult {
    data class Valid(
        val normalizedUrl: String,
        val origin: String,
        val domain: String,
    ) : UrlValidationResult

    data class Invalid(val reason: String) : UrlValidationResult
}

/**
 * Pure-Kotlin security & reliability guardrails for `mcp://device.browser`.
 * Enforces HTTPS-only navigation, external scheme blocking, sensitive input detection,
 * CAPTCHA/login wall detection, and deterministic structured JSON error payloads.
 */
object BrowserGuardrails {

    const val DEFAULT_MAX_BROWSER_STEPS = 10
    const val DEFAULT_MAX_DOM_CHARS = 8_000
    const val MAX_ALLOWED_DOM_CHARS = 20_000

    private val BLOCKED_SCHEMES = setOf(
        "intent",
        "tel",
        "mailto",
        "sms",
        "smsto",
        "file",
        "content",
        "javascript",
        "data",
        "blob",
        "market",
        "geo",
        "about",
    )

    private val SENSITIVE_AUTOCOMPLETE_TOKENS = setOf(
        "current-password",
        "new-password",
        "one-time-code",
        "cc-number",
        "cc-csc",
        "cc-exp",
        "cc-exp-month",
        "cc-exp-year",
        "cc-name",
        "cc-type",
    )

    private val SENSITIVE_FIELD_REGEX = Regex(
        pattern = "(password|passwd|passcode|pin\\b|cvv|cvc|csc|card.?number|credit.?card|debit.?card|iban|routing.?number|ssn|social.?security|2fa|two.?factor|otp|one.?time|verification.?code|security.?code)",
        option = RegexOption.IGNORE_CASE,
    )

    private val CAPTCHA_TEXT_REGEX = Regex(
        pattern = "(verify you are human|i'm not a robot|i am not a robot|captcha|cloudflare.*checking your browser|just a moment\\.\\.\\.|attention required!.*cloudflare|complete the security check|bot detection|press & hold|hcaptcha|recaptcha|turnstile)",
        option = RegexOption.IGNORE_CASE,
    )

    private val LOGIN_URL_REGEX = Regex(
        pattern = "(/login|/signin|/sign-in|/auth|/oauth|/sso|/session/new|/accounts/login|/checkpoint|/challenge)",
        option = RegexOption.IGNORE_CASE,
    )

    private val LOGIN_TITLE_REGEX = Regex(
        pattern = "(^|\\b)(sign in|log in|login|sign into|verify your identity|two-factor|2-step verification)(\\b|$)",
        option = RegexOption.IGNORE_CASE,
    )

    /**
     * Validates a URL requested by `browser_open`.
     * Enforces HTTPS only by default and strips unsafe schemes.
     */
    fun validateOpenUrl(rawUrl: String): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return UrlValidationResult.Invalid("URL must not be empty.")
        }

        val withScheme = if (!trimmed.contains("://") && !trimmed.contains(":")) {
            "https://$trimmed"
        } else {
            trimmed
        }

        val scheme = withScheme.substringBefore(':').lowercase(Locale.US)
        if (scheme in BLOCKED_SCHEMES) {
            return UrlValidationResult.Invalid("Blocked unsafe or external URI scheme '$scheme://'.")
        }
        if (scheme != "https") {
            return UrlValidationResult.Invalid(
                "Only HTTPS URLs are permitted by default (received '$scheme://').",
            )
        }

        val url = withScheme.toHttpUrlOrNull()
            ?: return UrlValidationResult.Invalid("Malformed URL: '$rawUrl'.")
        if (HttpsEnforcementInterceptor.isAllowedCleartextHost(url.host)) {
            return UrlValidationResult.Invalid(
                "Blocked navigation to private or local host '${url.host}'.",
            )
        }

        return UrlValidationResult.Valid(
            normalizedUrl = url.toString(),
            origin = originOf(url),
            domain = url.host,
        )
    }

    /**
     * Checks whether a navigation inside `WebViewClient.shouldOverrideUrlLoading` is permitted.
     * Strictly intercepts non-HTTP(S) schemes (`intent://`, `tel://`, `mailto://`, etc.),
     * cleartext HTTP, and private/local network hosts.
     */
    fun isAllowedWebViewNavigation(rawUrl: String?): Boolean {
        val url = parseWebUrl(rawUrl) ?: return false
        return url.isHttps && !HttpsEnforcementInterceptor.isAllowedCleartextHost(url.host)
    }

    /**
     * Checks whether a WebView subresource request (`shouldInterceptRequest`) is permitted.
     * Allows only public `https://` hosts plus renderer-local `data:`/`blob:` resources,
     * blocking `http://` (including `http://localhost` which Chromium treats as trustworthy)
     * and any private/LAN/loopback hosts.
     */
    fun isAllowedWebViewSubresource(rawUrl: String?): Boolean {
        val scheme = rawUrl?.trim()?.substringBefore(':')?.lowercase(Locale.US)
        return scheme == "data" || scheme == "blob" || isAllowedWebViewNavigation(rawUrl)
    }

    fun extractOrigin(rawUrl: String?): String? = parseWebUrl(rawUrl)?.let(::originOf)

    fun extractDomain(rawUrl: String?): String = parseWebUrl(rawUrl)?.host.orEmpty()

    /** Parses like a browser: `java.net.URI` rejects URLs that pages really use, e.g. with a raw `|`. */
    private fun parseWebUrl(rawUrl: String?): HttpUrl? = rawUrl?.trim()?.toHttpUrlOrNull()

    private fun originOf(url: HttpUrl): String {
        val host = if (':' in url.host) "[${url.host}]" else url.host
        val portPart = if (url.port == HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
        return "${url.scheme}://$host$portPart"
    }

    /**
     * Returns true if the target input element appears to be a sensitive password, OTP, or payment field
     * that the agent must never type into without user Take Over.
     */
    fun isSensitiveInputField(
        inputType: String?,
        autocomplete: String?,
        name: String?,
        id: String?,
        placeholder: String?,
        ariaLabel: String?,
    ): Boolean {
        val type = inputType?.trim()?.lowercase(Locale.US).orEmpty()
        if (type == "password") return true

        val acTokens = autocomplete
            ?.lowercase(Locale.US)
            ?.split(Regex("\\s+"))
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (acTokens.any { it in SENSITIVE_AUTOCOMPLETE_TOKENS || it.startsWith("cc-") }) {
            return true
        }

        val combined = listOfNotNull(name, id, placeholder, ariaLabel)
            .joinToString(" ")
        return combined.isNotBlank() && SENSITIVE_FIELD_REGEX.containsMatchIn(combined)
    }

    /**
     * Inspects current page signals and returns a concise gate reason if a CAPTCHA, login wall,
     * or password challenge is present, or `null` when normal browsing can continue.
     */
    fun detectAuthOrCaptchaGate(
        url: String,
        title: String,
        visibleTextSample: String,
        hasPasswordInput: Boolean,
        hasCaptchaWidget: Boolean,
    ): String? {
        if (hasCaptchaWidget || CAPTCHA_TEXT_REGEX.containsMatchIn(visibleTextSample) || CAPTCHA_TEXT_REGEX.containsMatchIn(title)) {
            return "CAPTCHA or human verification challenge detected"
        }
        if (hasPasswordInput) {
            return "Password / login input detected on page"
        }
        if (LOGIN_URL_REGEX.containsMatchIn(url) && LOGIN_TITLE_REGEX.containsMatchIn(title)) {
            return "Login wall detected on page"
        }
        return null
    }

    fun buildUserActionRequiredJson(url: String, detail: String): String =
        buildJsonObject {
            put("status", "blocked")
            put("reason", "user_action_required")
            put("url", url)
            put("detail", detail)
            put("nextAction", "Prompt the user to tap 'Take Over' in the browser sheet, complete the step manually, and tap 'Resume Agent'.")
        }.toString()

    fun buildRequiresForegroundJson(toolName: String): String =
        buildJsonObject {
            put("status", "error")
            put("reason", "requires_foreground")
            put("tool", toolName)
            put("message", "Interactive WebView browser tools require Agent Mesh to be in the foreground. Run this task manually to supervise browsing.")
        }.toString()

    fun buildStepLimitJson(maxSteps: Int, url: String): String =
        buildJsonObject {
            put("status", "blocked")
            put("reason", "step_limit_reached")
            put("maxSteps", maxSteps)
            put("url", url)
            put("message", "Reached the $maxSteps-step browser tool cap for this turn. Summarize progress or ask the user to continue / take over.")
        }.toString()
}
