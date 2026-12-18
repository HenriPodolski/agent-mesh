package com.webjected.agentmesh.data.local.resilience

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class QuarantineRecord(
    val timestampMs: Long,
    val sourceTag: String,
    val errorMessage: String,
    val payloadPreview: String,
)

/**
 * Resilient JSON deserializer that prevents malformed/corrupt Room JSON columns or backup
 * payloads from crashing app startup. Any corrupt payload is quarantined into an append-only
 * JSONL file under app-private storage so the rest of the database continues loading normally.
 */
class TolerantJson(
    quarantineDir: File,
    val json: Json,
) {
    private val quarantineFile: File = File(quarantineDir, "corrupt_records.jsonl").apply {
        parentFile?.mkdirs()
    }
    private val lock = Any()

    private val _quarantinedCount = MutableStateFlow(countLines())
    val quarantinedCountFlow: StateFlow<Int> = _quarantinedCount.asStateFlow()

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
        synchronized(lock) {
            runCatching {
                // Prevent unbounded growth if the same corrupt row is read repeatedly
                if (quarantineFile.exists() && quarantineFile.length() > MAX_QUARANTINE_BYTES) {
                    val kept = quarantineFile.readLines().takeLast(MAX_QUARANTINE_LINES / 2)
                    quarantineFile.writeText(kept.joinToString("\n") + "\n")
                }
                val entry = QuarantineRecord(
                    timestampMs = System.currentTimeMillis(),
                    sourceTag = sourceTag,
                    errorMessage = errorMessage.take(240),
                    payloadPreview = rawPayload.take(300),
                )
                quarantineFile.appendText(json.encodeToString(entry) + "\n")
                _quarantinedCount.value = countLines()
            }
        }
    }

    fun clearQuarantine() {
        synchronized(lock) {
            runCatching {
                if (quarantineFile.exists()) quarantineFile.delete()
            }
            _quarantinedCount.value = 0
        }
    }

    private fun countLines(): Int = runCatching {
        if (!quarantineFile.exists()) 0
        else quarantineFile.useLines { seq -> seq.count { it.isNotBlank() } }
    }.getOrDefault(0)

    private companion object {
        const val MAX_QUARANTINE_BYTES = 256L * 1024L
        const val MAX_QUARANTINE_LINES = 200
    }
}
