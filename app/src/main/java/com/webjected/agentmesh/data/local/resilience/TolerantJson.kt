package com.webjected.agentmesh.data.local.resilience

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class QuarantineRecord(
    val timestampMs: Long,
    val sourceTag: String,
    val errorMessage: String,
    val payloadPreview: String,
)

/**
 * Resilient JSON deserializer that prevents malformed/corrupt Room JSON columns or backup
 * payloads from crashing app startup.
 *
 * - Zero Main-thread disk I/O during construction or decoding (initial count and file appends
 *   run asynchronously on [ioDispatcher]).
 * - Deduplicates repeated corrupt payloads in memory by `(sourceTag, payloadHash, length)` so
 *   re-evaluating a reactive Flow never causes an infinite quarantine/re-emission feedback loop.
 */
class TolerantJson(
    quarantineDir: File,
    val json: Json,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val quarantineFile: File = File(quarantineDir, "corrupt_records.jsonl")
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val fileLock = Any()
    private val seenFingerprints: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _quarantinedCount = MutableStateFlow(0)
    val quarantinedCountFlow: StateFlow<Int> = _quarantinedCount.asStateFlow()

    init {
        ioScope.launch {
            val initial = synchronized(fileLock) { countLines() }
            if (initial > 0) {
                _quarantinedCount.update { current -> maxOf(current, initial) }
            }
        }
    }

    fun quarantinedCount(): Int = _quarantinedCount.value

    inline fun <reified T> decodeOrQuarantine(
        raw: String?,
        sourceTag: String,
        fallback: T,
    ): T {
        if (raw.isNullOrBlank()) return fallback
        return try {
            json.decodeFromString<T>(raw)
        } catch (t: Throwable) {
            recordQuarantine(
                sourceTag = sourceTag,
                errorMessage = t.message ?: t::class.simpleName.orEmpty(),
                rawPayload = raw,
            )
            fallback
        }
    }

    fun recordQuarantine(
        sourceTag: String,
        errorMessage: String,
        rawPayload: String,
    ) {
        val fingerprint = "$sourceTag:${rawPayload.hashCode()}:${rawPayload.length}"
        if (!seenFingerprints.add(fingerprint)) {
            return
        }
        if (seenFingerprints.size > MAX_SEEN_FINGERPRINTS) {
            seenFingerprints.clear()
            seenFingerprints.add(fingerprint)
        }

        _quarantinedCount.update { it + 1 }

        val entry = QuarantineRecord(
            timestampMs = System.currentTimeMillis(),
            sourceTag = sourceTag,
            errorMessage = errorMessage.take(240),
            payloadPreview = rawPayload.take(300),
        )
        ioScope.launch {
            synchronized(fileLock) {
                runCatching {
                    quarantineFile.parentFile?.mkdirs()
                    if (quarantineFile.exists() && quarantineFile.length() > MAX_QUARANTINE_BYTES) {
                        val kept = quarantineFile.readLines().takeLast(MAX_QUARANTINE_LINES / 2)
                        quarantineFile.writeText(kept.joinToString("\n") + "\n")
                    }
                    quarantineFile.appendText(json.encodeToString(entry) + "\n")
                }
            }
        }
    }

    fun clearQuarantine() {
        seenFingerprints.clear()
        _quarantinedCount.value = 0
        ioScope.launch {
            synchronized(fileLock) {
                runCatching {
                    if (quarantineFile.exists()) quarantineFile.delete()
                }
            }
        }
    }

    private fun countLines(): Int = runCatching {
        if (!quarantineFile.exists()) 0
        else quarantineFile.useLines { seq -> seq.count { it.isNotBlank() } }
    }.getOrDefault(0)

    private companion object {
        const val MAX_QUARANTINE_BYTES = 256L * 1024L
        const val MAX_QUARANTINE_LINES = 200
        const val MAX_SEEN_FINGERPRINTS = 512
    }
}
