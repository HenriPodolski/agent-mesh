package com.webjected.agentmesh.data.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.webjected.agentmesh.data.local.db.ScheduledTaskEntity
import kotlinx.serialization.json.Json
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Translates [ScheduledTaskEntity] recurrence rules ([TaskScheduleSpec]) and device constraints
 * into exact chained WorkManager schedules and immediate on-demand runs.
 */
class TaskScheduler(
    private val context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    /**
     * Enqueues the next exact trigger window for [task] as a unique [OneTimeWorkRequest].
     * When [ScheduledTaskWorker] finishes a scheduled execution, it calls [scheduleTask] again
     * for recurring tasks so complex rules (e.g. Mon & Wed every 2 weeks, monthly on the 15th,
     * one-time date+time, or end dates) fire accurately without WorkManager's fixed-interval limits.
     *
     * @return `true` if a future run was enqueued, `false` if paused, manual, or no future run exists.
     */
    fun scheduleTask(task: ScheduledTaskEntity, nowMillis: Long = System.currentTimeMillis()): Boolean {
        // Cancel legacy periodic work name from v1.0/v1.0.1 so upgraded tasks never double-fire
        workManager.cancelUniqueWork(legacyPeriodicWorkName(task.id))

        val spec = TaskScheduleSpec.fromEntity(task, json)
        if (!task.isActive || spec.frequency == TaskFrequency.MANUAL) {
            workManager.cancelUniqueWork(scheduledWorkName(task.id))
            return false
        }

        val initialDelayMs = spec.computeDelayMillis(nowMillis = nowMillis)
        if (initialDelayMs == null) {
            workManager.cancelUniqueWork(scheduledWorkName(task.id))
            return false
        }

        val isLocalModel = task.modelId.startsWith("local::") ||
            task.modelId.contains("local", ignoreCase = true)
        val constraints = buildConstraints(
            requireUnmeteredWifi = task.requireUnmeteredWifi,
            requireCharging = task.requireCharging || isLocalModel,
            isLocalModel = isLocalModel,
        )

        val request = OneTimeWorkRequestBuilder<ScheduledTaskWorker>()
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

        workManager.enqueueUniqueWork(
            scheduledWorkName(task.id),
            ExistingWorkPolicy.REPLACE,
            request,
        )
        return true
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
        workManager.cancelUniqueWork(scheduledWorkName(taskId))
        workManager.cancelUniqueWork(legacyPeriodicWorkName(taskId))
    }

    fun cancelAllForTask(taskId: String) {
        cancelScheduled(taskId)
        workManager.cancelUniqueWork(manualWorkName(taskId))
    }

    fun cancelAll() {
        workManager.cancelAllWorkByTag(TAG_SCHEDULED_TASK)
        workManager.cancelAllWorkByTag(TAG_MANUAL_TASK)
    }

    companion object {
        const val TAG_SCHEDULED_TASK = "agent_mesh_scheduled_task"
        const val TAG_MANUAL_TASK = "agent_mesh_manual_task"

        fun taskTag(taskId: String): String = "task_id_$taskId"
        fun scheduledWorkName(taskId: String): String = "scheduled_task_v2_$taskId"
        fun legacyPeriodicWorkName(taskId: String): String = "scheduled_task_$taskId"
        fun periodicWorkName(taskId: String): String = scheduledWorkName(taskId)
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
         * Computes milliseconds from [nowMillis] until the next scheduled trigger window
         * for legacy cadence parameters.
         */
        fun computeInitialDelayMillis(
            cadenceType: String,
            triggerHour: Int,
            triggerMinute: Int,
            triggerDayOfWeek: Int?,
            nowMillis: Long,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): Long {
            val spec = TaskScheduleSpec.fromLegacyFields(
                cadenceType = cadenceType,
                triggerHour = triggerHour,
                triggerMinute = triggerMinute,
                triggerDayOfWeek = triggerDayOfWeek,
            )
            return spec.computeDelayMillis(nowMillis = nowMillis, zoneId = zoneId) ?: 60_000L
        }
    }
}
