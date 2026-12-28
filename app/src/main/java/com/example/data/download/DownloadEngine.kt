package com.example.data.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.local.DownloadItemDao
import com.example.data.model.DownloadStatus
import com.example.domain.UrlParserAndCommandBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Call

data class DownloadedFileResult(
    val uri: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long
)

class DownloadEngine(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val dao: DownloadItemDao
) {
    private val activeCalls = ConcurrentHashMap<Long, Call>()

    fun cancelActiveCall(itemId: Long) {
        activeCalls.remove(itemId)?.cancel()
    }

    suspend fun downloadToDevice(
        itemId: Long,
        url: String,
        preferredBaseName: String,
        extension: String,
        apiToken: String = ""
    ): Result<DownloadedFileResult> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "*/*")
            .apply {
                if (apiToken.isNotBlank()) header("Authorization", "Bearer $apiToken")
            }
            .get()
            .build()

        val call = okHttpClient.newCall(request)
        activeCalls[itemId] = call

        var mediaStoreUri: Uri? = null
        var legacyFile: File? = null

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Download failed with HTTP ${response.code}")
                }

                val body = response.body ?: throw IOException("Empty download response")
                val totalBytes = body.contentLength()
                val headerMime = response.header("Content-Type")
                val contentDisposition = response.header("Content-Disposition")
                val finalResponseUrl = response.request.url.toString()

                body.byteStream().use { input ->
                    // Peek initial bytes so magic-byte detection determines the true container
                    // before creating the MediaStore record (which locks DISPLAY_NAME / MIME_TYPE).
                    val headerBuf = ByteArray(64)
                    var peekLen = 0
                    while (peekLen < headerBuf.size) {
                        val r = input.read(headerBuf, peekLen, headerBuf.size - peekLen)
                        if (r == -1) break
                        peekLen += r
                    }
                    if (peekLen == 0) {
                        throw IOException("Downloaded file is empty")
                    }
                    val headerBytes = if (peekLen == headerBuf.size) headerBuf else headerBuf.copyOf(peekLen)

                    if (MediaFormatResolver.isErrorResponse(headerMime, headerBytes)) {
                        throw IOException("Server returned an error page (${headerMime?.substringBefore(';')?.trim() ?: "non-media"}) instead of a video/audio file")
                    }

                    val resolved = MediaFormatResolver.resolve(
                        headerMime = headerMime,
                        contentDisposition = contentDisposition,
                        responseUrl = finalResponseUrl,
                        originalUrl = url,
                        requestedExtension = extension,
                        headerBytes = headerBytes
                    )
                    val finalExt = resolved.extension
                    val mimeType = resolved.mimeType

                    val safeName = UrlParserAndCommandBuilder.sanitizeFileName(preferredBaseName)
                    val fileName = MediaFormatResolver.buildOutputFileName(safeName, finalExt)

                    val outputStream: OutputStream
                    val resultUriString: String

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(MediaStore.Downloads.MIME_TYPE, mimeType)
                            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ClipFetch")
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                        val uri = context.contentResolver.insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            values
                        ) ?: throw IOException("Unable to create file in Downloads")
                        mediaStoreUri = uri
                        outputStream = context.contentResolver.openOutputStream(uri)
                            ?: throw IOException("Unable to open Downloads output stream")
                        resultUriString = uri.toString()
                    } else {
                        val dir = File(
                            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                            "ClipFetch"
                        ).apply { mkdirs() }
                        val file = File(dir, fileName)
                        legacyFile = file
                        outputStream = FileOutputStream(file)
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                        resultUriString = uri.toString()
                    }

                    var downloadedBytes = 0L
                    var lastReportTime = System.currentTimeMillis()
                    var lastReportBytes = 0L

                    outputStream.use { out ->
                        out.write(headerBytes, 0, peekLen)
                        downloadedBytes += peekLen

                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            downloadedBytes += read

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastReportTime
                            if (elapsed >= 250L) {
                                val speed = ((downloadedBytes - lastReportBytes) * 1000L) / elapsed
                                val progress = if (totalBytes > 0L) {
                                    ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                } else {
                                    0
                                }
                                dao.updateProgress(
                                    id = itemId,
                                    status = DownloadStatus.DOWNLOADING.name,
                                    progress = progress,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes,
                                    speedBytesPerSec = speed
                                )
                                lastReportTime = now
                                lastReportBytes = downloadedBytes
                            }
                        }
                        out.flush()
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        mediaStoreUri?.let { pendingUri ->
                            val completeValues = ContentValues().apply {
                                put(MediaStore.Downloads.IS_PENDING, 0)
                            }
                            context.contentResolver.update(pendingUri, completeValues, null, null)
                        }
                    }

                    val finalTotal = if (totalBytes > 0L) totalBytes else downloadedBytes
                    Result.success(
                        DownloadedFileResult(
                            uri = resultUriString,
                            fileName = fileName,
                            mimeType = mimeType,
                            totalBytes = finalTotal
                        )
                    )
                }
            }
        } catch (ce: CancellationException) {
            cleanupPartial(mediaStoreUri, legacyFile)
            throw ce
        } catch (ex: Exception) {
            cleanupPartial(mediaStoreUri, legacyFile)
            if (call.isCanceled()) {
                Result.failure(CancellationException("Download cancelled"))
            } else {
                Result.failure(ex)
            }
        } finally {
            activeCalls.remove(itemId)
        }
    }

    private fun cleanupPartial(mediaStoreUri: Uri?, legacyFile: File?) {
        if (mediaStoreUri != null) {
            runCatching { context.contentResolver.delete(mediaStoreUri, null, null) }
        }
        if (legacyFile != null && legacyFile.exists()) {
            runCatching { legacyFile.delete() }
        }
    }
}
