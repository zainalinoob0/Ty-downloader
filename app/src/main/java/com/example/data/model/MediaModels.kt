package com.example.data.model

enum class LinkType(val label: String) {
    YOUTUBE_VIDEO("YouTube Video"),
    YOUTUBE_SHORT("YouTube Short"),
    YOUTUBE_PLAYLIST("YouTube Playlist"),
    YOUTUBE_CHANNEL("YouTube Channel"),
    YOUTUBE_CHANNEL_SHORTS("Channel Shorts"),
    TIKTOK("TikTok"),
    INSTAGRAM("Instagram"),
    FACEBOOK("Facebook"),
    TWITTER("X / Twitter"),
    DIRECT_VIDEO("Direct Video"),
    DIRECT_AUDIO("Direct Audio"),
    UNKNOWN("Web Link");

    val isYouTube: Boolean
        get() = this == YOUTUBE_VIDEO ||
            this == YOUTUBE_SHORT ||
            this == YOUTUBE_PLAYLIST ||
            this == YOUTUBE_CHANNEL ||
            this == YOUTUBE_CHANNEL_SHORTS

    val isBulkTarget: Boolean
        get() = this == YOUTUBE_PLAYLIST ||
            this == YOUTUBE_CHANNEL ||
            this == YOUTUBE_CHANNEL_SHORTS

    val isSocialVideo: Boolean
        get() = isYouTube || this == TIKTOK || this == INSTAGRAM || this == FACEBOOK || this == TWITTER

    val isDirectMedia: Boolean
        get() = this == DIRECT_VIDEO || this == DIRECT_AUDIO
}

enum class DownloadFormat(val label: String, val extension: String) {
    MP4("MP4 Video", "mp4"),
    MP3("MP3 Audio", "mp3")
}

enum class VideoQuality(val label: String, val maxHeight: Int?, val keycutValue: String) {
    BEST("Best", null, "best"),
    Q1080("1080p", 1080, "1080"),
    Q720("720p", 720, "720"),
    Q480("480p", 480, "480")
}

enum class DownloadStatus(val label: String) {
    QUEUED_CLI("CLI Queue"),
    SUBMITTING("Sending"),
    PROCESSING("Processing"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    COMPLETED("Saved"),
    FAILED("Failed"),
    CANCELLED("Cancelled");

    val isActive: Boolean
        get() = this == SUBMITTING || this == PROCESSING || this == DOWNLOADING

    val isPaused: Boolean
        get() = this == PAUSED
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ProviderAuthType(val apiValue: String, val label: String) {
    NONE("none", "None"),
    QUERY("query", "Query Param"),
    HEADER("header", "Header"),
    BODY("body", "JSON Body");

    companion object {
        fun fromApi(raw: String?): ProviderAuthType =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: NONE
    }
}

data class RemoteProviderInfo(
    val name: String,
    val priority: Int = 50,
    val match: List<String> = emptyList(),
    val enabled: Boolean = true
)

data class DownloadOptions(
    val format: DownloadFormat = DownloadFormat.MP4,
    val quality: VideoQuality = VideoQuality.BEST,
    val includeSubtitles: Boolean = false,
    val embedThumbnail: Boolean = true,
    val numberPlaylist: Boolean = true,
    val selectedProvider: String? = null,
    val maxItems: Int? = null
)

data class InspectedMedia(
    val originalUrl: String,
    val canonicalUrl: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String?,
    val linkType: LinkType,
    val videoId: String?,
    val playlistId: String?,
    val contentLengthBytes: Long = -1L,
    val mimeType: String? = null,
    val fileNameSuggestion: String? = null,
    val metadataLoadedFromNetwork: Boolean = false,
    val durationSeconds: Int = 0,
    val qualitySizes: Map<VideoQuality, Long> = emptyMap(),
    val audioSizeBytes: Long = -1L,
    val qualitySizesEstimated: Boolean = false
) {
    fun sizeBytesFor(format: DownloadFormat, quality: VideoQuality): Long {
        return when (format) {
            DownloadFormat.MP3 -> audioSizeBytes
            DownloadFormat.MP4 -> qualitySizes[quality]
                ?: qualitySizes[VideoQuality.BEST]
                ?: contentLengthBytes
        }
    }
}

data class PlayableMediaItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val uri: String,
    val mimeType: String? = null,
    val isShort: Boolean = false,
    val isAudio: Boolean = false,
    val sizeBytes: Long = -1L,
    val thumbnailUrl: String? = null
)

data class AppPreferences(
    val companionServerUrl: String = "",
    val apiToken: String = "",
    val defaultFormat: DownloadFormat = DownloadFormat.MP4,
    val defaultQuality: VideoQuality = VideoQuality.BEST,
    val defaultSubtitles: Boolean = false,
    val defaultEmbedThumbnail: Boolean = true,
    val defaultNumberPlaylist: Boolean = true,
    val autoInspectOnShare: Boolean = true,
    val autoRotateOnFail: Boolean = true,
    val rotationCooldownSeconds: Int = 60,
    val externalApiEnabled: Boolean = true,
    val externalApiAutoStart: Boolean = true,
    val externalApiKey: String = "",
    val autoDownloadAfterSelect: Boolean = false,
    val localApiServerEnabled: Boolean = true,
    val localApiServerPort: Int = DEFAULT_LOCAL_API_PORT,
    val localApiServerAllowLan: Boolean = false,
    val freeDirectEnabled: Boolean = true,
    val skipDuplicateDownloads: Boolean = true,
    val skipWatchedVideos: Boolean = true,
    val wifiOnlyDownloads: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
) {
    companion object {
        const val DEFAULT_LOCAL_API_PORT = 8765
    }
}

data class LocalApiServerStatus(
    val running: Boolean = false,
    val host: String = "127.0.0.1",
    val port: Int = AppPreferences.DEFAULT_LOCAL_API_PORT,
    val allowLan: Boolean = false,
    val requestsServed: Int = 0,
    val lastRequestSummary: String? = null,
    val lastError: String? = null
) {
    val baseUrl: String
        get() = "http://${if (allowLan) "127.0.0.1" else host}:$port"
}

enum class ServerHealthState {
    UNCONFIGURED,
    CHECKING,
    CONNECTED,
    ERROR
}

data class ServerHealth(
    val state: ServerHealthState = ServerHealthState.UNCONFIGURED,
    val message: String = "No KeyCut server configured",
    val latencyMs: Long? = null,
    val version: String? = null,
    val hasFfmpeg: Boolean? = null,
    val providerCount: Int? = null,
    val remoteProviders: List<RemoteProviderInfo> = emptyList()
)
