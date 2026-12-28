package com.webjected.agentmesh.ui.tasks

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.worker.TaskFrequency
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

private enum class DatePickerTarget {
    START,
    END,
}

/**
 * Editorial Material 3 date, time, and recurrence picker for Planned Tasks.
 * Supports one-time date/time, hourly/daily/weekly/monthly custom intervals,
 * 7-day multi-select weekday circles (e.g. Mon & Wed every 2 weeks),
 * day-of-month selection, optional end date, and live next-run preview.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskSchedulePicker(
    spec: TaskScheduleSpec,
    onSpecChange: (TaskScheduleSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val today = remember { LocalDate.now() }
    val normalized = remember(spec, today) { spec.normalized(today) }

    var showTimeDialog by remember { mutableStateOf(false) }
    var datePickerTarget by remember { mutableStateOf<DatePickerTarget?>(null) }

    val nextRun = remember(normalized) { normalized.computeNextRun() }
    val locale = LocalConfiguration.current.locales[0]
    val summaryText = remember(normalized, locale) { normalized.formatSummary(locale) }
    val nextRunText = remember(normalized, locale) { normalized.formatNextRun(locale = locale) }
    val isInvalidOnce = normalized.frequency == TaskFrequency.ONCE && nextRun == null

    val dateFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        // 1. Live Schedule Summary Hero Banner
        Surface(
            shape = AgentMeshRadius.ListRowShape,
            color = if (isInvalidOnce) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            border = BorderStroke(
                AgentMeshRadius.HairlineWidth,
                if (isInvalidOnce) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Surface(
                    shape = AgentMeshRadius.BadgeShape,
                    color = if (isInvalidOnce) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (normalized.frequency == TaskFrequency.ONCE || normalized.frequency == TaskFrequency.MANUAL) {
                                Icons.Rounded.Schedule
                            } else {
                                Icons.Rounded.EventRepeat
                            },
                            contentDescription = null,
                            tint = if (isInvalidOnce) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = nextRunText,
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            isInvalidOnce -> MaterialTheme.colorScheme.error
                            normalized.frequency == TaskFrequency.MANUAL -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 2. Quick Presets Strip (subtle tonal 1-tap accelerators, visually distinct from frequency tabs)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            val presets = listOf(
                TaskScheduleSpec(
                    frequency = TaskFrequency.DAILY,
                    interval = 1,
                    hour = 8,
                    minute = 0,
                ),
                TaskScheduleSpec(
                    frequency = TaskFrequency.WEEKLY,
                    interval = 1,
                    hour = 7,
                    minute = 30,
                    daysOfWeek = TaskScheduleSpec.WEEKDAY_ISO_DAYS,
                ),
                TaskScheduleSpec(
                    frequency = TaskFrequency.WEEKLY,
                    interval = 2,
                    hour = 9,
                    minute = 0,
                    daysOfWeek = listOf(1, 3),
                    startDateIso = today.toString(),
                ),
                TaskScheduleSpec(
                    frequency = TaskFrequency.MONTHLY,
                    interval = 1,
                    hour = 9,
                    minute = 0,
                    dayOfMonth = 1,
                    startDateIso = today.toString(),
                ),
                TaskScheduleSpec(
                    frequency = TaskFrequency.ONCE,
                    hour = 9,
                    minute = 0,
                    startDateIso = today.plusDays(1).toString(),
                ),
            )
            val tomorrowLabel = stringResource(R.string.schedule_tomorrow) + " · 09:00"
            presets.forEach { presetSpec ->
                Surface(
                    onClick = { onSpecChange(presetSpec) },
                    shape = AgentMeshRadius.PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = if (presetSpec.frequency == TaskFrequency.ONCE) tomorrowLabel else presetSpec.formatSummary(locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        // 3. Frequency Selector (single crisp horizontal strip — zero orphan wrapping)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            val frequencyItems = listOf(
                TaskFrequency.ONCE to stringResource(R.string.schedule_once),
                TaskFrequency.HOURLY to stringResource(R.string.schedule_hourly),
                TaskFrequency.DAILY to stringResource(R.string.schedule_daily),
                TaskFrequency.WEEKLY to stringResource(R.string.schedule_weekly),
                TaskFrequency.MONTHLY to stringResource(R.string.schedule_monthly),
                TaskFrequency.MANUAL to stringResource(R.string.schedule_manual),
            )
            frequencyItems.forEach { (freq, label) ->
                FilterChip(
                    selected = normalized.frequency == freq,
                    onClick = {
                        if (normalized.frequency != freq) {
                            val updated = when (freq) {
                                TaskFrequency.ONCE -> normalized.copy(
                                    frequency = TaskFrequency.ONCE,
                                    interval = 1,
                                    startDateIso = normalized.startDateIso ?: today.plusDays(1).toString(),
                                    endDateIso = null,
                                )
                                TaskFrequency.WEEKLY -> normalized.copy(
                                    frequency = TaskFrequency.WEEKLY,
                                    daysOfWeek = normalized.daysOfWeek.ifEmpty { listOf(today.dayOfWeek.value) },
                                    startDateIso = normalized.startDateIso ?: today.toString(),
                                )
                                TaskFrequency.MONTHLY -> normalized.copy(
                                    frequency = TaskFrequency.MONTHLY,
                                    dayOfMonth = normalized.dayOfMonth
                                        ?: TaskScheduleSpec.parseIsoDate(normalized.startDateIso)?.dayOfMonth
                                        ?: today.dayOfMonth,
                                    startDateIso = normalized.startDateIso ?: today.toString(),
                                )
                                TaskFrequency.MANUAL -> TaskScheduleSpec(frequency = TaskFrequency.MANUAL)
                                else -> normalized.copy(frequency = freq)
                            }
                            onSpecChange(updated.normalized(today))
                        }
                    },
                    label = { Text(label) },
                )
            }
        }

        // 4. Time & Date Interactive Cards (hidden for Manual)
        AnimatedVisibility(
            visible = normalized.frequency != TaskFrequency.MANUAL,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val startDate = TaskScheduleSpec.parseIsoDate(normalized.startDateIso) ?: today
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PickerValueTile(
                        icon = Icons.Rounded.Schedule,
                        caption = stringResource(if (normalized.frequency == TaskFrequency.HOURLY) R.string.schedule_first_time else R.string.schedule_time),
                        value = "%02d:%02d".format(Locale.US, normalized.hour, normalized.minute),
                        onClick = { showTimeDialog = true },
                        modifier = Modifier.weight(1f),
                    )
                    PickerValueTile(
                        icon = Icons.Rounded.CalendarToday,
                        caption = stringResource(if (normalized.frequency == TaskFrequency.ONCE) R.string.schedule_run_date else R.string.schedule_start_date),
                        value = startDate.format(dateFormatter),
                        onClick = { datePickerTarget = DatePickerTarget.START },
                        modifier = Modifier.weight(1f),
                    )
                }

                // 5. Repeat Interval Stepper (for recurring frequencies)
                if (normalized.frequency != TaskFrequency.ONCE) {
                    val maxInterval = when (normalized.frequency) {
                        TaskFrequency.HOURLY -> 24
                        TaskFrequency.DAILY -> 30
                        else -> 12
                    }
                    IntervalStepperRow(
                        label = stringResource(R.string.schedule_repeat),
                        value = normalized.interval,
                        minValue = 1,
                        maxValue = maxInterval,
                        valueLabel = TaskScheduleSpec.formatInterval(normalized.frequency, normalized.interval),
                        onValueChange = { nextInterval ->
                            onSpecChange(
                                normalized.copy(
                                    interval = nextInterval,
                                    startDateIso = normalized.startDateIso ?: today.toString(),
                                ),
                            )
                        },
                    )
                }

                // 6. 7-Day Circular Weekday Picker (for WEEKLY)
                if (normalized.frequency == TaskFrequency.WEEKLY) {
                    WeekdayCircleSelector(
                        selectedDays = normalized.daysOfWeek,
                        onToggleDay = { isoDay ->
                            val current = normalized.daysOfWeek.toMutableList()
                            if (isoDay in current) {
                                if (current.size > 1) {
                                    current.remove(isoDay)
                                    onSpecChange(normalized.copy(daysOfWeek = current.sorted()))
                                }
                            } else {
                                current.add(isoDay)
                                onSpecChange(normalized.copy(daysOfWeek = current.sorted()))
                            }
                        },
                        onSelectPresetDays = { days ->
                            onSpecChange(normalized.copy(daysOfWeek = days))
                        },
                    )
                }

                // 7. Day-of-Month Selector (for MONTHLY)
                if (normalized.frequency == TaskFrequency.MONTHLY) {
                    val currentDay = normalized.dayOfMonth ?: today.dayOfMonth
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        IntervalStepperRow(
                            label = stringResource(R.string.schedule_day_of_month),
                            value = currentDay,
                            minValue = 1,
                            maxValue = 31,
                            valueLabel = "$currentDay",
                            onValueChange = { day ->
                                onSpecChange(normalized.copy(dayOfMonth = day))
                            },
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(1 to "1", 15 to "15", 31 to stringResource(R.string.schedule_last_day)).forEach { (day, label) ->
                                FilterChip(
                                    selected = currentDay == day,
                                    onClick = { onSpecChange(normalized.copy(dayOfMonth = day)) },
                                    label = { Text(label) },
                                )
                            }
                        }
                        if (currentDay >= 29) {
                            Text(
                                text = stringResource(R.string.schedule_short_months),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // 8. Optional End Date Row (for recurring frequencies)
                if (normalized.frequency != TaskFrequency.ONCE) {
                    val endDate = TaskScheduleSpec.parseIsoDate(normalized.endDateIso)
                    Surface(
                        onClick = { datePickerTarget = DatePickerTarget.END },
                        shape = AgentMeshRadius.CodeBlockShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EventBusy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.schedule_end_date),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = endDate?.format(dateFormatter) ?: stringResource(R.string.schedule_end_never),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (endDate != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            if (endDate != null) {
                                Spacer(modifier = Modifier.width(4.dp))
                                IconButton(
                                    onClick = { onSpecChange(normalized.copy(endDateIso = null)) },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.schedule_clear_end_date),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Native Material 3 Time Picker Dialog (Dial + Keyboard Input Toggle)
    if (showTimeDialog) {
        val timePickerState = rememberTimePickerState(
            initialHour = normalized.hour,
            initialMinute = normalized.minute,
            is24Hour = is24Hour,
        )
        var useKeyboardInput by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showTimeDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.schedule_select_time),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    IconButton(onClick = { useKeyboardInput = !useKeyboardInput }) {
                        Icon(
                            imageVector = if (useKeyboardInput) Icons.Rounded.Schedule else Icons.Rounded.Keyboard,
                            contentDescription = stringResource(if (useKeyboardInput) R.string.schedule_cd_clock else R.string.schedule_cd_keyboard),
                        )
                    }
                }
            },
            text = {
                val timePickerColors = TimePickerDefaults.colors(
                    periodSelectorSelectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    periodSelectorSelectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (useKeyboardInput) {
                        TimeInput(state = timePickerState, colors = timePickerColors)
                    } else {
                        TimePicker(state = timePickerState, colors = timePickerColors)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSpecChange(
                            normalized.copy(
                                hour = timePickerState.hour,
                                minute = timePickerState.minute,
                            ),
                        )
                        showTimeDialog = false
                    },
                ) {
                    Text(stringResource(R.string.schedule_set_time))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimeDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // Native Material 3 Date Picker Dialog (Start / Run Date or Optional End Date)
    val activeDateTarget = datePickerTarget
    if (activeDateTarget != null) {
        val initialLocalDate = when (activeDateTarget) {
            DatePickerTarget.START -> TaskScheduleSpec.parseIsoDate(normalized.startDateIso) ?: today
            DatePickerTarget.END -> TaskScheduleSpec.parseIsoDate(normalized.endDateIso)
                ?: (TaskScheduleSpec.parseIsoDate(normalized.startDateIso) ?: today).plusMonths(1)
        }
        val initialUtcMillis = initialLocalDate
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)

        DatePickerDialog(
            onDismissRequest = { datePickerTarget = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = datePickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            val pickedDate = Instant.ofEpochMilli(selectedMillis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            when (activeDateTarget) {
                                DatePickerTarget.START -> {
                                    val clearedEnd = TaskScheduleSpec.parseIsoDate(normalized.endDateIso)
                                        ?.takeIf { !it.isBefore(pickedDate) }
                                        ?.toString()
                                    val updatedMonthlyDay = if (normalized.frequency == TaskFrequency.MONTHLY) {
                                        pickedDate.dayOfMonth
                                    } else {
                                        normalized.dayOfMonth
                                    }
                                    onSpecChange(
                                        normalized.copy(
                                            startDateIso = pickedDate.toString(),
                                            endDateIso = clearedEnd,
                                            dayOfMonth = updatedMonthlyDay,
                                        ),
                                    )
                                }
                                DatePickerTarget.END -> {
                                    val minStart = TaskScheduleSpec.parseIsoDate(normalized.startDateIso)
                                    val effectiveEnd = if (minStart != null && pickedDate.isBefore(minStart)) {
                                        minStart
                                    } else {
                                        pickedDate
                                    }
                                    onSpecChange(normalized.copy(endDateIso = effectiveEnd.toString()))
                                }
                            }
                        }
                        datePickerTarget = null
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { datePickerTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun PickerValueTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    caption: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = AgentMeshRadius.CodeBlockShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun IntervalStepperRow(
    label: String,
    value: Int,
    minValue: Int,
    maxValue: Int,
    valueLabel: String,
    onValueChange: (Int) -> Unit,
) {
    Surface(
        shape = AgentMeshRadius.CodeBlockShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconButton(
                    onClick = { if (value > minValue) onValueChange(value - 1) },
                    enabled = value > minValue,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = stringResource(R.string.schedule_cd_decrease, label),
                                tint = if (value > minValue) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                IconButton(
                    onClick = { if (value < maxValue) onValueChange(value + 1) },
                    enabled = value < maxValue,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.schedule_cd_increase, label),
                                tint = if (value < maxValue) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekdayCircleSelector(
    selectedDays: List<Int>,
    onToggleDay: (Int) -> Unit,
    onSelectPresetDays: (List<Int>) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.schedule_on_days),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { onSelectPresetDays(TaskScheduleSpec.WEEKDAY_ISO_DAYS) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(stringResource(R.string.schedule_weekdays), style = MaterialTheme.typography.labelSmall)
                }
                TextButton(
                    onClick = { onSelectPresetDays(TaskScheduleSpec.ALL_ISO_DAYS) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(stringResource(R.string.schedule_every_day), style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            (1..7).forEach { isoDay ->
                val dow = DayOfWeek.of(isoDay)
                val shortInitial = dow.getDisplayName(TextStyle.NARROW, locale)
                val fullName = dow.getDisplayName(TextStyle.FULL, locale)
                val isSelected = isoDay in selectedDays

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .toggleable(
                            value = isSelected,
                            role = Role.Checkbox,
                            onValueChange = { onToggleDay(isoDay) },
                        )
                        .semantics { contentDescription = fullName },
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = if (isSelected) {
                            null
                        } else {
                            BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant)
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = shortInitial,
                                modifier = Modifier.clearAndSetSemantics {},
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
