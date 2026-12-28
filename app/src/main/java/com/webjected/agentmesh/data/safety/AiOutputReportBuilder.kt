package com.webjected.agentmesh.data.safety

import java.net.URLEncoder

enum class AiReportReason {
    HATE_OR_HARASSMENT,
    VIOLENCE_OR_SELF_HARM,
    SEXUAL_CONTENT,
    MISINFORMATION_OR_DANGEROUS,
    OTHER,
}

/**
 * Pure-Kotlin builder for user-initiated offensive AI output reports.
 * Sanitizes accidental secret patterns and bounds excerpt length so private keys
 * or unrelated conversation data never leave the device.
 */
object AiOutputReportBuilder {

    const val REPORT_EMAIL = "agentmesh@webjected.com"
    private const val MAX_OUTPUT_CHARS = 1_500
    private const val MAX_NOTE_CHARS = 800

    private val SECRET_PATTERNS = listOf(
        Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-]{12,}\b"""),
        Regex("""\b(?:sk|rk|pk)[-_][A-Za-z0-9_\-]{12,}"""),
        Regex("""\bhf_[A-Za-z0-9]{12,}\b"""),
        Regex("""\bAIza[0-9A-Za-z_\-]{20,}"""),
        Regex("""\b(?:gh[pousr]_|github_pat_|glpat-|gsk_|xai-|xox[a-z]-|npm_)[A-Za-z0-9_\-]{10,}"""),
        Regex("""\b(?:AKIA|ASIA)[0-9A-Z]{16}\b"""),
        Regex("""\beyJ[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]+\.[A-Za-z0-9_\-]*"""),
        Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?(?:-----END [A-Z ]*PRIVATE KEY-----|$)"""),
        Regex("""(?i)(?<=(?:api[_-]?key|access[_-]?token|secret|password)["']?\s{0,3}[:=]\s{0,3}["']?)[^\s"',;]{8,}"""),
    )

    fun buildReportBody(
        reasonLabel: String,
        modelLabel: String,
        userNote: String,
        includedOutput: String?,
        appVersion: String,
    ): String = buildString {
        appendLine("Agent Mesh — AI Output Report")
        appendLine("App version: ${appVersion.ifBlank { "unknown" }}")
        appendLine("Model: ${modelLabel.ifBlank { "not specified" }}")
        appendLine("Reason: $reasonLabel")

        val cleanNote = sanitize(userNote.trim()).take(MAX_NOTE_CHARS)
        if (cleanNote.isNotEmpty()) {
            appendLine()
            appendLine("Details:")
            appendLine(cleanNote)
        }

        val cleanOutput = includedOutput?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val sanitized = sanitize(raw)
            if (sanitized.length > MAX_OUTPUT_CHARS) {
                "${sanitized.take(MAX_OUTPUT_CHARS)}\n[truncated]"
            } else {
                sanitized
            }
        }
        if (cleanOutput != null) {
            appendLine()
            appendLine("Reported AI reply excerpt:")
            appendLine(cleanOutput)
        }
    }.trimEnd()

    fun buildMailtoUri(
        reasonLabel: String,
        modelLabel: String,
        userNote: String,
        includedOutput: String?,
        appVersion: String,
    ): String {
        val subject = "Agent Mesh AI Output Report: $reasonLabel"
        val body = buildReportBody(
            reasonLabel = reasonLabel,
            modelLabel = modelLabel,
            userNote = userNote,
            includedOutput = includedOutput,
            appVersion = appVersion,
        )
        return "mailto:$REPORT_EMAIL?subject=${encodeQuery(subject)}&body=${encodeQuery(body)}"
    }

    internal fun sanitize(raw: String): String {
        var result = raw
        SECRET_PATTERNS.forEach { regex ->
            result = result.replace(regex, "[REDACTED]")
        }
        return result
    }

    private fun encodeQuery(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
