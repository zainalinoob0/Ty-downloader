package com.example.domain

import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadOptions
import com.example.data.model.LinkType
import java.net.URI
import java.util.Locale

data class ParsedLink(
    val normalizedUrl: String,
    val canonicalUrl: String,
    val linkType: LinkType,
    val videoId: String?,
    val playlistId: String?,
    val thumbnailUrl: String?,
    val suggestedName: String
)

object UrlParserAndCommandBuilder {

    const val PH7_REPO_URL = "https://github.com/pH-7/Download-Simply-Videos-From-YouTube"

    private val URL_EXTRACT_REGEX = Regex("""https?://[^\s"'<>]+""")
    private val YOUTUBE_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")

    private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "m4v", "avi", "flv", "3gp")
    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus")

    fun extractFirstUrl(rawText: String): String? {
        val match = URL_EXTRACT_REGEX.find(rawText.trim())
        return match?.value?.trimEnd('.', ',', ';', ')', ']')
    }

    fun extractAllUrls(rawText: String): List<String> {
        val fromRegex = URL_EXTRACT_REGEX.findAll(rawText)
            .map { it.value.trimEnd('.', ',', ';', ')', ']') }
            .toList()
        if (fromRegex.isNotEmpty()) return fromRegex.distinct()
        return rawText.lines()
            .map { it.trim() }
            .filter {
                it.startsWith("youtu.be/") ||
                    it.startsWith("youtube.com/") ||
                    it.startsWith("www.youtube.com/") ||
                    it.startsWith("tiktok.com/") ||
                    it.startsWith("instagram.com/")
            }
            .map { "https://$it" }
            .distinct()
    }

    fun parseLink(rawInput: String): ParsedLink? {
        val extracted = extractFirstUrl(rawInput) ?: rawInput.trim().let {
            if (it.startsWith("http://") || it.startsWith("https://")) it
            else if (
                it.startsWith("youtu.be/") ||
                it.startsWith("www.youtube.com/") ||
                it.startsWith("youtube.com/") ||
                it.startsWith("tiktok.com/") ||
                it.startsWith("www.tiktok.com/") ||
                it.startsWith("instagram.com/") ||
                it.startsWith("www.instagram.com/")
            ) {
                "https://$it"
            } else {
                return null
            }
        }

        val uri = runCatching { URI(extracted) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.US)?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val path = uri.path.orEmpty()
        val queryParams = parseQueryParams(uri.rawQuery)

        if (host == "youtu.be") {
            val id = path.trim('/').substringBefore('/')
            val validId = id.takeIf { YOUTUBE_ID_REGEX.matches(it) }
            val playlistId = queryParams["list"]
            if (validId != null) {
                return ParsedLink(
                    normalizedUrl = extracted,
                    canonicalUrl = "https://www.youtube.com/watch?v=$validId",
                    linkType = LinkType.YOUTUBE_VIDEO,
                    videoId = validId,
                    playlistId = playlistId,
                    thumbnailUrl = "https://i.ytimg.com/vi/$validId/hqdefault.jpg",
                    suggestedName = "youtube_$validId"
                )
            }
        }

        if (host == "youtube.com" || host == "music.youtube.com" || host == "youtube-nocookie.com") {
            val playlistId = queryParams["list"]
            if (path.startsWith("/shorts/")) {
                val id = path.removePrefix("/shorts/").substringBefore('/')
                val validId = id.takeIf { YOUTUBE_ID_REGEX.matches(it) }
                if (validId != null) {
                    return ParsedLink(
                        normalizedUrl = extracted,
                        canonicalUrl = "https://www.youtube.com/shorts/$validId",
                        linkType = LinkType.YOUTUBE_SHORT,
                        videoId = validId,
                        playlistId = playlistId,
                        thumbnailUrl = "https://i.ytimg.com/vi/$validId/hqdefault.jpg",
                        suggestedName = "short_$validId"
                    )
                }
            }

            if (path.startsWith("/embed/")) {
                val id = path.removePrefix("/embed/").substringBefore('/')
                val validId = id.takeIf { YOUTUBE_ID_REGEX.matches(it) }
                if (validId != null) {
                    return ParsedLink(
                        normalizedUrl = extracted,
                        canonicalUrl = "https://www.youtube.com/watch?v=$validId",
                        linkType = LinkType.YOUTUBE_VIDEO,
                        videoId = validId,
                        playlistId = playlistId,
                        thumbnailUrl = "https://i.ytimg.com/vi/$validId/hqdefault.jpg",
                        suggestedName = "youtube_$validId"
                    )
                }
            }

            if (path.startsWith("/playlist") && !playlistId.isNullOrBlank()) {
                return ParsedLink(
                    normalizedUrl = extracted,
                    canonicalUrl = "https://www.youtube.com/playlist?list=$playlistId",
                    linkType = LinkType.YOUTUBE_PLAYLIST,
                    videoId = null,
                    playlistId = playlistId,
                    thumbnailUrl = null,
                    suggestedName = "playlist_${playlistId.take(12)}"
                )
            }

            val videoId = queryParams["v"]?.takeIf { YOUTUBE_ID_REGEX.matches(it) }
            if (videoId != null) {
                return ParsedLink(
                    normalizedUrl = extracted,
                    canonicalUrl = "https://www.youtube.com/watch?v=$videoId",
                    linkType = LinkType.YOUTUBE_VIDEO,
                    videoId = videoId,
                    playlistId = playlistId,
                    thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                    suggestedName = "youtube_$videoId"
                )
            }

            // Detect YouTube Channel & Channel Shorts URLs (/@handle, /channel/UC..., /c/..., /user/...)
            val isChannelPath = path.startsWith("/@") ||
                path.startsWith("/channel/") ||
                path.startsWith("/c/") ||
                path.startsWith("/user/")
            if (isChannelPath) {
                val cleanPath = path.trimEnd('/')
                val handle = cleanPath.trim('/').split('/').take(2).joinToString("_")
                    .removePrefix("@")
                    .ifBlank { "channel" }
                val isShortsTab = cleanPath.endsWith("/shorts", ignoreCase = true)
                return ParsedLink(
                    normalizedUrl = extracted,
                    canonicalUrl = "https://www.youtube.com$cleanPath",
                    linkType = if (isShortsTab) LinkType.YOUTUBE_CHANNEL_SHORTS else LinkType.YOUTUBE_CHANNEL,
                    videoId = null,
                    playlistId = null,
                    thumbnailUrl = null,
                    suggestedName = sanitizeFileName(handle)
                )
            }
        }

        if (host.endsWith("tiktok.com")) {
            return ParsedLink(
                normalizedUrl = extracted,
                canonicalUrl = extracted,
                linkType = LinkType.TIKTOK,
                videoId = null,
                playlistId = null,
                thumbnailUrl = null,
                suggestedName = "tiktok_${path.trim('/').substringAfterLast('/').ifBlank { "clip" }.take(24)}"
            )
        }

        if (host.endsWith("instagram.com")) {
            return ParsedLink(
                normalizedUrl = extracted,
                canonicalUrl = extracted,
                linkType = LinkType.INSTAGRAM,
                videoId = null,
                playlistId = null,
                thumbnailUrl = null,
                suggestedName = "instagram_${path.trim('/').substringAfterLast('/').ifBlank { "reel" }.take(24)}"
            )
        }

        if (host.endsWith("facebook.com") || host == "fb.watch") {
            return ParsedLink(
                normalizedUrl = extracted,
                canonicalUrl = extracted,
                linkType = LinkType.FACEBOOK,
                videoId = null,
                playlistId = null,
                thumbnailUrl = null,
                suggestedName = "facebook_clip"
            )
        }

        if (host == "x.com" || host == "twitter.com") {
            return ParsedLink(
                normalizedUrl = extracted,
                canonicalUrl = extracted,
                linkType = LinkType.TWITTER,
                videoId = null,
                playlistId = null,
                thumbnailUrl = null,
                suggestedName = "x_clip"
            )
        }

        val lastSegment = path.substringAfterLast('/').ifBlank { "media_file" }
        val ext = lastSegment.substringAfterLast('.', "").lowercase(Locale.US)
        val linkType = when {
            ext in VIDEO_EXTENSIONS -> LinkType.DIRECT_VIDEO
            ext in AUDIO_EXTENSIONS -> LinkType.DIRECT_AUDIO
            else -> LinkType.UNKNOWN
        }

        return ParsedLink(
            normalizedUrl = extracted,
            canonicalUrl = extracted,
            linkType = linkType,
            videoId = null,
            playlistId = null,
            thumbnailUrl = null,
            suggestedName = sanitizeFileName(lastSegment.substringBeforeLast('.').ifBlank { lastSegment })
        )
    }

    fun buildKeyCutCliCommand(url: String, options: DownloadOptions): String {
        val parts = mutableListOf("python keycut.py", shellSingleQuote(url), "-o ./out")
        if (options.format == DownloadFormat.MP3) {
            parts.add("--audio")
        } else {
            parts.add("-q ${options.quality.keycutValue}")
        }
        options.maxItems?.takeIf { it > 0 }?.let { limit ->
            parts.add("--max-items $limit")
        }
        if (!options.selectedProvider.isNullOrBlank()) {
            parts.add("--provider ${shellSingleQuote(options.selectedProvider)}")
        }
        return parts.joinToString(" ")
    }

    fun buildBulkCliCommand(urls: List<String>, options: DownloadOptions): String {
        if (urls.isEmpty()) return ""
        val joined = urls.joinToString("\n")
        val flag = if (options.format == DownloadFormat.MP3) "-x --audio-format mp3" else "-f \"bestvideo+bestaudio/best\" --merge-output-format mp4"
        val limit = options.maxItems?.takeIf { it > 0 }?.let { " --playlist-end $it" }.orEmpty()
        return """
            cat << 'EOF' > batch_urls.txt
            $joined
            EOF
            yt-dlp $flag$limit -o "downloads/%(uploader)s/%(playlist_index)02d - %(title)s.%(ext)s" -a batch_urls.txt
        """.trimIndent()
    }

    fun normalizeChannelTab(url: String, targetTab: String): String {
        val base = url.trim().trimEnd('/')
            .removeSuffix("/videos")
            .removeSuffix("/shorts")
            .removeSuffix("/streams")
        return when (targetTab) {
            "shorts" -> "$base/shorts"
            "videos" -> "$base/videos"
            else -> base
        }
    }

    fun buildPh7Command(url: String, linkType: LinkType, options: DownloadOptions): String {
        val escapedUrl = shellSingleQuote(url)
        val parts = mutableListOf("yt-dlp")

        if (options.format == DownloadFormat.MP3) {
            parts.add("-x --audio-format mp3 --audio-quality 0")
        } else {
            val heightCap = options.quality.maxHeight
            val formatSelector = if (heightCap != null) {
                "bestvideo[height<=$heightCap]+bestaudio/best[height<=$heightCap]/best"
            } else {
                "bestvideo+bestaudio/best"
            }
            parts.add("-f \"$formatSelector\" --merge-output-format mp4")
        }

        if (options.includeSubtitles) {
            parts.add("--write-subs --write-auto-subs --sub-lang \"en.*\" --convert-subs srt")
        }

        if (options.embedThumbnail) {
            parts.add("--embed-thumbnail --add-metadata")
        }

        if (linkType == LinkType.YOUTUBE_PLAYLIST) {
            if (options.numberPlaylist) {
                parts.add("-o \"%(playlist_title)s/%(playlist_index)02d - %(title)s.%(ext)s\"")
            } else {
                parts.add("-o \"%(playlist_title)s/%(title)s.%(ext)s\"")
            }
        } else {
            parts.add("--no-playlist -o \"%(title)s.%(ext)s\"")
        }

        parts.add(escapedUrl)
        return parts.joinToString(" ")
    }

    fun buildKeyCutSetupSnippet(): String = """
        pip install fastapi uvicorn yt-dlp imageio-ffmpeg httpx pydantic python-multipart
        python keycut.py api            # http://127.0.0.1:8000/docs
        python keycut.py --list-providers
    """.trimIndent()

    fun buildBulkServerSnippet(): String = """
        # Add to keycut.py for full channel, shorts, audio & bulk storage on localhost:
        # Output layout: ./downloads/<uploader>/<playlist_index> - <title>.<ext>
        def _bulk_ytdlp_opts(out_dir: Path, quality: str, audio_only: bool, max_items: int | None):
            fmt = "bestaudio/best" if audio_only else (
                "bestvideo+bestaudio/best" if quality == "best"
                else f"bestvideo[height<={quality}]+bestaudio/best[height<={quality}]"
            )
            opts = {
                "outtmpl": str(out_dir / "%(uploader|channel)s" / "%(playlist_index|00)s - %(title).100s [%(id)s].%(ext)s"),
                "format": fmt,
                "merge_output_format": "mp4",
                "ignoreerrors": True,
                "download_archive": str(out_dir / "downloaded_archive.txt"),
            }
            if max_items and max_items > 0:
                opts["playlistend"] = max_items
            if audio_only:
                opts["postprocessors"] = [{"key": "FFmpegExtractAudio", "preferredcodec": "mp3"}]
            return opts
    """.trimIndent()

    fun buildCurlRecipe(serverUrl: String, apiToken: String): String {
        val base = serverUrl.trim().trimEnd('/').ifBlank { "http://127.0.0.1:8765" }
        val authHeader = if (apiToken.isNotBlank()) " \\\n  -H \"Authorization: Bearer $apiToken\"" else ""
        return """
            # Download a YouTube video or Short into ClipFetch:
            curl -X POST "$base/api/v1/youtube"$authHeader \
              -H "Content-Type: application/json" \
              -d '{"url":"https://youtu.be/VIDEO_ID","format":"mp4","quality":"best"}'

            # Check saved files inside ClipFetch:
            curl "$base/api/v1/files"$authHeader
        """.trimIndent()
    }

    fun buildAndroidIntentRecipe(apiKey: String): String {
        val keyPart = if (apiKey.isNotBlank()) "&key=$apiKey" else ""
        return """
            # Use from Termux, Tasker, MacroDroid, or any Android app:
            am start -a android.intent.action.VIEW \
              -d "clipfetch://download?url=https%3A%2F%2Fyoutu.be%2FVIDEO_ID&format=mp4&quality=best$keyPart"
        """.trimIndent()
    }

    fun buildPythonApiRecipe(serverUrl: String, apiToken: String): String {
        val base = serverUrl.trim().trimEnd('/').ifBlank { "http://127.0.0.1:8765" }
        val hdr = if (apiToken.isNotBlank()) """headers={"Authorization": "Bearer $apiToken"}""" else "headers={}"
        return """
            import httpx
            r = httpx.post(
                "$base/api/v1/youtube",
                json={"url": "https://youtu.be/VIDEO_ID", "format": "mp4", "quality": "720"},
                $hdr,
            )
            print(r.json())  # returns job_id, status_url & save_folder
        """.trimIndent()
    }

    fun buildJsFetchRecipe(serverUrl: String, apiToken: String): String {
        val base = serverUrl.trim().trimEnd('/').ifBlank { "http://127.0.0.1:8765" }
        val authLine = if (apiToken.isNotBlank()) "\n    \"Authorization\": \"Bearer $apiToken\"," else ""
        return """
            fetch("$base/api/v1/youtube", {
              method: "POST",
              headers: { "Content-Type": "application/json",$authLine },
              body: JSON.stringify({ url: "https://youtu.be/VIDEO_ID", format: "mp4", quality: "best" })
            }).then(r => r.json()).then(console.log);
        """.trimIndent()
    }

    fun buildRemoteControlRecipe(serverUrl: String, apiToken: String): String {
        val base = serverUrl.trim().trimEnd('/').ifBlank { "http://127.0.0.1:8765" }
        val authHeader = if (apiToken.isNotBlank()) " \\\n  -H \"Authorization: Bearer $apiToken\"" else ""
        return """
            # Full status & all settings:
            curl "$base/api/v1/settings"$authHeader

            # Update any setting (theme, format, quality, dedup, free_direct):
            curl -X POST "$base/api/v1/settings"$authHeader \
              -H "Content-Type: application/json" \
              -d '{"default_quality":"1080","skip_duplicate_downloads":true,"theme_mode":"dark"}'

            # Control in-app UI & offline player (navigate | play | close_player | load_url | notify):
            curl -X POST "$base/api/v1/ui"$authHeader \
              -H "Content-Type: application/json" \
              -d '{"action":"play","latest":true}'

            # Manage providers (GET/POST /providers, /{id}/toggle, /{id}/key, /{id}/check, /check_all):
            curl -X POST "$base/api/v1/providers/check_all"$authHeader

            # Delete a saved file or control queue (cancel_all | retry_failed | clear_history):
            curl -X POST "$base/api/v1/control"$authHeader \
              -H "Content-Type: application/json" \
              -d '{"action":"retry_failed"}'
        """.trimIndent()
    }

    fun buildProviderTemplateJson(): String = """
        {
          "providers": [
            {
              "name": "myapi",
              "enabled": true,
              "priority": 10,
              "match": ["youtube\\.com", "youtu\\.be", "tiktok\\.com", "instagram\\.com"],
              "key_env": "MYAPI_KEY",
              "key": "",
              "auth": {"type": "query", "name": "apikey"},
              "request": {
                "method": "GET",
                "url": "https://api.example.com/download",
                "params": {"url": "{url}"},
                "headers": {"User-Agent": "KeyCut/1.0"},
                "body": {}
              },
              "extract": {
                "file_url": "data.video_url",
                "audio_url": "data.audio_url",
                "title": "data.title",
                "thumbnail": "data.thumb",
                "ext": "data.ext"
              }
            }
          ]
        }
    """.trimIndent()

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|]+"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.')
        return cleaned.take(80).ifBlank { "keycut_media" }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "Unknown size"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun computeRemainingBytes(downloadedBytes: Long, totalBytes: Long): Long {
        if (totalBytes <= 0L) return -1L
        return (totalBytes - downloadedBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    fun computeEtaSeconds(downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long): Long {
        if (totalBytes <= 0L || speedBytesPerSec <= 0L) return -1L
        val remaining = computeRemainingBytes(downloadedBytes, totalBytes)
        if (remaining <= 0L) return 0L
        return (remaining + speedBytesPerSec - 1L) / speedBytesPerSec
    }

    fun formatEta(etaSeconds: Long): String {
        if (etaSeconds < 0L) return ""
        if (etaSeconds == 0L) return "<1s"
        val hours = etaSeconds / 3600L
        val minutes = (etaSeconds % 3600L) / 60L
        val seconds = etaSeconds % 60L
        return when {
            hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
            minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> "${seconds}s"
        }
    }

    /**
     * Parses playback resume timestamps in shared video URLs (e.g., ?t=142, &t=1m30s, &time_continue=45, #t=2m).
     * Returns seconds > 0 when the URL points into the middle of a video being watched, or 0 otherwise.
     */
    fun extractPlaybackTimestampSeconds(url: String): Int {
        val raw = url.trim()
        if (raw.isBlank()) return 0
        val query = raw.substringAfter('?', "").substringBefore('#')
        val fragment = raw.substringAfter('#', "")
        val params = parseQueryParams(query) + parseQueryParams(fragment)
        val rawValue = params["t"] ?: params["time_continue"] ?: params["start"] ?: return 0
        val cleaned = rawValue.trim().lowercase(Locale.US)
        cleaned.toIntOrNull()?.let { return it.coerceAtLeast(0) }
        val h = Regex("(\\d+)h").find(cleaned)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val m = Regex("(\\d+)m").find(cleaned)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val s = Regex("(\\d+)s").find(cleaned)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return (h * 3600 + m * 60 + s).coerceAtLeast(0)
    }

    private fun shellSingleQuote(value: String): String {
        return "'" + value.replace("'", "'\\''") + "'"
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split("&")
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else pair.substring(0, idx) to pair.substring(idx + 1)
            }
            .toMap()
    }
}
