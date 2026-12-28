package com.example.data.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.local.DownloadItemDao
import com.example.data.model.DownloadStatus
import com.example.domain.UrlParserAndCommandBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

data class DownloadedFileResult(
    val uri: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long
)

class DownloadPausedException(
    message: String = "Paused by user"
) : CancellationException(message)

class DownloadEngine(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val dao: DownloadItemDao
) {
    private val activeCalls = ConcurrentHashMap<Long, Call>()
    private val pausedItemIds = ConcurrentHashMap.newKeySet<Long>()

    fun isOnWifiOrUnmetered(): Boolean = NetworkUtils.isOnWifiOrUnmetered(context)

    fun cancelActiveCall(itemId: Long) {
        pausedItemIds.remove(itemId)
        activeCalls.remove(itemId)?.cancel()
    }

    fun pauseActiveCall(itemId: Long) {
        pausedItemIds.add(itemId)
        activeCalls.remove(itemId)?.cancel()
    }

    fun isPausedRequested(itemId: Long): Boolean = pausedItemIds.contains(itemId)

    fun consumePausedFlag(itemId: Long): Boolean = pausedItemIds.remove(itemId)

    fun partialFileFor(itemId: Long): File {
        val dir = File(context.cacheDir, "partial").apply { mkdirs() }
        return File(dir, "item_$itemId.part")
    }

    fun partialBytesFor(itemId: Long): Long {
        val file = partialFileFor(itemId)
        return if (file.exists()) file.length() else 0L
    }

    fun deletePartialFile(itemId: Long) {
        val file = File(File(context.cacheDir, "partial"), "item_$itemId.part")
        if (file.exists()) {
            runCatching { file.delete() }
        }
    }

    fun clearAllPartialFiles() {
        val dir = File(context.cacheDir, "partial")
        if (dir.exists()) {
            runCatching { dir.deleteRecursively() }
        }
    }

    suspend fun downloadToDevice(
        itemId: Long,
        url: String,
        preferredBaseName: String,
        extension: String,
        apiToken: String = "",
        allowResume: Boolean = true
    ): Result<DownloadedFileResult> = withContext(Dispatchers.IO) {
        pausedItemIds.remove(itemId)

        val partFile = partialFileFor(itemId)
        val existingOffset = if (allowResume && partFile.exists()) partFile.length() else 0L
        if (!allowResume && partFile.exists()) {
            runCatching { partFile.delete() }
        }

        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .apply {
                if (apiToken.isNotBlank()) header("Authorization", "Bearer $apiToken")
                if (existingOffset > 0L) header("Range", "bytes=$existingOffset-")
            }
            .get()
            .build()

        val call = okHttpClient.newCall(request)
        activeCalls[itemId] = call

        try {
            call.execute().use { response ->
                // 416 means our existing .part file already matches or exceeds the remote file size
                if (response.code == 416 && existingOffset > 0L) {
                    return@withContext finalizePartFile(
                        partFile = partFile,
                        headerMime = response.header("Content-Type"),
                        contentDisposition = response.header("Content-Disposition"),
                        responseUrl = response.request.url.toString(),
                        originalUrl = url,
                        preferredBaseName = preferredBaseName,
                        requestedExtension = extension,
                        knownTotalBytes = existingOffset
                    )
                }

                if (!response.isSuccessful) {
                    throw IOException("Download failed with HTTP ${response.code}")
                }

                val isResumedResponse = existingOffset > 0L && response.code == 206
                val startOffset = if (isResumedResponse) existingOffset else 0L

                val body = response.body ?: throw IOException("Empty download response")
                val rawContentLength = body.contentLength()
                val contentRangeTotal = response.header("Content-Range")
                    ?.substringAfterLast('/')
                    ?.trim()
                    ?.takeIf { it != "*" }
                    ?.toLongOrNull()
                    ?: -1L

                val totalBytes = when {
                    contentRangeTotal > 0L -> contentRangeTotal
                    isResumedResponse && rawContentLength > 0L -> startOffset + rawContentLength
                    !isResumedResponse && rawContentLength > 0L -> rawContentLength
                    else -> -1L
                }

                val headerMime = response.header("Content-Type")
                val contentDisposition = response.header("Content-Disposition")
                val finalResponseUrl = response.request.url.toString()

                var downloadedBytes = startOffset
                var lastReportTime = System.currentTimeMillis()
                var lastReportBytes = startOffset

                body.byteStream().use { input ->
                    // If starting fresh, peek header bytes before committing to disk so HTML/JSON
                    // error pages fail fast instead of leaving a broken partial file.
                    var firstChunk: ByteArray? = null
                    var firstChunkLen = 0
                    if (!isResumedResponse) {
                        val headerBuf = ByteArray(64)
                        while (firstChunkLen < headerBuf.size) {
                            val r = input.read(headerBuf, firstChunkLen, headerBuf.size - firstChunkLen)
                            if (r == -1) break
                            firstChunkLen += r
                        }
                        if (firstChunkLen == 0) {
                            throw IOException("Downloaded file is empty")
                        }
                        firstChunk = if (firstChunkLen == headerBuf.size) headerBuf else headerBuf.copyOf(firstChunkLen)
                        if (MediaFormatResolver.isErrorResponse(headerMime, firstChunk)) {
                            deletePartialFile(itemId)
                            throw IOException(
                                "Server returned an error page (${headerMime?.substringBefore(';')?.trim() ?: "non-media"}) instead of a video/audio file"
                            )
                        }
                    }

                    FileOutputStream(partFile, isResumedResponse).use { out ->
                        if (firstChunk != null && firstChunkLen > 0) {
                            out.write(firstChunk, 0, firstChunkLen)
                            downloadedBytes += firstChunkLen
                        }

                        val initialProgress = if (totalBytes > 0L) {
                            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
                        } else {
                            0
                        }
                        dao.updateProgress(
                            id = itemId,
                            status = DownloadStatus.DOWNLOADING.name,
                            progress = initialProgress,
                            downloadedBytes = downloadedBytes,
                            totalBytes = totalBytes,
                            speedBytesPerSec = 0L
                        )

                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (pausedItemIds.contains(itemId)) {
                                out.flush()
                                throw DownloadPausedException()
                            }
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
                }

                // Finalize progress before MediaStore copy
                val finalTotal = if (totalBytes > 0L) totalBytes else downloadedBytes
                finalizePartFile(
                    partFile = partFile,
                    headerMime = headerMime,
                    contentDisposition = contentDisposition,
                    responseUrl = finalResponseUrl,
                    originalUrl = url,
                    preferredBaseName = preferredBaseName,
                    requestedExtension = extension,
                    knownTotalBytes = finalTotal
                )
            }
        } catch (pe: DownloadPausedException) {
            pausedItemIds.remove(itemId)
            Result.failure(pe)
        } catch (ce: CancellationException) {
            if (pausedItemIds.remove(itemId)) {
                Result.failure(DownloadPausedException())
            } else {
                deletePartialFile(itemId)
                throw ce
            }
        } catch (ex: Exception) {
            if (pausedItemIds.remove(itemId)) {
                Result.failure(DownloadPausedException())
            } else if (call.isCanceled()) {
                deletePartialFile(itemId)
                Result.failure(CancellationException("Download cancelled"))
            } else {
                // Keep partial file on network failure so the user can resume instead of restarting
                Result.failure(ex)
            }
        } finally {
            activeCalls.remove(itemId)
        }
    }

    private fun finalizePartFile(
        partFile: File,
        headerMime: String?,
        contentDisposition: String?,
        responseUrl: String,
        originalUrl: String,
        preferredBaseName: String,
        requestedExtension: String,
        knownTotalBytes: Long
    ): Result<DownloadedFileResult> {
        if (!partFile.exists() || partFile.length() == 0L) {
            throw IOException("Downloaded file is empty")
        }

        val headerBytes = FileInputStream(partFile).use { fis ->
            val buf = ByteArray(64)
            var len = 0
            while (len < buf.size) {
                val r = fis.read(buf, len, buf.size - len)
                if (r == -1) break
                len += r
            }
            if (len == buf.size) buf else buf.copyOf(len)
        }

        if (MediaFormatResolver.isErrorResponse(headerMime, headerBytes)) {
            runCatching { partFile.delete() }
            throw IOException(
                "Server returned an error page (${headerMime?.substringBefore(';')?.trim() ?: "non-media"}) instead of a video/audio file"
            )
        }

        val resolved = MediaFormatResolver.resolve(
            headerMime = headerMime,
            contentDisposition = contentDisposition,
            responseUrl = responseUrl,
            originalUrl = originalUrl,
            requestedExtension = requestedExtension,
            headerBytes = headerBytes
        )
        val fileName = MediaFormatResolver.buildOutputFileName(
            UrlParserAndCommandBuilder.sanitizeFileName(preferredBaseName),
            resolved.extension
        )

        var mediaStoreUri: Uri? = null
        var legacyFile: File? = null
        return try {
            val outputStream: OutputStream
            val resultUriString: String
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, resolved.mimeType)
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
                resultUriString = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                ).toString()
            }

            FileInputStream(partFile).use { input ->
                outputStream.use { out ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                mediaStoreUri?.let { pendingUri ->
                    val completeValues = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    context.contentResolver.update(pendingUri, completeValues, null, null)
                }
            }

            val actualTotal = if (knownTotalBytes > 0L) maxOf(knownTotalBytes, partFile.length()) else partFile.length()
            runCatching { partFile.delete() }
            Result.success(
                DownloadedFileResult(
                    uri = resultUriString,
                    fileName = fileName,
                    mimeType = resolved.mimeType,
                    totalBytes = actualTotal
                )
            )
        } catch (ex: Exception) {
            if (mediaStoreUri != null) {
                runCatching { context.contentResolver.delete(mediaStoreUri, null, null) }
            }
            if (legacyFile != null && legacyFile.exists()) {
                runCatching { legacyFile.delete() }
            }
            Result.failure(ex)
        }
    }
}
