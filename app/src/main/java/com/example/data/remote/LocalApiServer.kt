package com.example.data.remote

import com.example.data.DownloadRepository
import com.example.data.local.DownloadItemEntity
import com.example.data.model.AppPreferences
import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadOptions
import com.example.data.model.DownloadStatus
import com.example.data.model.LocalApiServerStatus
import com.example.data.model.VideoQuality
import com.example.domain.UrlParserAndCommandBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Built-in localhost HTTP API server so external apps (YouTube share scripts, Termux,
 * Tasker, MacroDroid, browser tools, or local dashboards) can connect to ClipFetch directly
 * at http://127.0.0.1:<port>/api/v1/ to trigger downloads, save media into Download/ClipFetch,
 * inspect links, check job progress, and stream saved files.
 */
class LocalApiServer(
    private val repository: DownloadRepository
) {
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        _status.update { it.copy(lastError = throwable.message ?: "Server coroutine error") }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val requestCounter = AtomicInteger(0)

    private val _status = MutableStateFlow(LocalApiServerStatus())
    val status: StateFlow<LocalApiServerStatus> = _status.asStateFlow()

    @Synchronized
    fun start(
        port: Int = AppPreferences.DEFAULT_LOCAL_API_PORT,
        allowLan: Boolean = false
    ): Result<Int> {
        stop()
        val bindHost = if (allowLan) "0.0.0.0" else "127.0.0.1"
        return runCatching {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(InetAddress.getByName(bindHost), port), 32)
            val boundPort = socket.localPort
            serverSocket = socket

            _status.value = LocalApiServerStatus(
                running = true,
                host = bindHost,
                port = boundPort,
                allowLan = allowLan,
                requestsServed = requestCounter.get(),
                lastRequestSummary = null,
                lastError = null
            )

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: SocketException) {
                        break
                    } catch (ex: Exception) {
                        _status.update { it.copy(lastError = ex.message) }
                        continue
                    }
                    launch {
                        handleClient(client)
                    }
                }
            }
            boundPort
        }.onFailure { ex ->
            _status.value = LocalApiServerStatus(
                running = false,
                host = bindHost,
                port = port,
                allowLan = allowLan,
                requestsServed = requestCounter.get(),
                lastError = ex.message ?: "Failed to bind port $port"
            )
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _status.update { it.copy(running = false) }
    }

    private suspend fun handleClient(socket: Socket) {
        try {
            socket.use { client ->
                client.soTimeout = 15_000
                val input = BufferedInputStream(client.getInputStream())
                val output = BufferedOutputStream(client.getOutputStream())
                val req = readHttpRequest(input) ?: return

                if (req.method == "OPTIONS") {
                    writeEmpty(output, 204, "No Content")
                    recordRequest(req.method, req.path, 204)
                    return
                }

                val prefs = repository.preferencesFlow.first()
                val responseCode = try {
                    routeRequest(req, prefs, output)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (ex: Exception) {
                    runCatching {
                        writeJson(
                            output = output,
                            status = 500,
                            reason = "Internal Server Error",
                            json = JSONObject()
                                .put("ok", false)
                                .put("error", ex.message ?: "Unexpected server error")
                        )
                    }
                    500
                }
                recordRequest(req.method, req.path, responseCode)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Client disconnected, timed out, or closed stream early.
        }
    }

    private suspend fun routeRequest(
        req: ParsedHttpRequest,
        prefs: AppPreferences,
        output: OutputStream
    ): Int {
        val path = req.path.trimEnd('/').ifBlank { "/" }

        // Public discovery & health endpoints
        if (req.method == "GET" && path == "/") {
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("app", "ClipFetch")
                    .put("service", "ClipFetch Localhost API")
                    .put("version", "1.0")
                    .put("save_folder", repository.folderDisplayPath)
                    .put("auth_required", prefs.externalApiKey.isNotBlank())
                    .put(
                        "endpoints",
                        JSONArray()
                            .put("GET /api/v1/health")
                            .put("GET /api/v1/status")
                            .put("POST /api/v1/control")
                            .put("GET /api/v1/inspect?url=https://youtu.be/VIDEO_ID")
                            .put("POST /api/v1/download")
                            .put("POST /api/v1/youtube")
                            .put("GET /api/v1/download?url=...&format=mp4|mp3&quality=best|1080|720|480")
                            .put("GET /api/v1/jobs")
                            .put("GET /api/v1/jobs/{id}")
                            .put("POST /api/v1/jobs/{id}/cancel")
                            .put("POST /api/v1/jobs/{id}/retry")
                            .put("DELETE /api/v1/jobs/{id}")
                            .put("GET /api/v1/files")
                            .put("GET /api/v1/files/{filename}")
                            .put("GET /api/v1/providers")
                    )
            )
            return 200
        }

        if (req.method == "GET" && path == "/api/v1/health") {
            val items = repository.itemsFlow.first()
            val files = repository.scanDownloadedFolder()
            val current = _status.value
            val activeCount = items.count { item ->
                DownloadStatus.entries.firstOrNull { it.name == item.status }?.isActive == true
            }
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("app", "ClipFetch")
                    .put("version", "1.0")
                    .put("running", current.running)
                    .put("base_url", current.baseUrl)
                    .put("port", current.port)
                    .put("lan_enabled", current.allowLan)
                    .put("auth_required", prefs.externalApiKey.isNotBlank())
                    .put("save_folder", repository.folderDisplayPath)
                    .put("requests_served", requestCounter.get())
                    .put("active_downloads", activeCount)
                    .put("saved_files", files.size)
            )
            return 200
        }

        // Gate all non-health endpoints behind API key if configured
        if (!isAuthorized(req, prefs.externalApiKey)) {
            writeJson(
                output = output,
                status = 401,
                reason = "Unauthorized",
                json = JSONObject()
                    .put("ok", false)
                    .put("error", "Missing or invalid API key. Pass Authorization: Bearer <key>, X-API-Key, or ?key=.")
            )
            return 401
        }

        if (req.method == "GET" && path == "/api/v1/inspect") {
            val url = req.queryParams["url"].orEmpty().trim()
            if (url.isBlank()) {
                return badRequest(output, "Query parameter 'url' is required.")
            }
            val result = repository.inspectLink(url)
            return result.fold(
                onSuccess = { media ->
                    writeJson(
                        output = output,
                        status = 200,
                        reason = "OK",
                        json = JSONObject()
                            .put("ok", true)
                            .put("original_url", media.originalUrl)
                            .put("canonical_url", media.canonicalUrl)
                            .put("title", media.title)
                            .put("author", media.author)
                            .put("thumbnail_url", media.thumbnailUrl)
                            .put("link_type", media.linkType.name)
                            .put("is_youtube", media.linkType.isYouTube)
                            .put("is_bulk", media.linkType.isBulkTarget)
                            .put("content_length_bytes", media.contentLengthBytes)
                            .put("mime_type", media.mimeType)
                    )
                    200
                },
                onFailure = { ex ->
                    writeJson(
                        output = output,
                        status = 422,
                        reason = "Unprocessable Entity",
                        json = JSONObject()
                            .put("ok", false)
                            .put("error", ex.message ?: "Unable to inspect URL")
                    )
                    422
                }
            )
        }

        if (req.method == "GET" && path == "/api/v1/status") {
            val items = repository.itemsFlow.first()
            val files = repository.scanDownloadedFolder()
            val activeCount = items.count { item ->
                DownloadStatus.entries.firstOrNull { it.name == item.status }?.isActive == true
            }
            val queuedCount = items.count { it.status == DownloadStatus.QUEUED_CLI.name }
            val completedCount = items.count { it.status == DownloadStatus.COMPLETED.name }
            val failedCount = items.count { it.status == DownloadStatus.FAILED.name }
            val hasUpstream = repository.hasEnabledLocalProvider() || prefs.companionServerUrl.isNotBlank()
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("base_url", _status.value.baseUrl)
                    .put("auto_download_after_select", prefs.autoDownloadAfterSelect)
                    .put("external_api_auto_start", prefs.externalApiAutoStart)
                    .put("default_format", prefs.defaultFormat.extension)
                    .put("default_quality", prefs.defaultQuality.keycutValue)
                    .put("upstream_ready", hasUpstream)
                    .put("save_folder", repository.folderDisplayPath)
                    .put("active_downloads", activeCount)
                    .put("queued_in_app", queuedCount)
                    .put("completed_downloads", completedCount)
                    .put("failed_downloads", failedCount)
                    .put("saved_files", files.size)
            )
            return 200
        }

        if (req.method == "POST" && path == "/api/v1/control") {
            return handleRemoteControl(req, prefs, output)
        }

        if ((req.method == "POST" && (path == "/api/v1/download" || path == "/api/v1/youtube")) ||
            (req.method == "GET" && path == "/api/v1/download")
        ) {
            return handleDownloadTrigger(req, prefs, output)
        }

        if (req.method == "GET" && path == "/api/v1/jobs") {
            val items = repository.itemsFlow.first()
            val arr = JSONArray()
            items.take(100).forEach { arr.put(it.toJson()) }
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("count", arr.length())
                    .put("jobs", arr)
            )
            return 200
        }

        if (req.method == "GET" && path.startsWith("/api/v1/jobs/")) {
            val id = path.removePrefix("/api/v1/jobs/").toLongOrNull()
                ?: return badRequest(output, "Invalid job ID.")
            val item = repository.getItemById(id)
                ?: return notFound(output, "Job $id not found.")
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("job", item.toJson())
            )
            return 200
        }

        if (req.method == "POST" && path.startsWith("/api/v1/jobs/") && path.endsWith("/cancel")) {
            val idPart = path.removePrefix("/api/v1/jobs/").removeSuffix("/cancel")
            val id = idPart.toLongOrNull() ?: return badRequest(output, "Invalid job ID.")
            repository.cancelItem(id)
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("job_id", id)
                    .put("status", DownloadStatus.CANCELLED.name)
            )
            return 200
        }

        if (req.method == "POST" && path.startsWith("/api/v1/jobs/") && path.endsWith("/retry")) {
            val idPart = path.removePrefix("/api/v1/jobs/").removeSuffix("/retry")
            val id = idPart.toLongOrNull() ?: return badRequest(output, "Invalid job ID.")
            val item = repository.getItemById(id) ?: return notFound(output, "Job $id not found.")
            repository.retryItem(item, prefs.companionServerUrl, prefs.apiToken)
            writeJson(
                output = output,
                status = 202,
                reason = "Accepted",
                json = JSONObject()
                    .put("ok", true)
                    .put("job_id", id)
                    .put("status", "retrying")
            )
            return 202
        }

        if (req.method == "DELETE" && path.startsWith("/api/v1/jobs/")) {
            val id = path.removePrefix("/api/v1/jobs/").toLongOrNull()
                ?: return badRequest(output, "Invalid job ID.")
            repository.deleteItem(id)
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("deleted_job_id", id)
            )
            return 200
        }

        if (req.method == "GET" && path == "/api/v1/files") {
            val files = repository.scanDownloadedFolder()
            val arr = JSONArray()
            val baseUrl = _status.value.baseUrl
            files.forEach { file ->
                val encoded = URLEncoder.encode(file.displayName, StandardCharsets.UTF_8.name())
                    .replace("+", "%20")
                arr.put(
                    JSONObject()
                        .put("name", file.displayName)
                        .put("size_bytes", file.sizeBytes)
                        .put("mime_type", file.mimeType)
                        .put("extension", file.extension)
                        .put("is_audio", file.isAudio)
                        .put("modified_ms", file.dateModifiedMs)
                        .put("download_url", "$baseUrl/api/v1/files/$encoded")
                )
            }
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("folder", repository.folderDisplayPath)
                    .put("count", arr.length())
                    .put("files", arr)
            )
            return 200
        }

        if (req.method == "GET" && path.startsWith("/api/v1/files/")) {
            val encodedName = path.removePrefix("/api/v1/files/")
            val requestedName = URLDecoder.decode(encodedName, StandardCharsets.UTF_8.name())
            if (requestedName.isBlank() || requestedName.contains('/') || requestedName.contains('\\') || requestedName.contains("..")) {
                return badRequest(output, "Invalid file name.")
            }
            val file = repository.scanDownloadedFolder().firstOrNull { it.displayName == requestedName }
                ?: return notFound(output, "File not found in ${repository.folderDisplayPath}.")
            val stream = repository.openDownloadedFileStream(file)
                ?: return notFound(output, "Could not open file stream.")
            stream.use { input ->
                writeStreamResponse(
                    output = output,
                    contentType = file.mimeType,
                    contentLength = file.sizeBytes,
                    fileName = file.displayName,
                    source = input
                )
            }
            return 200
        }

        if (req.method == "GET" && path == "/api/v1/providers") {
            val providers = repository.getLocalProvidersSnapshot()
            val arr = JSONArray()
            providers.forEach { p ->
                arr.put(
                    JSONObject()
                        .put("name", p.name)
                        .put("enabled", p.enabled)
                        .put("priority", p.priority)
                        .put("method", p.method)
                        .put("has_key", p.apiKey.isNotBlank() || p.authType == "none")
                        .put("free_tier", p.freeTierLabel)
                        .put("quota", p.monthlyQuotaCredits)
                        .put("credits_used", p.creditsUsed)
                        .put("total_requests", p.totalRequests)
                        .put("total_successes", p.totalSuccesses)
                        .put("total_failures", p.totalFailures)
                        .put("last_check_status", p.lastCheckStatus)
                        .put("last_check_latency_ms", p.lastCheckLatencyMs)
                        .put("in_cooldown", p.cooldownUntil > System.currentTimeMillis())
                )
            }
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("count", arr.length())
                    .put("providers", arr)
            )
            return 200
        }

        return notFound(output, "Endpoint not found: ${req.method} $path")
    }

    private suspend fun handleDownloadTrigger(
        req: ParsedHttpRequest,
        prefs: AppPreferences,
        output: OutputStream
    ): Int {
        val bodyJson = if (req.method == "POST" && req.body.isNotBlank()) {
            runCatching { JSONObject(req.body) }.getOrNull()
                ?: return badRequest(output, "Invalid JSON request body.")
        } else {
            null
        }

        val urls = mutableListOf<String>()
        if (bodyJson != null) {
            bodyJson.optString("url").trim().takeIf { it.isNotBlank() }?.let { urls.add(it) }
            val arr = bodyJson.optJSONArray("urls")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).trim().takeIf { it.isNotBlank() }?.let { urls.add(it) }
                }
            }
        } else {
            req.queryParams["url"]?.trim()?.takeIf { it.isNotBlank() }?.let { urls.add(it) }
        }

        val cleanedUrls = urls.distinct()
        if (cleanedUrls.isEmpty()) {
            return badRequest(output, "Provide 'url' or a non-empty 'urls' array.")
        }

        val formatRaw = bodyJson?.optString("format")?.takeIf { it.isNotBlank() }
            ?: req.queryParams["format"]
        val audioOnly = bodyJson?.optBoolean("audio_only", false) == true ||
            formatRaw.equals("mp3", ignoreCase = true) ||
            formatRaw.equals("audio", ignoreCase = true)
        val format = if (audioOnly) DownloadFormat.MP3 else prefs.defaultFormat

        val qualityRaw = bodyJson?.optString("quality")?.takeIf { it.isNotBlank() }
            ?: req.queryParams["quality"]
        val quality = qualityRaw?.let { q ->
            VideoQuality.entries.firstOrNull {
                it.keycutValue.equals(q, ignoreCase = true) ||
                    it.label.equals(q, ignoreCase = true) ||
                    it.name.equals(q, ignoreCase = true)
            }
        } ?: prefs.defaultQuality

        val provider = (bodyJson?.optString("provider")?.takeIf { it.isNotBlank() }
            ?: req.queryParams["provider"])?.trim()?.takeIf { it.isNotBlank() }

        val maxItems = when {
            bodyJson != null && bodyJson.has("max_items") -> bodyJson.optInt("max_items", 0).takeIf { it > 0 }
            else -> req.queryParams["max_items"]?.toIntOrNull()?.takeIf { it > 0 }
        }

        val channelTab = (bodyJson?.optString("channel_tab")?.takeIf { it.isNotBlank() }
            ?: req.queryParams["channel_tab"]
            ?: "videos").lowercase(Locale.US)

        val options = DownloadOptions(
            format = format,
            quality = quality,
            includeSubtitles = bodyJson?.optBoolean("subtitles", prefs.defaultSubtitles) ?: prefs.defaultSubtitles,
            embedThumbnail = bodyJson?.optBoolean("embed_thumbnail", prefs.defaultEmbedThumbnail) ?: prefs.defaultEmbedThumbnail,
            numberPlaylist = bodyJson?.optBoolean("number_playlist", prefs.defaultNumberPlaylist) ?: prefs.defaultNumberPlaylist,
            selectedProvider = provider,
            maxItems = maxItems
        )

        val hasUpstream = repository.hasEnabledLocalProvider() || prefs.companionServerUrl.isNotBlank()
        var savedOnlyInQueue = false

        val jobIds = if (cleanedUrls.size == 1 && !channelTab.equals("shorts", ignoreCase = true)) {
            val singleUrl = cleanedUrls.first()
            val parsed = UrlParserAndCommandBuilder.parseLink(singleUrl)
            if (parsed == null) {
                return badRequest(output, "Unsupported or invalid URL: $singleUrl")
            }
            if (parsed.linkType.isBulkTarget) {
                if (hasUpstream) {
                    repository.startBulkBatchReturningIds(
                        urls = cleanedUrls,
                        channelTargetTab = channelTab,
                        options = options,
                        serverUrl = prefs.companionServerUrl,
                        apiToken = prefs.apiToken
                    )
                } else {
                    savedOnlyInQueue = true
                    repository.saveBulkCliQueueReturningIds(cleanedUrls, channelTab, options)
                }
            } else {
                val inspected = repository.inspectLink(singleUrl).getOrNull()
                val media = inspected ?: com.example.data.model.InspectedMedia(
                    originalUrl = singleUrl,
                    canonicalUrl = parsed.canonicalUrl,
                    title = parsed.suggestedName,
                    author = parsed.linkType.label,
                    thumbnailUrl = parsed.thumbnailUrl,
                    linkType = parsed.linkType,
                    videoId = parsed.videoId,
                    playlistId = parsed.playlistId
                )
                val id = when {
                    media.linkType.isDirectMedia -> repository.startDirectDownload(media, options)
                    hasUpstream -> repository.startRoutedDownload(media, options, prefs.companionServerUrl, prefs.apiToken)
                    else -> {
                        savedOnlyInQueue = true
                        repository.saveQueuedCliItem(media, options)
                    }
                }
                listOf(id)
            }
        } else {
            val hasOnlyDirect = cleanedUrls.all {
                UrlParserAndCommandBuilder.parseLink(it)?.linkType?.isDirectMedia == true
            }
            if (hasUpstream || hasOnlyDirect) {
                repository.startBulkBatchReturningIds(
                    urls = cleanedUrls,
                    channelTargetTab = channelTab,
                    options = options,
                    serverUrl = prefs.companionServerUrl,
                    apiToken = prefs.apiToken
                )
            } else {
                savedOnlyInQueue = true
                repository.saveBulkCliQueueReturningIds(cleanedUrls, channelTab, options)
            }
        }

        if (jobIds.isEmpty()) {
            return badRequest(output, "No valid URLs could be queued.")
        }

        val idsJson = JSONArray()
        jobIds.forEach { idsJson.put(it) }
        val baseUrl = _status.value.baseUrl
        writeJson(
            output = output,
            status = 202,
            reason = "Accepted",
            json = JSONObject()
                .put("ok", true)
                .put("status", if (savedOnlyInQueue) "saved_in_app" else "downloading")
                .put("saved_in_app", true)
                .put("count", jobIds.size)
                .put("job_id", jobIds.first())
                .put("job_ids", idsJson)
                .put("status_url", "$baseUrl/api/v1/jobs/${jobIds.first()}")
                .put("save_folder", repository.folderDisplayPath)
                .put("format", format.extension)
                .put("quality", quality.keycutValue)
                .put(
                    "message",
                    if (savedOnlyInQueue) {
                        "Saved in ClipFetch app queue. Configure a provider or KeyCut server to fetch stream automatically."
                    } else {
                        "Download started automatically inside ClipFetch."
                    }
                )
        )
        return 202
    }

    private suspend fun handleRemoteControl(
        req: ParsedHttpRequest,
        prefs: AppPreferences,
        output: OutputStream
    ): Int {
        val bodyJson = runCatching { JSONObject(req.body) }.getOrNull()
            ?: return badRequest(output, "Invalid JSON request body.")
        val action = bodyJson.optString("action").trim().lowercase(Locale.US)
        when (action) {
            "cancel_all" -> {
                val cancelled = repository.cancelAllActive()
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("cancelled", cancelled))
                return 200
            }
            "retry_failed" -> {
                val retried = repository.retryAllFailed(prefs.companionServerUrl, prefs.apiToken)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("retried", retried))
                return 200
            }
            "clear_history" -> {
                repository.clearAll()
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action))
                return 200
            }
            "set_auto_download" -> {
                val enabled = bodyJson.optBoolean("enabled", true)
                repository.saveAutoDownloadAfterSelect(enabled)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("auto_download_after_select", enabled))
                return 200
            }
            "set_defaults" -> {
                val fmtRaw = bodyJson.optString("format").takeIf { it.isNotBlank() }
                if (fmtRaw != null) {
                    val fmt = if (fmtRaw.equals("mp3", true) || fmtRaw.equals("audio", true)) DownloadFormat.MP3 else DownloadFormat.MP4
                    repository.saveDefaultFormat(fmt)
                }
                val qRaw = bodyJson.optString("quality").takeIf { it.isNotBlank() }
                if (qRaw != null) {
                    val q = VideoQuality.entries.firstOrNull {
                        it.keycutValue.equals(qRaw, true) || it.label.equals(qRaw, true) || it.name.equals(qRaw, true)
                    } ?: prefs.defaultQuality
                    repository.saveDefaultQuality(q)
                }
                val updated = repository.preferencesFlow.first()
                writeJson(
                    output,
                    200,
                    "OK",
                    JSONObject()
                        .put("ok", true)
                        .put("action", action)
                        .put("default_format", updated.defaultFormat.extension)
                        .put("default_quality", updated.defaultQuality.keycutValue)
                )
                return 200
            }
            else -> return badRequest(
                output,
                "Unsupported action '$action'. Use: cancel_all, retry_failed, clear_history, set_auto_download, set_defaults."
            )
        }
    }

    private fun isAuthorized(req: ParsedHttpRequest, configuredKey: String): Boolean {
        if (configuredKey.isBlank()) return true
        val bearer = req.headers["authorization"]
            ?.removePrefix("Bearer ")
            ?.removePrefix("bearer ")
            ?.trim()
        val xApiKey = req.headers["x-api-key"]?.trim()
        val queryKey = req.queryParams["key"]?.trim()
        return bearer == configuredKey || xApiKey == configuredKey || queryKey == configuredKey
    }

    private fun recordRequest(method: String, path: String, statusCode: Int) {
        val count = requestCounter.incrementAndGet()
        _status.update {
            it.copy(
                requestsServed = count,
                lastRequestSummary = "$method $path -> $statusCode"
            )
        }
    }

    private fun badRequest(output: OutputStream, message: String): Int {
        writeJson(
            output = output,
            status = 400,
            reason = "Bad Request",
            json = JSONObject().put("ok", false).put("error", message)
        )
        return 400
    }

    private fun notFound(output: OutputStream, message: String): Int {
        writeJson(
            output = output,
            status = 404,
            reason = "Not Found",
            json = JSONObject().put("ok", false).put("error", message)
        )
        return 404
    }

    private fun DownloadItemEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("author", author)
        .put("url", url)
        .put("canonical_url", canonicalUrl)
        .put("link_type", linkType)
        .put("format", format.lowercase(Locale.US))
        .put("quality", quality.lowercase(Locale.US))
        .put("status", status)
        .put("progress", progress)
        .put("downloaded_bytes", downloadedBytes)
        .put("total_bytes", totalBytes)
        .put("provider_used", providerUsed)
        .put("rotation_log", rotationLog)
        .put("file_name", fileName)
        .put("error", errorMessage)
        .put("created_at", createdAt)
        .put("updated_at", updatedAt)

    private fun readHttpRequest(input: BufferedInputStream): ParsedHttpRequest? {
        val requestLine = readLineAscii(input)?.trim().orEmpty()
        if (requestLine.isEmpty()) return null
        val parts = requestLine.split(" ")
        if (parts.size < 2) return null

        val method = parts[0].uppercase(Locale.US)
        val rawTarget = parts[1]
        val path = rawTarget.substringBefore('?')
        val queryString = rawTarget.substringAfter('?', "")
        val queryParams = parseQuery(queryString)

        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLineAscii(input) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                headers[line.substring(0, idx).trim().lowercase(Locale.US)] =
                    line.substring(idx + 1).trim()
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
        val body = if (contentLength > 0) {
            val buffer = ByteArray(contentLength)
            var offset = 0
            while (offset < contentLength) {
                val read = input.read(buffer, offset, contentLength - offset)
                if (read <= 0) break
                offset += read
            }
            String(buffer, 0, offset, StandardCharsets.UTF_8)
        } else {
            ""
        }

        return ParsedHttpRequest(
            method = method,
            path = path,
            queryParams = queryParams,
            headers = headers,
            body = body
        )
    }

    private fun readLineAscii(input: InputStream): String? {
        val sb = StringBuilder()
        var b = input.read()
        if (b == -1) return null
        while (b != -1) {
            if (b == '\n'.code) break
            if (b != '\r'.code) {
                sb.append(b.toChar())
                if (sb.length > MAX_HEADER_LINE_BYTES) break
            }
            b = input.read()
        }
        return sb.toString()
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        rawQuery.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            val decodedKey = runCatching { URLDecoder.decode(key, StandardCharsets.UTF_8.name()) }.getOrDefault(key)
            val decodedValue = runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
            result[decodedKey] = decodedValue
        }
        return result
    }

    private fun writeJson(output: OutputStream, status: Int, reason: String, json: JSONObject) {
        val bytes = json.toString(2).replace("\\/", "/").toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization, X-API-Key\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        output.write(headers)
        output.write(bytes)
        output.flush()
    }

    private fun writeEmpty(output: OutputStream, status: Int, reason: String) {
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization, X-API-Key\r\n")
            append("Content-Length: 0\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        output.write(headers)
        output.flush()
    }

    private fun writeStreamResponse(
        output: OutputStream,
        contentType: String,
        contentLength: Long,
        fileName: String,
        source: InputStream
    ) {
        val safeName = fileName.replace("\"", "_")
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $contentType\r\n")
            if (contentLength >= 0L) append("Content-Length: $contentLength\r\n")
            append("Content-Disposition: inline; filename=\"$safeName\"\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        output.write(headers)
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = source.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    private data class ParsedHttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val headers: Map<String, String>,
        val body: String
    )

    companion object {
        private const val MAX_BODY_BYTES = 256 * 1024
        private const val MAX_HEADER_LINE_BYTES = 8 * 1024
    }
}
