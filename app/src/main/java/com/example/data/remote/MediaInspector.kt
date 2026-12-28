package com.example.data.remote

import com.example.data.model.InspectedMedia
import com.example.data.model.LinkType
import com.example.domain.UrlParserAndCommandBuilder
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@JsonClass(generateAdapter = true)
data class YouTubeOEmbedResponse(
    @Json(name = "title") val title: String? = null,
    @Json(name = "author_name") val authorName: String? = null,
    @Json(name = "thumbnail_url") val thumbnailUrl: String? = null
)

class MediaInspector(
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi,
    private val freeYouTubeExtractor: FreeYouTubeExtractor? = null
) {
    private val oEmbedAdapter = moshi.adapter(YouTubeOEmbedResponse::class.java)

    suspend fun inspect(rawInput: String): Result<InspectedMedia> = withContext(Dispatchers.IO) {
        val parsed = UrlParserAndCommandBuilder.parseLink(rawInput)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Please enter a valid http:// or https:// video or YouTube link.")
            )

        if (parsed.linkType.isYouTube) {
            inspectYouTube(parsed)
        } else {
            inspectDirectUrl(parsed)
        }
    }

    private suspend fun inspectYouTube(parsed: com.example.domain.ParsedLink): Result<InspectedMedia> {
        val encoded = URLEncoder.encode(parsed.canonicalUrl, StandardCharsets.UTF_8.name())
        val oEmbedUrl = "https://www.youtube.com/oembed?url=$encoded&format=json"

        val request = Request.Builder()
            .url(oEmbedUrl)
            .header("Accept", "application/json")
            .get()
            .build()

        val oEmbed = runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) null else oEmbedAdapter.fromJson(body)
            }
        }.getOrNull()

        val fallbackTitle = when (parsed.linkType) {
            LinkType.YOUTUBE_PLAYLIST -> "YouTube Playlist (${parsed.playlistId.orEmpty().take(12)})"
            LinkType.YOUTUBE_CHANNEL_SHORTS -> "Channel Shorts: ${parsed.suggestedName}"
            LinkType.YOUTUBE_CHANNEL -> "Channel: ${parsed.suggestedName}"
            LinkType.YOUTUBE_SHORT -> "YouTube Short (${parsed.videoId.orEmpty()})"
            else -> "YouTube Video (${parsed.videoId.orEmpty()})"
        }

        val resolvedTitle = oEmbed?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val resolvedAuthor = oEmbed?.authorName?.takeIf { it.isNotBlank() } ?: "YouTube"
        val resolvedThumb = oEmbed?.thumbnailUrl?.takeIf { it.isNotBlank() } ?: parsed.thumbnailUrl

        val extractor = freeYouTubeExtractor
        val sizeInfo = if (
            extractor != null &&
            (parsed.linkType == LinkType.YOUTUBE_VIDEO || parsed.linkType == LinkType.YOUTUBE_SHORT)
        ) {
            runCatching { extractor.fetchFormatSizes(parsed.canonicalUrl).getOrNull() }.getOrNull()
        } else {
            null
        }

        return Result.success(
            InspectedMedia(
                originalUrl = parsed.normalizedUrl,
                canonicalUrl = parsed.canonicalUrl,
                title = resolvedTitle,
                author = resolvedAuthor,
                thumbnailUrl = resolvedThumb,
                linkType = parsed.linkType,
                videoId = parsed.videoId,
                playlistId = parsed.playlistId,
                contentLengthBytes = sizeInfo?.videoSizes?.get(com.example.data.model.VideoQuality.BEST) ?: -1L,
                fileNameSuggestion = UrlParserAndCommandBuilder.sanitizeFileName(resolvedTitle),
                metadataLoadedFromNetwork = oEmbed != null || sizeInfo != null,
                durationSeconds = sizeInfo?.durationSeconds ?: 0,
                qualitySizes = sizeInfo?.videoSizes.orEmpty(),
                audioSizeBytes = sizeInfo?.audioSizeBytes ?: -1L,
                qualitySizesEstimated = sizeInfo?.estimated ?: false
            )
        )
    }

    private fun inspectDirectUrl(parsed: com.example.domain.ParsedLink): Result<InspectedMedia> {
        val headRequest = Request.Builder()
            .url(parsed.normalizedUrl)
            .head()
            .build()

        val probeResult = runCatching {
            okHttpClient.newCall(headRequest).execute().use { response ->
                if (response.code == 405 || response.code == 403) {
                    return@use null
                }
                Triple(
                    response.header("Content-Type"),
                    response.header("Content-Length")?.toLongOrNull() ?: -1L,
                    extractFileNameFromDisposition(response.header("Content-Disposition"))
                )
            }
        }.getOrNull()

        val contentType = probeResult?.first?.substringBefore(';')?.trim()?.lowercase()
        val contentLength = probeResult?.second ?: -1L
        val dispositionName = probeResult?.third

        val resolvedType = when {
            parsed.linkType.isDirectMedia -> parsed.linkType
            contentType?.startsWith("video/") == true -> LinkType.DIRECT_VIDEO
            contentType?.startsWith("audio/") == true -> LinkType.DIRECT_AUDIO
            else -> parsed.linkType
        }

        val displayTitle = dispositionName?.takeIf { it.isNotBlank() }
            ?: parsed.suggestedName

        return Result.success(
            InspectedMedia(
                originalUrl = parsed.normalizedUrl,
                canonicalUrl = parsed.canonicalUrl,
                title = displayTitle,
                author = runCatching { java.net.URI(parsed.normalizedUrl).host }.getOrNull() ?: "Direct Host",
                thumbnailUrl = null,
                linkType = resolvedType,
                videoId = null,
                playlistId = null,
                contentLengthBytes = contentLength,
                mimeType = contentType,
                fileNameSuggestion = UrlParserAndCommandBuilder.sanitizeFileName(displayTitle),
                metadataLoadedFromNetwork = probeResult != null,
                qualitySizes = if (contentLength > 0L && resolvedType != LinkType.DIRECT_AUDIO) {
                    mapOf(com.example.data.model.VideoQuality.BEST to contentLength)
                } else {
                    emptyMap()
                },
                audioSizeBytes = if (contentLength > 0L && resolvedType == LinkType.DIRECT_AUDIO) contentLength else -1L
            )
        )
    }

    private fun extractFileNameFromDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val utf8Match = Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE).find(header)
        if (utf8Match != null) {
            return runCatching { URLDecoder.decode(utf8Match.groupValues[1], "UTF-8") }.getOrNull()
        }
        val plainMatch = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE).find(header)
        return plainMatch?.groupValues?.get(1)?.trim()
    }
}
