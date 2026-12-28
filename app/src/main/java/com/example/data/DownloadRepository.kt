package com.example.data

import com.example.data.download.DownloadEngine
import com.example.data.download.DownloadPausedException
import com.example.data.local.CustomProviderDao
import com.example.data.local.CustomProviderEntity
import com.example.data.local.DownloadItemDao
import com.example.data.local.DownloadItemEntity
import com.example.data.local.DownloadedFolderScanner
import com.example.data.local.LocalDownloadedFile
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppPreferences
import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadOptions
import com.example.data.model.DownloadStatus
import com.example.data.model.InspectedMedia
import com.example.data.model.LinkType
import com.example.data.model.ServerHealth
import com.example.data.model.VideoQuality
import com.example.data.remote.CompanionServerClient
import com.example.data.remote.CustomProviderEngine
import com.example.data.remote.DefaultProvidersCatalog
import com.example.data.remote.FreeYouTubeExtractor
import com.example.data.remote.MediaInspector
import com.example.data.remote.ProviderCheckResult
import com.example.domain.UrlParserAndCommandBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class DownloadRepository(
    private val dao: DownloadItemDao,
    private val providerDao: CustomProviderDao,
    private val preferencesRepository: PreferencesRepository,
    private val mediaInspector: MediaInspector,
    private val companionClient: CompanionServerClient,
    private val customProviderEngine: CustomProviderEngine,
    private val freeYouTubeExtractor: FreeYouTubeExtractor,
    private val downloadEngine: DownloadEngine,
    private val folderScanner: DownloadedFolderScanner
) {
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.e("DownloadRepository", "Background transfer error", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val runningJobs = ConcurrentHashMap<Long, Job>()

    val itemsFlow: Flow<List<DownloadItemEntity>> = dao.observeAll()
    val customProvidersFlow: Flow<List<CustomProviderEntity>> = providerDao.observeAll()
    val preferencesFlow: Flow<AppPreferences> = preferencesRepository.preferencesFlow
    val watchedVideoKeysFlow: Flow<Set<String>> = preferencesRepository.watchedVideoKeysFlow

    private val _currentlyWatchingKeys = MutableStateFlow<Set<String>>(emptySet())
    val currentlyWatchingKeysFlow: StateFlow<Set<String>> = _currentlyWatchingKeys.asStateFlow()

    val folderDisplayPath: String
        get() = folderScanner.folderDisplayPath

    fun isOnWifiOrUnmetered(): Boolean = downloadEngine.isOnWifiOrUnmetered()

    suspend fun scanDownloadedFolder(): List<LocalDownloadedFile> = folderScanner.scanFolder()

    fun openDownloadedFileStream(file: LocalDownloadedFile) = folderScanner.openFileStream(file)

    suspend fun getItemById(id: Long): DownloadItemEntity? = dao.getById(id)

    suspend fun getLocalProvidersSnapshot(): List<CustomProviderEntity> = providerDao.getAll()

    suspend fun deleteDownloadedFile(file: LocalDownloadedFile): Boolean = folderScanner.deleteFile(file)

    suspend fun deleteDownloadedFiles(files: List<LocalDownloadedFile>): Int {
        var deleted = 0
        files.forEach { file ->
            if (folderScanner.deleteFile(file)) deleted++
        }
        return deleted
    }

    fun setCurrentlyWatchingKeys(keys: Set<String>) {
        _currentlyWatchingKeys.value = keys.mapNotNull { canonicalWatchKey(it) }.toSet()
    }

    suspend fun markWatched(rawUrlOrKey: String) {
        val key = canonicalWatchKey(rawUrlOrKey) ?: return
        preferencesRepository.addWatchedVideoKey(key)
        val vid = freeYouTubeExtractor.extractVideoId(rawUrlOrKey)
        if (!vid.isNullOrBlank()) {
            preferencesRepository.addWatchedVideoKey("yt:$vid".lowercase())
        }
    }

    suspend fun unmarkWatched(rawUrlOrKey: String) {
        val key = canonicalWatchKey(rawUrlOrKey) ?: return
        preferencesRepository.removeWatchedVideoKey(key)
        val vid = freeYouTubeExtractor.extractVideoId(rawUrlOrKey)
        if (!vid.isNullOrBlank()) {
            preferencesRepository.removeWatchedVideoKey("yt:$vid".lowercase())
        }
    }

    suspend fun clearWatchedVideos() {
        preferencesRepository.clearWatchedVideoKeys()
    }

    suspend fun isVideoWatched(url: String): Boolean {
        val keys = watchedVideoKeysFlow.first()
        return matchesWatchSet(url, keys)
    }

    fun isVideoCurrentlyWatching(url: String): Boolean {
        return matchesWatchSet(url, _currentlyWatchingKeys.value)
    }

    /**
     * Returns a human-readable skip reason when [url] is currently being watched,
     * has already been watched, or carries a mid-video playback timestamp (?t=/&time_continue=).
     * Returns null when the video is safe to download.
     */
    suspend fun watchedSkipReason(url: String, originalUrl: String = url): String? {
        if (isVideoCurrentlyWatching(url) || isVideoCurrentlyWatching(originalUrl)) {
            return "Skipped — video is currently being watched"
        }
        val watched = watchedVideoKeysFlow.first()
        if (matchesWatchSet(url, watched) || matchesWatchSet(originalUrl, watched)) {
            return "Skipped — video is already marked watched"
        }
        val ts = maxOf(
            UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds(url),
            UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds(originalUrl)
        )
        if (ts > 0) {
            return "Skipped — link is from a video being watched (${UrlParserAndCommandBuilder.formatEta(ts.toLong())})"
        }
        return null
    }

    private fun canonicalWatchKey(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val vid = freeYouTubeExtractor.extractVideoId(trimmed)
        if (!vid.isNullOrBlank()) return "yt:${vid.lowercase()}"
        return normalizeUrlForDedup(trimmed)
    }

    private fun matchesWatchSet(url: String, keys: Set<String>): Boolean {
        if (keys.isEmpty()) return false
        val vid = freeYouTubeExtractor.extractVideoId(url)?.lowercase()
        if (vid != null && ("yt:$vid" in keys || vid in keys)) return true
        val norm = normalizeUrlForDedup(url)
        return norm in keys
    }

    suspend fun inspectLink(url: String): Result<InspectedMedia> = mediaInspector.inspect(url)

    suspend fun checkServerHealth(serverUrl: String, apiToken: String): ServerHealth =
        companionClient.checkHealth(serverUrl, apiToken)

    suspend fun reloadRemoteProviders(serverUrl: String, apiToken: String) =
        companionClient.reloadProviders(serverUrl, apiToken)

    suspend fun saveServerConfig(serverUrl: String, apiToken: String) =
        preferencesRepository.saveServerConfig(serverUrl, apiToken)

    suspend fun ensureDefaultProvidersSeeded() {
        providerDao.insertIgnoreAll(DefaultProvidersCatalog.defaultProviders())
        repairBuiltInProviderDefinitions()
    }

    /**
     * Repairs outdated built-in endpoints (e.g., Apify /runs -> /run-sync-get-dataset-items,
     * FastSaver /v1/fetch -> /v1/youtube/download) without clearing the user's saved API keys.
     */
    suspend fun repairBuiltInProviderDefinitions(): Int {
        var repaired = 0
        providerDao.getAll().forEach { existing ->
            val updated = DefaultProvidersCatalog.repairedDefinitionFor(existing)
            if (updated != null) {
                providerDao.update(updated)
                repaired++
            }
        }
        return repaired
    }

    fun supportsFreeDirect(url: String): Boolean = freeYouTubeExtractor.supportsUrl(url)

    /**
     * Checks if the same video/URL + format is already queued, actively downloading, or saved.
     * Prevents duplicate auto-starts when the same link is pasted, inspected, or shared again.
     */
    suspend fun findDuplicateDownload(
        url: String,
        format: DownloadFormat
    ): DownloadItemEntity? {
        val targetVideoId = freeYouTubeExtractor.extractVideoId(url)
        val normalizedTarget = normalizeUrlForDedup(url)
        val activeOrDoneStatuses = setOf(
            DownloadStatus.SUBMITTING.name,
            DownloadStatus.PROCESSING.name,
            DownloadStatus.DOWNLOADING.name,
            DownloadStatus.PAUSED.name,
            DownloadStatus.QUEUED_CLI.name,
            DownloadStatus.COMPLETED.name
        )
        return dao.getAllSnapshot().firstOrNull { existing ->
            if (existing.status !in activeOrDoneStatuses) return@firstOrNull false
            if (!existing.format.equals(format.name, ignoreCase = true)) return@firstOrNull false
            val existingVideoId = freeYouTubeExtractor.extractVideoId(existing.canonicalUrl)
                ?: freeYouTubeExtractor.extractVideoId(existing.url)
            (targetVideoId != null && targetVideoId == existingVideoId) ||
                normalizeUrlForDedup(existing.canonicalUrl) == normalizedTarget ||
                normalizeUrlForDedup(existing.url) == normalizedTarget
        }
    }

    private fun normalizeUrlForDedup(raw: String): String =
        raw.trim().trimEnd('/').lowercase()

    suspend fun restoreDefaultProviders(): Int {
        val existingNames = providerDao.getAll().map { it.name }.toSet()
        val missing = DefaultProvidersCatalog.defaultProviders().filterNot { it.name in existingNames }
        if (missing.isNotEmpty()) {
            providerDao.insertIgnoreAll(missing)
        }
        return missing.size
    }

    suspend fun upsertLocalProvider(provider: CustomProviderEntity): Long =
        providerDao.upsert(provider)

    suspend fun updateLocalProvider(provider: CustomProviderEntity) =
        providerDao.update(provider)

    suspend fun updateProviderApiKey(id: Long, apiKey: String) =
        providerDao.updateApiKey(id, apiKey.trim())

    suspend fun resetProviderUsage(id: Long) =
        providerDao.resetUsage(id)

    suspend fun setLocalProviderEnabled(id: Long, enabled: Boolean) =
        providerDao.setEnabled(id, enabled)

    suspend fun deleteLocalProvider(id: Long) =
        providerDao.deleteById(id)

    suspend fun resetAllProviderHealth() =
        providerDao.resetAllHealth()

    fun isProviderConfigured(provider: CustomProviderEntity): Boolean =
        customProviderEngine.isConfigured(provider)

    suspend fun checkProvider(provider: CustomProviderEntity): ProviderCheckResult {
        val result = customProviderEngine.checkProviderHealth(provider)
        val now = System.currentTimeMillis()
        providerDao.updateCheckResult(
            id = provider.id,
            status = result.statusLabel,
            latencyMs = result.latencyMs,
            checkedAt = now,
            lastError = if (result.ok) null else result.message
        )
        if (result.remoteCreditsRemaining != null && provider.monthlyQuotaCredits > 0) {
            val used = (provider.monthlyQuotaCredits - result.remoteCreditsRemaining).coerceAtLeast(0)
            providerDao.setCreditsUsed(provider.id, used)
        }
        return result
    }

    suspend fun importProvidersJson(rawJson: String): Result<Int> {
        return customProviderEngine.parseProvidersJson(rawJson).map { list ->
            providerDao.upsertAll(list)
            list.size
        }
    }

    suspend fun exportProvidersJson(): String {
        return customProviderEngine.exportProvidersJson(providerDao.getAll())
    }

    fun getMatchingLocalProviders(
        url: String,
        providers: List<CustomProviderEntity>
    ): List<CustomProviderEntity> = customProviderEngine.orderProvidersForRotation(url, providers)

    suspend fun saveQueuedCliItem(media: InspectedMedia, options: DownloadOptions): Long {
        val command = if (media.linkType.isYouTube) {
            UrlParserAndCommandBuilder.buildKeyCutCliCommand(media.canonicalUrl, options)
        } else {
            UrlParserAndCommandBuilder.buildKeyCutCliCommand(media.originalUrl, options)
        }
        val entity = DownloadItemEntity(
            url = media.originalUrl,
            canonicalUrl = media.canonicalUrl,
            title = media.title,
            author = media.author,
            thumbnailUrl = media.thumbnailUrl,
            linkType = media.linkType.name,
            format = options.format.name,
            quality = options.quality.name,
            includeSubtitles = options.includeSubtitles,
            embedThumbnail = options.embedThumbnail,
            numberPlaylist = options.numberPlaylist,
            status = DownloadStatus.QUEUED_CLI.name,
            totalBytes = media.contentLengthBytes,
            mimeType = media.mimeType,
            generatedCommand = command,
            providerUsed = options.selectedProvider ?: "CLI Queue"
        )
        return dao.insert(entity)
    }

    suspend fun startDirectDownload(media: InspectedMedia, options: DownloadOptions): Long {
        val prefs = preferencesRepository.preferencesFlow.first()
        val waitingForWifi = prefs.wifiOnlyDownloads && !downloadEngine.isOnWifiOrUnmetered()
        val command = UrlParserAndCommandBuilder.buildKeyCutCliCommand(media.originalUrl, options)
        val id = dao.insert(
            DownloadItemEntity(
                url = media.originalUrl,
                canonicalUrl = media.canonicalUrl,
                title = media.title,
                author = media.author,
                thumbnailUrl = media.thumbnailUrl,
                linkType = media.linkType.name,
                format = options.format.name,
                quality = options.quality.name,
                includeSubtitles = options.includeSubtitles,
                embedThumbnail = options.embedThumbnail,
                numberPlaylist = options.numberPlaylist,
                status = if (waitingForWifi) DownloadStatus.PAUSED.name else DownloadStatus.DOWNLOADING.name,
                totalBytes = media.contentLengthBytes,
                mimeType = media.mimeType,
                errorMessage = if (waitingForWifi) WIFI_PAUSED_MESSAGE else null,
                generatedCommand = command,
                providerUsed = "Direct"
            )
        )
        if (!waitingForWifi) {
            launchDirectTransfer(
                itemId = id,
                downloadUrl = media.originalUrl,
                baseName = media.fileNameSuggestion ?: media.title,
                extension = options.format.extension,
                providerLabel = "Direct"
            )
        }
        return id
    }

    suspend fun startRoutedDownload(
        media: InspectedMedia,
        options: DownloadOptions,
        serverUrl: String,
        apiToken: String
    ): Long {
        val prefs = preferencesRepository.preferencesFlow.first()
        val waitingForWifi = prefs.wifiOnlyDownloads && !downloadEngine.isOnWifiOrUnmetered()
        val command = UrlParserAndCommandBuilder.buildKeyCutCliCommand(media.canonicalUrl, options)
        val id = dao.insert(
            DownloadItemEntity(
                url = media.originalUrl,
                canonicalUrl = media.canonicalUrl,
                title = media.title,
                author = media.author,
                thumbnailUrl = media.thumbnailUrl,
                linkType = media.linkType.name,
                format = options.format.name,
                quality = options.quality.name,
                includeSubtitles = options.includeSubtitles,
                embedThumbnail = options.embedThumbnail,
                numberPlaylist = options.numberPlaylist,
                status = if (waitingForWifi) DownloadStatus.PAUSED.name else DownloadStatus.PROCESSING.name,
                errorMessage = if (waitingForWifi) WIFI_PAUSED_MESSAGE else null,
                generatedCommand = command,
                providerUsed = options.selectedProvider ?: "Auto Rotate"
            )
        )
        if (!waitingForWifi) {
            launchRoutedTransfer(
                itemId = id,
                targetUrl = media.canonicalUrl,
                fallbackName = media.fileNameSuggestion ?: media.title,
                options = options,
                serverUrl = serverUrl,
                apiToken = apiToken
            )
        }
        return id
    }

    suspend fun startBulkBatch(
        urls: List<String>,
        channelTargetTab: String,
        options: DownloadOptions,
        serverUrl: String,
        apiToken: String,
        skipDuplicates: Boolean = true
    ): Int = startBulkBatchReturningIds(urls, channelTargetTab, options, serverUrl, apiToken, skipDuplicates).size

    suspend fun startBulkBatchReturningIds(
        urls: List<String>,
        channelTargetTab: String,
        options: DownloadOptions,
        serverUrl: String,
        apiToken: String,
        skipDuplicates: Boolean = true
    ): List<Long> {
        val prefs = preferencesRepository.preferencesFlow.first()
        val waitingForWifi = prefs.wifiOnlyDownloads && !downloadEngine.isOnWifiOrUnmetered()
        val ids = mutableListOf<Long>()
        val seenInBatch = mutableSetOf<String>()
        for (raw in urls) {
            val parsed = UrlParserAndCommandBuilder.parseLink(raw) ?: continue
            val resolvedUrl = if (parsed.linkType == LinkType.YOUTUBE_CHANNEL || parsed.linkType == LinkType.YOUTUBE_CHANNEL_SHORTS) {
                UrlParserAndCommandBuilder.normalizeChannelTab(parsed.canonicalUrl, channelTargetTab)
            } else {
                parsed.canonicalUrl
            }
            val batchKey = freeYouTubeExtractor.extractVideoId(resolvedUrl) ?: normalizeUrlForDedup(resolvedUrl)
            if (!seenInBatch.add(batchKey)) continue
            if (skipDuplicates && findDuplicateDownload(resolvedUrl, options.format) != null) continue
            if (prefs.skipWatchedVideos && watchedSkipReason(resolvedUrl, raw) != null) continue
            val resolvedType = if (resolvedUrl.endsWith("/shorts", ignoreCase = true) && parsed.linkType == LinkType.YOUTUBE_CHANNEL) {
                LinkType.YOUTUBE_CHANNEL_SHORTS
            } else {
                parsed.linkType
            }
            val command = UrlParserAndCommandBuilder.buildKeyCutCliCommand(resolvedUrl, options)
            val status = when {
                waitingForWifi -> DownloadStatus.PAUSED.name
                resolvedType.isDirectMedia -> DownloadStatus.DOWNLOADING.name
                else -> DownloadStatus.PROCESSING.name
            }
            val id = dao.insert(
                DownloadItemEntity(
                    url = raw,
                    canonicalUrl = resolvedUrl,
                    title = parsed.suggestedName,
                    author = when (resolvedType) {
                        LinkType.YOUTUBE_CHANNEL_SHORTS -> "Channel Shorts"
                        LinkType.YOUTUBE_CHANNEL -> "Channel Bulk"
                        LinkType.YOUTUBE_PLAYLIST -> "Playlist Bulk"
                        else -> resolvedType.label
                    },
                    thumbnailUrl = parsed.thumbnailUrl,
                    linkType = resolvedType.name,
                    format = options.format.name,
                    quality = options.quality.name,
                    includeSubtitles = options.includeSubtitles,
                    embedThumbnail = options.embedThumbnail,
                    numberPlaylist = options.numberPlaylist,
                    status = status,
                    errorMessage = if (waitingForWifi) WIFI_PAUSED_MESSAGE else null,
                    generatedCommand = command,
                    providerUsed = options.selectedProvider ?: if (resolvedType.isDirectMedia) "Direct" else "Auto Rotate"
                )
            )
            if (!waitingForWifi) {
                if (resolvedType.isDirectMedia) {
                    launchDirectTransfer(id, raw, parsed.suggestedName, options.format.extension, "Direct")
                } else {
                    launchRoutedTransfer(id, resolvedUrl, parsed.suggestedName, options, serverUrl, apiToken)
                }
            }
            ids.add(id)
        }
        return ids
    }

    suspend fun saveBulkCliQueue(
        urls: List<String>,
        channelTargetTab: String,
        options: DownloadOptions
    ): Int = saveBulkCliQueueReturningIds(urls, channelTargetTab, options).size

    suspend fun saveBulkCliQueueReturningIds(
        urls: List<String>,
        channelTargetTab: String,
        options: DownloadOptions
    ): List<Long> {
        val ids = mutableListOf<Long>()
        for (raw in urls) {
            val parsed = UrlParserAndCommandBuilder.parseLink(raw) ?: continue
            val resolvedUrl = if (parsed.linkType == LinkType.YOUTUBE_CHANNEL || parsed.linkType == LinkType.YOUTUBE_CHANNEL_SHORTS) {
                UrlParserAndCommandBuilder.normalizeChannelTab(parsed.canonicalUrl, channelTargetTab)
            } else {
                parsed.canonicalUrl
            }
            val resolvedType = if (resolvedUrl.endsWith("/shorts", ignoreCase = true) && parsed.linkType == LinkType.YOUTUBE_CHANNEL) {
                LinkType.YOUTUBE_CHANNEL_SHORTS
            } else {
                parsed.linkType
            }
            val id = dao.insert(
                DownloadItemEntity(
                    url = raw,
                    canonicalUrl = resolvedUrl,
                    title = parsed.suggestedName,
                    author = resolvedType.label,
                    thumbnailUrl = parsed.thumbnailUrl,
                    linkType = resolvedType.name,
                    format = options.format.name,
                    quality = options.quality.name,
                    includeSubtitles = options.includeSubtitles,
                    embedThumbnail = options.embedThumbnail,
                    numberPlaylist = options.numberPlaylist,
                    status = DownloadStatus.QUEUED_CLI.name,
                    generatedCommand = UrlParserAndCommandBuilder.buildKeyCutCliCommand(resolvedUrl, options),
                    providerUsed = "Saved in App"
                )
            )
            ids.add(id)
        }
        return ids
    }

    suspend fun hasEnabledLocalProvider(): Boolean =
        providerDao.getEnabledProviders().any { customProviderEngine.isConfigured(it) }

    suspend fun cancelAllActive(): Int {
        val activeIds = runningJobs.keys.toList()
        activeIds.forEach { cancelItem(it) }
        return activeIds.size
    }

    suspend fun pauseAllActive(): Int {
        val activeIds = runningJobs.keys.toList()
        activeIds.forEach { pauseItem(it) }
        return activeIds.size
    }

    suspend fun resumeAllPaused(serverUrl: String, apiToken: String): Int {
        val paused = dao.getAllSnapshot().filter { it.status == DownloadStatus.PAUSED.name }
        paused.forEach { resumeItem(it, serverUrl, apiToken) }
        return paused.size
    }

    suspend fun retryAllFailed(serverUrl: String, apiToken: String): Int {
        val failed = dao.observeAll().first().filter { item ->
            item.status == DownloadStatus.FAILED.name || item.status == DownloadStatus.CANCELLED.name
        }
        failed.forEach { retryItem(it, serverUrl, apiToken) }
        return failed.size
    }

    suspend fun saveDefaultFormat(format: DownloadFormat) = preferencesRepository.saveDefaultFormat(format)

    suspend fun saveDefaultQuality(quality: VideoQuality) = preferencesRepository.saveDefaultQuality(quality)

    suspend fun saveDefaultSubtitles(enabled: Boolean) = preferencesRepository.saveDefaultSubtitles(enabled)

    suspend fun saveDefaultEmbedThumbnail(enabled: Boolean) = preferencesRepository.saveDefaultEmbedThumbnail(enabled)

    suspend fun saveDefaultNumberPlaylist(enabled: Boolean) = preferencesRepository.saveDefaultNumberPlaylist(enabled)

    suspend fun saveAutoInspectOnShare(enabled: Boolean) = preferencesRepository.saveAutoInspectOnShare(enabled)

    suspend fun saveAutoRotateOnFail(enabled: Boolean) = preferencesRepository.saveAutoRotateOnFail(enabled)

    suspend fun saveRotationCooldownSeconds(seconds: Int) = preferencesRepository.saveRotationCooldownSeconds(seconds)

    suspend fun saveExternalApiEnabled(enabled: Boolean) = preferencesRepository.saveExternalApiEnabled(enabled)

    suspend fun saveExternalApiAutoStart(enabled: Boolean) = preferencesRepository.saveExternalApiAutoStart(enabled)

    suspend fun saveExternalApiKey(key: String) = preferencesRepository.saveExternalApiKey(key)

    suspend fun saveAutoDownloadAfterSelect(enabled: Boolean) =
        preferencesRepository.saveAutoDownloadAfterSelect(enabled)

    suspend fun saveSkipDuplicateDownloads(enabled: Boolean) =
        preferencesRepository.saveSkipDuplicateDownloads(enabled)

    suspend fun saveSkipWatchedVideos(enabled: Boolean) =
        preferencesRepository.saveSkipWatchedVideos(enabled)

    suspend fun saveWifiOnlyDownloads(enabled: Boolean) =
        preferencesRepository.saveWifiOnlyDownloads(enabled)

    suspend fun saveFreeDirectEnabled(enabled: Boolean) =
        preferencesRepository.saveFreeDirectEnabled(enabled)

    suspend fun saveLocalApiServerPort(port: Int) =
        preferencesRepository.saveLocalApiServerPort(port)

    suspend fun saveLocalApiServerAllowLan(allowLan: Boolean) =
        preferencesRepository.saveLocalApiServerAllowLan(allowLan)

    suspend fun saveThemeMode(mode: com.example.data.model.ThemeMode) =
        preferencesRepository.saveThemeMode(mode)

    suspend fun sendExistingToKeyCut(
        item: DownloadItemEntity,
        serverUrl: String,
        apiToken: String
    ) {
        val options = DownloadOptions(
            format = DownloadFormat.entries.firstOrNull { it.name == item.format } ?: DownloadFormat.MP4,
            quality = VideoQuality.entries.firstOrNull { it.name == item.quality } ?: VideoQuality.BEST,
            includeSubtitles = item.includeSubtitles,
            embedThumbnail = item.embedThumbnail,
            numberPlaylist = item.numberPlaylist
        )
        dao.updateProgress(
            id = item.id,
            status = DownloadStatus.PROCESSING.name,
            progress = 0,
            downloadedBytes = 0L,
            totalBytes = -1L,
            speedBytesPerSec = 0L,
            errorMessage = null
        )
        launchRoutedTransfer(
            itemId = item.id,
            targetUrl = item.canonicalUrl,
            fallbackName = item.title,
            options = options,
            serverUrl = serverUrl,
            apiToken = apiToken
        )
    }

    suspend fun retryItem(item: DownloadItemEntity, serverUrl: String, apiToken: String) {
        val linkType = LinkType.entries.firstOrNull { it.name == item.linkType } ?: LinkType.UNKNOWN
        val options = DownloadOptions(
            format = DownloadFormat.entries.firstOrNull { it.name == item.format } ?: DownloadFormat.MP4,
            quality = VideoQuality.entries.firstOrNull { it.name == item.quality } ?: VideoQuality.BEST,
            includeSubtitles = item.includeSubtitles,
            embedThumbnail = item.embedThumbnail,
            numberPlaylist = item.numberPlaylist
        )
        dao.updateProgress(
            id = item.id,
            status = if (linkType.isDirectMedia) DownloadStatus.DOWNLOADING.name else DownloadStatus.PROCESSING.name,
            progress = 0,
            downloadedBytes = 0L,
            totalBytes = -1L,
            speedBytesPerSec = 0L,
            errorMessage = null
        )
        if (linkType.isDirectMedia) {
            launchDirectTransfer(
                itemId = item.id,
                downloadUrl = item.url,
                baseName = item.title,
                extension = options.format.extension,
                providerLabel = "Direct"
            )
        } else {
            launchRoutedTransfer(
                itemId = item.id,
                targetUrl = item.canonicalUrl,
                fallbackName = item.title,
                options = options,
                serverUrl = serverUrl,
                apiToken = apiToken
            )
        }
    }

    suspend fun retryItemWithFreeDirect(item: DownloadItemEntity) {
        val options = DownloadOptions(
            format = DownloadFormat.entries.firstOrNull { it.name == item.format } ?: DownloadFormat.MP4,
            quality = VideoQuality.entries.firstOrNull { it.name == item.quality } ?: VideoQuality.BEST,
            includeSubtitles = item.includeSubtitles,
            embedThumbnail = item.embedThumbnail,
            numberPlaylist = item.numberPlaylist,
            selectedProvider = FreeYouTubeExtractor.PROVIDER_NAME
        )
        dao.updateProgress(
            id = item.id,
            status = DownloadStatus.PROCESSING.name,
            progress = 0,
            downloadedBytes = 0L,
            totalBytes = -1L,
            speedBytesPerSec = 0L,
            errorMessage = null
        )
        launchRoutedTransfer(
            itemId = item.id,
            targetUrl = item.canonicalUrl,
            fallbackName = item.title,
            options = options,
            serverUrl = "",
            apiToken = ""
        )
    }

    fun pauseItem(itemId: Long) {
        downloadEngine.pauseActiveCall(itemId)
        runningJobs.remove(itemId)?.cancel()
        scope.launch {
            dao.updateStatus(
                id = itemId,
                status = DownloadStatus.PAUSED.name,
                errorMessage = "Paused by user"
            )
        }
    }

    suspend fun resumeItem(item: DownloadItemEntity, serverUrl: String, apiToken: String): Boolean {
        val prefs = preferencesRepository.preferencesFlow.first()
        if (prefs.wifiOnlyDownloads && !downloadEngine.isOnWifiOrUnmetered()) {
            dao.updateStatus(
                id = item.id,
                status = DownloadStatus.PAUSED.name,
                errorMessage = WIFI_PAUSED_MESSAGE
            )
            return false
        }
        val linkType = LinkType.entries.firstOrNull { it.name == item.linkType } ?: LinkType.UNKNOWN
        val options = DownloadOptions(
            format = DownloadFormat.entries.firstOrNull { it.name == item.format } ?: DownloadFormat.MP4,
            quality = VideoQuality.entries.firstOrNull { it.name == item.quality } ?: VideoQuality.BEST,
            includeSubtitles = item.includeSubtitles,
            embedThumbnail = item.embedThumbnail,
            numberPlaylist = item.numberPlaylist
        )
        val preservedDownloaded = maxOf(item.downloadedBytes, downloadEngine.partialBytesFor(item.id))
        val preservedProgress = if (item.totalBytes > 0L && preservedDownloaded > 0L) {
            ((preservedDownloaded * 100L) / item.totalBytes).toInt().coerceIn(0, 99)
        } else {
            item.progress.coerceIn(0, 99)
        }
        dao.updateProgress(
            id = item.id,
            status = if (linkType.isDirectMedia) DownloadStatus.DOWNLOADING.name else DownloadStatus.PROCESSING.name,
            progress = preservedProgress,
            downloadedBytes = preservedDownloaded,
            totalBytes = item.totalBytes,
            speedBytesPerSec = 0L,
            errorMessage = null
        )
        if (linkType.isDirectMedia) {
            launchDirectTransfer(
                itemId = item.id,
                downloadUrl = item.url,
                baseName = item.title,
                extension = options.format.extension,
                providerLabel = "Direct"
            )
        } else {
            launchRoutedTransfer(
                itemId = item.id,
                targetUrl = item.canonicalUrl,
                fallbackName = item.title,
                options = options,
                serverUrl = serverUrl,
                apiToken = apiToken
            )
        }
        return true
    }

    fun cancelItem(itemId: Long) {
        downloadEngine.cancelActiveCall(itemId)
        downloadEngine.deletePartialFile(itemId)
        runningJobs.remove(itemId)?.cancel()
        scope.launch {
            dao.updateStatus(
                id = itemId,
                status = DownloadStatus.CANCELLED.name,
                errorMessage = "Cancelled by user"
            )
        }
    }

    suspend fun deleteItem(itemId: Long) {
        downloadEngine.cancelActiveCall(itemId)
        downloadEngine.deletePartialFile(itemId)
        runningJobs.remove(itemId)?.cancel()
        dao.deleteById(itemId)
    }

    suspend fun deleteItems(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        ids.forEach { id ->
            downloadEngine.cancelActiveCall(id)
            downloadEngine.deletePartialFile(id)
            runningJobs.remove(id)?.cancel()
        }
        dao.deleteByIds(ids.toList())
    }

    suspend fun clearAll() {
        runningJobs.keys.toList().forEach { id ->
            downloadEngine.cancelActiveCall(id)
            runningJobs.remove(id)?.cancel()
        }
        downloadEngine.clearAllPartialFiles()
        dao.deleteAll()
    }

    private fun launchDirectTransfer(
        itemId: Long,
        downloadUrl: String,
        baseName: String,
        extension: String,
        providerLabel: String,
        titleOverride: String? = null,
        apiToken: String = ""
    ) {
        runningJobs.remove(itemId)?.cancel()
        val job = scope.launch {
            try {
                val result = downloadEngine.downloadToDevice(
                    itemId = itemId,
                    url = downloadUrl,
                    preferredBaseName = baseName,
                    extension = extension,
                    apiToken = apiToken
                )
                result.fold(
                    onSuccess = { file ->
                        dao.markCompleted(
                            id = itemId,
                            status = DownloadStatus.COMPLETED.name,
                            localUri = file.uri,
                            fileName = file.fileName,
                            mimeType = file.mimeType,
                            downloadedBytes = file.totalBytes,
                            totalBytes = file.totalBytes,
                            providerUsed = providerLabel,
                            title = titleOverride
                        )
                    },
                    onFailure = { ex ->
                        when {
                            ex is DownloadPausedException -> {
                                dao.updateStatus(itemId, DownloadStatus.PAUSED.name, ex.message ?: "Paused by user")
                            }
                            ex is CancellationException -> {
                                if (downloadEngine.consumePausedFlag(itemId)) {
                                    dao.updateStatus(itemId, DownloadStatus.PAUSED.name, "Paused by user")
                                } else {
                                    dao.updateStatus(itemId, DownloadStatus.CANCELLED.name, "Cancelled by user")
                                }
                            }
                            else -> {
                                dao.updateStatus(
                                    itemId,
                                    DownloadStatus.FAILED.name,
                                    ex.message ?: "Download failed"
                                )
                            }
                        }
                    }
                )
            } catch (_: DownloadPausedException) {
                dao.updateStatus(itemId, DownloadStatus.PAUSED.name, "Paused by user")
            } catch (_: CancellationException) {
                if (downloadEngine.consumePausedFlag(itemId)) {
                    dao.updateStatus(itemId, DownloadStatus.PAUSED.name, "Paused by user")
                } else {
                    dao.updateStatus(itemId, DownloadStatus.CANCELLED.name, "Cancelled by user")
                }
            } finally {
                runningJobs.remove(itemId)
            }
        }
        runningJobs[itemId] = job
    }

    private fun launchRoutedTransfer(
        itemId: Long,
        targetUrl: String,
        fallbackName: String,
        options: DownloadOptions,
        serverUrl: String,
        apiToken: String
    ) {
        runningJobs.remove(itemId)?.cancel()
        val job = scope.launch {
            val steps = mutableListOf<String>()
            try {
                val prefs = preferencesRepository.preferencesFlow.first()
                val autoRotate = prefs.autoRotateOnFail
                val freeDirectEnabled = prefs.freeDirectEnabled
                val cooldownMs = prefs.rotationCooldownSeconds.coerceAtLeast(10) * 1000L
                val localEnabled = providerDao.getEnabledProviders()
                val explicit = options.selectedProvider?.takeIf { it.isNotBlank() }
                val explicitFreeDirect = explicit == FreeYouTubeExtractor.PROVIDER_NAME

                // Explicit Free Direct selection bypasses paid APIs
                if (explicitFreeDirect) {
                    val freeErr = tryFreeDirectYouTube(itemId, targetUrl, fallbackName, options, steps)
                    if (freeErr == null) return@launch
                    dao.updateStatus(itemId, DownloadStatus.FAILED.name, freeErr)
                    return@launch
                }

                // Build ordered rotation queue of local custom providers
                val rotatedCandidates = buildList {
                    if (explicit != null) {
                        localEnabled.firstOrNull { it.name == explicit }?.let { add(it) }
                        if (autoRotate) {
                            customProviderEngine.orderProvidersForRotation(targetUrl, localEnabled)
                                .filter { it.name != explicit }
                                .forEach { add(it) }
                        }
                    } else {
                        val ordered = customProviderEngine.orderProvidersForRotation(targetUrl, localEnabled)
                        if (autoRotate) {
                            addAll(ordered)
                        } else {
                            ordered.firstOrNull()?.let { add(it) }
                        }
                    }
                }

                // If explicit remote provider requested and autoRotate is OFF, hit server directly
                if (explicit != null && rotatedCandidates.isEmpty() && serverUrl.isNotBlank()) {
                    steps.add("$explicit (server)")
                    dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
                    runKeyCutServerFlow(itemId, targetUrl, fallbackName, options, serverUrl, apiToken, explicit, steps)
                    return@launch
                }

                var lastError: String? = null
                for (entry in rotatedCandidates) {
                    dao.updateProviderUsed(itemId, entry.name)
                    steps.add("Try ${entry.name}")
                    dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))

                    val callResult = customProviderEngine.callProvider(
                        entry = entry,
                        url = targetUrl,
                        format = options.format,
                        quality = options.quality
                    )
                    val resolved = callResult.getOrNull()
                    if (resolved != null) {
                        val streamUrl = if (options.format == DownloadFormat.MP3 && !resolved.audioUrl.isNullOrBlank()) {
                            resolved.audioUrl
                        } else {
                            resolved.fileUrl
                        }
                        val ext = if (options.format == DownloadFormat.MP3 && !resolved.audioUrl.isNullOrBlank()) "mp3" else resolved.ext
                        dao.updateProgress(itemId, DownloadStatus.DOWNLOADING.name, 0, 0L, -1L, 0L)
                        val dlRes = downloadEngine.downloadToDevice(itemId, streamUrl, resolved.title, ext)
                        if (dlRes.isSuccess) {
                            providerDao.recordSuccess(entry.id)
                            steps[steps.lastIndex] = "${entry.name} $ROUTE_OK"
                            dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
                            finishDownloadResult(itemId, dlRes, resolved.provider, resolved.title)
                            return@launch
                        } else {
                            val dlEx = dlRes.exceptionOrNull()
                            if (dlEx is DownloadPausedException) throw dlEx
                            if (dlEx is CancellationException) throw dlEx
                            val errMsg = dlEx?.message ?: "Stream error"
                            lastError = formatProviderError(entry.name, errMsg)
                            providerDao.recordFailure(entry.id, errMsg, System.currentTimeMillis() + cooldownMs)
                            steps[steps.lastIndex] = "${entry.name} $ROUTE_FAIL (stream)"
                            dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
                            if (!autoRotate) break
                        }
                    } else {
                        val errMsg = callResult.exceptionOrNull()?.message ?: "API error"
                        lastError = formatProviderError(entry.name, errMsg)
                        providerDao.recordFailure(entry.id, errMsg, System.currentTimeMillis() + cooldownMs)
                        steps[steps.lastIndex] = "${entry.name} $ROUTE_FAIL"
                        dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
                        if (!autoRotate) break
                    }
                }

                // Fallback to KeyCut server (server providers -> yt-dlp)
                if (serverUrl.isNotBlank() && (autoRotate || rotatedCandidates.isEmpty())) {
                    val serverProvider = if (!autoRotate && explicit != null) explicit else null
                    steps.add("Fallback KeyCut")
                    dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
                    runKeyCutServerFlow(itemId, targetUrl, fallbackName, options, serverUrl, apiToken, serverProvider, steps)
                    return@launch
                }

                // Built-in zero-API-key fallback for YouTube videos/Shorts
                if (freeDirectEnabled && freeYouTubeExtractor.supportsUrl(targetUrl)) {
                    val freeErr = tryFreeDirectYouTube(itemId, targetUrl, fallbackName, options, steps)
                    if (freeErr == null) return@launch
                    lastError = listOfNotNull(lastError, freeErr).joinToString(" | ")
                }

                val msg = lastError
                    ?: "All configured APIs failed. Enable Free Direct or try Free Web downloader."
                dao.updateStatus(itemId, DownloadStatus.FAILED.name, msg)
            } catch (_: DownloadPausedException) {
                dao.updateStatus(itemId, DownloadStatus.PAUSED.name, "Paused by user")
            } catch (_: CancellationException) {
                if (downloadEngine.consumePausedFlag(itemId)) {
                    dao.updateStatus(itemId, DownloadStatus.PAUSED.name, "Paused by user")
                } else {
                    dao.updateStatus(itemId, DownloadStatus.CANCELLED.name, "Cancelled by user")
                }
            } finally {
                runningJobs.remove(itemId)
            }
        }
        runningJobs[itemId] = job
    }

    private suspend fun tryFreeDirectYouTube(
        itemId: Long,
        targetUrl: String,
        fallbackName: String,
        options: DownloadOptions,
        steps: MutableList<String>
    ): String? {
        dao.updateProviderUsed(itemId, FreeYouTubeExtractor.PROVIDER_NAME)
        steps.add("Try ${FreeYouTubeExtractor.PROVIDER_NAME}")
        dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))

        val extractRes = freeYouTubeExtractor.extractStream(
            url = targetUrl,
            format = options.format,
            quality = options.quality
        )
        val stream = extractRes.getOrElse { ex ->
            if (ex is CancellationException) throw ex
            val errMsg = ex.message ?: "Extraction failed"
            steps[steps.lastIndex] = "${FreeYouTubeExtractor.PROVIDER_NAME} $ROUTE_FAIL"
            dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
            return formatProviderError(FreeYouTubeExtractor.PROVIDER_NAME, errMsg)
        }

        dao.updateProgress(itemId, DownloadStatus.DOWNLOADING.name, 0, 0L, stream.contentLengthBytes, 0L)
        val dlRes = downloadEngine.downloadToDevice(
            itemId = itemId,
            url = stream.streamUrl,
            preferredBaseName = stream.title.ifBlank { fallbackName },
            extension = stream.ext
        )
        return if (dlRes.isSuccess) {
            steps[steps.lastIndex] = "${FreeYouTubeExtractor.PROVIDER_NAME} $ROUTE_OK (${stream.qualityLabel})"
            dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
            finishDownloadResult(itemId, dlRes, "${FreeYouTubeExtractor.PROVIDER_NAME} (${stream.qualityLabel})", stream.title)
            null
        } else {
            val ex = dlRes.exceptionOrNull()
            if (ex is DownloadPausedException) throw ex
            if (ex is CancellationException) throw ex
            val errMsg = ex?.message ?: "Stream download failed"
            steps[steps.lastIndex] = "${FreeYouTubeExtractor.PROVIDER_NAME} $ROUTE_FAIL (stream)"
            dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
            formatProviderError(FreeYouTubeExtractor.PROVIDER_NAME, errMsg)
        }
    }

    internal fun formatProviderError(providerName: String, rawMessage: String): String {
        val cleaned = rawMessage.trim()
        return if (cleaned.startsWith(providerName, ignoreCase = true)) {
            cleaned
        } else {
            "$providerName: $cleaned"
        }
    }

    private suspend fun runKeyCutServerFlow(
        itemId: Long,
        targetUrl: String,
        fallbackName: String,
        options: DownloadOptions,
        serverUrl: String,
        apiToken: String,
        explicitProvider: String?,
        steps: MutableList<String>
    ) {
        dao.updateProgress(itemId, DownloadStatus.SUBMITTING.name, 5, 0L, -1L, 0L)
        val submitRes = companionClient.submitJob(
            serverUrl = serverUrl,
            apiToken = apiToken,
            targetUrl = targetUrl,
            options = options,
            explicitProvider = explicitProvider
        )
        val created = submitRes.getOrElse { ex ->
            steps.add("KeyCut $ROUTE_FAIL")
            dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
            dao.updateStatus(itemId, DownloadStatus.FAILED.name, ex.message ?: "KeyCut submit failed")
            return
        }
        val jobId = created.jobId
        if (jobId.isNullOrBlank()) {
            dao.updateStatus(itemId, DownloadStatus.FAILED.name, "KeyCut did not return a job_id")
            return
        }
        dao.updateServerJobId(itemId, jobId)
        dao.updateProgress(itemId, DownloadStatus.PROCESSING.name, 10, 0L, -1L, 0L)

        var readyTitle: String? = null
        var readyProvider: String? = explicitProvider ?: "yt-dlp"
        var ready = false
        var attempts = 0

        while (!ready && attempts < 180) {
            delay(1800L)
            attempts++
            val polled = companionClient.pollJob(serverUrl, apiToken, jobId).getOrNull() ?: continue
            if (!polled.provider.isNullOrBlank()) {
                readyProvider = polled.provider
                dao.updateProviderUsed(itemId, polled.provider)
            }
            when (polled.status?.lowercase()) {
                "done", "completed", "ready" -> {
                    readyTitle = polled.title
                    ready = true
                }
                "error", "failed" -> {
                    steps.add("KeyCut $ROUTE_FAIL")
                    dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
                    dao.updateStatus(
                        itemId,
                        DownloadStatus.FAILED.name,
                        polled.error ?: "KeyCut job failed"
                    )
                    return
                }
                else -> {
                    dao.updateProgress(
                        itemId,
                        DownloadStatus.PROCESSING.name,
                        (10 + attempts * 2).coerceAtMost(90),
                        0L,
                        polled.bytes ?: -1L,
                        0L
                    )
                }
            }
        }

        if (!ready) {
            dao.updateStatus(itemId, DownloadStatus.FAILED.name, "Timed out waiting for KeyCut job $jobId")
            return
        }

        val fileUrl = companionClient.jobFileUrl(serverUrl, jobId)
        dao.updateProgress(itemId, DownloadStatus.DOWNLOADING.name, 0, 0L, -1L, 0L)
        val dlResult = downloadEngine.downloadToDevice(
            itemId = itemId,
            url = fileUrl,
            preferredBaseName = readyTitle ?: fallbackName,
            extension = options.format.extension,
            apiToken = apiToken
        )
        if (dlResult.isSuccess) {
            steps.add("${readyProvider ?: "yt-dlp"} $ROUTE_OK")
            dao.updateRotationLog(itemId, steps.joinToString(ROUTE_SEP))
        }
        finishDownloadResult(itemId, dlResult, readyProvider, readyTitle)
    }

    private suspend fun finishDownloadResult(
        itemId: Long,
        result: Result<com.example.data.download.DownloadedFileResult>,
        providerLabel: String?,
        titleOverride: String?
    ) {
        result.fold(
            onSuccess = { file ->
                dao.markCompleted(
                    id = itemId,
                    status = DownloadStatus.COMPLETED.name,
                    localUri = file.uri,
                    fileName = file.fileName,
                    mimeType = file.mimeType,
                    downloadedBytes = file.totalBytes,
                    totalBytes = file.totalBytes,
                    providerUsed = providerLabel,
                    title = titleOverride
                )
            },
            onFailure = { ex ->
                when {
                    ex is DownloadPausedException -> {
                        dao.updateStatus(itemId, DownloadStatus.PAUSED.name, ex.message ?: "Paused by user")
                    }
                    ex is CancellationException -> {
                        if (downloadEngine.consumePausedFlag(itemId)) {
                            dao.updateStatus(itemId, DownloadStatus.PAUSED.name, "Paused by user")
                        } else {
                            dao.updateStatus(itemId, DownloadStatus.CANCELLED.name, "Cancelled by user")
                        }
                    }
                    else -> {
                        dao.updateStatus(itemId, DownloadStatus.FAILED.name, ex.message ?: "Failed saving file")
                    }
                }
            }
        )
    }

    companion object {
        // ASCII / bundled-font-safe symbols (bundled TTFs lack →, ✓, ✗)
        const val ROUTE_SEP = " -> "
        const val ROUTE_OK = "OK"
        const val ROUTE_FAIL = "×"
        const val WIFI_PAUSED_MESSAGE = "Waiting for Wi-Fi"
    }
}
