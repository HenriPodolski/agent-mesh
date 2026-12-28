package com.webjected.agentmesh.data.images

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.FileProvider
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.remote.llm.LlmImageAttachment
import com.webjected.agentmesh.data.text.AppText
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Manages persistence, Incognito RAM isolation, Gallery export, and FileProvider sharing for
 * AI-generated images.
 *
 * - Normal threads: stored as individual files in `filesDir/generated_images/<conversationId>/`.
 * - Incognito threads: bytes stay strictly in a byte-bounded in-memory LRU cache — zero disk
 *   writes unless the user explicitly taps Save to Gallery or Share.
 */
class GeneratedImageStore(
    private val context: Context,
) {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val rootDirReadOnly: File
        get() = File(context.filesDir, GENERATED_IMAGES_DIR)

    private val rootDir: File
        get() = rootDirReadOnly.apply { mkdirs() }

    private val shareCacheDirReadOnly: File
        get() = File(context.cacheDir, SHARE_CACHE_DIR)

    private val shareCacheDir: File
        get() = shareCacheDirReadOnly.apply { mkdirs() }

    private val memoryLock = Any()
    private val inMemoryImages = LinkedHashMap<String, ByteArray>(16, 0.75f, true)
    private var inMemoryBytes: Long = 0L

    private fun putInMemory(id: String, bytes: ByteArray) {
        val copy = bytes.copyOf()
        synchronized(memoryLock) {
            inMemoryImages.remove(id)?.let { inMemoryBytes -= it.size.toLong() }
            inMemoryImages[id] = copy
            inMemoryBytes += copy.size.toLong()
            val iter = inMemoryImages.entries.iterator()
            while (iter.hasNext() &&
                (inMemoryImages.size > MAX_IN_MEMORY_COUNT || inMemoryBytes > MAX_IN_MEMORY_BYTES)
            ) {
                val oldest = iter.next()
                if (oldest.key == id && inMemoryImages.size == 1) break
                inMemoryBytes -= oldest.value.size.toLong()
                iter.remove()
            }
        }
    }

    private fun getInMemory(id: String): ByteArray? = synchronized(memoryLock) {
        inMemoryImages[id]
    }

    private fun removeInMemory(id: String) {
        synchronized(memoryLock) {
            inMemoryImages.remove(id)?.let { inMemoryBytes -= it.size.toLong() }
        }
    }

    private fun clearInMemory() {
        synchronized(memoryLock) {
            inMemoryImages.clear()
            inMemoryBytes = 0L
        }
    }

    suspend fun saveGeneratedImage(
        conversationId: String,
        bytes: ByteArray,
        mimeType: String,
        revisedPrompt: String? = null,
        isIncognito: Boolean,
    ): PersistedGeneratedImage = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty()) { AppText.get(R.string.error_image_empty) }
        require(bytes.size <= ImageGenerationPolicy.MAX_IMAGE_BYTES) {
            AppText.get(R.string.error_image_too_large)
        }

        val normalizedMime = ImageGenerationPolicy.normalizeMimeType(mimeType)
        val (width, height) = readDimensions(bytes)
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        if (isIncognito) {
            putInMemory(id, bytes)
            return@withContext PersistedGeneratedImage(
                id = id,
                relativePath = "",
                mimeType = normalizedMime,
                width = width,
                height = height,
                revisedPrompt = revisedPrompt?.takeIf { it.isNotBlank() },
                isInMemory = true,
                createdAt = now,
            )
        }

        val safeConv = sanitizeSegment(conversationId)
        val ext = ImageGenerationPolicy.extensionForMimeType(normalizedMime)
        val relativePath = "$safeConv/$id.$ext"
        val targetFile = File(rootDir, relativePath)
        targetFile.parentFile?.mkdirs()

        val tempFile = File(targetFile.parentFile, "$id.$ext.tmp")
        try {
            FileOutputStream(tempFile).use { out ->
                out.write(bytes)
                out.flush()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }

        PersistedGeneratedImage(
            id = id,
            relativePath = relativePath,
            mimeType = normalizedMime,
            width = width,
            height = height,
            revisedPrompt = revisedPrompt?.takeIf { it.isNotBlank() },
            isInMemory = false,
            createdAt = now,
        )
    }

    /**
     * Resolves a Coil-compatible data model (`File` for persisted images, `ByteArray` for Incognito).
     */
    fun resolveDisplayModel(image: PersistedGeneratedImage): Any? {
        if (image.isInMemory) {
            return getInMemory(image.id)
        }
        val file = resolveStoredFile(image) ?: return null
        return file.takeIf { it.isFile }
    }

    /**
     * Reads raw bytes of a generated image for multi-turn editing context, backup, or sharing.
     */
    suspend fun readBytes(image: PersistedGeneratedImage): ByteArray? = withContext(Dispatchers.IO) {
        if (image.isInMemory) {
            return@withContext getInMemory(image.id)?.copyOf()
        }
        val file = resolveStoredFile(image) ?: return@withContext null
        if (!file.isFile) return@withContext null
        runCatching { file.readBytes() }.getOrNull()
    }

    /**
     * Converts a stored generated image into an [LlmImageAttachment] for bounded follow-up editing.
     */
    suspend fun toLlmAttachment(image: PersistedGeneratedImage): LlmImageAttachment? = withContext(Dispatchers.IO) {
        val bytes = readBytes(image) ?: return@withContext null
        LlmImageAttachment(
            mimeType = ImageGenerationPolicy.normalizeMimeType(image.mimeType),
            base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
        )
    }

    fun resolveStoredFile(image: PersistedGeneratedImage): File? {
        if (image.isInMemory || image.relativePath.isBlank()) return null
        val base = rootDirReadOnly
        val candidate = File(base, image.relativePath).canonicalFile
        val canonicalRoot = base.canonicalFile
        if (!candidate.path.startsWith(canonicalRoot.path + File.separator)) return null
        return candidate
    }

    /**
     * Saves the image into the user's device Gallery (`Pictures/Agent Mesh`) using MediaStore.
     */
    suspend fun saveToGallery(image: PersistedGeneratedImage): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = readBytes(image) ?: error(AppText.get(R.string.image_missing_placeholder))
            val normalizedMime = ImageGenerationPolicy.normalizeMimeType(image.mimeType)
            val ext = ImageGenerationPolicy.extensionForMimeType(normalizedMime)
            val fileName = "agentmesh_${image.id.take(8)}.$ext"

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, normalizedMime)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/Agent Mesh",
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error(AppText.get(R.string.image_save_failed))

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: error(AppText.get(R.string.image_save_failed))

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val readyValues = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    resolver.update(uri, readyValues, null, null)
                }
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            fileName
        }
    }

    /**
     * Returns a `FileProvider` URI for sharing via `ACTION_SEND`.
     * For Incognito images, writes a temporary cache file ONLY when the user explicitly taps Share.
     */
    suspend fun prepareShareUri(image: PersistedGeneratedImage): Result<Pair<Uri, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedMime = ImageGenerationPolicy.normalizeMimeType(image.mimeType)
            val file = if (image.isInMemory) {
                val bytes = getInMemory(image.id) ?: error(AppText.get(R.string.image_missing_placeholder))
                val ext = ImageGenerationPolicy.extensionForMimeType(normalizedMime)
                val temp = File(shareCacheDir, "share_${image.id.take(8)}.$ext")
                temp.writeBytes(bytes)
                temp
            } else {
                resolveStoredFile(image)?.takeIf { it.isFile }
                    ?: error(AppText.get(R.string.image_missing_placeholder))
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            uri to normalizedMime
        }
    }

    suspend fun deleteImages(images: List<PersistedGeneratedImage>) = withContext(Dispatchers.IO) {
        images.forEach { image ->
            if (image.isInMemory) {
                removeInMemory(image.id)
            } else {
                resolveStoredFile(image)?.let { file ->
                    runCatching { file.delete() }
                    file.parentFile?.let { parent ->
                        if (parent != rootDirReadOnly && parent.listFiles().isNullOrEmpty()) {
                            runCatching { parent.delete() }
                        }
                    }
                }
            }
        }
    }

    suspend fun deleteConversationImages(conversationId: String) = withContext(Dispatchers.IO) {
        val convDir = File(rootDirReadOnly, sanitizeSegment(conversationId))
        if (convDir.exists()) {
            runCatching { convDir.deleteRecursively() }
        }
    }

    fun clearIncognitoImages() {
        clearInMemory()
        ioScope.launch {
            runCatching {
                if (shareCacheDirReadOnly.exists()) {
                    shareCacheDirReadOnly.listFiles()?.forEach { it.delete() }
                }
            }
        }
    }

    suspend fun clearAllPersistedImages() = withContext(Dispatchers.IO) {
        clearInMemory()
        runCatching {
            if (rootDirReadOnly.exists()) {
                rootDirReadOnly.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
        runCatching {
            if (shareCacheDirReadOnly.exists()) {
                shareCacheDirReadOnly.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
    }

    suspend fun inspectStorageSummary(): GeneratedImagesStorageSummary = withContext(Dispatchers.IO) {
        if (!rootDirReadOnly.exists()) return@withContext GeneratedImagesStorageSummary()
        var count = 0
        var totalBytes = 0L
        rootDirReadOnly.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".tmp") }
            .forEach { file ->
                count++
                totalBytes += file.length()
            }
        GeneratedImagesStorageSummary(imageCount = count, totalBytes = totalBytes)
    }

    private fun readDimensions(bytes: ByteArray): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        return opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
    }

    private fun sanitizeSegment(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64).ifBlank { "thread" }

    companion object {
        const val GENERATED_IMAGES_DIR = "generated_images"
        const val SHARE_CACHE_DIR = "shared_images"
        private const val MAX_IN_MEMORY_BYTES = 48L * 1024L * 1024L
        private const val MAX_IN_MEMORY_COUNT = 24
    }
}
