package com.webjected.agentmesh.data.attachments

import kotlinx.serialization.Serializable

@Serializable
enum class AttachmentKind {
    IMAGE,
    PDF,
    TEXT_FILE,
}

@Serializable
data class PendingAttachment(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val kind: AttachmentKind,
    val sizeBytes: Long = 0L,
    val previewUri: String? = null,
    val base64Image: String? = null,
    val extractedText: String? = null,
    val pageCount: Int? = null,
) {
    val shortBadge: String
        get() = when (kind) {
            AttachmentKind.IMAGE -> "IMAGE"
            AttachmentKind.PDF -> if (pageCount != null && pageCount > 0) "PDF · ${pageCount}p" else "PDF"
            AttachmentKind.TEXT_FILE -> displayName.substringAfterLast('.', "TEXT").uppercase().take(6)
        }
}
