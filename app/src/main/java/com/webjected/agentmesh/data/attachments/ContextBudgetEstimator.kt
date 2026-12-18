package com.webjected.agentmesh.data.attachments

import com.webjected.agentmesh.data.remote.llm.LlmMessage

data class ContextBudgetStatus(
    val estimatedTokens: Int,
    val maxContextTokens: Int,
    val usageFraction: Float,
    val isWarning: Boolean,
    val isCritical: Boolean,
) {
    val usagePercent: Int
        get() = (usageFraction * 100f).toInt().coerceIn(0, 999)
}

/**
 * Fast heuristic context-window estimator (~4 chars/token + fixed vision image token budget)
 * supporting both automatic model windows and a user-configured per-chat token cap / truncation limit.
 */
object ContextBudgetEstimator {
    const val WARNING_THRESHOLD = 0.80f
    const val CRITICAL_THRESHOLD = 0.95f
    private const val TOKENS_PER_IMAGE = 1024

    fun estimate(
        systemPrompt: String,
        historyTexts: List<String>,
        draftText: String,
        pendingAttachments: List<PendingAttachment>,
        toolSchemaChars: Int = 0,
        modelId: String = "",
        configuredTokenCap: Int = 0,
    ): ContextBudgetStatus {
        val modelWindow = inferContextWindowTokens(modelId)
        val maxContext = if (configuredTokenCap > 0) minOf(modelWindow, configuredTokenCap) else modelWindow
        val charCount = systemPrompt.length +
            historyTexts.sumOf { it.length } +
            draftText.length +
            toolSchemaChars +
            pendingAttachments.sumOf { it.extractedText?.length ?: 0 }

        val imageCount = pendingAttachments.count { it.kind == AttachmentKind.IMAGE }
        val textTokens = (charCount + 3) / 4
        val messageOverhead = (historyTexts.size + 2) * 8
        val totalEstimated = textTokens + (imageCount * TOKENS_PER_IMAGE) + messageOverhead
        val fraction = if (maxContext > 0) totalEstimated.toFloat() / maxContext.toFloat() else 0f

        return ContextBudgetStatus(
            estimatedTokens = totalEstimated,
            maxContextTokens = maxContext,
            usageFraction = fraction,
            isWarning = fraction >= WARNING_THRESHOLD,
            isCritical = fraction >= CRITICAL_THRESHOLD,
        )
    }

    /**
     * Trims oldest turns from [messages] to stay within [tokenCap] while always preserving
     * at least the most recent user message.
     */
    fun trimHistoryToTokenCap(
        messages: List<LlmMessage>,
        systemPrompt: String,
        tokenCap: Int,
    ): List<LlmMessage> {
        if (tokenCap <= 0 || messages.size <= 1) return messages
        val systemTokens = (systemPrompt.length + 3) / 4 + 16
        val budget = (tokenCap - systemTokens).coerceAtLeast(256)

        var used = 0
        val keptReversed = mutableListOf<LlmMessage>()
        for (i in messages.lastIndex downTo 0) {
            val msg = messages[i]
            val msgTokens = ((msg.content.length + 3) / 4) + (msg.images.size * TOKENS_PER_IMAGE) + 8
            if (keptReversed.isEmpty() || used + msgTokens <= budget) {
                keptReversed += msg
                used += msgTokens
            } else {
                break
            }
        }
        return keptReversed.asReversed()
    }

    fun inferContextWindowTokens(modelId: String): Int {
        val lower = modelId.lowercase()
        return when {
            lower.contains("local::") || lower.contains("litert") -> 4_096
            lower.contains("gemini-2.5") || lower.contains("gemini-2.0") || lower.contains("gemini-1.5") -> 1_000_000
            lower.contains("claude") -> 200_000
            lower.contains("gpt-4.1") -> 1_000_000
            lower.contains("gpt-4o") || lower.contains("o3") || lower.contains("o1") -> 128_000
            lower.contains("deepseek") -> 64_000
            lower.contains("qwen") || lower.contains("llama") -> 32_000
            else -> 32_000
        }
    }
}
