package com.webjected.agentmesh.data.workspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android Storage Access Framework (SAF) workspace engine backed by direct [DocumentsContract]
 * cursor queries for fast directory traversal, safe UTF-8 / PDF reads, surgical edits, and
 * clean persistable URI permission management.
 */
class SafFolderWorkspaceEngine(
    private val context: Context,
) {
    private val resolver get() = context.contentResolver

    private val pdfBoxInitialized = AtomicBoolean(false)

    private data class DocEntry(
        val documentId: String,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val lastModified: Long,
    ) {
        val isDirectory: Boolean
            get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    }

    fun takePersistablePermission(treeUri: Uri): Boolean {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return runCatching {
            resolver.takePersistableUriPermission(treeUri, flags)
            true
        }.getOrElse {
            // Fall back to read-only persistable grant if provider only granted read access
            runCatching {
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }.getOrDefault(false)
        }
    }

    fun releasePersistablePermission(treeUriString: String) {
        val uri = runCatching { treeUriString.toUri() }.getOrNull() ?: return
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.releasePersistableUriPermission(uri, flags) }
    }

    fun hasPersistedAccess(treeUriString: String, requireWrite: Boolean = false): Boolean {
        val uri = runCatching { treeUriString.toUri() }.getOrNull() ?: return false
        val grant = resolver.persistedUriPermissions.firstOrNull { it.uri == uri } ?: return false
        if (!grant.isReadPermission) return false
        if (requireWrite && !grant.isWritePermission) return false
        return runCatching {
            val rootId = DocumentsContract.getTreeDocumentId(uri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(uri, rootId)
            resolver.query(
                rootDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            )?.use { it.moveToFirst() } == true
        }.getOrDefault(false)
    }

    suspend fun inspectFolder(treeUriString: String): WorkspaceInspectionSummary = withContext(Dispatchers.IO) {
        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
        if (treeUri == null) {
            return@withContext WorkspaceInspectionSummary(
                treeUri = treeUriString,
                displayName = "Folder",
                pathHint = "",
                hasAccess = false,
            )
        }

        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        val rootMeta = rootId?.let { querySingleEntry(treeUri, it) }
        val (displayName, pathHint) = WorkspacePathPolicy.deriveDisplayNameAndPathHint(
            treeUriString = treeUriString,
            documentDisplayName = rootMeta?.displayName,
        )

        if (rootId == null || rootMeta == null) {
            return@withContext WorkspaceInspectionSummary(
                treeUri = treeUriString,
                displayName = displayName,
                pathHint = pathHint,
                hasAccess = false,
            )
        }

        val children = queryChildren(treeUri, rootId)
        val agentsEntry = findAgentsMdEntry(children)
        var preview: String? = null
        var agentsBytes = 0L
        if (agentsEntry != null) {
            val read = readUtf8Capped(treeUri, agentsEntry.documentId, WorkspacePathPolicy.MAX_AGENTS_MD_BYTES)
            if (read != null) {
                agentsBytes = agentsEntry.sizeBytes.takeIf { it > 0L } ?: read.first.toByteArray().size.toLong()
                preview = read.first.trim().take(WorkspacePathPolicy.MAX_AGENTS_MD_PREVIEW_CHARS)
            }
        }

        WorkspaceInspectionSummary(
            treeUri = treeUriString,
            displayName = displayName,
            pathHint = pathHint,
            hasAccess = true,
            hasAgentsMd = agentsEntry != null,
            agentsMdPreview = preview,
            agentsMdBytes = agentsBytes,
            topLevelCount = children.size,
        )
    }

    suspend fun readAgentsMd(treeUriString: String): AgentsMdReadResult = withContext(Dispatchers.IO) {
        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
            ?: return@withContext AgentsMdReadResult(found = false)
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext AgentsMdReadResult(found = false)

        val children = queryChildren(treeUri, rootId)
        val agentsEntry = findAgentsMdEntry(children)
            ?: return@withContext AgentsMdReadResult(found = false)

        val read = readUtf8Capped(treeUri, agentsEntry.documentId, WorkspacePathPolicy.MAX_AGENTS_MD_BYTES)
            ?: return@withContext AgentsMdReadResult(found = false)

        AgentsMdReadResult(
            found = true,
            content = read.first.replace("\u0000", ""),
            truncated = read.second,
            totalBytes = agentsEntry.sizeBytes.takeIf { it > 0L } ?: read.first.toByteArray().size.toLong(),
        )
    }

    suspend fun listDirectory(
        treeUriString: String,
        subpath: String,
        recursive: Boolean,
        maxDepth: Int,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val segments = WorkspacePathPolicy.normalizeRelativePath(subpath, allowRoot = true)
            .getOrElse { return@withContext true to (it.message ?: "Invalid path.") }

        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
            ?: return@withContext true to "Attached folder URI is invalid."
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext true to "Attached folder permission is unavailable. Ask the user to reconnect the folder."

        val targetDir = resolveEntry(treeUri, rootId, segments)
            ?: return@withContext true to "Directory not found: ${subpath.ifBlank { "/" }}"
        if (!targetDir.isDirectory) {
            return@withContext true to "Path is a file, not a directory: $subpath"
        }

        val cappedDepth = if (recursive) maxDepth.coerceIn(1, 5) else 1
        val collected = mutableListOf<JsonObject>()
        var truncated = false

        fun walk(parentDocId: String, prefix: String, depth: Int) {
            if (collected.size >= WorkspacePathPolicy.MAX_LIST_ENTRIES) {
                truncated = true
                return
            }
            val entries = queryChildren(treeUri, parentDocId)
                .sortedWith(compareBy<DocEntry> { !it.isDirectory }.thenBy { it.displayName.lowercase() })

            for (entry in entries) {
                if (collected.size >= WorkspacePathPolicy.MAX_LIST_ENTRIES) {
                    truncated = true
                    return
                }
                val relPath = if (prefix.isEmpty()) entry.displayName else "$prefix/${entry.displayName}"
                collected += buildJsonObject {
                    put("name", entry.displayName)
                    put("path", relPath)
                    put("type", if (entry.isDirectory) "directory" else "file")
                    if (!entry.isDirectory) {
                        put("sizeBytes", entry.sizeBytes)
                    }
                    if (entry.lastModified > 0L) {
                        put("lastModified", Instant.ofEpochMilli(entry.lastModified).toString())
                    }
                }
                if (entry.isDirectory && depth < cappedDepth && !WorkspacePathPolicy.isIgnoredDirectoryName(entry.displayName)) {
                    walk(entry.documentId, relPath, depth + 1)
                }
            }
        }

        walk(targetDir.documentId, segments.joinToString("/"), depth = 1)

        val payload = buildJsonObject {
            put("path", segments.joinToString("/").ifBlank { "/" })
            put("recursive", recursive)
            put("entryCount", collected.size)
            put("truncated", truncated)
            put("entries", buildJsonArray { collected.forEach { add(it) } })
        }
        false to payload.toString()
    }

    suspend fun readFile(
        treeUriString: String,
        path: String,
        startLine: Int?,
        endLine: Int?,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val segments = WorkspacePathPolicy.normalizeRelativePath(path, allowRoot = false)
            .getOrElse { return@withContext true to (it.message ?: "Invalid path.") }

        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
            ?: return@withContext true to "Attached folder URI is invalid."
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext true to "Attached folder permission is unavailable. Ask the user to reconnect the folder."

        val entry = resolveEntry(treeUri, rootId, segments)
            ?: return@withContext true to "File not found: ${segments.joinToString("/")}"
        if (entry.isDirectory) {
            return@withContext true to "Path is a directory, not a file: ${segments.joinToString("/")}. Use folder_list instead."
        }

        val relPath = segments.joinToString("/")

        if (WorkspacePathPolicy.isPdfFileName(entry.displayName, entry.mimeType)) {
            return@withContext readPdfFile(treeUri, entry, relPath, startLine, endLine)
        }

        if (WorkspacePathPolicy.isLikelyBinaryExtension(entry.displayName)) {
            return@withContext true to "Cannot read binary file '$relPath' (mime=${entry.mimeType}, size=${entry.sizeBytes} bytes). Only text and PDF files can be read."
        }

        val bytes = readBytesCapped(treeUri, entry.documentId, WorkspacePathPolicy.MAX_READ_BYTES)
            ?: return@withContext true to "Could not open file '$relPath' for reading."

        if (WorkspacePathPolicy.containsBinaryNullBytes(bytes.first)) {
            return@withContext true to "File '$relPath' appears to be binary (contains null bytes) and cannot be read as UTF-8 text."
        }

        val fullText = bytes.first.toString(Charsets.UTF_8)
        val sliced = WorkspacePathPolicy.sliceLines(
            text = fullText,
            startLine = startLine,
            endLine = endLine,
            maxChars = WorkspacePathPolicy.MAX_READ_CHARS,
        )

        val payload = buildJsonObject {
            put("path", relPath)
            put("sizeBytes", entry.sizeBytes)
            put("totalLines", sliced.totalLines)
            put("startLine", sliced.startLine)
            put("endLine", sliced.endLine)
            put("truncated", sliced.truncated || bytes.second)
            put("content", sliced.content)
        }
        false to payload.toString()
    }

    private fun readPdfFile(
        treeUri: Uri,
        entry: DocEntry,
        relPath: String,
        startLine: Int?,
        endLine: Int?,
    ): Pair<Boolean, String> {
        ensurePdfBoxInitialized()
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
        val extracted = runCatching {
            resolver.openInputStream(docUri)?.use { input ->
                PDDocument.load(input).use { pdf ->
                    val stripper = PDFTextStripper().apply {
                        startPage = 1
                        endPage = minOf(pdf.numberOfPages, 40)
                    }
                    stripper.getText(pdf).orEmpty() to pdf.numberOfPages
                }
            }
        }.getOrElse { err ->
            return true to "Failed to extract PDF text from '$relPath': ${err.message ?: err::class.simpleName}"
        } ?: return true to "Could not open PDF file '$relPath'."

        val sliced = WorkspacePathPolicy.sliceLines(
            text = extracted.first,
            startLine = startLine,
            endLine = endLine,
            maxChars = WorkspacePathPolicy.MAX_READ_CHARS,
        )
        val payload = buildJsonObject {
            put("path", relPath)
            put("format", "pdf")
            put("pageCount", extracted.second)
            put("totalLines", sliced.totalLines)
            put("startLine", sliced.startLine)
            put("endLine", sliced.endLine)
            put("truncated", sliced.truncated || extracted.second > 40)
            put("content", sliced.content)
        }
        return false to payload.toString()
    }

    suspend fun searchFolder(
        treeUriString: String,
        query: String,
        subpath: String,
        isRegex: Boolean,
        filenameOnly: Boolean,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext true to "Argument 'query' must not be empty."
        }
        val regex = if (isRegex) {
            runCatching { Regex(cleanQuery, RegexOption.IGNORE_CASE) }
                .getOrElse { return@withContext true to "Invalid regular expression: ${it.message}" }
        } else {
            null
        }

        val segments = WorkspacePathPolicy.normalizeRelativePath(subpath, allowRoot = true)
            .getOrElse { return@withContext true to (it.message ?: "Invalid subpath.") }

        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
            ?: return@withContext true to "Attached folder URI is invalid."
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext true to "Attached folder permission is unavailable. Ask the user to reconnect the folder."

        val startDir = resolveEntry(treeUri, rootId, segments)
            ?: return@withContext true to "Directory not found: ${subpath.ifBlank { "/" }}"
        if (!startDir.isDirectory) {
            return@withContext true to "Search subpath is a file, not a directory: $subpath"
        }

        val matches = mutableListOf<JsonObject>()
        var filesScanned = 0
        var truncated = false

        fun matchesText(text: String): Boolean =
            if (regex != null) regex.containsMatchIn(text) else text.contains(cleanQuery, ignoreCase = true)

        fun walk(dirId: String, prefix: String, depth: Int) {
            if (truncated || depth > 8) return
            val children = queryChildren(treeUri, dirId)
                .sortedBy { it.displayName.lowercase() }

            for (entry in children) {
                if (matches.size >= WorkspacePathPolicy.MAX_SEARCH_MATCHES ||
                    filesScanned >= WorkspacePathPolicy.MAX_SEARCH_FILES
                ) {
                    truncated = true
                    return
                }

                val relPath = if (prefix.isEmpty()) entry.displayName else "$prefix/${entry.displayName}"
                if (entry.isDirectory) {
                    if (!WorkspacePathPolicy.isIgnoredDirectoryName(entry.displayName)) {
                        walk(entry.documentId, relPath, depth + 1)
                    }
                    continue
                }

                if (filenameOnly) {
                    if (matchesText(relPath)) {
                        matches += buildJsonObject {
                            put("path", relPath)
                            put("matchType", "filename")
                        }
                    }
                    continue
                }

                if (matchesText(entry.displayName)) {
                    matches += buildJsonObject {
                        put("path", relPath)
                        put("matchType", "filename")
                    }
                }

                if (WorkspacePathPolicy.isLikelyBinaryExtension(entry.displayName) ||
                    WorkspacePathPolicy.isPdfFileName(entry.displayName, entry.mimeType) ||
                    entry.sizeBytes > WorkspacePathPolicy.MAX_SEARCH_FILE_BYTES
                ) {
                    continue
                }

                filesScanned++
                val read = readBytesCapped(treeUri, entry.documentId, WorkspacePathPolicy.MAX_SEARCH_FILE_BYTES)
                    ?: continue
                if (WorkspacePathPolicy.containsBinaryNullBytes(read.first)) continue

                val lines = read.first.toString(Charsets.UTF_8).split('\n')
                for (idx in lines.indices) {
                    if (matches.size >= WorkspacePathPolicy.MAX_SEARCH_MATCHES) {
                        truncated = true
                        return
                    }
                    val line = lines[idx]
                    if (matchesText(line)) {
                        matches += buildJsonObject {
                            put("path", relPath)
                            put("matchType", "content")
                            put("line", idx + 1)
                            put("snippet", line.trim().take(200))
                        }
                    }
                }
            }
        }

        walk(startDir.documentId, segments.joinToString("/"), depth = 0)

        val payload = buildJsonObject {
            put("query", cleanQuery)
            put("subpath", segments.joinToString("/").ifBlank { "/" })
            put("filesScanned", filesScanned)
            put("matchCount", matches.size)
            put("truncated", truncated)
            put("matches", buildJsonArray { matches.forEach { add(it) } })
        }
        false to payload.toString()
    }

    suspend fun writeFile(
        treeUriString: String,
        path: String,
        content: String,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val segments = WorkspacePathPolicy.normalizeRelativePath(path, allowRoot = false)
            .getOrElse { return@withContext true to (it.message ?: "Invalid path.") }

        val contentBytes = content.toByteArray(Charsets.UTF_8)
        if (contentBytes.size > WorkspacePathPolicy.MAX_WRITE_BYTES) {
            return@withContext true to "Content exceeds maximum write size (${WorkspacePathPolicy.MAX_WRITE_BYTES / 1024} KB)."
        }

        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
            ?: return@withContext true to "Attached folder URI is invalid."
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext true to "Attached folder permission is unavailable. Ask the user to reconnect the folder."

        val parentSegments = segments.dropLast(1)
        val fileName = segments.last()

        val parentDirId = ensureDirectories(treeUri, rootId, parentSegments)
            .getOrElse { return@withContext true to (it.message ?: "Could not create parent directories.") }

        val existing = queryChildren(treeUri, parentDirId).firstOrNull { it.displayName == fileName }
        if (existing != null && existing.isDirectory) {
            return@withContext true to "Cannot overwrite directory '${segments.joinToString("/")}' with a file."
        }

        val targetUri: Uri
        val created: Boolean
        var savedName = fileName
        if (existing != null) {
            targetUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, existing.documentId)
            created = false
        } else {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDirId)
            val mimeType = inferMimeType(fileName)
            targetUri = DocumentsContract.createDocument(resolver, parentUri, mimeType, fileName)
                ?: return@withContext true to "Could not create file '${segments.joinToString("/")}'."
            created = true
            // The storage provider has the last word on the name, so report the one it really used.
            savedName = querySingleEntry(treeUri, DocumentsContract.getDocumentId(targetUri))?.displayName ?: fileName
        }

        // Open with "wt" so overwriting with shorter text truncates cleanly instead of leaving tail bytes.
        val wrote = runCatching {
            val out = resolver.openOutputStream(targetUri, "wt")
                ?: resolver.openOutputStream(targetUri, "w")
                ?: error("Could not open output stream.")
            out.use { it.write(contentBytes) }
            true
        }.getOrElse { err ->
            return@withContext true to "Failed to write file '${segments.joinToString("/")}': ${err.message ?: err::class.simpleName}"
        }

        if (!wrote) {
            return@withContext true to "Failed to write file '${segments.joinToString("/")}'."
        }

        val payload = buildJsonObject {
            put("written", true)
            put("created", created)
            put("path", (parentSegments + savedName).joinToString("/"))
            if (savedName != fileName) {
                put("note", "The storage provider saved the file under a different name than requested.")
            }
            put("bytesWritten", contentBytes.size)
        }
        false to payload.toString()
    }

    suspend fun editFile(
        treeUriString: String,
        path: String,
        oldText: String,
        newText: String,
        replaceAll: Boolean,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val segments = WorkspacePathPolicy.normalizeRelativePath(path, allowRoot = false)
            .getOrElse { return@withContext true to (it.message ?: "Invalid path.") }

        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
            ?: return@withContext true to "Attached folder URI is invalid."
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext true to "Attached folder permission is unavailable. Ask the user to reconnect the folder."

        val entry = resolveEntry(treeUri, rootId, segments)
            ?: return@withContext true to "File not found: ${segments.joinToString("/")}"
        if (entry.isDirectory) {
            return@withContext true to "Path is a directory, not a file: ${segments.joinToString("/")}"
        }

        val relPath = segments.joinToString("/")
        if (WorkspacePathPolicy.isLikelyBinaryExtension(entry.displayName) ||
            WorkspacePathPolicy.isPdfFileName(entry.displayName, entry.mimeType)
        ) {
            return@withContext true to "Cannot apply text edits to binary or PDF file '$relPath'."
        }

        val read = readBytesCapped(treeUri, entry.documentId, WorkspacePathPolicy.MAX_WRITE_BYTES.toLong())
            ?: return@withContext true to "Could not read file '$relPath' for editing."
        if (read.second) {
            return@withContext true to "File '$relPath' exceeds the ${WorkspacePathPolicy.MAX_WRITE_BYTES / 1024} KB safe edit limit."
        }
        if (WorkspacePathPolicy.containsBinaryNullBytes(read.first)) {
            return@withContext true to "File '$relPath' appears to be binary and cannot be edited as text."
        }

        val (original, charset) = WorkspacePathPolicy.decodeForEditing(read.first)
        if (!WorkspacePathPolicy.canInsertInto(charset, newText)) {
            return@withContext true to "File '$relPath' is not UTF-8 encoded, so 'new_text' may only contain ASCII characters; anything else could corrupt it. Tell the user the file must be converted to UTF-8 for this edit."
        }
        when (val outcome = WorkspacePathPolicy.applySearchReplace(original, oldText, newText, replaceAll)) {
            is FolderSearchReplaceOutcome.Failure -> true to outcome.reason
            is FolderSearchReplaceOutcome.Success -> {
                val updatedBytes = outcome.updatedContent.toByteArray(charset)
                if (updatedBytes.size > WorkspacePathPolicy.MAX_WRITE_BYTES) {
                    return@withContext true to "Edited file would exceed maximum size (${WorkspacePathPolicy.MAX_WRITE_BYTES / 1024} KB)."
                }
                val targetUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
                runCatching {
                    val out = resolver.openOutputStream(targetUri, "wt")
                        ?: resolver.openOutputStream(targetUri, "w")
                        ?: error("Could not open output stream.")
                    out.use { it.write(updatedBytes) }
                }.getOrElse { err ->
                    return@withContext true to "Failed to save edited file '$relPath': ${err.message ?: err::class.simpleName}"
                }

                val payload = buildJsonObject {
                    put("edited", true)
                    put("path", relPath)
                    put("replacements", outcome.replacementsCount)
                    put("bytesWritten", updatedBytes.size)
                }
                false to payload.toString()
            }
        }
    }

    suspend fun createDirectory(
        treeUriString: String,
        path: String,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val segments = WorkspacePathPolicy.normalizeRelativePath(path, allowRoot = false)
            .getOrElse { return@withContext true to (it.message ?: "Invalid path.") }

        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
            ?: return@withContext true to "Attached folder URI is invalid."
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext true to "Attached folder permission is unavailable. Ask the user to reconnect the folder."

        ensureDirectories(treeUri, rootId, segments)
            .getOrElse { return@withContext true to (it.message ?: "Could not create directory.") }

        val payload = buildJsonObject {
            put("created", true)
            put("path", segments.joinToString("/"))
        }
        false to payload.toString()
    }

    suspend fun deleteEntry(
        treeUriString: String,
        path: String,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val segments = WorkspacePathPolicy.normalizeRelativePath(path, allowRoot = false)
            .getOrElse { return@withContext true to (it.message ?: "Invalid path.") }

        val treeUri = runCatching { treeUriString.toUri() }.getOrNull()
            ?: return@withContext true to "Attached folder URI is invalid."
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext true to "Attached folder permission is unavailable. Ask the user to reconnect the folder."

        val entry = resolveEntry(treeUri, rootId, segments)
            ?: return@withContext true to "Path not found: ${segments.joinToString("/")}"

        if (entry.documentId == rootId) {
            return@withContext true to "Refusing to delete the root attached folder itself."
        }

        val targetUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
        val deleted = runCatching { DocumentsContract.deleteDocument(resolver, targetUri) }
            .getOrDefault(false)
        if (!deleted) {
            return@withContext true to "Could not delete '${segments.joinToString("/")}'."
        }

        val payload = buildJsonObject {
            put("deleted", true)
            put("path", segments.joinToString("/"))
            put("type", if (entry.isDirectory) "directory" else "file")
        }
        false to payload.toString()
    }

    private fun resolveEntry(treeUri: Uri, rootId: String, segments: List<String>): DocEntry? {
        if (segments.isEmpty()) {
            return querySingleEntry(treeUri, rootId)
                ?: DocEntry(
                    documentId = rootId,
                    displayName = "",
                    mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                    sizeBytes = 0L,
                    lastModified = 0L,
                )
        }
        var currentId = rootId
        var currentEntry: DocEntry? = null
        for ((index, seg) in segments.withIndex()) {
            val child = queryChildren(treeUri, currentId).firstOrNull { it.displayName == seg }
                ?: return null
            if (index < segments.lastIndex && !child.isDirectory) {
                return null
            }
            currentEntry = child
            currentId = child.documentId
        }
        return currentEntry
    }

    private fun ensureDirectories(treeUri: Uri, rootId: String, segments: List<String>): Result<String> {
        var currentId = rootId
        for (seg in segments) {
            val existing = queryChildren(treeUri, currentId).firstOrNull { it.displayName == seg }
            if (existing != null) {
                if (!existing.isDirectory) {
                    return Result.failure(IllegalStateException("Path segment '$seg' already exists as a file."))
                }
                currentId = existing.documentId
            } else {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentId)
                val createdUri = DocumentsContract.createDocument(
                    resolver,
                    parentUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    seg,
                ) ?: return Result.failure(IllegalStateException("Could not create subdirectory '$seg'."))
                currentId = DocumentsContract.getDocumentId(createdUri)
            }
        }
        return Result.success(currentId)
    }

    private fun querySingleEntry(treeUri: Uri, documentId: String): DocEntry? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        return runCatching {
            resolver.query(docUri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                readCursorRow(cursor)
            }
        }.getOrNull()
    }

    private fun queryChildren(treeUri: Uri, parentDocumentId: String): List<DocEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val results = mutableListOf<DocEntry>()
        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    readCursorRow(cursor)?.let { results += it }
                }
            }
        }
        return results
    }

    private fun readCursorRow(cursor: android.database.Cursor): DocEntry? {
        val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
        val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        if (idIdx < 0 || nameIdx < 0) return null
        val id = cursor.getString(idIdx) ?: return null
        val name = cursor.getString(nameIdx) ?: return null
        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
        val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
        return DocEntry(id, name, mime, size, mod)
    }

    private fun findAgentsMdEntry(children: List<DocEntry>): DocEntry? {
        val files = children.filterNot { it.isDirectory }
        return files.firstOrNull { it.displayName == "AGENTS.md" }
            ?: files.firstOrNull { WorkspacePathPolicy.isAgentsMdFileName(it.displayName) }
    }

    private fun readUtf8Capped(
        treeUri: Uri,
        documentId: String,
        maxBytes: Long,
    ): Pair<String, Boolean>? {
        val (bytes, truncated) = readBytesCapped(treeUri, documentId, maxBytes) ?: return null
        if (WorkspacePathPolicy.containsBinaryNullBytes(bytes)) return null
        return bytes.toString(Charsets.UTF_8) to truncated
    }

    private fun readBytesCapped(
        treeUri: Uri,
        documentId: String,
        maxBytes: Long,
    ): Pair<ByteArray, Boolean>? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        return runCatching {
            resolver.openInputStream(docUri)?.use { input ->
                val buffer = ByteArray(8192)
                val out = ByteArrayOutputStream()
                var total = 0L
                var truncated = false
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    val remaining = (maxBytes - total).toInt()
                    if (remaining <= 0) {
                        truncated = true
                        break
                    }
                    if (read > remaining) {
                        out.write(buffer, 0, remaining)
                        truncated = true
                        break
                    }
                    out.write(buffer, 0, read)
                    total += read
                }
                out.toByteArray() to truncated
            }
        }.getOrNull()
    }

    /**
     * Android's storage provider appends an extension when the MIME type does not belong to the
     * file's own one ("main.py" becomes "main.py.txt" as text/plain). So use exactly the type the
     * platform maps the extension to, or the neutral binary type, which leaves names alone.
     */
    private fun inferMimeType(fileName: String): String =
        MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

    private fun ensurePdfBoxInitialized() {
        if (pdfBoxInitialized.compareAndSet(false, true)) {
            runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
        }
    }
}
