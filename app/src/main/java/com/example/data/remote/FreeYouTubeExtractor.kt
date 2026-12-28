package com.example.data.remote

import com.example.data.model.DownloadFormat
import com.example.data.model.VideoQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

data class FreeStreamResult(
    val title: String,
    val author: String,
    val streamUrl: String,
    val ext: String,
    val mimeType: String,
    val qualityLabel: String,
    val contentLengthBytes: Long = -1L,
    val clientUsed: String
)

data class YouTubeFormatSizes(
    val videoSizes: Map<VideoQuality, Long>,
    val audioSizeBytes: Long,
    val durationSeconds: Int,
    val estimated: Boolean
)

/**
 * Zero-API-key, on-device YouTube stream extractor using YouTube's InnerTube
 * `/youtubei/v1/player` endpoint from the user's own device connection.
 *
 * Returns progressive MP4 streams (video + audio) for video downloads and M4A
 * adaptive audio streams for audio-only downloads.
 */
class FreeYouTubeExtractor(
    private val okHttpClient: OkHttpClient
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val videoIdPatterns = listOf(
        Regex("""(?:youtube\.com/watch\?.*?v=|youtu\.be/|youtube\.com/shorts/|youtube\.com/embed/|youtube\.com/live/)([A-Za-z0-9_-]{11})"""),
        Regex("""^([A-Za-z0-9_-]{11})$""")
    )

    private data class ClientProfile(
        val label: String,
        val clientName: String,
        val clientVersion: String,
        val userAgent: String,
        val extraFields: Map<String, Any> = emptyMap(),
        val clientNameHeaderId: String
    )

    private val clientProfiles = listOf(
        ClientProfile(
            label = "ANDROID",
            clientName = "ANDROID",
            clientVersion = "20.10.38",
            userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
            extraFields = mapOf("androidSdkVersion" to 34),
            clientNameHeaderId = "3"
        ),
        ClientProfile(
            label = "ANDROID_VR",
            clientName = "ANDROID_VR",
            clientVersion = "1.60.19",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            extraFields = mapOf(
                "deviceMake" to "Oculus",
                "deviceModel" to "Quest 3",
                "osName" to "Android",
                "osVersion" to "12L",
                "androidSdkVersion" to 32
            ),
            clientNameHeaderId = "28"
        ),
        ClientProfile(
            label = "IOS",
            clientName = "IOS",
            clientVersion = "20.10.4",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            extraFields = mapOf(
                "deviceMake" to "Apple",
                "deviceModel" to "iPhone16,2",
                "osName" to "iPhone",
                "osVersion" to "18.3.2.22D82"
            ),
            clientNameHeaderId = "5"
        )
    )

    fun extractVideoId(url: String): String? {
        val trimmed = url.trim()
        for (regex in videoIdPatterns) {
            val match = regex.find(trimmed)
            if (match != null) return match.groupValues[1]
        }
        return null
    }

    fun supportsUrl(url: String): Boolean = extractVideoId(url) != null

    suspend fun extractStream(
        url: String,
        format: DownloadFormat,
        quality: VideoQuality
    ): Result<FreeStreamResult> = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(url)
            ?: return@withContext Result.failure(
                IOException("Free Direct supports single YouTube video or Short links.")
            )

        var lastError: String? = null
        for (profile in clientProfiles) {
            try {
                val payload = JSONObject().apply {
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                    put(
                        "context",
                        JSONObject().put(
                            "client",
                            JSONObject().apply {
                                put("clientName", profile.clientName)
                                put("clientVersion", profile.clientVersion)
                                put("hl", "en")
                                put("gl", "US")
                                profile.extraFields.forEach { (k, v) -> put(k, v) }
                            }
                        )
                    )
                }

                val request = Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .header("Content-Type", "application/json")
                    .header("User-Agent", profile.userAgent)
                    .header("X-YouTube-Client-Name", profile.clientNameHeaderId)
                    .header("X-YouTube-Client-Version", profile.clientVersion)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        lastError = "YouTube returned HTTP ${response.code} (${profile.label})"
                        return@use
                    }
                    val parsed = parsePlayerResponse(
                        rawJson = rawBody,
                        format = format,
                        quality = quality,
                        clientUsed = profile.label
                    )
                    if (parsed.isSuccess) {
                        return@withContext parsed
                    } else {
                        lastError = parsed.exceptionOrNull()?.message
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                lastError = ex.message ?: "Connection failed"
            }
        }

        Result.failure(
            IOException(
                lastError ?: "YouTube blocked direct free extraction. Try Free Web or an API key."
            )
        )
    }

    suspend fun fetchFormatSizes(url: String): Result<YouTubeFormatSizes> = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(url)
            ?: return@withContext Result.failure(IOException("Not a single YouTube video or Short link."))

        var lastError: String? = null
        for (profile in clientProfiles) {
            try {
                val payload = JSONObject().apply {
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                    put(
                        "context",
                        JSONObject().put(
                            "client",
                            JSONObject().apply {
                                put("clientName", profile.clientName)
                                put("clientVersion", profile.clientVersion)
                                put("hl", "en")
                                put("gl", "US")
                                profile.extraFields.forEach { (k, v) -> put(k, v) }
                            }
                        )
                    )
                }

                val request = Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .header("Content-Type", "application/json")
                    .header("User-Agent", profile.userAgent)
                    .header("X-YouTube-Client-Name", profile.clientNameHeaderId)
                    .header("X-YouTube-Client-Version", profile.clientVersion)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        lastError = "HTTP ${response.code}"
                        return@use
                    }
                    val parsed = parseFormatSizes(response.body?.string().orEmpty())
                    if (parsed.isSuccess) return@withContext parsed
                    lastError = parsed.exceptionOrNull()?.message
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                lastError = ex.message
            }
        }
        Result.failure(IOException(lastError ?: "Could not fetch quality sizes"))
    }

    internal fun parseFormatSizes(rawJson: String): Result<YouTubeFormatSizes> = runCatching {
        val root = JSONObject(rawJson)
        val details = root.optJSONObject("videoDetails")
        val durationSec = details?.optString("lengthSeconds")?.toIntOrNull() ?: 0
        val streaming = root.optJSONObject("streamingData")
            ?: throw IOException("No streamingData available")

        var anyEstimated = false

        fun resolveBytes(obj: JSONObject, fallbackDurationSec: Int): Long {
            val exact = obj.optString("contentLength").toLongOrNull()
            if (exact != null && exact > 0L) return exact
            val durMs = obj.optString("approxDurationMs").toLongOrNull()
                ?: (fallbackDurationSec * 1000L)
            val bitrate = obj.optLong("bitrate", obj.optLong("averageBitrate", 0L))
            if (durMs > 0L && bitrate > 0L) {
                anyEstimated = true
                return (bitrate * durMs) / 8_000L
            }
            return -1L
        }

        // Best audio size (prefer audio/mp4)
        var bestAudioBytes = -1L
        var bestAudioScore = -1
        val adaptive = streaming.optJSONArray("adaptiveFormats")
        if (adaptive != null) {
            for (i in 0 until adaptive.length()) {
                val obj = adaptive.optJSONObject(i) ?: continue
                val mime = obj.optString("mimeType")
                if (!mime.startsWith("audio/", ignoreCase = true)) continue
                val size = resolveBytes(obj, durationSec)
                if (size <= 0L) continue
                val score = if (mime.contains("mp4", ignoreCase = true)) 2 else 1
                if (score > bestAudioScore || (score == bestAudioScore && size > bestAudioBytes)) {
                    bestAudioScore = score
                    bestAudioBytes = size
                }
            }
        }

        // Collect combined total bytes per video height bucket
        data class HeightEntry(val height: Int, val totalBytes: Long, val isMp4: Boolean)
        val entries = mutableListOf<HeightEntry>()

        // Progressive formats already include audio + video
        val progressive = streaming.optJSONArray("formats")
        if (progressive != null) {
            for (i in 0 until progressive.length()) {
                val obj = progressive.optJSONObject(i) ?: continue
                val mime = obj.optString("mimeType")
                if (!mime.startsWith("video/", ignoreCase = true)) continue
                val height = obj.optInt("height", 0)
                val size = resolveBytes(obj, durationSec)
                if (height > 0 && size > 0L) {
                    entries.add(HeightEntry(height, size, mime.contains("mp4", ignoreCase = true)))
                }
            }
        }

        // Adaptive video-only formats -> add best audio size for real total download MB
        if (adaptive != null) {
            val audioOverhead = if (bestAudioBytes > 0L) bestAudioBytes else 0L
            for (i in 0 until adaptive.length()) {
                val obj = adaptive.optJSONObject(i) ?: continue
                val mime = obj.optString("mimeType")
                if (!mime.startsWith("video/", ignoreCase = true)) continue
                val height = obj.optInt("height", 0)
                val vSize = resolveBytes(obj, durationSec)
                if (height > 0 && vSize > 0L) {
                    entries.add(
                        HeightEntry(
                            height = height,
                            totalBytes = vSize + audioOverhead,
                            isMp4 = mime.contains("mp4", ignoreCase = true)
                        )
                    )
                }
            }
        }

        val sizes = linkedMapOf<VideoQuality, Long>()

        fun pickForTargetHeight(targetHeight: Int): Long? {
            val exact = entries.filter { it.height == targetHeight }
            if (exact.isNotEmpty()) {
                return exact.maxWithOrNull(compareBy<HeightEntry> { it.isMp4 }.thenBy { it.totalBytes })?.totalBytes
            }
            val lower = entries.filter { it.height in 1..targetHeight }
            return lower.maxWithOrNull(compareBy<HeightEntry> { it.height }.thenBy { it.isMp4 }.thenBy { it.totalBytes })?.totalBytes
        }

        val bestEntry = entries.maxWithOrNull(compareBy<HeightEntry> { it.height }.thenBy { it.isMp4 }.thenBy { it.totalBytes })
        bestEntry?.let { sizes[VideoQuality.BEST] = it.totalBytes }
        pickForTargetHeight(1080)?.let { sizes[VideoQuality.Q1080] = it }
        pickForTargetHeight(720)?.let { sizes[VideoQuality.Q720] = it }
        pickForTargetHeight(480)?.let { sizes[VideoQuality.Q480] = it }

        if (sizes.isEmpty() && bestAudioBytes <= 0L) {
            throw IOException("No stream sizes found")
        }

        YouTubeFormatSizes(
            videoSizes = sizes,
            audioSizeBytes = bestAudioBytes,
            durationSeconds = durationSec,
            estimated = anyEstimated
        )
    }

    internal fun parsePlayerResponse(
        rawJson: String,
        format: DownloadFormat,
        quality: VideoQuality,
        clientUsed: String = "ANDROID"
    ): Result<FreeStreamResult> = runCatching {
        val root = JSONObject(rawJson)
        val playability = root.optJSONObject("playabilityStatus")
        val status = playability?.optString("status").orEmpty()
        if (status.isNotBlank() && !status.equals("OK", ignoreCase = true)) {
            val reason = playability?.optString("reason")
                ?.takeIf { it.isNotBlank() }
                ?: "Video unavailable ($status)"
            throw IOException(reason)
        }

        val details = root.optJSONObject("videoDetails")
        val title = details?.optString("title")?.takeIf { it.isNotBlank() } ?: "youtube_video"
        val author = details?.optString("author")?.takeIf { it.isNotBlank() } ?: "YouTube"
        val streaming = root.optJSONObject("streamingData")
            ?: throw IOException("No direct stream data returned by YouTube.")

        val picked = if (format == DownloadFormat.MP3) {
            pickBestAudio(streaming.optJSONArray("adaptiveFormats"))
                ?: pickBestProgressiveVideo(streaming.optJSONArray("formats"), quality)
        } else {
            pickBestProgressiveVideo(streaming.optJSONArray("formats"), quality)
        }

        if (picked == null) {
            throw IOException("No playable direct stream URL found (video may require sign-in or cipher).")
        }

        FreeStreamResult(
            title = title.take(120),
            author = author,
            streamUrl = picked.url,
            ext = picked.ext,
            mimeType = picked.mimeType,
            qualityLabel = picked.qualityLabel,
            contentLengthBytes = picked.contentLength,
            clientUsed = clientUsed
        )
    }

    private data class CandidateStream(
        val url: String,
        val ext: String,
        val mimeType: String,
        val qualityLabel: String,
        val height: Int,
        val bitrate: Int,
        val contentLength: Long
    )

    private fun pickBestProgressiveVideo(
        formats: JSONArray?,
        requestedQuality: VideoQuality
    ): CandidateStream? {
        if (formats == null || formats.length() == 0) return null
        val candidates = mutableListOf<CandidateStream>()
        for (i in 0 until formats.length()) {
            val obj = formats.optJSONObject(i) ?: continue
            val directUrl = obj.optString("url").takeIf { it.isNotBlank() } ?: continue
            val mime = obj.optString("mimeType")
            if (!mime.startsWith("video/", ignoreCase = true)) continue
            val isMp4 = mime.contains("mp4", ignoreCase = true)
            if (!isMp4) continue
            val height = obj.optInt("height", 0)
            val bitrate = obj.optInt("bitrate", 0)
            val label = obj.optString("qualityLabel").ifBlank { if (height > 0) "${height}p" else "MP4" }
            val len = obj.optString("contentLength").toLongOrNull() ?: -1L
            candidates.add(
                CandidateStream(
                    url = directUrl,
                    ext = "mp4",
                    mimeType = "video/mp4",
                    qualityLabel = label,
                    height = height,
                    bitrate = bitrate,
                    contentLength = len
                )
            )
        }
        if (candidates.isEmpty()) return null

        val maxH = requestedQuality.maxHeight
        return if (maxH != null) {
            candidates
                .filter { it.height <= maxH }
                .maxWithOrNull(compareBy<CandidateStream> { it.height }.thenBy { it.bitrate })
                ?: candidates.minByOrNull { it.height }
        } else {
            candidates.maxWithOrNull(compareBy<CandidateStream> { it.height }.thenBy { it.bitrate })
        }
    }

    private fun pickBestAudio(adaptiveFormats: JSONArray?): CandidateStream? {
        if (adaptiveFormats == null || adaptiveFormats.length() == 0) return null
        val candidates = mutableListOf<CandidateStream>()
        for (i in 0 until adaptiveFormats.length()) {
            val obj = adaptiveFormats.optJSONObject(i) ?: continue
            val directUrl = obj.optString("url").takeIf { it.isNotBlank() } ?: continue
            val mime = obj.optString("mimeType")
            if (!mime.startsWith("audio/", ignoreCase = true)) continue
            val isM4a = mime.contains("mp4", ignoreCase = true)
            val ext = if (isM4a) "m4a" else "webm"
            val cleanMime = mime.substringBefore(";").ifBlank { if (isM4a) "audio/mp4" else "audio/webm" }
            val bitrate = obj.optInt("bitrate", 0)
            val len = obj.optString("contentLength").toLongOrNull() ?: -1L
            candidates.add(
                CandidateStream(
                    url = directUrl,
                    ext = ext,
                    mimeType = cleanMime,
                    qualityLabel = if (bitrate > 0) "${bitrate / 1000}kbps" else "Audio",
                    height = if (isM4a) 1 else 0, // Prefer M4A over WebM for wider Android player compatibility
                    bitrate = bitrate,
                    contentLength = len
                )
            )
        }
        return candidates.maxWithOrNull(compareBy<CandidateStream> { it.height }.thenBy { it.bitrate })
    }

    companion object {
        const val PROVIDER_NAME = "Free Direct"
        const val FREE_WEB_DOWNLOADER_URL = "https://cobalt.tools/"
    }
}
