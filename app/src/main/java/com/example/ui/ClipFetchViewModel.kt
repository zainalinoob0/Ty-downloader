package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.DownloadRepository
import com.example.data.local.CustomProviderEntity
import com.example.data.local.DownloadItemEntity
import com.example.data.local.LocalDownloadedFile
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppPreferences
import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadOptions
import com.example.data.model.DownloadStatus
import com.example.data.model.InspectedMedia
import com.example.data.model.LinkType
import com.example.data.model.LocalApiServerStatus
import com.example.data.model.PlayableMediaItem
import com.example.data.model.ServerHealth
import com.example.data.model.ServerHealthState
import com.example.data.model.ThemeMode
import com.example.data.model.VideoQuality
import com.example.data.remote.FreeYouTubeExtractor
import com.example.data.remote.LocalApiServer
import com.example.domain.UrlParserAndCommandBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class LibraryFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    PAUSED("Paused"),
    SAVED("Saved"),
    CLI_QUEUE("CLI Queue"),
    FAILED("Failed")
}

sealed interface InspectUiState {
    data object Idle : InspectUiState
    data object Loading : InspectUiState
    data class Success(val media: InspectedMedia) : InspectUiState
    data class Error(val message: String) : InspectUiState
}

data class FetchUiState(
    val urlInput: String = "",
    val detectedLinkType: LinkType? = null,
    val inspectState: InspectUiState = InspectUiState.Idle,
    val options: DownloadOptions = DownloadOptions(),
    val isSubmittingAction: Boolean = false,
    val bulkMode: Boolean = false,
    val bulkInput: String = "",
    val bulkUrlsDetected: List<String> = emptyList(),
    val channelTargetTab: String = "videos"
)

sealed interface UiEvent {
    data class ShowMessage(val message: String) : UiEvent
    data class CopyText(val label: String, val text: String) : UiEvent
    data object SwitchToLibrary : UiEvent
    data object SwitchToFetch : UiEvent
    data object SwitchToFiles : UiEvent
    data object SwitchToServer : UiEvent
}

class ClipFetchViewModel(
    private val repository: DownloadRepository,
    private val preferencesRepository: PreferencesRepository,
    private val localApiServer: LocalApiServer
) : ViewModel() {

    val localApiStatus: StateFlow<LocalApiServerStatus> = localApiServer.status

    val preferences: StateFlow<AppPreferences> = repository.preferencesFlow
        .catch { emit(AppPreferences()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppPreferences()
        )

    val libraryItems: StateFlow<List<DownloadItemEntity>> = repository.itemsFlow
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val customProviders: StateFlow<List<CustomProviderEntity>> = repository.customProvidersFlow
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val folderDisplayPath: String = repository.folderDisplayPath

    private val _folderFiles = MutableStateFlow<List<LocalDownloadedFile>>(emptyList())
    val folderFiles: StateFlow<List<LocalDownloadedFile>> = _folderFiles.asStateFlow()

    private val _isScanningFolder = MutableStateFlow(false)
    val isScanningFolder: StateFlow<Boolean> = _isScanningFolder.asStateFlow()

    private val _fetchState = MutableStateFlow(FetchUiState())
    val fetchState: StateFlow<FetchUiState> = _fetchState.asStateFlow()

    private val _libraryFilter = MutableStateFlow(LibraryFilter.ALL)
    val libraryFilter: StateFlow<LibraryFilter> = _libraryFilter.asStateFlow()

    private val _librarySearch = MutableStateFlow("")
    val librarySearch: StateFlow<String> = _librarySearch.asStateFlow()

    private val _selectedDetailItemId = MutableStateFlow<Long?>(null)
    val selectedDetailItemId: StateFlow<Long?> = _selectedDetailItemId.asStateFlow()

    private val _serverHealth = MutableStateFlow(ServerHealth())
    val serverHealth: StateFlow<ServerHealth> = _serverHealth.asStateFlow()

    private val _checkingProviderIds = MutableStateFlow<Set<Long>>(emptySet())
    val checkingProviderIds: StateFlow<Set<Long>> = _checkingProviderIds.asStateFlow()

    private val _isCheckingAllProviders = MutableStateFlow(false)
    val isCheckingAllProviders: StateFlow<Boolean> = _isCheckingAllProviders.asStateFlow()

    val watchedVideoKeys: StateFlow<Set<String>> = repository.watchedVideoKeysFlow
        .catch { emit(emptySet()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet()
        )

    val currentlyWatchingKeys: StateFlow<Set<String>> = repository.currentlyWatchingKeysFlow

    private val _playerState = MutableStateFlow<Pair<List<PlayableMediaItem>, Int>?>(null)
    val playerState: StateFlow<Pair<List<PlayableMediaItem>, Int>?> = _playerState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>()
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var lastAutoStartedKey: String? = null
    private var lastAutoStartedAtMs: Long = 0L

    fun openPlayer(playlist: List<PlayableMediaItem>, startIndex: Int) {
        if (playlist.isEmpty()) return
        _playerState.value = playlist to startIndex.coerceIn(0, playlist.lastIndex)
    }

    fun closePlayer() {
        _playerState.value = null
        repository.setCurrentlyWatchingKeys(emptySet())
    }

    fun onWatchingPlayerItemChanged(item: PlayableMediaItem?) {
        if (item == null) {
            repository.setCurrentlyWatchingKeys(emptySet())
            return
        }
        val keys = resolveWatchKeysForPlayable(item)
        repository.setCurrentlyWatchingKeys(keys)
    }

    fun onPlayerItemMarkedWatched(item: PlayableMediaItem) {
        viewModelScope.launch {
            resolveWatchKeysForPlayable(item).forEach { key ->
                repository.markWatched(key)
            }
        }
    }

    private fun resolveWatchKeysForPlayable(item: PlayableMediaItem): Set<String> {
        val libId = item.id.removePrefix("lib_").toLongOrNull()
        val matched = if (item.id.startsWith("lib_") && libId != null) {
            libraryItems.value.firstOrNull { it.id == libId }
        } else {
            libraryItems.value.firstOrNull { !it.localUri.isNullOrBlank() && it.localUri == item.uri }
        }
        return buildSet {
            add(item.uri)
            if (matched != null) {
                add(matched.canonicalUrl)
                add(matched.url)
            }
        }
    }

    fun toggleWatched(item: DownloadItemEntity) {
        viewModelScope.launch {
            val currentlyWatched = repository.isVideoWatched(item.canonicalUrl) || repository.isVideoWatched(item.url)
            if (currentlyWatched) {
                repository.unmarkWatched(item.canonicalUrl)
                repository.unmarkWatched(item.url)
                _events.emit(UiEvent.ShowMessage("Marked unwatched"))
            } else {
                repository.markWatched(item.canonicalUrl)
                repository.markWatched(item.url)
                _events.emit(UiEvent.ShowMessage("Marked watched — won't re-download"))
            }
        }
    }

    fun clearWatchedVideos() {
        viewModelScope.launch {
            repository.clearWatchedVideos()
            _events.emit(UiEvent.ShowMessage("Cleared watched video list"))
        }
    }

    init {
        viewModelScope.launch {
            val initial = runCatching { repository.preferencesFlow.first() }.getOrDefault(AppPreferences())
            _fetchState.update { state ->
                state.copy(
                    options = DownloadOptions(
                        format = initial.defaultFormat,
                        quality = initial.defaultQuality,
                        includeSubtitles = initial.defaultSubtitles,
                        embedThumbnail = initial.defaultEmbedThumbnail,
                        numberPlaylist = initial.defaultNumberPlaylist
                    )
                )
            }
            if (initial.companionServerUrl.isNotBlank()) {
                testServerConnection(initial.companionServerUrl, initial.apiToken, silent = true)
            }
            refreshDownloadedFolder()
        }
        viewModelScope.launch {
            localApiServer.uiCommands.collect { cmd ->
                handleRemoteUiCommand(cmd)
            }
        }
    }

    private suspend fun handleRemoteUiCommand(cmd: LocalApiServer.RemoteUiCommand) {
        when (cmd) {
            is LocalApiServer.RemoteUiCommand.NavigateTab -> {
                when (cmd.tab.lowercase()) {
                    "fetch" -> _events.emit(UiEvent.SwitchToFetch)
                    "library", "queue" -> _events.emit(UiEvent.SwitchToLibrary)
                    "files", "downloads", "folder" -> {
                        refreshDownloadedFolder()
                        _events.emit(UiEvent.SwitchToFiles)
                    }
                    "server", "api", "settings" -> _events.emit(UiEvent.SwitchToServer)
                }
            }
            is LocalApiServer.RemoteUiCommand.PlayOffline -> {
                val items = repository.itemsFlow.first()
                val completed = items.filter { it.statusEnum() == DownloadStatus.COMPLETED && !it.localUri.isNullOrBlank() }
                val files = repository.scanDownloadedFolder()
                val playable = when {
                    cmd.jobId != null -> {
                        val target = completed.firstOrNull { it.id == cmd.jobId }
                        val list = completed.map { it.toRemotePlayable() }
                        val idx = completed.indexOfFirst { it.id == cmd.jobId }
                        if (target != null && idx >= 0) list to idx else null
                    }
                    !cmd.fileName.isNullOrBlank() -> {
                        val idx = files.indexOfFirst { it.displayName.equals(cmd.fileName, ignoreCase = true) || it.displayName.contains(cmd.fileName, ignoreCase = true) }
                        if (idx >= 0) {
                            files.map { f ->
                                PlayableMediaItem(
                                    id = "file_${f.id}",
                                    title = f.displayName,
                                    subtitle = "${f.extension} · ${UrlParserAndCommandBuilder.formatBytes(f.sizeBytes)}",
                                    uri = f.uri,
                                    mimeType = f.mimeType,
                                    isShort = f.displayName.contains("short", ignoreCase = true),
                                    isAudio = f.isAudio,
                                    sizeBytes = f.sizeBytes
                                )
                            } to idx
                        } else {
                            null
                        }
                    }
                    completed.isNotEmpty() -> completed.map { it.toRemotePlayable() } to 0
                    files.isNotEmpty() -> files.map { f ->
                        PlayableMediaItem(
                            id = "file_${f.id}",
                            title = f.displayName,
                            subtitle = "${f.extension} · ${UrlParserAndCommandBuilder.formatBytes(f.sizeBytes)}",
                            uri = f.uri,
                            mimeType = f.mimeType,
                            isShort = f.displayName.contains("short", ignoreCase = true),
                            isAudio = f.isAudio,
                            sizeBytes = f.sizeBytes
                        )
                    } to 0
                    else -> null
                }
                if (playable != null) {
                    openPlayer(playable.first, playable.second)
                } else {
                    _events.emit(UiEvent.ShowMessage("No matching offline media found to play"))
                }
            }
            LocalApiServer.RemoteUiCommand.ClosePlayer -> closePlayer()
            is LocalApiServer.RemoteUiCommand.LoadUrlInFetch -> {
                _events.emit(UiEvent.SwitchToFetch)
                onUrlChanged(cmd.url)
                if (cmd.inspect) {
                    inspectCurrentUrl(allowAutoDownload = false)
                }
            }
            is LocalApiServer.RemoteUiCommand.Notify -> _events.emit(UiEvent.ShowMessage(cmd.message))
        }
    }

    private fun DownloadItemEntity.toRemotePlayable(): PlayableMediaItem {
        val isAudio = formatEnum() == DownloadFormat.MP3 || mimeType?.startsWith("audio/", ignoreCase = true) == true
        return PlayableMediaItem(
            id = "lib_$id",
            title = title,
            subtitle = "$author · ${formatEnum().extension.uppercase()}",
            uri = localUri.orEmpty(),
            mimeType = mimeType,
            isShort = linkTypeEnum() == LinkType.YOUTUBE_SHORT,
            isAudio = isAudio,
            sizeBytes = totalBytes,
            thumbnailUrl = thumbnailUrl
        )
    }

    fun refreshDownloadedFolder() {
        viewModelScope.launch {
            _isScanningFolder.value = true
            try {
                _folderFiles.value = repository.scanDownloadedFolder()
            } finally {
                _isScanningFolder.value = false
            }
        }
    }

    fun deleteDownloadedFile(file: LocalDownloadedFile) {
        viewModelScope.launch {
            val deleted = repository.deleteDownloadedFile(file)
            if (deleted) {
                _events.emit(UiEvent.ShowMessage("Deleted ${file.displayName}"))
                refreshDownloadedFolder()
            } else {
                _events.emit(UiEvent.ShowMessage("Could not delete ${file.displayName}"))
            }
        }
    }

    fun deleteDownloadedFiles(files: List<LocalDownloadedFile>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            val count = repository.deleteDownloadedFiles(files)
            _events.emit(
                UiEvent.ShowMessage(
                    if (count > 0) "Deleted $count file${if (count == 1) "" else "s"}"
                    else "Could not delete selected files"
                )
            )
            refreshDownloadedFolder()
        }
    }

    fun onUrlChanged(input: String) {
        val parsed = if (input.isNotBlank()) UrlParserAndCommandBuilder.parseLink(input) else null
        _fetchState.update {
            it.copy(
                urlInput = input,
                detectedLinkType = parsed?.linkType,
                inspectState = if (input.isBlank()) InspectUiState.Idle else it.inspectState
            )
        }
    }

    fun clearUrlInput() {
        _fetchState.update {
            it.copy(
                urlInput = "",
                detectedLinkType = null,
                inspectState = InspectUiState.Idle
            )
        }
    }

    fun handleIncomingSharedText(sharedText: String) {
        val extracted = UrlParserAndCommandBuilder.extractFirstUrl(sharedText) ?: sharedText.trim()
        if (extracted.isBlank()) return
        onUrlChanged(extracted)
        if (preferences.value.autoInspectOnShare) {
            inspectCurrentUrl(allowAutoDownload = true)
        }
    }

    /**
     * Handles cross-app API control deep links:
     * clipfetch://download?url=<encoded>&format=mp4|mp3&quality=best|1080|720|480&provider=<name>&key=<token>
     */
    fun handleDeepLink(uri: Uri) {
        viewModelScope.launch {
            val prefs = repository.preferencesFlow.first()
            if (!prefs.externalApiEnabled) {
                _events.emit(UiEvent.ShowMessage("External API Control is disabled in Server settings."))
                return@launch
            }
            if (prefs.externalApiKey.isNotBlank()) {
                val suppliedKey = uri.getQueryParameter("key").orEmpty()
                if (suppliedKey != prefs.externalApiKey) {
                    _events.emit(UiEvent.ShowMessage("Rejected external API request: invalid key."))
                    return@launch
                }
            }
            val targetUrl = uri.getQueryParameter("url").orEmpty().trim()
            if (targetUrl.isBlank()) {
                _events.emit(UiEvent.ShowMessage("External link missing 'url' parameter."))
                return@launch
            }
            val fmtParam = uri.getQueryParameter("format")?.lowercase()
            val format = if (fmtParam == "mp3" || fmtParam == "audio") DownloadFormat.MP3 else prefs.defaultFormat
            val qualityParam = uri.getQueryParameter("quality")?.lowercase()
            val quality = VideoQuality.entries.firstOrNull {
                it.keycutValue.equals(qualityParam, ignoreCase = true) ||
                    it.label.equals(qualityParam, ignoreCase = true)
            } ?: prefs.defaultQuality
            val provider = uri.getQueryParameter("provider")?.takeIf { it.isNotBlank() }

            val parsed = UrlParserAndCommandBuilder.parseLink(targetUrl)
            _fetchState.update {
                it.copy(
                    urlInput = targetUrl,
                    detectedLinkType = parsed?.linkType,
                    options = it.options.copy(
                        format = format,
                        quality = quality,
                        selectedProvider = provider
                    ),
                    inspectState = InspectUiState.Loading
                )
            }
            _events.emit(UiEvent.SwitchToFetch)

            val result = repository.inspectLink(targetUrl)
            result.fold(
                onSuccess = { media ->
                    _fetchState.update {
                        it.copy(
                            detectedLinkType = media.linkType,
                            inspectState = InspectUiState.Success(media)
                        )
                    }
                    if (prefs.externalApiAutoStart) {
                        val opts = _fetchState.value.options
                        if (prefs.skipWatchedVideos) {
                            val skipReason = repository.watchedSkipReason(media.canonicalUrl, media.originalUrl)
                            if (skipReason != null) {
                                _events.emit(UiEvent.ShowMessage(skipReason))
                                return@fold
                            }
                        }
                        if (prefs.skipDuplicateDownloads && isRapidDuplicateOrExisting(media.canonicalUrl, opts.format)) {
                            _events.emit(UiEvent.ShowMessage("Skipped duplicate — already downloading or saved"))
                            _events.emit(UiEvent.SwitchToLibrary)
                            return@fold
                        }
                        markAutoStarted(media.canonicalUrl, opts.format)
                        val waitingForWifi = prefs.wifiOnlyDownloads && !repository.isOnWifiOrUnmetered()
                        val canFreeDirect = prefs.freeDirectEnabled && repository.supportsFreeDirect(media.canonicalUrl)
                        val hasUpstream = repository.hasEnabledLocalProvider() || prefs.companionServerUrl.isNotBlank() || canFreeDirect
                        when {
                            media.linkType.isDirectMedia -> {
                                repository.startDirectDownload(media, opts)
                                _events.emit(
                                    UiEvent.ShowMessage(
                                        if (waitingForWifi) "Queued — waiting for Wi-Fi"
                                        else "Auto-started download — saving in app"
                                    )
                                )
                            }
                            hasUpstream -> {
                                repository.startRoutedDownload(media, opts, prefs.companionServerUrl, prefs.apiToken)
                                _events.emit(
                                    UiEvent.ShowMessage(
                                        if (waitingForWifi) "Queued — waiting for Wi-Fi"
                                        else "Auto-started download from external app"
                                    )
                                )
                            }
                            else -> {
                                repository.saveQueuedCliItem(media, opts)
                                _events.emit(UiEvent.ShowMessage("Saved link in ClipFetch queue"))
                            }
                        }
                        _events.emit(UiEvent.SwitchToLibrary)
                    } else {
                        _events.emit(UiEvent.ShowMessage("Loaded link from external app"))
                    }
                },
                onFailure = { ex ->
                    _fetchState.update {
                        it.copy(inspectState = InspectUiState.Error(ex.message ?: "Could not inspect external URL"))
                    }
                }
            )
        }
    }

    fun inspectCurrentUrl(allowAutoDownload: Boolean = false) {
        val raw = _fetchState.value.urlInput.trim()
        if (raw.isBlank()) {
            _fetchState.update {
                it.copy(inspectState = InspectUiState.Error("Paste a video, playlist, or direct media link first."))
            }
            return
        }
        if (_fetchState.value.inspectState is InspectUiState.Loading) return
        viewModelScope.launch {
            _fetchState.update { it.copy(inspectState = InspectUiState.Loading) }
            val result = repository.inspectLink(raw)
            result.fold(
                onSuccess = { media ->
                    val updatedOptions = if (media.linkType == LinkType.DIRECT_AUDIO) {
                        _fetchState.value.options.copy(format = DownloadFormat.MP3)
                    } else {
                        _fetchState.value.options
                    }
                    _fetchState.update {
                        it.copy(
                            detectedLinkType = media.linkType,
                            inspectState = InspectUiState.Success(media),
                            options = updatedOptions
                        )
                    }
                    val prefs = repository.preferencesFlow.first()
                    if (allowAutoDownload && prefs.autoDownloadAfterSelect) {
                        if (prefs.skipWatchedVideos) {
                            val skipReason = repository.watchedSkipReason(media.canonicalUrl, media.originalUrl)
                            if (skipReason != null) {
                                _events.emit(UiEvent.ShowMessage(skipReason))
                                return@fold
                            }
                        }
                        if (prefs.skipDuplicateDownloads && isRapidDuplicateOrExisting(media.canonicalUrl, updatedOptions.format)) {
                            _events.emit(UiEvent.ShowMessage("Already downloading or saved — duplicate skipped"))
                            return@fold
                        }
                        markAutoStarted(media.canonicalUrl, updatedOptions.format)
                        val waitingForWifi = prefs.wifiOnlyDownloads && !repository.isOnWifiOrUnmetered()
                        val canFreeDirect = prefs.freeDirectEnabled && repository.supportsFreeDirect(media.canonicalUrl)
                        val hasUpstream = repository.hasEnabledLocalProvider() || prefs.companionServerUrl.isNotBlank() || canFreeDirect
                        when {
                            media.linkType.isDirectMedia -> {
                                repository.startDirectDownload(media, updatedOptions)
                                _events.emit(
                                    UiEvent.ShowMessage(
                                        if (waitingForWifi) "Queued — waiting for Wi-Fi"
                                        else "Auto-started download — saving to Download/ClipFetch"
                                    )
                                )
                                _events.emit(UiEvent.SwitchToLibrary)
                            }
                            hasUpstream -> {
                                repository.startRoutedDownload(media, updatedOptions, prefs.companionServerUrl, prefs.apiToken)
                                _events.emit(
                                    UiEvent.ShowMessage(
                                        if (waitingForWifi) "Queued — waiting for Wi-Fi"
                                        else "Auto-started download in ClipFetch"
                                    )
                                )
                                _events.emit(UiEvent.SwitchToLibrary)
                            }
                            else -> {
                                repository.saveQueuedCliItem(media, updatedOptions)
                                _events.emit(UiEvent.ShowMessage("Saved in app queue. Connect a provider or KeyCut server to download automatically."))
                            }
                        }
                    }
                },
                onFailure = { ex ->
                    _fetchState.update {
                        it.copy(
                            inspectState = InspectUiState.Error(
                                ex.message ?: "Could not inspect this URL."
                            )
                        )
                    }
                }
            )
        }
    }

    fun updateFormat(format: DownloadFormat) {
        _fetchState.update { it.copy(options = it.options.copy(format = format)) }
    }

    fun updateQuality(quality: VideoQuality) {
        _fetchState.update { it.copy(options = it.options.copy(quality = quality)) }
    }

    fun updateSelectedProvider(providerName: String?) {
        _fetchState.update { it.copy(options = it.options.copy(selectedProvider = providerName)) }
    }

    fun updateIncludeSubtitles(enabled: Boolean) {
        _fetchState.update { it.copy(options = it.options.copy(includeSubtitles = enabled)) }
    }

    fun updateEmbedThumbnail(enabled: Boolean) {
        _fetchState.update { it.copy(options = it.options.copy(embedThumbnail = enabled)) }
    }

    fun updateNumberPlaylist(enabled: Boolean) {
        _fetchState.update { it.copy(options = it.options.copy(numberPlaylist = enabled)) }
    }

    fun updateMaxItems(maxItems: Int?) {
        _fetchState.update { it.copy(options = it.options.copy(maxItems = maxItems)) }
    }

    fun setBulkMode(enabled: Boolean) {
        _fetchState.update { it.copy(bulkMode = enabled) }
    }

    fun onBulkInputChanged(text: String) {
        val urls = UrlParserAndCommandBuilder.extractAllUrls(text)
        _fetchState.update { it.copy(bulkInput = text, bulkUrlsDetected = urls) }
    }

    fun setChannelTargetTab(tab: String) {
        _fetchState.update { it.copy(channelTargetTab = tab) }
    }

    fun startBulkDownload() {
        val state = _fetchState.value
        val urls = state.bulkUrlsDetected
        if (urls.isEmpty()) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Paste one or more video, Shorts, playlist, or channel URLs."))
            }
            return
        }
        val prefs = preferences.value
        val hasLocal = customProviders.value.any { it.enabled && repository.isProviderConfigured(it) }
        val hasDirect = urls.any { UrlParserAndCommandBuilder.parseLink(it)?.linkType?.isDirectMedia == true }
        val hasFreeYouTube = prefs.freeDirectEnabled && urls.any { repository.supportsFreeDirect(it) }
        if (!hasLocal && !hasDirect && !hasFreeYouTube && prefs.companionServerUrl.isBlank()) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Add an API key in Server -> Auto-Rotation Pool or enable Free Direct first."))
            }
            return
        }
        viewModelScope.launch {
            _fetchState.update { it.copy(isSubmittingAction = true) }
            try {
                val count = repository.startBulkBatch(
                    urls = urls,
                    channelTargetTab = state.channelTargetTab,
                    options = state.options,
                    serverUrl = prefs.companionServerUrl,
                    apiToken = prefs.apiToken,
                    skipDuplicates = prefs.skipDuplicateDownloads
                )
                val skipped = (urls.size - count).coerceAtLeast(0)
                val msg = when {
                    count == 0 && skipped > 0 -> "Skipped $skipped duplicate or watched link(s)"
                    skipped > 0 -> "Queued $count download(s) · skipped $skipped"
                    prefs.wifiOnlyDownloads && !repository.isOnWifiOrUnmetered() -> "Queued $count — waiting for Wi-Fi"
                    else -> "Queued $count bulk download(s)"
                }
                _events.emit(UiEvent.ShowMessage(msg))
                if (count > 0) _events.emit(UiEvent.SwitchToLibrary)
            } finally {
                _fetchState.update { it.copy(isSubmittingAction = false) }
            }
        }
    }

    fun saveBulkCliAndCopy() {
        val state = _fetchState.value
        val urls = state.bulkUrlsDetected
        if (urls.isEmpty()) return
        val normalized = urls.map { raw ->
            val parsed = UrlParserAndCommandBuilder.parseLink(raw)
            if (parsed != null && parsed.linkType.isBulkTarget && parsed.linkType != LinkType.YOUTUBE_PLAYLIST) {
                UrlParserAndCommandBuilder.normalizeChannelTab(parsed.canonicalUrl, state.channelTargetTab)
            } else {
                raw
            }
        }
        val cmd = UrlParserAndCommandBuilder.buildBulkCliCommand(normalized, state.options)
        viewModelScope.launch {
            val count = repository.saveBulkCliQueue(urls, state.channelTargetTab, state.options)
            _events.emit(UiEvent.CopyText("Bulk yt-dlp Script", cmd))
            _events.emit(UiEvent.ShowMessage("Saved $count item(s) & copied bulk command"))
        }
    }

    fun startDirectDownload() {
        val media = (_fetchState.value.inspectState as? InspectUiState.Success)?.media ?: return
        val options = _fetchState.value.options
        val prefs = preferences.value
        viewModelScope.launch {
            if (prefs.skipWatchedVideos) {
                val skipReason = repository.watchedSkipReason(media.canonicalUrl, media.originalUrl)
                if (skipReason != null) {
                    _events.emit(UiEvent.ShowMessage(skipReason))
                    return@launch
                }
            }
            _fetchState.update { it.copy(isSubmittingAction = true) }
            try {
                val waitingForWifi = prefs.wifiOnlyDownloads && !repository.isOnWifiOrUnmetered()
                repository.startDirectDownload(media, options)
                _events.emit(
                    UiEvent.ShowMessage(
                        if (waitingForWifi) "Queued — waiting for Wi-Fi"
                        else "Download started — saving to Download/ClipFetch"
                    )
                )
                _events.emit(UiEvent.SwitchToLibrary)
            } finally {
                _fetchState.update { it.copy(isSubmittingAction = false) }
            }
        }
    }

    fun startKeyCutDownload(forceFreeDirect: Boolean = false) {
        val media = (_fetchState.value.inspectState as? InspectUiState.Success)?.media ?: return
        val prefs = preferences.value
        val options = if (forceFreeDirect) {
            _fetchState.value.options.copy(selectedProvider = FreeYouTubeExtractor.PROVIDER_NAME)
        } else {
            _fetchState.value.options
        }
        val canFreeDirect = (forceFreeDirect || prefs.freeDirectEnabled) && repository.supportsFreeDirect(media.canonicalUrl)
        val canRouteLocally = canFreeDirect ||
            repository.getMatchingLocalProviders(media.canonicalUrl, customProviders.value).isNotEmpty() ||
            (!options.selectedProvider.isNullOrBlank() && customProviders.value.any { it.name == options.selectedProvider && it.enabled })
        if (!canRouteLocally && prefs.companionServerUrl.isBlank()) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Add a custom provider, enable Free Direct, or configure KeyCut in the Server tab."))
            }
            return
        }
        viewModelScope.launch {
            if (prefs.skipWatchedVideos) {
                val skipReason = repository.watchedSkipReason(media.canonicalUrl, media.originalUrl)
                if (skipReason != null) {
                    _events.emit(UiEvent.ShowMessage(skipReason))
                    return@launch
                }
            }
            _fetchState.update { it.copy(isSubmittingAction = true) }
            try {
                val waitingForWifi = prefs.wifiOnlyDownloads && !repository.isOnWifiOrUnmetered()
                repository.startRoutedDownload(
                    media = media,
                    options = options,
                    serverUrl = prefs.companionServerUrl,
                    apiToken = prefs.apiToken
                )
                val target = options.selectedProvider
                    ?: if (prefs.autoRotateOnFail) "auto-rotate pool" else "KeyCut"
                _events.emit(
                    UiEvent.ShowMessage(
                        if (waitingForWifi) "Queued — waiting for Wi-Fi"
                        else "Queued via $target"
                    )
                )
                _events.emit(UiEvent.SwitchToLibrary)
            } finally {
                _fetchState.update { it.copy(isSubmittingAction = false) }
            }
        }
    }

    fun saveToCliQueueAndCopy() {
        val media = (_fetchState.value.inspectState as? InspectUiState.Success)?.media ?: return
        val options = _fetchState.value.options
        val cmd = UrlParserAndCommandBuilder.buildKeyCutCliCommand(media.canonicalUrl, options)
        viewModelScope.launch {
            repository.saveQueuedCliItem(media, options)
            _events.emit(UiEvent.CopyText("KeyCut Command", cmd))
            _events.emit(UiEvent.ShowMessage("Saved to queue & copied command"))
        }
    }

    fun copyArbitraryText(label: String, text: String) {
        viewModelScope.launch {
            _events.emit(UiEvent.CopyText(label, text))
        }
    }

    fun setLibraryFilter(filter: LibraryFilter) {
        _libraryFilter.value = filter
    }

    fun setLibrarySearch(query: String) {
        _librarySearch.value = query
    }

    fun selectDetailItem(itemId: Long?) {
        _selectedDetailItemId.value = itemId
    }

    fun pauseItem(itemId: Long) {
        repository.pauseItem(itemId)
        viewModelScope.launch {
            _events.emit(UiEvent.ShowMessage("Download paused"))
        }
    }

    fun pauseAllDownloads() {
        viewModelScope.launch {
            val count = repository.pauseAllActive()
            _events.emit(
                UiEvent.ShowMessage(
                    if (count > 0) "Paused $count active download${if (count == 1) "" else "s"}"
                    else "No active downloads to pause"
                )
            )
        }
    }

    fun pauseItems(ids: Set<Long>) {
        if (ids.isEmpty()) return
        val activeIds = libraryItems.value
            .filter { it.id in ids && it.statusEnum().isActive }
            .map { it.id }
        activeIds.forEach { repository.pauseItem(it) }
        viewModelScope.launch {
            _events.emit(
                UiEvent.ShowMessage(
                    if (activeIds.isNotEmpty()) "Paused ${activeIds.size} download${if (activeIds.size == 1) "" else "s"}"
                    else "No active downloads selected"
                )
            )
        }
    }

    fun resumeItem(item: DownloadItemEntity) {
        val prefs = preferences.value
        viewModelScope.launch {
            val started = repository.resumeItem(item, prefs.companionServerUrl, prefs.apiToken)
            _events.emit(
                UiEvent.ShowMessage(
                    if (started) "Resuming ${item.title}"
                    else "Waiting for Wi-Fi to resume"
                )
            )
        }
    }

    fun resumeAllPaused() {
        val prefs = preferences.value
        viewModelScope.launch {
            if (prefs.wifiOnlyDownloads && !repository.isOnWifiOrUnmetered()) {
                _events.emit(UiEvent.ShowMessage("Connect to Wi-Fi or turn off Wi-Fi only to resume"))
                return@launch
            }
            val count = repository.resumeAllPaused(prefs.companionServerUrl, prefs.apiToken)
            _events.emit(
                UiEvent.ShowMessage(
                    if (count > 0) "Resuming $count paused download${if (count == 1) "" else "s"}"
                    else "No paused downloads to resume"
                )
            )
        }
    }

    fun resumeItems(ids: Set<Long>) {
        if (ids.isEmpty()) return
        val prefs = preferences.value
        viewModelScope.launch {
            if (prefs.wifiOnlyDownloads && !repository.isOnWifiOrUnmetered()) {
                _events.emit(UiEvent.ShowMessage("Connect to Wi-Fi or turn off Wi-Fi only to resume"))
                return@launch
            }
            val candidates = libraryItems.value.filter {
                it.id in ids && (it.statusEnum() == DownloadStatus.PAUSED ||
                    it.statusEnum() == DownloadStatus.FAILED ||
                    it.statusEnum() == DownloadStatus.CANCELLED)
            }
            candidates.forEach { item ->
                if (item.statusEnum() == DownloadStatus.PAUSED) {
                    repository.resumeItem(item, prefs.companionServerUrl, prefs.apiToken)
                } else {
                    repository.retryItem(item, prefs.companionServerUrl, prefs.apiToken)
                }
            }
            _events.emit(
                UiEvent.ShowMessage(
                    if (candidates.isNotEmpty()) "Resumed ${candidates.size} item${if (candidates.size == 1) "" else "s"}"
                    else "No paused or failed items selected"
                )
            )
        }
    }

    fun cancelItem(itemId: Long) {
        repository.cancelItem(itemId)
        viewModelScope.launch {
            _events.emit(UiEvent.ShowMessage("Download cancelled"))
        }
    }

    fun cancelAllDownloads() {
        viewModelScope.launch {
            val count = repository.cancelAllActive()
            _events.emit(
                UiEvent.ShowMessage(
                    if (count > 0) "Cancelled $count active download${if (count == 1) "" else "s"}"
                    else "No active downloads to cancel"
                )
            )
        }
    }

    fun retryAllFailed() {
        val prefs = preferences.value
        viewModelScope.launch {
            val count = repository.retryAllFailed(prefs.companionServerUrl, prefs.apiToken)
            _events.emit(
                UiEvent.ShowMessage(
                    if (count > 0) "Retrying $count failed download${if (count == 1) "" else "s"}"
                    else "No failed downloads to retry"
                )
            )
        }
    }

    fun retryItem(item: DownloadItemEntity) {
        val prefs = preferences.value
        val linkType = LinkType.entries.firstOrNull { it.name == item.linkType } ?: LinkType.UNKNOWN
        val hasLocal = repository.getMatchingLocalProviders(item.canonicalUrl, customProviders.value).isNotEmpty()
        val hasFreeDirect = prefs.freeDirectEnabled && repository.supportsFreeDirect(item.canonicalUrl)
        if (!linkType.isDirectMedia && !hasLocal && !hasFreeDirect && prefs.companionServerUrl.isBlank()) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Add a local provider, enable Free Direct, or configure KeyCut first."))
            }
            return
        }
        viewModelScope.launch {
            repository.retryItem(item, prefs.companionServerUrl, prefs.apiToken)
            _events.emit(UiEvent.ShowMessage("Retrying ${item.title}"))
        }
    }

    fun retryItemFreeDirect(item: DownloadItemEntity) {
        if (!repository.supportsFreeDirect(item.canonicalUrl)) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Free Direct supports YouTube videos and Shorts. Opening Free Web instead."))
            }
            return
        }
        viewModelScope.launch {
            repository.retryItemWithFreeDirect(item)
            _events.emit(UiEvent.ShowMessage("Trying Free Direct (No Key) for ${item.title}"))
        }
    }

    fun sendQueuedItemToKeyCut(item: DownloadItemEntity) {
        val prefs = preferences.value
        val hasLocal = repository.getMatchingLocalProviders(item.canonicalUrl, customProviders.value).isNotEmpty()
        val hasFreeDirect = prefs.freeDirectEnabled && repository.supportsFreeDirect(item.canonicalUrl)
        if (!hasLocal && !hasFreeDirect && prefs.companionServerUrl.isBlank()) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Add a local provider, enable Free Direct, or configure KeyCut first."))
            }
            return
        }
        viewModelScope.launch {
            repository.sendExistingToKeyCut(item, prefs.companionServerUrl, prefs.apiToken)
            _events.emit(UiEvent.ShowMessage("Queued download"))
        }
    }

    fun deleteItem(itemId: Long) {
        viewModelScope.launch {
            if (_selectedDetailItemId.value == itemId) {
                _selectedDetailItemId.value = null
            }
            repository.deleteItem(itemId)
            _events.emit(UiEvent.ShowMessage("Removed from library"))
        }
    }

    fun deleteItems(ids: Set<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            if (_selectedDetailItemId.value in ids) {
                _selectedDetailItemId.value = null
            }
            repository.deleteItems(ids)
            _events.emit(UiEvent.ShowMessage("Deleted ${ids.size} item${if (ids.size == 1) "" else "s"}"))
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            _selectedDetailItemId.value = null
            repository.clearAll()
            _events.emit(UiEvent.ShowMessage("Library cleared"))
        }
    }

    fun saveAndTestServer(serverUrl: String, apiToken: String) {
        viewModelScope.launch {
            repository.saveServerConfig(serverUrl, apiToken)
            testServerConnection(serverUrl, apiToken, silent = false)
        }
    }

    fun testServerConnection(serverUrl: String, apiToken: String, silent: Boolean = false) {
        viewModelScope.launch {
            if (serverUrl.isBlank()) {
                _serverHealth.value = ServerHealth(
                    state = ServerHealthState.UNCONFIGURED,
                    message = "No KeyCut server configured"
                )
                return@launch
            }
            _serverHealth.value = ServerHealth(
                state = ServerHealthState.CHECKING,
                message = "Checking KeyCut /api/v1/health..."
            )
            val health = repository.checkServerHealth(serverUrl, apiToken)
            _serverHealth.value = health
            if (!silent) {
                _events.emit(UiEvent.ShowMessage(health.message))
            }
        }
    }

    fun reloadRemoteProviders() {
        val prefs = preferences.value
        if (prefs.companionServerUrl.isBlank()) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Configure your KeyCut server URL first."))
            }
            return
        }
        viewModelScope.launch {
            val res = repository.reloadRemoteProviders(prefs.companionServerUrl, prefs.apiToken)
            res.fold(
                onSuccess = { dto ->
                    _events.emit(UiEvent.ShowMessage("Reloaded ${dto.loaded} server provider(s)"))
                    testServerConnection(prefs.companionServerUrl, prefs.apiToken, silent = true)
                },
                onFailure = { ex ->
                    _events.emit(UiEvent.ShowMessage(ex.message ?: "Provider reload failed"))
                }
            )
        }
    }

    fun saveLocalProvider(provider: CustomProviderEntity) {
        viewModelScope.launch {
            repository.upsertLocalProvider(provider)
            _events.emit(UiEvent.ShowMessage("Saved provider '${provider.name}'"))
        }
    }

    fun updateLocalProvider(provider: CustomProviderEntity) {
        viewModelScope.launch {
            repository.updateLocalProvider(provider)
            _events.emit(UiEvent.ShowMessage("Updated '${provider.name}'"))
        }
    }

    fun saveProviderApiKey(id: Long, name: String, apiKey: String) {
        viewModelScope.launch {
            repository.updateProviderApiKey(id, apiKey)
            _events.emit(
                UiEvent.ShowMessage(
                    if (apiKey.isBlank()) "Cleared API key for $name"
                    else "Saved API key for $name"
                )
            )
        }
    }

    fun resetProviderUsage(id: Long, name: String) {
        viewModelScope.launch {
            repository.resetProviderUsage(id)
            _events.emit(UiEvent.ShowMessage("Reset usage stats for $name"))
        }
    }

    fun restoreDefaultProviders() {
        viewModelScope.launch {
            val restored = repository.restoreDefaultProviders()
            _events.emit(
                UiEvent.ShowMessage(
                    if (restored > 0) "Restored $restored default API${if (restored == 1) "" else "s"}"
                    else "All default APIs are already present"
                )
            )
        }
    }

    fun checkProvider(provider: CustomProviderEntity) {
        if (_checkingProviderIds.value.contains(provider.id)) return
        viewModelScope.launch {
            _checkingProviderIds.update { it + provider.id }
            try {
                val res = repository.checkProvider(provider)
                _events.emit(UiEvent.ShowMessage(res.message))
            } finally {
                _checkingProviderIds.update { it - provider.id }
            }
        }
    }

    fun checkAllProviders() {
        if (_isCheckingAllProviders.value) return
        viewModelScope.launch {
            val list = repository.getLocalProvidersSnapshot()
            if (list.isEmpty()) {
                _events.emit(UiEvent.ShowMessage("No APIs configured to check."))
                return@launch
            }
            _isCheckingAllProviders.value = true
            var healthy = 0
            var needsKey = 0
            var errors = 0
            try {
                list.forEach { provider ->
                    _checkingProviderIds.update { it + provider.id }
                    try {
                        val res = repository.checkProvider(provider)
                        when {
                            res.ok -> healthy++
                            res.statusLabel == "Key needed" -> needsKey++
                            else -> errors++
                        }
                    } finally {
                        _checkingProviderIds.update { it - provider.id }
                    }
                }
                _events.emit(
                    UiEvent.ShowMessage(
                        "API check: $healthy ready · $needsKey need key · $errors error${if (errors == 1) "" else "s"}"
                    )
                )
            } finally {
                _isCheckingAllProviders.value = false
            }
        }
    }

    fun setLocalProviderEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            repository.setLocalProviderEnabled(id, enabled)
        }
    }

    fun deleteLocalProvider(id: Long, name: String) {
        viewModelScope.launch {
            repository.deleteLocalProvider(id)
            if (_fetchState.value.options.selectedProvider == name) {
                _fetchState.update { it.copy(options = it.options.copy(selectedProvider = null)) }
            }
            _events.emit(UiEvent.ShowMessage("Deleted provider '$name'"))
        }
    }

    fun resetAllProviderHealth() {
        viewModelScope.launch {
            repository.resetAllProviderHealth()
            _events.emit(UiEvent.ShowMessage("Cleared all provider cooldowns & failure counts"))
        }
    }

    fun importProvidersJson(rawJson: String) {
        viewModelScope.launch {
            val res = repository.importProvidersJson(rawJson)
            res.fold(
                onSuccess = { count ->
                    _events.emit(UiEvent.ShowMessage("Imported $count custom provider(s)"))
                },
                onFailure = { ex ->
                    _events.emit(UiEvent.ShowMessage("Import error: ${ex.message}"))
                }
            )
        }
    }

    fun exportProvidersJson() {
        viewModelScope.launch {
            val json = repository.exportProvidersJson()
            _events.emit(UiEvent.CopyText("providers.json", json))
        }
    }

    fun saveAutoRotateOnFail(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.saveAutoRotateOnFail(enabled) }
    }

    fun saveRotationCooldownSeconds(seconds: Int) {
        viewModelScope.launch { preferencesRepository.saveRotationCooldownSeconds(seconds) }
    }

    fun saveExternalApiEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.saveExternalApiEnabled(enabled) }
    }

    fun saveExternalApiAutoStart(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.saveExternalApiAutoStart(enabled) }
    }

    fun saveExternalApiKey(key: String) {
        viewModelScope.launch {
            preferencesRepository.saveExternalApiKey(key)
            _events.emit(UiEvent.ShowMessage("API control key saved"))
        }
    }

    fun saveAutoDownloadAfterSelect(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.saveAutoDownloadAfterSelect(enabled)
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) "Auto-download enabled after selecting a link"
                    else "Auto-download paused — manual start mode"
                )
            )
        }
    }

    fun generateExternalApiKey() {
        val newKey = "kc_" + UUID.randomUUID().toString().replace("-", "").take(20)
        viewModelScope.launch {
            preferencesRepository.saveExternalApiKey(newKey)
            _events.emit(UiEvent.CopyText("API Control Key", newKey))
        }
    }

    fun setLocalApiServerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.saveLocalApiServerEnabled(enabled)
            val prefs = repository.preferencesFlow.first()
            if (enabled) {
                val res = withContext(Dispatchers.IO) {
                    localApiServer.start(prefs.localApiServerPort, prefs.localApiServerAllowLan)
                }
                res.fold(
                    onSuccess = { boundPort ->
                        _events.emit(UiEvent.ShowMessage("Local API running at http://127.0.0.1:$boundPort"))
                    },
                    onFailure = { ex ->
                        _events.emit(UiEvent.ShowMessage("Could not start Local API: ${ex.message}"))
                    }
                )
            } else {
                withContext(Dispatchers.IO) {
                    localApiServer.stop()
                }
                _events.emit(UiEvent.ShowMessage("Local API server stopped"))
            }
        }
    }

    fun restartLocalApiServer(portInput: String, allowLan: Boolean) {
        val port = portInput.trim().toIntOrNull()
        if (port == null || port !in 1024..65535) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Enter a valid port between 1024 and 65535."))
            }
            return
        }
        viewModelScope.launch {
            preferencesRepository.saveLocalApiServerPort(port)
            preferencesRepository.saveLocalApiServerAllowLan(allowLan)
            preferencesRepository.saveLocalApiServerEnabled(true)
            val res = withContext(Dispatchers.IO) {
                localApiServer.start(port, allowLan)
            }
            res.fold(
                onSuccess = { boundPort ->
                    val scopeLabel = if (allowLan) "0.0.0.0" else "127.0.0.1"
                    _events.emit(UiEvent.ShowMessage("Local API listening on $scopeLabel:$boundPort"))
                },
                onFailure = { ex ->
                    _events.emit(UiEvent.ShowMessage("Bind error: ${ex.message}"))
                }
            )
        }
    }

    fun setLocalApiAllowLan(allowLan: Boolean) {
        viewModelScope.launch {
            preferencesRepository.saveLocalApiServerAllowLan(allowLan)
            val prefs = repository.preferencesFlow.first()
            if (prefs.localApiServerEnabled) {
                withContext(Dispatchers.IO) {
                    localApiServer.start(prefs.localApiServerPort, allowLan)
                }
            }
        }
    }

    fun saveFreeDirectEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.saveFreeDirectEnabled(enabled)
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) "Free Direct YouTube fallback enabled (no API key needed)"
                    else "Free Direct YouTube fallback disabled"
                )
            )
        }
    }

    fun saveSkipDuplicateDownloads(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.saveSkipDuplicateDownloads(enabled)
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) "Duplicate auto-downloads will be skipped"
                    else "Duplicate downloads allowed"
                )
            )
        }
    }

    fun saveSkipWatchedVideos(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.saveSkipWatchedVideos(enabled)
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) "Watching and watched videos will be skipped"
                    else "Watching and watched videos allowed to download"
                )
            )
        }
    }

    fun saveWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.saveWifiOnlyDownloads(enabled)
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) "Downloads will wait for Wi-Fi"
                    else "Downloads allowed on Wi-Fi or mobile data"
                )
            )
        }
    }

    private suspend fun isRapidDuplicateOrExisting(canonicalUrl: String, format: DownloadFormat): Boolean {
        val key = "${canonicalUrl.trim().lowercase()}|${format.name}"
        val now = System.currentTimeMillis()
        if (key == lastAutoStartedKey && (now - lastAutoStartedAtMs) < 4_000L) {
            return true
        }
        return repository.findDuplicateDownload(canonicalUrl, format) != null
    }

    private fun markAutoStarted(canonicalUrl: String, format: DownloadFormat) {
        lastAutoStartedKey = "${canonicalUrl.trim().lowercase()}|${format.name}"
        lastAutoStartedAtMs = System.currentTimeMillis()
    }

    fun saveDefaultFormat(format: DownloadFormat) {
        viewModelScope.launch {
            preferencesRepository.saveDefaultFormat(format)
            _fetchState.update { it.copy(options = it.options.copy(format = format)) }
        }
    }

    fun saveDefaultQuality(quality: VideoQuality) {
        viewModelScope.launch {
            preferencesRepository.saveDefaultQuality(quality)
            _fetchState.update { it.copy(options = it.options.copy(quality = quality)) }
        }
    }

    fun saveDefaultSubtitles(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.saveDefaultSubtitles(enabled) }
    }

    fun saveDefaultEmbedThumbnail(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.saveDefaultEmbedThumbnail(enabled) }
    }

    fun saveDefaultNumberPlaylist(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.saveDefaultNumberPlaylist(enabled) }
    }

    fun saveAutoInspectOnShare(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.saveAutoInspectOnShare(enabled) }
    }

    fun saveThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.saveThemeMode(mode) }
    }

    companion object {
        fun factory(
            repository: DownloadRepository,
            preferencesRepository: PreferencesRepository,
            localApiServer: LocalApiServer
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ClipFetchViewModel(repository, preferencesRepository, localApiServer) as T
            }
        }
    }
}

fun DownloadItemEntity.statusEnum(): DownloadStatus =
    DownloadStatus.entries.firstOrNull { it.name == status } ?: DownloadStatus.QUEUED_CLI

fun DownloadItemEntity.linkTypeEnum(): LinkType =
    LinkType.entries.firstOrNull { it.name == linkType } ?: LinkType.UNKNOWN

fun DownloadItemEntity.formatEnum(): DownloadFormat =
    DownloadFormat.entries.firstOrNull { it.name == format } ?: DownloadFormat.MP4

fun DownloadItemEntity.qualityEnum(): VideoQuality =
    VideoQuality.entries.firstOrNull { it.name == quality } ?: VideoQuality.BEST
