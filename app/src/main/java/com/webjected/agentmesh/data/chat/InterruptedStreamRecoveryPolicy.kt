package com.webjected.agentmesh.data.chat

enum class InterruptedStreamCause {
    LOCAL_OR_LOW_MEMORY,
    UNEXPECTED_TERMINATION,
}

data class InterruptedStreamRecoveryDecision(
    val cause: InterruptedStreamCause,
    val status: String = "ERROR",
    val suggestModelSwitch: Boolean,
)

/**
 * Pure domain policy determining how orphaned `STREAMING` messages discovered on app launch
 * (e.g. after Android LMKD kills, ANRs, OOMs, or force-closes) should be transitioned so users
 * see a clear explanation instead of a blank or silently stopped reply.
 */
object InterruptedStreamRecoveryPolicy {

    fun classify(
        conversationModelId: String?,
        previousExitWasLowMemoryOrAnr: Boolean,
    ): InterruptedStreamRecoveryDecision {
        val isLocalModel = conversationModelId
            ?.takeIf { it.isNotBlank() }
            ?.let { ChatSessionManager.parseModelKey(it).providerId == "local" }
            ?: false

        return if (isLocalModel || previousExitWasLowMemoryOrAnr) {
            InterruptedStreamRecoveryDecision(
                cause = InterruptedStreamCause.LOCAL_OR_LOW_MEMORY,
                status = "ERROR",
                suggestModelSwitch = true,
            )
        } else {
            InterruptedStreamRecoveryDecision(
                cause = InterruptedStreamCause.UNEXPECTED_TERMINATION,
                status = "ERROR",
                suggestModelSwitch = false,
            )
        }
    }
}
