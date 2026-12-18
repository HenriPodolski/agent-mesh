package com.webjected.agentmesh.data.local.llm

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs

data class DeviceMemorySnapshot(
    val availableRamGb: Float,
    val totalRamGb: Float,
    val freeStorageGb: Float,
    val isLowMemory: Boolean,
)

class DeviceMemoryMonitor(
    private val context: Context,
) {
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
        )
    }

    fun freeStorageBytes(): Long = runCatching {
        StatFs(context.filesDir.absolutePath).availableBytes
    }.getOrDefault(0L)

    companion object {
        private const val BYTES_PER_GB = 1024f * 1024f * 1024f
        private val GB_REGEX = Regex("""(\d+(?:\.\d+)?)\s*GB""", RegexOption.IGNORE_CASE)

        fun parseRamGbFromLabel(label: String): Float =
            GB_REGEX.find(label)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 1.5f

        fun classifyCompatibility(
            requiredRamGb: Float,
            availableRamGb: Float,
            totalRamGb: Float,
        ): String = when {
            availableRamGb >= requiredRamGb * 1.25f && totalRamGb >= requiredRamGb * 2.0f -> "Recommended"
            availableRamGb >= requiredRamGb * 0.85f || totalRamGb >= requiredRamGb * 1.5f -> "Tight RAM"
            else -> "Insufficient RAM"
        }
    }
}
