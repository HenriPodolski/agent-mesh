package com.webjected.agentmesh.data.worker

import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.db.ScheduledTaskEntity
import com.webjected.agentmesh.data.text.AppText
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class TaskFrequency {
    ONCE,
    HOURLY,
    DAILY,
    WEEKLY,
    MONTHLY,
    MANUAL,
}

/**
 * Structured, calendar-accurate recurrence rule for a Planned Task.
 * Supports one-time runs, hourly/daily/weekly/monthly intervals, arbitrary multi-day weekly rules
 * (e.g. Monday & Wednesday every 2 weeks), optional start/end dates, and on-demand manual tasks.
 */
@Serializable
data class TaskScheduleSpec(
    val frequency: TaskFrequency = TaskFrequency.DAILY,
    val interval: Int = 1,
    val hour: Int = 8,
    val minute: Int = 0,
    val daysOfWeek: List<Int> = emptyList(), // ISO-8601: 1 = Monday .. 7 = Sunday
    val dayOfMonth: Int? = null, // 1..31 for MONTHLY
    val startDateIso: String? = null, // "YYYY-MM-DD"
    val endDateIso: String? = null, // Optional inclusive "YYYY-MM-DD"
) {
    fun normalized(today: LocalDate = LocalDate.now()): TaskScheduleSpec {
        val clampedHour = hour.coerceIn(0, 23)
        val clampedMinute = minute.coerceIn(0, 59)
        val parsedStart = parseIsoDate(startDateIso)
        val parsedEnd = parseIsoDate(endDateIso)?.takeIf { end ->
            parsedStart == null || !end.isBefore(parsedStart)
        }
        val clampedInterval = when (frequency) {
            TaskFrequency.HOURLY -> interval.coerceIn(1, 24)
            TaskFrequency.DAILY -> interval.coerceIn(1, 365)
            TaskFrequency.WEEKLY -> interval.coerceIn(1, 52)
            TaskFrequency.MONTHLY -> interval.coerceIn(1, 12)
            TaskFrequency.ONCE, TaskFrequency.MANUAL -> 1
        }
        val cleanDays = if (frequency == TaskFrequency.WEEKLY) {
            val valid = daysOfWeek.filter { it in 1..7 }.distinct().sorted()
            valid.ifEmpty { listOf((parsedStart ?: today).dayOfWeek.value) }
        } else {
            emptyList()
        }
        val cleanDayOfMonth = if (frequency == TaskFrequency.MONTHLY) {
            (dayOfMonth ?: parsedStart?.dayOfMonth ?: today.dayOfMonth).coerceIn(1, 31)
        } else {
            null
        }
        val effectiveStart = when (frequency) {
            TaskFrequency.ONCE -> (parsedStart ?: today).toString()
            TaskFrequency.MANUAL -> null
            else -> parsedStart?.toString()
        }
        val effectiveEnd = if (frequency == TaskFrequency.ONCE || frequency == TaskFrequency.MANUAL) {
            null
        } else {
            parsedEnd?.toString()
        }
        return copy(
            interval = clampedInterval,
            hour = clampedHour,
            minute = clampedMinute,
            daysOfWeek = cleanDays,
            dayOfMonth = cleanDayOfMonth,
            startDateIso = effectiveStart,
            endDateIso = effectiveEnd,
        )
    }

    /**
     * Fixes the starting point of an "every N hours" rule when the task is saved. Intervals that do
     * not divide a day evenly (e.g. 5 hours) would otherwise shift at every midnight.
     */
    fun withStableHourlyAnchor(today: LocalDate = LocalDate.now()): TaskScheduleSpec =
        if (frequency == TaskFrequency.HOURLY && startDateIso == null && 24 % interval.coerceAtLeast(1) != 0) {
            copy(startDateIso = today.toString())
        } else {
            this
        }

    /**
     * Legacy cadence tag kept synchronized in Room for backward compatibility.
     */
    fun toLegacyCadenceType(): String = when (frequency) {
        TaskFrequency.ONCE -> "ONCE"
        TaskFrequency.HOURLY -> "HOURLY"
        TaskFrequency.DAILY -> "DAILY"
        TaskFrequency.WEEKLY -> if (interval == 1 && daysOfWeek.sorted() == WEEKDAY_ISO_DAYS) "WEEKDAYS" else "WEEKLY"
        TaskFrequency.MONTHLY -> "MONTHLY"
        TaskFrequency.MANUAL -> "MANUAL"
    }

    fun toJson(json: Json): String = json.encodeToString(this)

    /**
     * Computes the next scheduled execution strictly after [nowMillis], or `null` if the task is
     * manual, one-time in the past, or past its inclusive [endDateIso].
     */
    fun computeNextRun(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ZonedDateTime? {
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val norm = normalized(now.toLocalDate())
        val endDate = parseIsoDate(norm.endDateIso)
        val startDate = parseIsoDate(norm.startDateIso)

        val candidate: ZonedDateTime? = when (norm.frequency) {
            TaskFrequency.MANUAL -> null

            TaskFrequency.ONCE -> {
                val targetDate = startDate ?: now.toLocalDate()
                val atTime = targetDate.atTime(norm.hour, norm.minute).atZone(zoneId)
                when {
                    atTime.isAfter(now) -> atTime
                    startDateIso == null -> targetDate.plusDays(1).atTime(norm.hour, norm.minute).atZone(zoneId)
                    else -> null
                }
            }

            TaskFrequency.HOURLY -> {
                val step = norm.interval.toLong()
                val anchorDate = startDate ?: now.toLocalDate()
                val anchor = anchorDate.atTime(norm.hour, norm.minute).atZone(zoneId).let {
                    // Without a start date the task is already running, so just after midnight it
                    // continues from yesterday's rhythm instead of waiting for today's anchor time.
                    if (startDate == null && it.isAfter(now)) it.minusDays(1) else it
                }
                if (anchor.isAfter(now)) {
                    anchor
                } else {
                    val elapsedHours = ChronoUnit.HOURS.between(anchor, now).coerceAtLeast(0L)
                    var next = anchor.plusHours(((elapsedHours / step) + 1L) * step)
                    while (!next.isAfter(now)) {
                        next = next.plusHours(step)
                    }
                    next
                }
            }

            TaskFrequency.DAILY -> {
                val step = norm.interval.toLong()
                val anchor = startDate ?: now.toLocalDate()
                var date = if (anchor.isBefore(now.toLocalDate())) {
                    val daysDiff = ChronoUnit.DAYS.between(anchor, now.toLocalDate())
                    anchor.plusDays((daysDiff / step) * step)
                } else {
                    anchor
                }
                var atTime = date.atTime(norm.hour, norm.minute).atZone(zoneId)
                while (!atTime.isAfter(now)) {
                    date = date.plusDays(step)
                    atTime = date.atTime(norm.hour, norm.minute).atZone(zoneId)
                }
                atTime
            }

            TaskFrequency.WEEKLY -> {
                val step = norm.interval.toLong()
                val activeDays = norm.daysOfWeek
                val anchor = startDate ?: now.toLocalDate()
                val anchorMonday = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val earliestDate = if (anchor.isAfter(now.toLocalDate())) anchor else now.toLocalDate()
                var weekMonday = earliestDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

                val weeksSinceAnchor = ChronoUnit.WEEKS.between(anchorMonday, weekMonday)
                if (weeksSinceAnchor < 0L) {
                    weekMonday = anchorMonday
                } else {
                    val rem = weeksSinceAnchor % step
                    if (rem != 0L) {
                        weekMonday = weekMonday.plusWeeks(step - rem)
                    }
                }

                var matched: ZonedDateTime? = null
                for (dow in activeDays) {
                    val d = weekMonday.plusDays((dow - 1).toLong())
                    if (d.isBefore(earliestDate)) continue
                    val atTime = d.atTime(norm.hour, norm.minute).atZone(zoneId)
                    if (atTime.isAfter(now)) {
                        matched = atTime
                        break
                    }
                }
                if (matched == null) {
                    val nextActiveWeek = weekMonday.plusWeeks(step)
                    val firstDate = nextActiveWeek.plusDays((activeDays.first() - 1).toLong())
                    matched = firstDate.atTime(norm.hour, norm.minute).atZone(zoneId)
                }
                matched
            }

            TaskFrequency.MONTHLY -> {
                val step = norm.interval.toLong()
                val targetDay = norm.dayOfMonth ?: now.dayOfMonth
                val anchor = startDate ?: now.toLocalDate()
                val anchorYm = YearMonth.from(anchor)
                val earliestDate = if (anchor.isAfter(now.toLocalDate())) anchor else now.toLocalDate()
                var ym = YearMonth.from(earliestDate)

                val monthsSinceAnchor = ChronoUnit.MONTHS.between(anchorYm, ym)
                if (monthsSinceAnchor < 0L) {
                    ym = anchorYm
                } else {
                    val rem = monthsSinceAnchor % step
                    if (rem != 0L) {
                        ym = ym.plusMonths(step - rem)
                    }
                }

                var date = ym.atDay(minOf(targetDay, ym.lengthOfMonth()))
                var atTime = date.atTime(norm.hour, norm.minute).atZone(zoneId)
                if (date.isBefore(earliestDate) || !atTime.isAfter(now)) {
                    ym = ym.plusMonths(step)
                    date = ym.atDay(minOf(targetDay, ym.lengthOfMonth()))
                    atTime = date.atTime(norm.hour, norm.minute).atZone(zoneId)
                }
                atTime
            }
        }

        if (candidate != null && endDate != null && candidate.toLocalDate().isAfter(endDate)) {
            return null
        }
        return candidate
    }

    fun computeDelayMillis(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        val next = computeNextRun(nowMillis, zoneId) ?: return null
        val now = Instant.ofEpochMilli(nowMillis)
        return Duration.between(now, next.toInstant()).toMillis().coerceAtLeast(15_000L)
    }

    /**
     * Concise, human-readable summary displayed on task cards and in the schedule hero banner.
     * Examples:
     * - "Mon, Wed · Every 2 weeks · 09:00"
     * - "Weekdays · 07:30"
     * - "Once · Dec 28, 2026 · 14:30"
     * - "Monthly · day 15 · 09:00"
     */
    fun formatSummary(locale: Locale = Locale.getDefault()): String {
        val norm = normalized()
        val timeText = "%02d:%02d".format(Locale.US, norm.hour, norm.minute)
        val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        val interval = formatInterval(norm.frequency, norm.interval)

        val parts = when (norm.frequency) {
            TaskFrequency.MANUAL -> listOf(AppText.get(R.string.schedule_manual))

            TaskFrequency.ONCE -> listOfNotNull(
                AppText.get(R.string.schedule_once),
                parseIsoDate(norm.startDateIso)?.format(dateFmt),
                timeText,
            )

            TaskFrequency.HOURLY -> listOfNotNull(
                interval,
                ":%02d".format(Locale.US, norm.minute).takeUnless { norm.interval == 1 && norm.minute == 0 },
            )

            TaskFrequency.DAILY -> listOf(
                if (norm.interval == 1) AppText.get(R.string.schedule_daily) else interval,
                timeText,
            )

            TaskFrequency.WEEKLY -> listOfNotNull(
                when (norm.daysOfWeek) {
                    WEEKDAY_ISO_DAYS -> AppText.get(R.string.schedule_weekdays)
                    WEEKEND_ISO_DAYS -> AppText.get(R.string.schedule_weekends)
                    ALL_ISO_DAYS -> AppText.get(R.string.schedule_every_day)
                    else -> norm.daysOfWeek.joinToString(", ") { iso ->
                        DayOfWeek.of(iso).getDisplayName(TextStyle.SHORT, locale)
                    }
                },
                interval.takeIf { norm.interval > 1 },
                timeText,
            )

            TaskFrequency.MONTHLY -> listOf(
                if (norm.interval == 1) AppText.get(R.string.schedule_monthly) else interval,
                AppText.get(R.string.schedule_day_number, norm.dayOfMonth ?: 1),
                timeText,
            )
        }
        val until = parseIsoDate(norm.endDateIso)?.let { AppText.get(R.string.schedule_until, it.format(dateFmt)) }
        return (parts + listOfNotNull(until)).joinToString(" · ")
    }

    fun formatNextRun(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        if (frequency == TaskFrequency.MANUAL) return AppText.get(R.string.schedule_manual_next)
        val next = computeNextRun(nowMillis, zoneId)
            ?: return AppText.get(
                if (frequency == TaskFrequency.ONCE) R.string.schedule_in_past else R.string.schedule_no_upcoming,
            )
        val nowDate = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId).toLocalDate()
        val dayPart = when (next.toLocalDate()) {
            nowDate -> AppText.get(R.string.schedule_today)
            nowDate.plusDays(1) -> AppText.get(R.string.schedule_tomorrow)
            else -> next.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) + ", " +
                next.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        }
        val time = "%02d:%02d".format(Locale.US, next.hour, next.minute)
        return AppText.get(R.string.schedule_next_run, "$dayPart · $time")
    }

    companion object {
        val WEEKDAY_ISO_DAYS = listOf(1, 2, 3, 4, 5)
        val WEEKEND_ISO_DAYS = listOf(6, 7)
        val ALL_ISO_DAYS = listOf(1, 2, 3, 4, 5, 6, 7)

        fun parseIsoDate(raw: String?): LocalDate? =
            raw?.trim()?.takeIf { it.isNotEmpty() }?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
            }

        fun parseDayOfWeekToken(token: String): Int? {
            token.trim().toIntOrNull()?.takeIf { it in 1..7 }?.let { return it }
            return when (token.trim().lowercase(Locale.US).take(3)) {
                "mon" -> 1
                "tue" -> 2
                "wed" -> 3
                "thu" -> 4
                "fri" -> 5
                "sat" -> 6
                "sun" -> 7
                else -> null
            }
        }

        fun fromJsonOrNull(raw: String?, json: Json): TaskScheduleSpec? {
            if (raw.isNullOrBlank()) return null
            return runCatching { json.decodeFromString<TaskScheduleSpec>(raw) }.getOrNull()
        }

        fun fromEntity(entity: ScheduledTaskEntity, json: Json): TaskScheduleSpec {
            fromJsonOrNull(entity.scheduleConfigJson, json)?.let { return it }
            return fromLegacyFields(
                cadenceType = entity.cadenceType,
                triggerHour = entity.triggerHour,
                triggerMinute = entity.triggerMinute,
                triggerDayOfWeek = entity.triggerDayOfWeek,
            )
        }

        fun fromLegacyFields(
            cadenceType: String,
            triggerHour: Int,
            triggerMinute: Int,
            triggerDayOfWeek: Int?,
        ): TaskScheduleSpec = when (cadenceType.uppercase(Locale.US)) {
            "ONCE" -> TaskScheduleSpec(
                frequency = TaskFrequency.ONCE,
                hour = triggerHour,
                minute = triggerMinute,
            )
            "HOURLY" -> TaskScheduleSpec(
                frequency = TaskFrequency.HOURLY,
                interval = 1,
                hour = triggerHour,
                minute = triggerMinute,
            )
            "WEEKDAYS" -> TaskScheduleSpec(
                frequency = TaskFrequency.WEEKLY,
                interval = 1,
                hour = triggerHour,
                minute = triggerMinute,
                daysOfWeek = WEEKDAY_ISO_DAYS,
            )
            "WEEKLY" -> TaskScheduleSpec(
                frequency = TaskFrequency.WEEKLY,
                interval = 1,
                hour = triggerHour,
                minute = triggerMinute,
                daysOfWeek = listOf((triggerDayOfWeek ?: 1).coerceIn(1, 7)),
            )
            "MONTHLY" -> TaskScheduleSpec(
                frequency = TaskFrequency.MONTHLY,
                interval = 1,
                hour = triggerHour,
                minute = triggerMinute,
                dayOfMonth = triggerDayOfWeek?.coerceIn(1, 31) ?: 1,
            )
            "MANUAL" -> TaskScheduleSpec(frequency = TaskFrequency.MANUAL)
            else -> TaskScheduleSpec(
                frequency = TaskFrequency.DAILY,
                interval = 1,
                hour = triggerHour,
                minute = triggerMinute,
            )
        }

        /** "Every day", "Every 3 days", and so on. Empty for schedules that do not repeat. */
        fun formatInterval(frequency: TaskFrequency, interval: Int): String {
            val (single, many) = when (frequency) {
                TaskFrequency.HOURLY -> R.string.schedule_every_hour to R.plurals.schedule_every_hours
                TaskFrequency.DAILY -> R.string.schedule_every_day to R.plurals.schedule_every_days
                TaskFrequency.WEEKLY -> R.string.schedule_every_week to R.plurals.schedule_every_weeks
                TaskFrequency.MONTHLY -> R.string.schedule_every_month to R.plurals.schedule_every_months
                TaskFrequency.ONCE, TaskFrequency.MANUAL -> return ""
            }
            return if (interval == 1) AppText.get(single) else AppText.quantity(many, interval)
        }
    }
}
