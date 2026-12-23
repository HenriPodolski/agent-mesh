package com.webjected.agentmesh.ui.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure, locale-aware relative timestamp formatter for thread list rows.
 * Caller supplies localized string templates from Android resources so the logic stays JVM-testable.
 */
object RelativeTimeFormatter {

    fun format(
        epochMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        justNowLabel: String,
        minutesAgoFormatter: (Long) -> String,
        locale: Locale = Locale.getDefault(),
        dayFormatter: (Long) -> String = { SimpleDateFormat("MMM d", locale).format(Date(it)) },
    ): String {
        val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
        return when {
            diffMs < 60_000L -> justNowLabel
            diffMs < 3_600_000L -> minutesAgoFormatter((diffMs / 60_000L).coerceAtLeast(1L))
            diffMs < 86_400_000L -> SimpleDateFormat("HH:mm", locale).format(Date(epochMs))
            else -> dayFormatter(epochMs)
        }
    }
}
