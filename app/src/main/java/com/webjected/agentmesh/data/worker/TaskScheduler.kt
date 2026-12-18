package com.webjected.agentmesh.data.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.webjected.agentmesh.data.local.db.ScheduledTaskEntity
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Translates [ScheduledTaskEntity] cadences and device constraints into unique WorkManager
 * periodic schedules and immediate on-demand runs.
 */
class TaskScheduler(
    private val context: Context,
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    fun scheduleTask(task: ScheduledTaskEntity) {
        if (!task.isActive || task.cadenceType.equals("MANUAL", ignoreCase = true)) {
            cancelScheduled(task.id)
            return
        }

        val isLocalModel = task.modelId.startsWith("local::") ||
            task.modelId.contains("local", ignoreCase = true)
        val constraints = buildConstraints(
            requireUnmeteredWifi = task.requireUnmeteredWifi,
            requireCharging = task.requireCharging || isLocalModel,
            isLocalModel = isLocalModel,
        )

        val repeatHours = when (task.cadenceType.uppercase()) {
            "HOURLY" -> 1L
            "WEEKLY" -> 24L * 7L
            else -> 24L // DAILY & WEEKDAYS (worker skips weekends for WEEKDAYS)
        }

        val initialDelayMs = computeInitialDelayMillis(
            cadenceType = task.cadenceType,
            triggerHour = task.triggerHour,
            triggerMinute = task.triggerMinute,
            triggerDayOfWeek = task.triggerDayOfWeek,
            nowMillis = System.currentTimeMillis(),
        )

        val request = PeriodicWorkRequestBuilder<ScheduledTaskWorker>(repeatHours, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    ScheduledTaskWorker.KEY_TASK_ID to task.id,
                    ScheduledTaskWorker.KEY_TRIGGER_TYPE to "SCHEDULED",
                ),
            )
            .addTag(TAG_SCHEDULED_TASK)
            .addTag(taskTag(task.id))
            .build()

        workManager.enqueueUniquePeriodicWork(
            periodicWorkName(task.id),
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun runNow(task: ScheduledTaskEntity) {
        val request = OneTimeWorkRequestBuilder<ScheduledTaskWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(
                workDataOf(
                    ScheduledTaskWorker.KEY_TASK_ID to task.id,
                    ScheduledTaskWorker.KEY_TRIGGER_TYPE to "MANUAL",
                ),
            )
            .addTag(TAG_MANUAL_TASK)
            .addTag(taskTag(task.id))
            .build()

        workManager.enqueueUniqueWork(
            manualWorkName(task.id),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancelScheduled(taskId: String) {
        workManager.cancelUniqueWork(periodicWorkName(taskId))
    }

    fun cancelAllForTask(taskId: String) {
        workManager.cancelUniqueWork(periodicWorkName(taskId))
        workManager.cancelUniqueWork(manualWorkName(taskId))
    }

    companion object {
        const val TAG_SCHEDULED_TASK = "agent_mesh_scheduled_task"
        const val TAG_MANUAL_TASK = "agent_mesh_manual_task"

        fun taskTag(taskId: String): String = "task_id_$taskId"
        fun periodicWorkName(taskId: String): String = "scheduled_task_$taskId"
        fun manualWorkName(taskId: String): String = "manual_task_$taskId"

        fun buildConstraints(
            requireUnmeteredWifi: Boolean,
            requireCharging: Boolean,
            isLocalModel: Boolean,
        ): Constraints {
            val networkType = when {
                requireUnmeteredWifi -> NetworkType.UNMETERED
                isLocalModel -> NetworkType.NOT_REQUIRED
                else -> NetworkType.CONNECTED
            }
            return Constraints.Builder()
                .setRequiredNetworkType(networkType)
                .setRequiresCharging(requireCharging)
                .build()
        }

        /**
         * Computes milliseconds from [nowMillis] until the next scheduled trigger window.
         */
        fun computeInitialDelayMillis(
            cadenceType: String,
            triggerHour: Int,
            triggerMinute: Int,
            triggerDayOfWeek: Int?,
            nowMillis: Long,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): Long {
            val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
            val hour = triggerHour.coerceIn(0, 23)
            val minute = triggerMinute.coerceIn(0, 59)

            val nextRun = when (cadenceType.uppercase()) {
                "HOURLY" -> now.plusHours(1).withMinute(0).withSecond(0).withNano(0)

                "WEEKDAYS" -> {
                    var candidate = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
                    if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
                    while (candidate.dayOfWeek == DayOfWeek.SATURDAY || candidate.dayOfWeek == DayOfWeek.SUNDAY) {
                        candidate = candidate.plusDays(1)
                    }
                    candidate
                }

                "WEEKLY" -> {
                    val targetDow = DayOfWeek.of((triggerDayOfWeek ?: 1).coerceIn(1, 7))
                    var candidate = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
                    val daysAhead = (targetDow.value - candidate.dayOfWeek.value + 7) % 7
                    candidate = candidate.plusDays(daysAhead.toLong())
                    if (!candidate.isAfter(now)) candidate = candidate.plusWeeks(1)
                    candidate
                }

                else -> { // DAILY
                    var candidate = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
                    if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
                    candidate
                }
            }

            return Duration.between(now, nextRun).toMillis().coerceAtLeast(60_000L)
        }
    }
}
