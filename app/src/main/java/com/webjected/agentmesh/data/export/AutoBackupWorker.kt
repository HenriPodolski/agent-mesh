package com.webjected.agentmesh.data.export

import android.content.Context
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Pure retention helper for rolling SAF `.zip` backups (`agentmesh_backup_yyyyMMdd_HHmmss.zip`).
 */
object AutoBackupRetention {
    private val snapshotRegex = Regex("^agentmesh_backup_\\d{8}_\\d{6}\\.zip$")

    fun isManagedSnapshot(displayName: String): Boolean = snapshotRegex.matches(displayName)

    /**
     * Returns the snapshot display names that should be deleted to retain at most [maxSnapshots]
     * newest backups.
     */
    fun filesToPrune(existingNames: List<String>, maxSnapshots: Int): List<String> {
        val keep = maxSnapshots.coerceAtLeast(1)
        val managed = existingNames
            .filter(::isManagedSnapshot)
            .sortedDescending() // Lexicographic descending == newest timestamp first
        return if (managed.size <= keep) emptyList() else managed.drop(keep)
    }
}

@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val settingsDataStore: SettingsDataStore,
    private val dataExportManager: DataExportManager,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = settingsDataStore.settingsFlow.first()
        val treeUriRaw = settings.autoBackupTreeUri
        if (treeUriRaw.isBlank()) return@withContext Result.success()
        val isManual = inputData.getBoolean(KEY_MANUAL_TRIGGER, false)
        if (!isManual && !settings.autoBackupEnabled) return@withContext Result.success()

        val outcome = dataExportManager.createSafZipSnapshot(
            treeUri = treeUriRaw.toUri(),
            maxSnapshots = settings.autoBackupMaxSnapshots,
            includeImages = settings.autoBackupIncludeImages,
        )
        if (outcome.isSuccess) {
            Result.success()
        } else if (runAttemptCount < 2) {
            Result.retry()
        } else {
            Result.failure()
        }
    }

    companion object {
        const val KEY_MANUAL_TRIGGER = "manual_trigger"
    }
}

class AutoBackupScheduler(
    private val context: Context,
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    fun syncSchedule(enabled: Boolean, hasFolder: Boolean) {
        if (enabled && hasFolder) {
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(24, TimeUnit.HOURS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .addTag(TAG_AUTO_BACKUP)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME_PERIODIC,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } else {
            workManager.cancelUniqueWork(WORK_NAME_PERIODIC)
        }
    }

    fun runBackupNow() {
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(androidx.work.workDataOf(AutoBackupWorker.KEY_MANUAL_TRIGGER to true))
            .addTag(TAG_AUTO_BACKUP)
            .build()
        workManager.enqueueUniqueWork(
            WORK_NAME_ONESHOT,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private companion object {
        const val WORK_NAME_PERIODIC = "agentmesh_auto_backup_daily"
        const val WORK_NAME_ONESHOT = "agentmesh_auto_backup_now"
        const val TAG_AUTO_BACKUP = "agentmesh_auto_backup"
    }
}
