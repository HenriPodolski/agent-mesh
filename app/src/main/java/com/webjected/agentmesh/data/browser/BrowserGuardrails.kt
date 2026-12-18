package com.webjected.agentmesh.data.browser

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URI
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

        val uri = runCatching { URI(withScheme) }.getOrNull()
            ?: return UrlValidationResult.Invalid("Malformed URL: '$rawUrl'.")

        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme in BLOCKED_SCHEMES) {
            return UrlValidationResult.Invalid("Blocked unsafe or external URI scheme '$scheme://'.")
        }
        if (scheme != "https") {
            return UrlValidationResult.Invalid(
                "Only HTTPS URLs are permitted by default (received '$scheme://').",
            )
        }

        val host = uri.host?.lowercase(Locale.US).orEmpty()
        if (host.isBlank()) {
            return UrlValidationResult.Invalid("URL is missing a valid hostname.")
        }

        val portPart = if (uri.port != -1 && uri.port != 443) ":${uri.port}" else ""
        val origin = "https://$host$portPart"
        return UrlValidationResult.Valid(
            normalizedUrl = uri.toASCIIString(),
            origin = origin,
            domain = host,
        )
    }

    /**
     * Checks whether a navigation inside `WebViewClient.shouldOverrideUrlLoading` is permitted.
     * Strictly intercepts non-HTTP(S) schemes (`intent://`, `tel://`, `mailto://`, etc.) and cleartext HTTP.
     */
    fun isAllowedWebViewNavigation(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme in BLOCKED_SCHEMES) return false
        return scheme == "https" && !uri.host.isNullOrBlank()
    }

    fun extractOrigin(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        val host = uri.host?.lowercase(Locale.US) ?: return null
        val portPart = if (uri.port != -1 && uri.port != 443 && uri.port != 80) ":${uri.port}" else ""
        return "$scheme://$host$portPart"
    }

    fun extractDomain(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return ""
        return runCatching { URI(rawUrl.trim()).host.orEmpty().lowercase(Locale.US) }
            .getOrDefault("")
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
