package com.example.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.model.FileCategory
import com.example.data.model.SelectedFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object FileHelper {
    fun resolvePickedUris(
        context: Context,
        uris: List<Uri>,
        forcedCategory: FileCategory? = null
    ): List<SelectedFileItem> {
        val resolver = context.contentResolver
        return uris.mapNotNull { uri ->
            try {
                var name = "archivo"
                var size = 0L
                resolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    }
                }
                if (size <= 0L) {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length > 0) size = afd.length
                    }
                }
                val rawMime = resolver.getType(uri) ?: "application/octet-stream"
                if (forcedCategory == FileCategory.APKS && !FileCategory.isApkPackage(rawMime, name)) {
                    return@mapNotNull null
                }
                val mime = when {
                    name.lowercase().endsWith(".apk") && rawMime == "application/octet-stream" ->
                        "application/vnd.android.package-archive"
                    FileCategory.isVcfFile(rawMime, name) -> "text/vcard"
                    else -> rawMime
                }
                val category = forcedCategory ?: FileCategory.fromMimeOrName(mime, name)
                SelectedFileItem(
                    id = UUID.randomUUID().toString(),
                    uri = uri,
                    name = name,
                    sizeBytes = size,
                    mimeType = mime,
                    category = category
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun saveToDownloads(
        context: Context,
        localFilePath: String,
        displayName: String,
        mimeType: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val sourceFile = File(localFilePath)
            if (!sourceFile.exists()) {
                return@withContext Result.failure(IllegalStateException("Archivo temporal no encontrado"))
            }
            val safeName = FormatUtils.sanitizeFileName(displayName)
            val safeMime = mimeType.ifBlank { "application/octet-stream" }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, safeMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Toto Switch")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(IllegalStateException("No se pudo crear archivo en Descargas"))
                resolver.openOutputStream(itemUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 16 * 1024)
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Error abriendo flujo de salida"))
                val completeValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(itemUri, completeValues, null, null)
                Result.success(itemUri)
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Toto Switch")
                if (!dir.exists()) dir.mkdirs()
                val dest = uniqueFile(dir, safeName)
                sourceFile.copyTo(dest, overwrite = false)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
                Result.success(uri)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openReceivedFile(context: Context, localFilePath: String, mimeType: String) {
        val file = File(localFilePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Abrir archivo"))
        }
    }

    fun openVcfInContacts(context: Context, localFilePath: String) {
        val file = File(localFilePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "text/x-vcard")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val started = runCatching {
            context.startActivity(Intent.createChooser(intent, "Abrir e importar en Contactos"))
        }.isSuccess
        if (!started) {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "text/vcard")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(Intent.createChooser(fallback, "Abrir e importar en Contactos"))
            }
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$index$ext")
            index++
        }
        return candidate
    }
}
