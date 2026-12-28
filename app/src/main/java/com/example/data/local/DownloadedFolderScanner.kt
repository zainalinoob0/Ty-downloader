package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

data class LocalDownloadedFile(
    val id: String,
    val displayName: String,
    val uri: String,
    val mimeType: String,
    val extension: String,
    val sizeBytes: Long,
    val dateModifiedMs: Long,
    val isAudio: Boolean,
    val legacyPath: String? = null
)

class DownloadedFolderScanner(private val context: Context) {

    val folderDisplayPath: String
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Download / ClipFetch"
        } else {
            "Android / data / Downloads / ClipFetch"
        }

    suspend fun scanFolder(): List<LocalDownloadedFile> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            scanMediaStoreDownloads()
        } else {
            scanLegacyFolder()
        }
    }

    suspend fun deleteFile(file: LocalDownloadedFile): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && file.legacyPath == null) {
                context.contentResolver.delete(Uri.parse(file.uri), null, null) > 0
            } else if (!file.legacyPath.isNullOrBlank()) {
                val f = File(file.legacyPath)
                if (f.exists()) f.delete() else false
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun openFileStream(file: LocalDownloadedFile): InputStream? {
        return runCatching {
            if (file.legacyPath != null) {
                val f = File(file.legacyPath)
                if (f.exists() && f.isFile) f.inputStream() else null
            } else {
                context.contentResolver.openInputStream(Uri.parse(file.uri))
            }
        }.getOrNull()
    }

    private fun scanMediaStoreDownloads(): List<LocalDownloadedFile> {
        val result = mutableListOf<LocalDownloadedFile>()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return result

        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.MIME_TYPE,
            MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_MODIFIED,
            MediaStore.Downloads.RELATIVE_PATH
        )
        val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("%${Environment.DIRECTORY_DOWNLOADS}/ClipFetch%")
        val sortOrder = "${MediaStore.Downloads.DATE_MODIFIED} DESC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val rawMime = cursor.getString(mimeCol) ?: ""
                    val extLower = name.substringAfterLast('.', "").lowercase()
                    val isKnownAudioExt = extLower in com.example.data.download.MediaFormatResolver.AUDIO_EXTENSIONS
                    val mime = if (rawMime.isBlank() || rawMime.equals("application/octet-stream", ignoreCase = true)) {
                        if (extLower in com.example.data.download.MediaFormatResolver.ALLOWED_MEDIA_EXTENSIONS) {
                            com.example.data.download.MediaFormatResolver.mimeForExtension(extLower, isKnownAudioExt)
                        } else {
                            "video/mp4"
                        }
                    } else {
                        rawMime
                    }
                    val size = cursor.getLong(sizeCol)
                    val modified = cursor.getLong(modCol) * 1000L
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val ext = extLower.uppercase()
                    val isAudio = mime.startsWith("audio/") || isKnownAudioExt
                    result.add(
                        LocalDownloadedFile(
                            id = "ms_$id",
                            displayName = name,
                            uri = contentUri.toString(),
                            mimeType = mime,
                            extension = ext.ifBlank { if (isAudio) "M4A" else "MP4" },
                            sizeBytes = size,
                            dateModifiedMs = modified,
                            isAudio = isAudio
                        )
                    )
                }
            }
        }
        return result
    }

    private fun scanLegacyFolder(): List<LocalDownloadedFile> {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            "ClipFetch"
        )
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { file ->
                runCatching {
                    val ext = file.extension.lowercase()
                    val isKnownAudioExt = ext in com.example.data.download.MediaFormatResolver.AUDIO_EXTENSIONS
                    val mime = if (ext in com.example.data.download.MediaFormatResolver.ALLOWED_MEDIA_EXTENSIONS) {
                        com.example.data.download.MediaFormatResolver.mimeForExtension(ext, isKnownAudioExt)
                    } else {
                        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                            ?.takeUnless { it.equals("application/octet-stream", ignoreCase = true) }
                            ?: "video/mp4"
                    }
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                    LocalDownloadedFile(
                        id = "file_${file.absolutePath.hashCode()}",
                        displayName = file.name,
                        uri = uri.toString(),
                        mimeType = mime,
                        extension = ext.uppercase().ifBlank { "MP4" },
                        sizeBytes = file.length(),
                        dateModifiedMs = file.lastModified(),
                        isAudio = mime.startsWith("audio/") || isKnownAudioExt,
                        legacyPath = file.absolutePath
                    )
                }.getOrNull()
            }
            .orEmpty()
    }
}
