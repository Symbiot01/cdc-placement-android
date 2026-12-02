package `in`.ewrpkgp.cdc.data.security

import `in`.ewrpkgp.cdc.data.model.PreviewKind
import `in`.ewrpkgp.cdc.data.model.ResolvedErpAttachment
import java.util.Locale

/**
 * Security-critical binary attachment validator:
 * Inspects magic bytes directly and NEVER trusts HTTP Content-Type headers from ERP,
 * preventing expired-session HTML/SVG responses from ever being saved or previewed as PDF/binary.
 */
object AttachmentValidator {

    private const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024
    private val UNSAFE_CHARS = Regex("[^A-Za-z0-9._-]+")
    private val MULTI_UNDERSCORE = Regex("_+")
    private val EDGE_TRIM = Regex("^[._-]+|[._-]+$")
    private val NON_ALNUM = Regex("[^a-zA-Z0-9]")

    fun sanitizeDownloadFilename(stem: String, extension: String): String {
        val safeStem = stem.ifBlank { "CDC_Attachment" }
            .replace(UNSAFE_CHARS, "_")
            .replace(MULTI_UNDERSCORE, "_")
            .replace(EDGE_TRIM, "")
            .take(90)
            .ifBlank { "CDC_Attachment" }
        val safeExt = extension.replace(NON_ALNUM, "")
            .lowercase(Locale.US)
            .ifBlank { "pdf" }
        return "$safeStem.$safeExt"
    }

    fun inspectBytes(bytes: ByteArray, filenameStem: String = "CDC_Attachment"): ResolvedErpAttachment {
        if (bytes.size < 8) {
            throw IllegalStateException("ERP returned an empty attachment (no file uploaded for this item).")
        }
        if (bytes.size > MAX_ATTACHMENT_BYTES) {
            throw IllegalStateException("Attachment exceeds maximum safe size (25 MB).")
        }

        val headLen = minOf(256, bytes.size)
        val trimmedHead = String(bytes, 0, headLen, Charsets.UTF_8).trimStart()
        if (trimmedHead.startsWith("<")) {
            throw IllegalStateException(
                "No file was returned by ERP (or your ERP session expired — tap Refresh and try again)."
            )
        }

        // %PDF-
        if (bytes[0] == 0x25.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x44.toByte() &&
            bytes[3] == 0x46.toByte()
        ) {
            return ResolvedErpAttachment(
                bytes = bytes,
                mimeType = "application/pdf",
                extension = "pdf",
                previewKind = PreviewKind.PDF,
                byteLength = bytes.size,
                filename = sanitizeDownloadFilename(filenameStem, "pdf"),
            )
        }

        // PK\x03\x04 -> ZIP / OOXML (.xlsx / .docx / .pptx / .zip)
        if (bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
        ) {
            val headerAscii = String(bytes, 0, minOf(4096, bytes.size), Charsets.ISO_8859_1)
            val ext = when {
                headerAscii.contains("xl/") -> "xlsx"
                headerAscii.contains("word/") -> "docx"
                headerAscii.contains("ppt/") -> "pptx"
                else -> "zip"
            }
            val mime = when (ext) {
                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                else -> "application/zip"
            }
            return ResolvedErpAttachment(
                bytes = bytes,
                mimeType = mime,
                extension = ext,
                previewKind = PreviewKind.DOWNLOAD,
                byteLength = bytes.size,
                filename = sanitizeDownloadFilename(filenameStem, ext),
            )
        }

        // D0 CF 11 E0 -> Legacy MS Office (.doc / .xls)
        if (bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte()
        ) {
            return ResolvedErpAttachment(
                bytes = bytes,
                mimeType = "application/msword",
                extension = "doc",
                previewKind = PreviewKind.DOWNLOAD,
                byteLength = bytes.size,
                filename = sanitizeDownloadFilename(filenameStem, "doc"),
            )
        }

        // PNG: 89 50 4E 47
        if (bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            return ResolvedErpAttachment(
                bytes = bytes,
                mimeType = "image/png",
                extension = "png",
                previewKind = PreviewKind.IMAGE,
                byteLength = bytes.size,
                filename = sanitizeDownloadFilename(filenameStem, "png"),
            )
        }

        // JPEG: FF D8 FF
        if (bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return ResolvedErpAttachment(
                bytes = bytes,
                mimeType = "image/jpeg",
                extension = "jpg",
                previewKind = PreviewKind.IMAGE,
                byteLength = bytes.size,
                filename = sanitizeDownloadFilename(filenameStem, "jpg"),
            )
        }

        throw IllegalStateException("ERP did not return a recognized attachment file (session may have expired).")
    }
}
