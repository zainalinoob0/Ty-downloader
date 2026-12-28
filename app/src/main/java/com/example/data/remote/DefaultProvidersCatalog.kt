package com.example.data.remote

import com.example.data.local.CustomProviderEntity

/**
 * Default video downloader API services pre-seeded on first launch with their
 * documented free-tier allowances, auth schemes, and health-check endpoints.
 * Users simply paste their own free API key on any service to enable it in auto-rotation.
 */
object DefaultProvidersCatalog {

    private const val SOCIAL_MATCH_PATTERNS =
        """["youtube\\.com","youtu\\.be","tiktok\\.com","instagram\\.com","facebook\\.com","fb\\.watch","x\\.com","twitter\\.com"]"""

    private const val YOUTUBE_MATCH_PATTERNS =
        """["youtube\\.com","youtu\\.be"]"""

    fun defaultProviders(): List<CustomProviderEntity> = listOf(
        CustomProviderEntity(
            name = "SaverAPI",
            enabled = true,
            priority = 10,
            matchPatternsJson = SOCIAL_MATCH_PATTERNS,
            apiKey = "",
            keyEnv = "SAVERAPI_KEY",
            authType = "header",
            authName = "x-api-key",
            method = "GET",
            requestUrl = "https://saverapi.net/api/v1/download",
            paramsJson = """{"url":"{url}"}""",
            headersJson = "{}",
            bodyJson = "{}",
            extractFileUrl = "download_url",
            extractAudioUrl = "audio_url",
            extractTitle = "title",
            extractThumbnail = "thumbnail",
            extractExt = "ext",
            freeTierLabel = "Free key, no card",
            monthlyQuotaCredits = 0,
            healthCheckUrl = "",
            docsUrl = "https://saverapi.net",
            isBuiltInDefault = true
        ),
        CustomProviderEntity(
            name = "FastSaver",
            enabled = true,
            priority = 15,
            matchPatternsJson = SOCIAL_MATCH_PATTERNS,
            apiKey = "",
            keyEnv = "FASTSAVER_API_KEY",
            authType = "header",
            authName = "X-Api-Key",
            method = "POST",
            requestUrl = "https://api.fastsaver.io/v1/youtube/download",
            paramsJson = "{}",
            headersJson = "{}",
            bodyJson = """{"url":"{url}","format":"{fastsaver_format}"}""",
            extractFileUrl = "download_url",
            extractAudioUrl = "audio_url",
            extractTitle = "filename",
            extractThumbnail = "thumbnails.max",
            extractExt = "ext",
            freeTierLabel = "1,000 credits, no card; paid from $9/mo for 100k credits",
            monthlyQuotaCredits = 1000,
            healthCheckUrl = "https://api.fastsaver.io/v1/balance",
            docsUrl = "https://fastsaverapi.com",
            isBuiltInDefault = true
        ),
        CustomProviderEntity(
            name = "SaveAPI",
            enabled = true,
            priority = 20,
            matchPatternsJson = SOCIAL_MATCH_PATTERNS,
            apiKey = "",
            keyEnv = "SAVEAPI_KEY",
            authType = "header",
            authName = "x-api-key",
            method = "GET",
            requestUrl = "https://api.saveapi.com/v1/download",
            paramsJson = """{"url":"{url}"}""",
            headersJson = "{}",
            bodyJson = "{}",
            extractFileUrl = "data.video_url",
            extractAudioUrl = "data.audio_url",
            extractTitle = "data.title",
            extractThumbnail = "data.thumbnail",
            extractExt = "data.ext",
            freeTierLabel = "1,000 credits, no card",
            monthlyQuotaCredits = 1000,
            healthCheckUrl = "",
            docsUrl = "https://saveapi.com",
            isBuiltInDefault = true
        ),
        CustomProviderEntity(
            name = "TrueScrape",
            enabled = true,
            priority = 25,
            matchPatternsJson = SOCIAL_MATCH_PATTERNS,
            apiKey = "",
            keyEnv = "TRUESCRAPE_API_KEY",
            authType = "header",
            authName = "x-api-key",
            method = "POST",
            requestUrl = "https://api.truescrape.com/v1/jobs/batch",
            paramsJson = "{}",
            headersJson = "{}",
            bodyJson = """{"url":"{url}"}""",
            extractFileUrl = "data.video_url",
            extractAudioUrl = "data.audio_url",
            extractTitle = "data.title",
            extractThumbnail = "data.thumbnail",
            extractExt = "data.ext",
            freeTierLabel = "1,000 credits, no card; packs from $25/20k",
            monthlyQuotaCredits = 1000,
            healthCheckUrl = "",
            docsUrl = "https://truescrape.com",
            isBuiltInDefault = true
        ),
        CustomProviderEntity(
            name = "HuntAPI",
            enabled = true,
            priority = 30,
            matchPatternsJson = YOUTUBE_MATCH_PATTERNS,
            apiKey = "",
            keyEnv = "HUNTAPI_KEY",
            authType = "header",
            authName = "x-api-key",
            method = "GET",
            requestUrl = "https://api.huntapi.com/v1/video/download",
            paramsJson = """{"query":"{url}","video_quality":"{quality_label}","download_type":"audio_video"}""",
            headersJson = "{}",
            bodyJson = "{}",
            extractFileUrl = "data.download_url",
            extractAudioUrl = "data.audio_url",
            extractTitle = "data.title",
            extractThumbnail = "data.thumbnail",
            extractExt = "data.ext",
            freeTierLabel = "Credits-based; metadata free, 1 credit/download",
            monthlyQuotaCredits = 0,
            healthCheckUrl = "",
            docsUrl = "https://huntapi.com",
            isBuiltInDefault = true
        ),
        CustomProviderEntity(
            name = "Apify",
            enabled = true,
            priority = 35,
            matchPatternsJson = YOUTUBE_MATCH_PATTERNS,
            apiKey = "",
            keyEnv = "APIFY_TOKEN",
            authType = "query",
            authName = "token",
            method = "POST",
            requestUrl = "https://api.apify.com/v2/actors/streamers~youtube-video-downloader/run-sync-get-dataset-items",
            paramsJson = "{}",
            headersJson = "{}",
            bodyJson = """{"videos":[{"url":"{url}"}],"preferredQuality":"{quality_label}","preferredFormat":"{format}","storeInKVStore":true}""",
            extractFileUrl = "0.downloadUrl",
            extractAudioUrl = "0.audioUrl",
            extractTitle = "0.title",
            extractThumbnail = "0.thumbnailUrl",
            extractExt = "0.ext",
            freeTierLabel = "Pay-per-event from $0.10/1,000 links",
            monthlyQuotaCredits = 0,
            healthCheckUrl = "https://api.apify.com/v2/users/me",
            docsUrl = "https://apify.com",
            isBuiltInDefault = true
        )
    )

    /**
     * Non-destructively upgrades outdated built-in provider definitions in place
     * while preserving the user's saved API key, enabled toggle, priority, and usage stats.
     */
    fun repairedDefinitionFor(existing: CustomProviderEntity): CustomProviderEntity? {
        if (!existing.isBuiltInDefault) return null
        val fresh = defaultProviders().firstOrNull { it.name == existing.name } ?: return null
        val needsRepair = when (existing.name) {
            "Apify" -> existing.requestUrl.endsWith("/runs") ||
                existing.bodyJson.contains("\"startUrls\"")
            "FastSaver" -> existing.requestUrl == "https://api.fastsaver.io/v1/fetch" &&
                existing.method.equals("GET", ignoreCase = true)
            "SaverAPI" -> existing.requestUrl.contains("saverapi.com")
            "HuntAPI" -> existing.paramsJson.contains("\"video_quality\":\"best\"")
            else -> false
        }
        if (!needsRepair) return null
        return existing.copy(
            method = fresh.method,
            requestUrl = fresh.requestUrl,
            paramsJson = fresh.paramsJson,
            headersJson = fresh.headersJson,
            bodyJson = fresh.bodyJson,
            extractFileUrl = fresh.extractFileUrl,
            extractAudioUrl = fresh.extractAudioUrl,
            extractTitle = fresh.extractTitle,
            extractThumbnail = fresh.extractThumbnail,
            extractExt = fresh.extractExt,
            healthCheckUrl = fresh.healthCheckUrl,
            docsUrl = fresh.docsUrl,
            consecutiveFailures = 0,
            cooldownUntil = 0L,
            lastError = null
        )
    }
}
