package com.example.data.model

import android.net.Uri

enum class FileCategory(
    val displayName: String,
    val mimeFilters: Array<String>
) {
    PHOTOS("Fotos", arrayOf("image/*")),
    VIDEOS("Videos", arrayOf("video/*")),
    DOCUMENTS(
        "Documentos",
        arrayOf(
            "application/pdf",
            "text/*",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        )
    ),
    AUDIO("Audio", arrayOf("audio/*")),
    CONTACTS(
        "Contactos",
        arrayOf(
            "text/vcard",
            "text/x-vcard",
            "application/vcard",
            "*/*"
        )
    ),
    APKS(
        "Aplicaciones (APK)",
        arrayOf(
            "application/vnd.android.package-archive",
            "application/octet-stream",
            "application/zip",
            "*/*"
        )
    ),
    OTHER("Otros archivos", arrayOf("*/*"));

    companion object {
        fun isApkPackage(mimeType: String, fileName: String): Boolean {
            val lowerMime = mimeType.lowercase()
            val lowerName = fileName.lowercase()
            return lowerMime == "application/vnd.android.package-archive" ||
                lowerName.endsWith(".apk") ||
                lowerName.endsWith(".xapk") ||
                lowerName.endsWith(".apks")
        }

        fun isVcfFile(mimeType: String, fileName: String): Boolean {
            val lowerMime = mimeType.lowercase()
            val lowerName = fileName.lowercase()
            return lowerMime == "text/vcard" ||
                lowerMime == "text/x-vcard" ||
                lowerMime == "application/vcard" ||
                lowerName.endsWith(".vcf") ||
                lowerName.endsWith(".vcard")
        }

        fun fromMimeOrName(mimeType: String, fileName: String): FileCategory {
            val lowerMime = mimeType.lowercase()
            val lowerName = fileName.lowercase()
            return when {
                isApkPackage(lowerMime, lowerName) -> APKS
                isVcfFile(lowerMime, lowerName) -> CONTACTS
                lowerMime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                    lowerName.endsWith(".png") || lowerName.endsWith(".webp") || lowerName.endsWith(".heic") -> PHOTOS
                lowerMime.startsWith("video/") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") ||
                    lowerName.endsWith(".mov") || lowerName.endsWith(".webm") -> VIDEOS
                lowerMime.startsWith("audio/") || lowerName.endsWith(".mp3") || lowerName.endsWith(".wav") ||
                    lowerName.endsWith(".m4a") || lowerName.endsWith(".flac") || lowerName.endsWith(".ogg") -> AUDIO
                lowerMime == "application/pdf" || lowerMime.startsWith("text/") ||
                    lowerMime.contains("document") || lowerMime.contains("sheet") ||
                    lowerMime.contains("presentation") || lowerName.endsWith(".pdf") ||
                    lowerName.endsWith(".doc") || lowerName.endsWith(".docx") ||
                    lowerName.endsWith(".txt") || lowerName.endsWith(".csv") -> DOCUMENTS
                else -> OTHER
            }
        }
    }
}

enum class TransferRole {
    NONE,
    SENDER,
    RECEIVER
}

enum class TransferItemStatus {
    QUEUED,
    TRANSFERRING,
    COMPLETED,
    CANCELLED,
    FAILED
}

enum class TransferPhase {
    IDLE,
    CREATING_ROOM,
    WAITING_FOR_PEER,
    JOINING_ROOM,
    CONNECTING_P2P,
    CONNECTED,
    TRANSFERRING,
    COMPLETED,
    CANCELLED,
    ERROR
}

data class SelectedFileItem(
    val id: String,
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val category: FileCategory,
    val itemCount: Int? = null
)

data class FileTransferProgress(
    val fileId: String,
    val name: String,
    val mimeType: String,
    val category: FileCategory,
    val sizeBytes: Long,
    val bytesTransferred: Long,
    val status: TransferItemStatus,
    val localPath: String? = null,
    val localUri: Uri? = null,
    val savedToDownloads: Boolean = false,
    val itemCount: Int? = null
) {
    val progressFraction: Float
        get() = if (sizeBytes <= 0L) {
            if (status == TransferItemStatus.COMPLETED) 1f else 0f
        } else {
            (bytesTransferred.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
        }
}

data class TransferMetrics(
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = 0L
) {
    val globalProgress: Float
        get() = if (totalBytes <= 0L) 0f else (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}
