package com.webjected.agentmesh.data.local.llm

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.StatFs

enum class RamCompatibility {
    RECOMMENDED,
    TIGHT,
    INSUFFICIENT,
}

data class DeviceMemorySnapshot(
    val availableRamGb: Float,
    val totalRamGb: Float,
    val freeStorageGb: Float,
    val isLowMemory: Boolean,
)

class DeviceMemoryMonitor(
    private val context: Context,
) {
    private data class CachedSnapshot(
        val capturedAtMs: Long,
        val snapshot: DeviceMemorySnapshot,
    )

    @Volatile
    private var cached: CachedSnapshot? = null

    /**
     * Returns a recently cached memory snapshot to avoid repeated `ActivityManager` IPC
     * and `StatFs` syscalls during high-frequency UI state emissions (typing/streaming).
     */
    fun cachedSnapshot(maxAgeMs: Long = DEFAULT_CACHE_TTL_MS): DeviceMemorySnapshot {
        val now = System.currentTimeMillis()
        val existing = cached
        if (existing != null && (now - existing.capturedAtMs) in 0L..maxAgeMs) {
            return existing.snapshot
        }
        return snapshot()
    }

    fun invalidateCache() {
        cached = null
    }

    fun snapshot(): DeviceMemorySnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)

        val availRam = if (info.availMem > 0L) info.availMem / BYTES_PER_GB else 2.0f
        val totalRam = if (info.totalMem > 0L) info.totalMem / BYTES_PER_GB else 6.0f

        val freeStorage = runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes / BYTES_PER_GB
        }.getOrDefault(4.0f)

        return DeviceMemorySnapshot(
            availableRamGb = availRam,
            totalRamGb = totalRam,
            freeStorageGb = freeStorage,
            isLowMemory = info.lowMemory,
        ).also { fresh ->
            cached = CachedSnapshot(System.currentTimeMillis(), fresh)
        }
    }

    fun freeStorageBytes(): Long = runCatching {
        StatFs(context.filesDir.absolutePath).availableBytes
    }.getOrDefault(0L)

    fun wasPreviousExitLowMemoryOrAnr(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return false
            val latest = am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull()
                ?: return false
            latest.reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
                latest.reason == ApplicationExitInfo.REASON_ANR ||
                latest.reason == ApplicationExitInfo.REASON_CRASH_NATIVE
        }.getOrDefault(false)
    }

    companion object {
        private const val BYTES_PER_GB = 1024f * 1024f * 1024f
        private const val DEFAULT_CACHE_TTL_MS = 10_000L
        private const val MIN_OS_HEADROOM_GB = 1.0f
        const val RECOMMENDED_MAX_TOKENS = 4096
        const val TIGHT_RAM_MAX_TOKENS = 2048
        private val GB_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*GB""", RegexOption.IGNORE_CASE)

        fun parseRamGbFromLabel(label: String): Float =
            GB_REGEX.find(label)?.groupValues?.getOrNull(1)?.replace(',', '.')?.toFloatOrNull() ?: 1.5f

        /**
         * Classifies whether a device can safely run a local model of [requiredRamGb].
         *
         * Both available RAM and total RAM (with minimum OS headroom) must hold; an OR
         * check would let 2.5-3 GB devices attempt models that trigger LMKD kills.
         */
        fun classifyCompatibility(
            requiredRamGb: Float,
            availableRamGb: Float,
            totalRamGb: Float,
        ): RamCompatibility = when {
            availableRamGb >= requiredRamGb * 1.25f &&
                totalRamGb >= requiredRamGb * 2.0f -> RamCompatibility.RECOMMENDED
            availableRamGb >= requiredRamGb * 0.90f &&
                totalRamGb >= requiredRamGb * 1.6f &&
                (totalRamGb - requiredRamGb) >= MIN_OS_HEADROOM_GB -> RamCompatibility.TIGHT
            else -> RamCompatibility.INSUFFICIENT
        }

        fun maxTokensFor(compatibility: RamCompatibility): Int = when (compatibility) {
            RamCompatibility.RECOMMENDED -> RECOMMENDED_MAX_TOKENS
            RamCompatibility.TIGHT -> TIGHT_RAM_MAX_TOKENS
            RamCompatibility.INSUFFICIENT -> TIGHT_RAM_MAX_TOKENS
        }
    }
}
