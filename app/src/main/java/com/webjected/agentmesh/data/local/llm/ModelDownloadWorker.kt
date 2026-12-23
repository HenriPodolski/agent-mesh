package com.webjected.agentmesh.data.local.llm

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.db.LocalModelDao
import com.webjected.agentmesh.data.local.db.LocalModelEntity
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.local.security.KeyVaultKeys
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.worker.TaskNotificationManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Resilient foreground [CoroutineWorker] for downloading multi-GB `.litertlm` model bundles:
 * - Foreground notification (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`)
 * - HTTP `Range` resume via `.part` staging files + atomic rename
 * - Free storage pre-check via `StatFs`
 * - Optional Hugging Face Bearer token authentication from Tink [KeyVault]
 */
@HiltWorker
class ModelDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val localModelDao: LocalModelDao,
    private val keyVault: KeyVault,
    private val okHttpClient: OkHttpClient,
    private val memoryMonitor: DeviceMemoryMonitor,
    private val notificationManager: TaskNotificationManager,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelId = inputData.getString(KEY_MODEL_ID) ?: return@withContext Result.failure()
        val model = localModelDao.getAllSync().firstOrNull { it.id == modelId }
            ?: return@withContext Result.failure(workDataOf(KEY_ERROR to AppText.get(R.string.download_error_not_found)))

        val downloadUrl = model.downloadUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext Result.failure(
                workDataOf(KEY_ERROR to AppText.get(R.string.download_error_no_url, model.name)),
            )

        val hfToken = HuggingFaceDownloadAuth.normalizeToken(
            keyVault.getSecret(KeyVaultKeys.HF_ACCESS_TOKEN).orEmpty(),
        )
        if (model.requiresAuth && hfToken.isBlank()) {
            return@withContext Result.failure(
                workDataOf(KEY_ERROR to AppText.get(R.string.download_error_token_required, model.name, model.authSourceLabel ?: "Hugging Face")),
            )
        }

        val modelsDir = File(applicationContext.filesDir, MODELS_DIR).apply { mkdirs() }
        val finalFile = File(modelsDir, "$modelId.litertlm")
        val partFile = File(modelsDir, "$modelId.litertlm.part")

        setForegroundSafe(model.shortName, -1, AppText.get(R.string.download_connecting))

        val downloadClient = okHttpClient.newBuilder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        val repoPageUrl = HuggingFaceDownloadAuth.extractRepoPageUrl(downloadUrl)

        try {
            var response = HuggingFaceDownloadAuth.executeWithAuthRedirects(
                client = downloadClient,
                initialUrl = downloadUrl,
                token = hfToken,
                requiresAuth = model.requiresAuth,
                rangeStartBytes = existingBytes,
            )
            // Recover automatically if a stale .part file exceeds the remote file size (HTTP 416).
            if (response.code == 416 && existingBytes > 0L) {
                response.close()
                partFile.delete()
                existingBytes = 0L
                response = HuggingFaceDownloadAuth.executeWithAuthRedirects(
                    client = downloadClient,
                    initialUrl = downloadUrl,
                    token = hfToken,
                    requiresAuth = model.requiresAuth,
                    rangeStartBytes = 0L,
                )
            }

            response.use { activeResponse ->
                if (activeResponse.code == 401 || activeResponse.code == 403) {
                    val bodySnippet = runCatching { activeResponse.body.string().take(400) }.getOrNull()
                    return@withContext Result.failure(
                        workDataOf(
                            KEY_ERROR to HuggingFaceDownloadAuth.formatHttpError(
                                statusCode = activeResponse.code,
                                xErrorCode = activeResponse.header("X-Error-Code"),
                                xErrorMessage = activeResponse.header("X-Error-Message"),
                                bodySnippet = bodySnippet,
                                repoPageUrl = repoPageUrl,
                            ),
                        ),
                    )
                }
                if (!activeResponse.isSuccessful && activeResponse.code != 206) {
                    val bodySnippet = runCatching { activeResponse.body.string().take(400) }.getOrNull()
                    return@withContext Result.failure(
                        workDataOf(
                            KEY_ERROR to HuggingFaceDownloadAuth.formatHttpError(
                                statusCode = activeResponse.code,
                                xErrorCode = activeResponse.header("X-Error-Code"),
                                xErrorMessage = activeResponse.header("X-Error-Message"),
                                bodySnippet = bodySnippet,
                                repoPageUrl = repoPageUrl,
                            ),
                        ),
                    )
                }

                val isResumed = activeResponse.code == 206 && existingBytes > 0L
                val remainingBytes = activeResponse.body.contentLength()
                val totalBytes = if (remainingBytes > 0L) {
                    if (isResumed) existingBytes + remainingBytes else remainingBytes
                } else {
                    -1L
                }

                // Free-space safety check (+200 MB headroom)
                val neededBytes = if (remainingBytes > 0L) remainingBytes + STORAGE_HEADROOM_BYTES else STORAGE_HEADROOM_BYTES
                val availableBytes = memoryMonitor.freeStorageBytes()
                if (availableBytes in 1 until neededBytes) {
                    return@withContext Result.failure(
                        workDataOf(
                            KEY_ERROR to AppText.get(R.string.download_error_storage, "%.1f".format(availableBytes / BYTES_PER_GB)),
                        ),
                    )
                }

                if (!isResumed && partFile.exists()) {
                    partFile.delete()
                }

                var downloaded = if (isResumed) existingBytes else 0L
                var lastReportMs = 0L

                activeResponse.body.byteStream().use { input ->
                    FileOutputStream(partFile, isResumed).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (isStopped) {
                                return@withContext Result.failure(workDataOf(KEY_ERROR to AppText.get(R.string.download_cancelled)))
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 400L) {
                                lastReportMs = now
                                val fraction = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                                } else {
                                    0.05f
                                }
                                val percent = (fraction * 100f).toInt()
                                val detail = if (totalBytes > 0L) {
                                    "${formatMb(downloaded)} / ${formatMb(totalBytes)} ($percent%)"
                                } else {
                                    formatMb(downloaded)
                                }
                                setProgress(
                                    workDataOf(
                                        KEY_MODEL_ID to modelId,
                                        KEY_PROGRESS to fraction,
                                        KEY_DETAIL to detail,
                                    ),
                                )
                                setForegroundSafe(model.shortName, percent, detail)
                            }
                        }
                        output.flush()
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    throw IOException(AppText.get(R.string.download_failed))
                }

                localModelDao.setInstalled(modelId, true, finalFile.absolutePath)
                setProgress(workDataOf(KEY_MODEL_ID to modelId, KEY_PROGRESS to 1f))
                Result.success(workDataOf(KEY_MODEL_ID to modelId, KEY_FILE_PATH to finalFile.absolutePath))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(workDataOf(KEY_ERROR to (AppText.forError(t, R.string.download_failed))))
        }
    }

    private suspend fun setForegroundSafe(modelName: String, percent: Int, detail: String) {
        val notification = notificationManager.buildModelDownloadNotification(modelName, percent, detail)
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                TaskNotificationManager.NOTIFICATION_ID_MODEL_DOWNLOAD,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(TaskNotificationManager.NOTIFICATION_ID_MODEL_DOWNLOAD, notification)
        }
        runCatching { setForeground(info) }
    }

    companion object {
        const val MODELS_DIR = "models"
        const val TAG_MODEL_DOWNLOAD = "agent_mesh_model_download"
        const val KEY_MODEL_ID = "model_id"
        const val KEY_PROGRESS = "progress"
        const val KEY_DETAIL = "detail"
        const val KEY_ERROR = "error"
        const val KEY_FILE_PATH = "file_path"

        private const val BYTES_PER_GB = 1024f * 1024f * 1024f
        private const val STORAGE_HEADROOM_BYTES = 200L * 1024L * 1024L

        fun uniqueWorkName(modelId: String): String = "model_download_$modelId"

        fun formatMb(bytes: Long): String = "${"%.1f".format(bytes / (1024f * 1024f))} MB"
    }
}

/**
 * Coordinates local `.litertlm` model downloads, SAF imports, and deletions.
 */
class LocalModelManager(
    private val context: Context,
    private val localModelDao: LocalModelDao,
    private val liteRtLmClient: LiteRtLmClient,
    private val okHttpClient: OkHttpClient,
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    fun enqueueDownload(modelId: String) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(workDataOf(ModelDownloadWorker.KEY_MODEL_ID to modelId))
            .addTag(ModelDownloadWorker.TAG_MODEL_DOWNLOAD)
            .addTag("model_id_$modelId")
            .build()

        workManager.enqueueUniqueWork(
            ModelDownloadWorker.uniqueWorkName(modelId),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    suspend fun verifyHuggingFaceAccess(
        modelId: String,
        rawToken: String,
    ): HuggingFaceAccessCheckResult = withContext(Dispatchers.IO) {
        val model = localModelDao.getAllSync().firstOrNull { it.id == modelId }
            ?: return@withContext HuggingFaceAccessCheckResult(
                isAuthorized = false,
                statusCode = 0,
                message = AppText.get(R.string.download_error_not_found),
            )
        val url = model.downloadUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext HuggingFaceAccessCheckResult(
                isAuthorized = false,
                statusCode = 0,
                message = AppText.get(R.string.download_error_no_url, model.name),
            )
        val checkClient = okHttpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
        HuggingFaceDownloadAuth.verifyAccess(
            client = checkClient,
            downloadUrl = url,
            rawToken = rawToken,
        )
    }

    fun cancelDownload(modelId: String) {
        workManager.cancelUniqueWork(ModelDownloadWorker.uniqueWorkName(modelId))
    }

    suspend fun importLocalModelUri(uri: Uri): Result<LocalModelEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val (displayName, sizeBytes) = queryMeta(uri)
            val cleanBaseName = displayName
                .removeSuffix(".litertlm")
                .removeSuffix(".task")
                .ifBlank { AppText.get(R.string.import_default_name) }

            val modelId = "imported_${UUID.randomUUID().toString().take(8)}"
            val modelsDir = File(context.filesDir, ModelDownloadWorker.MODELS_DIR).apply { mkdirs() }
            val ext = if (displayName.endsWith(".task", true)) ".task" else ".litertlm"
            val destFile = File(modelsDir, "$modelId$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: error(AppText.get(R.string.import_failed))

            val actualSize = destFile.length().takeIf { it > 0 } ?: sizeBytes
            val sizeGb = actualSize / (1024f * 1024f * 1024f)
            val estRamGb = (sizeGb * 1.35f).coerceAtLeast(0.8f)

            val entity = LocalModelEntity(
                id = modelId,
                name = cleanBaseName,
                shortName = cleanBaseName.take(20),
                provider = "Local Import · LiteRT-LM",
                quantization = "LOCAL",
                ramLabel = "${"%.1f".format(Locale.US, estRamGb)} GB RAM",
                speedLabel = "On-device",
                sizeLabel = if (sizeGb >= 1f) "${"%.2f".format(sizeGb)} GB" else "${(actualSize / (1024 * 1024)).coerceAtLeast(1)} MB",
                installed = true,
                localFilePath = destFile.absolutePath,
                downloadUrl = null,
                requiresAuth = false,
                compatibilityLabel = "Compatible",
            )
            localModelDao.upsert(entity)
            entity
        }
    }

    suspend fun deleteAllModelFiles() = withContext(Dispatchers.IO) {
        // Wait for cancelled downloads to stop, so none of them recreates a file afterwards.
        workManager.cancelAllWorkByTag(ModelDownloadWorker.TAG_MODEL_DOWNLOAD).result.get()
        liteRtLmClient.releaseEngine()
        File(context.filesDir, ModelDownloadWorker.MODELS_DIR).deleteRecursively()
        File(context.cacheDir, "litertlm_cache").deleteRecursively()
    }

    suspend fun deleteInstalledModel(modelId: String) = withContext(Dispatchers.IO) {
        cancelDownload(modelId)
        liteRtLmClient.releaseEngine()
        val model = localModelDao.getAllSync().firstOrNull { it.id == modelId }
        val modelsDir = File(context.filesDir, ModelDownloadWorker.MODELS_DIR)
        model?.localFilePath?.let { runCatching { File(it).delete() } }
        runCatching { File(modelsDir, "$modelId.litertlm").delete() }
        runCatching { File(modelsDir, "$modelId.litertlm.part").delete() }
        localModelDao.setInstalled(modelId, false, null)
    }

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name = "local_model.litertlm"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0) c.getString(nIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
                }
            }
        }
        return name to size
    }
}
