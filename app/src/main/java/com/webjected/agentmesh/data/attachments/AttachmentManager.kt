package com.webjected.agentmesh.data.attachments

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.core.graphics.scale
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.text.AppText
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Processes Photo Picker images, Camera captures (via FileProvider), and SAF documents
 * (PDF via PDFBox-Android, plus TXT/MD/CSV/JSON/code files) completely on-device.
 */
class AttachmentManager(
    private val context: Context,
) {
    private val pdfBoxInitialized = AtomicBoolean(false)

    fun createTempCameraUri(): Uri {
        val dir = File(context.cacheDir, CAMERA_CACHE_DIR).apply { mkdirs() }
        val photoFile = File(dir, "capture_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile,
        )
    }

    fun deleteTempCameraUri(uri: Uri?) {
        if (uri == null || !isTempCameraUri(uri)) return
        val fileName = uri.lastPathSegment?.takeIf { it.isNotBlank() && !it.contains('/') && !it.contains("..") }
            ?: return
        runCatching {
            File(File(context.cacheDir, CAMERA_CACHE_DIR), fileName).delete()
        }
    }

    fun clearTempCameraCache() {
        runCatching {
            File(context.cacheDir, CAMERA_CACHE_DIR).deleteRecursively()
        }
    }

    private fun isTempCameraUri(uri: Uri): Boolean =
        uri.authority == "${context.packageName}.fileprovider" &&
            uri.path?.contains("/$CAMERA_CACHE_DIR/") == true

    suspend fun processImageUri(uri: Uri): Result<PendingAttachment> = withContext(Dispatchers.IO) {
        val isTempCamera = isTempCameraUri(uri)
        try {
            val (name, size) = queryDisplayMeta(uri, fallbackName = "photo.jpg")

            val scaled = decodeAndDownscaleImage(uri, MAX_IMAGE_DIMENSION)
                ?: error(AppText.get(R.string.error_attach_image))

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            scaled.recycle()
            val jpegBytes = out.toByteArray()
            val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

            Result.success(
                PendingAttachment(
                    id = UUID.randomUUID().toString(),
                    displayName = name,
                    mimeType = "image/jpeg",
                    kind = AttachmentKind.IMAGE,
                    sizeBytes = size.takeIf { it > 0 } ?: jpegBytes.size.toLong(),
                    // Never leave temp camera captures on disk; ChatComposer renders from base64Image.
                    previewUri = if (isTempCamera) null else uri.toString(),
                    base64Image = base64,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } catch (e: VirtualMachineError) {
            // Out of memory or stack on a huge or malformed file: the file is the problem, not the app.
            Result.failure(e)
        } finally {
            if (isTempCamera) {
                deleteTempCameraUri(uri)
            }
        }
    }

    suspend fun processDocumentUri(uri: Uri): Result<PendingAttachment> = withContext(Dispatchers.IO) {
        try {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val (name, size) = queryDisplayMeta(uri, fallbackName = "document.txt")

            if (mime.startsWith("image/")) {
                return@withContext processImageUri(uri)
            }

            val isPdf = mime.equals("application/pdf", ignoreCase = true) ||
                name.endsWith(".pdf", ignoreCase = true)

            val attachment = if (isPdf) {
                ensurePdfBoxReady()
                val (extracted, pageCount) = context.contentResolver.openInputStream(uri)?.use { stream ->
                    PDDocument.load(stream).use { doc ->
                        val pages = doc.numberOfPages
                        val stripper = PDFTextStripper().apply {
                            startPage = 1
                            endPage = minOf(pages, MAX_PDF_PAGES)
                        }
                        val rawText = stripper.getText(doc).orEmpty().trim()
                        val clipped = clipText(rawText, MAX_EXTRACTED_CHARS, "$name ($pages pages)")
                        clipped to pages
                    }
                } ?: error(AppText.get(R.string.error_attach_file))

                PendingAttachment(
                    id = UUID.randomUUID().toString(),
                    displayName = name,
                    mimeType = "application/pdf",
                    kind = AttachmentKind.PDF,
                    sizeBytes = size,
                    extractedText = extracted.ifBlank { "[PDF contained no extractable text]" },
                    pageCount = pageCount,
                )
            } else {
                val rawText = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val buf = CharArray(MAX_EXTRACTED_CHARS + 512)
                    val read = reader.read(buf)
                    if (read > 0) String(buf, 0, read) else ""
                } ?: error(AppText.get(R.string.error_attach_file))

                PendingAttachment(
                    id = UUID.randomUUID().toString(),
                    displayName = name,
                    mimeType = mime.ifBlank { "text/plain" },
                    kind = AttachmentKind.TEXT_FILE,
                    sizeBytes = size,
                    extractedText = clipText(rawText, MAX_EXTRACTED_CHARS, name),
                )
            }
            Result.success(attachment)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } catch (e: VirtualMachineError) {
            // Out of memory or stack on a huge or malformed file: the file is the problem, not the app.
            Result.failure(e)
        }
    }

    private fun ensurePdfBoxReady() {
        if (pdfBoxInitialized.compareAndSet(false, true)) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    private fun queryDisplayMeta(uri: Uri, fallbackName: String): Pair<String, Long> {
        var name = fallbackName
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        return name to size
    }

    private fun decodeAndDownscaleImage(uri: Uri, maxDimension: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder handles native subsampling and EXIF orientation in a single pass.
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val longest = maxOf(w, h)
                if (longest > maxDimension) {
                    val scale = maxDimension.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        }
        // API 26-27 fallback: two-pass subsampled BitmapFactory decode (prevents 50MP OOM).
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val scaled = downscaleBitmap(decoded, maxDimension)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private fun downscaleBitmap(source: Bitmap, maxDimension: Int): Bitmap {
        val w = source.width
        val h = source.height
        val longest = maxOf(w, h)
        if (longest <= maxDimension) return source
        val scale = maxDimension.toFloat() / longest.toFloat()
        val newW = (w * scale).toInt().coerceAtLeast(1)
        val newH = (h * scale).toInt().coerceAtLeast(1)
        return source.scale(newW, newH)
    }

    companion object {
        private const val CAMERA_CACHE_DIR = "camera"
        private const val MAX_IMAGE_DIMENSION = 1568
        private const val JPEG_QUALITY = 85
        private const val MAX_PDF_PAGES = 30
        private const val MAX_EXTRACTED_CHARS = 32_000

        /**
         * Computes the largest power-of-2 `inSampleSize` keeping the longest dimension at or above
         * [maxDimension] so `BitmapFactory` avoids allocating full 48–50 MP pixel buffers.
         */
        internal fun computeInSampleSize(rawWidth: Int, rawHeight: Int, maxDimension: Int): Int {
            if (rawWidth <= 0 || rawHeight <= 0 || maxDimension <= 0) return 1
            var inSampleSize = 1
            val longest = maxOf(rawWidth, rawHeight)
            while ((longest / (inSampleSize * 2)) >= maxDimension) {
                inSampleSize *= 2
            }
            return inSampleSize
        }

        fun clipText(raw: String, maxChars: Int, label: String): String {
            return if (raw.length > maxChars) {
                "${raw.take(maxChars)}\n\n[Truncated $label at $maxChars characters]"
            } else {
                raw
            }
        }

        fun formatAttachmentsForPrompt(
            userPrompt: String,
            attachments: List<PendingAttachment>,
        ): String {
            val textAttachments = attachments.filter { !it.extractedText.isNullOrBlank() }
            if (textAttachments.isEmpty()) return userPrompt
            return buildString {
                if (userPrompt.isNotBlank()) {
                    append(userPrompt)
                    append("\n\n")
                }
                textAttachments.forEach { att ->
                    append("<attached_file name=\"${att.displayName}\" type=\"${att.shortBadge}\">\n")
                    append(att.extractedText)
                    append("\n</attached_file>\n\n")
                }
            }.trim()
        }
    }
}
