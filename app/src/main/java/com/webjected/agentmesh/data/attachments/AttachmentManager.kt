package com.webjected.agentmesh.data.attachments

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile,
        )
    }

    suspend fun processImageUri(uri: Uri): Result<PendingAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val (name, size) = queryDisplayMeta(uri, fallbackName = "photo.jpg")
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error(AppText.get(R.string.error_attach_image))

            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: error(AppText.get(R.string.error_attach_image))
            val scaled = downscaleBitmap(decoded, maxDimension = MAX_IMAGE_DIMENSION)
            if (scaled !== decoded) decoded.recycle()

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            scaled.recycle()
            val jpegBytes = out.toByteArray()
            val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

            PendingAttachment(
                id = UUID.randomUUID().toString(),
                displayName = name,
                mimeType = "image/jpeg",
                kind = AttachmentKind.IMAGE,
                sizeBytes = size.takeIf { it > 0 } ?: jpegBytes.size.toLong(),
                previewUri = uri.toString(),
                base64Image = base64,
            )
        }
    }

    suspend fun processDocumentUri(uri: Uri): Result<PendingAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val (name, size) = queryDisplayMeta(uri, fallbackName = "document.txt")

            if (mime.startsWith("image/")) {
                return@runCatching processImageUri(uri).getOrThrow()
            }

            val isPdf = mime.equals("application/pdf", ignoreCase = true) ||
                name.endsWith(".pdf", ignoreCase = true)

            if (isPdf) {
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
        private const val MAX_IMAGE_DIMENSION = 1568
        private const val JPEG_QUALITY = 85
        private const val MAX_PDF_PAGES = 30
        private const val MAX_EXTRACTED_CHARS = 32_000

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
