package com.example.data.remote

import com.example.data.DownloadRepository
import com.example.data.local.CustomProviderEntity
import com.example.data.local.DownloadItemEntity
import com.example.data.model.AppPreferences
import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadOptions
import com.example.data.model.DownloadStatus
import com.example.data.model.LocalApiServerStatus
import com.example.data.model.ThemeMode
import com.example.data.model.VideoQuality
import com.example.domain.UrlParserAndCommandBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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

    sealed interface RemoteUiCommand {
        data class NavigateTab(val tab: String) : RemoteUiCommand
        data class PlayOffline(val fileName: String? = null, val jobId: Long? = null, val latest: Boolean = true) : RemoteUiCommand
        data object ClosePlayer : RemoteUiCommand
        data class LoadUrlInFetch(val url: String, val inspect: Boolean = true) : RemoteUiCommand
        data class Notify(val message: String) : RemoteUiCommand
    }

    private val _status = MutableStateFlow(LocalApiServerStatus())
    val status: StateFlow<LocalApiServerStatus> = _status.asStateFlow()

    private val _uiCommands = MutableSharedFlow<RemoteUiCommand>(extraBufferCapacity = 16)
    val uiCommands: SharedFlow<RemoteUiCommand> = _uiCommands.asSharedFlow()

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
                            .put("GET /api/v1/settings")
                            .put("POST|PATCH /api/v1/settings")
                            .put("POST /api/v1/ui")
                            .put("POST /api/v1/control")
                            .put("GET /api/v1/inspect?url=https://youtu.be/VIDEO_ID")
                            .put("POST /api/v1/download")
                            .put("POST /api/v1/youtube")
                            .put("GET /api/v1/download?url=...&format=mp4|mp3&quality=best|1080|720|480")
                            .put("GET /api/v1/jobs?status=all|active|paused|completed|failed|queued_cli&limit=100")
                            .put("GET /api/v1/jobs/{id}")
                            .put("POST /api/v1/jobs/{id}/pause")
                            .put("POST /api/v1/jobs/{id}/resume")
                            .put("POST /api/v1/jobs/{id}/cancel")
                            .put("POST /api/v1/jobs/{id}/retry")
                            .put("POST /api/v1/jobs/{id}/free_direct")
                            .put("DELETE /api/v1/jobs/{id}")
                            .put("GET /api/v1/watched")
                            .put("DELETE /api/v1/watched")
                            .put("GET /api/v1/files")
                            .put("GET /api/v1/files/{filename}")
                            .put("DELETE /api/v1/files/{filename}")
                            .put("GET /api/v1/providers")
                            .put("POST /api/v1/providers")
                            .put("POST /api/v1/providers/{id}/toggle")
                            .put("POST /api/v1/providers/{id}/key")
                            .put("POST /api/v1/providers/{id}/check")
                            .put("POST /api/v1/providers/{id}/reset_usage")
                            .put("DELETE /api/v1/providers/{id}")
                            .put("POST /api/v1/providers/check_all")
                            .put("POST /api/v1/providers/reset_health")
                            .put("POST /api/v1/providers/restore_defaults")
                            .put("POST /api/v1/providers/import")
                            .put("GET /api/v1/providers/export")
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
                            .put("duration_seconds", media.durationSeconds)
                            .put("audio_size_bytes", media.audioSizeBytes)
                            .put("sizes_estimated", media.qualitySizesEstimated)
                            .put(
                                "quality_sizes",
                                JSONObject().apply {
                                    media.qualitySizes.forEach { (q, bytes) ->
                                        put(q.keycutValue, bytes)
                                    }
                                }
                            )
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
            val pausedCount = items.count { it.status == DownloadStatus.PAUSED.name }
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
                    .put("skip_duplicate_downloads", prefs.skipDuplicateDownloads)
                    .put("skip_watched_videos", prefs.skipWatchedVideos)
                    .put("wifi_only_downloads", prefs.wifiOnlyDownloads)
                    .put("free_direct_enabled", prefs.freeDirectEnabled)
                    .put("external_api_auto_start", prefs.externalApiAutoStart)
                    .put("default_format", prefs.defaultFormat.extension)
                    .put("default_quality", prefs.defaultQuality.keycutValue)
                    .put("theme_mode", prefs.themeMode.name.lowercase(Locale.US))
                    .put("upstream_ready", hasUpstream || prefs.freeDirectEnabled)
                    .put("save_folder", repository.folderDisplayPath)
                    .put("active_downloads", activeCount)
                    .put("paused_downloads", pausedCount)
                    .put("queued_in_app", queuedCount)
                    .put("completed_downloads", completedCount)
                    .put("failed_downloads", failedCount)
                    .put("saved_files", files.size)
            )
            return 200
        }

        if (req.method == "GET" && path == "/api/v1/settings") {
            writeJson(output, 200, "OK", prefs.toSettingsJson())
            return 200
        }

        if ((req.method == "POST" || req.method == "PATCH") && path == "/api/v1/settings") {
            return handleUpdateSettings(req, prefs, output)
        }

        if (req.method == "POST" && path == "/api/v1/ui") {
            return handleUiControl(req, output)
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
            val statusFilter = req.queryParams["status"]?.trim()?.lowercase(Locale.US).orEmpty()
            val limit = req.queryParams["limit"]?.toIntOrNull()?.coerceIn(1, 500) ?: 100
            val items = repository.itemsFlow.first().filter { item ->
                when (statusFilter) {
                    "", "all" -> true
                    "active" -> DownloadStatus.entries.firstOrNull { it.name == item.status }?.isActive == true
                    "paused" -> item.status == DownloadStatus.PAUSED.name
                    else -> item.status.equals(statusFilter, ignoreCase = true)
                }
            }
            val arr = JSONArray()
            items.take(limit).forEach { arr.put(it.toJson()) }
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

        if (req.method == "GET" && path == "/api/v1/watched") {
            val keys = repository.watchedVideoKeysFlow.first().sorted()
            val arr = JSONArray()
            keys.forEach { arr.put(it) }
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("count", arr.length())
                    .put("keys", arr)
            )
            return 200
        }

        if (req.method == "DELETE" && path == "/api/v1/watched") {
            repository.clearWatchedVideos()
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("cleared", true)
            )
            return 200
        }

        if (req.method == "POST" && path.startsWith("/api/v1/jobs/") && path.endsWith("/pause")) {
            val idPart = path.removePrefix("/api/v1/jobs/").removeSuffix("/pause")
            val id = idPart.toLongOrNull() ?: return badRequest(output, "Invalid job ID.")
            repository.getItemById(id) ?: return notFound(output, "Job $id not found.")
            repository.pauseItem(id)
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject()
                    .put("ok", true)
                    .put("job_id", id)
                    .put("status", DownloadStatus.PAUSED.name)
            )
            return 200
        }

        if (req.method == "POST" && path.startsWith("/api/v1/jobs/") && path.endsWith("/resume")) {
            val idPart = path.removePrefix("/api/v1/jobs/").removeSuffix("/resume")
            val id = idPart.toLongOrNull() ?: return badRequest(output, "Invalid job ID.")
            val item = repository.getItemById(id) ?: return notFound(output, "Job $id not found.")
            val resumed = repository.resumeItem(item, prefs.companionServerUrl, prefs.apiToken)
            writeJson(
                output = output,
                status = 202,
                reason = "Accepted",
                json = JSONObject()
                    .put("ok", true)
                    .put("job_id", id)
                    .put("resumed", resumed)
                    .put("status", if (resumed) "resuming" else "waiting_for_wifi")
            )
            return 202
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

        if (req.method == "POST" && path.startsWith("/api/v1/jobs/") && path.endsWith("/free_direct")) {
            val idPart = path.removePrefix("/api/v1/jobs/").removeSuffix("/free_direct")
            val id = idPart.toLongOrNull() ?: return badRequest(output, "Invalid job ID.")
            val item = repository.getItemById(id) ?: return notFound(output, "Job $id not found.")
            repository.retryItemWithFreeDirect(item)
            writeJson(
                output = output,
                status = 202,
                reason = "Accepted",
                json = JSONObject()
                    .put("ok", true)
                    .put("job_id", id)
                    .put("status", "retrying_free_direct")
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

        if (req.method == "DELETE" && path.startsWith("/api/v1/files/")) {
            val encodedName = path.removePrefix("/api/v1/files/")
            val requestedName = URLDecoder.decode(encodedName, StandardCharsets.UTF_8.name())
            if (requestedName.isBlank() || requestedName.contains('/') || requestedName.contains('\\') || requestedName.contains("..")) {
                return badRequest(output, "Invalid file name.")
            }
            val file = repository.scanDownloadedFolder().firstOrNull { it.displayName == requestedName }
                ?: return notFound(output, "File not found in ${repository.folderDisplayPath}.")
            val deleted = repository.deleteDownloadedFile(file)
            writeJson(
                output = output,
                status = if (deleted) 200 else 500,
                reason = if (deleted) "OK" else "Internal Server Error",
                json = JSONObject()
                    .put("ok", deleted)
                    .put("deleted_file", requestedName)
            )
            return if (deleted) 200 else 500
        }

        if (req.method == "GET" && path == "/api/v1/providers") {
            val providers = repository.getLocalProvidersSnapshot()
            val arr = JSONArray()
            providers.forEach { p ->
                arr.put(
                    JSONObject()
                        .put("id", p.id)
                        .put("name", p.name)
                        .put("enabled", p.enabled)
                        .put("priority", p.priority)
                        .put("method", p.method)
                        .put("request_url", p.requestUrl)
                        .put("auth_type", p.authType)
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

        if (req.method == "GET" && path == "/api/v1/providers/export") {
            val exported = repository.exportProvidersJson()
            writeJson(
                output = output,
                status = 200,
                reason = "OK",
                json = JSONObject(exported).put("ok", true)
            )
            return 200
        }

        if (req.method == "POST" && path == "/api/v1/providers/import") {
            if (req.body.isBlank()) return badRequest(output, "JSON body is required.")
            val res = repository.importProvidersJson(req.body)
            return res.fold(
                onSuccess = { count ->
                    writeJson(output, 200, "OK", JSONObject().put("ok", true).put("imported", count))
                    200
                },
                onFailure = { ex -> badRequest(output, ex.message ?: "Invalid providers JSON") }
            )
        }

        if (req.method == "POST" && path == "/api/v1/providers/check_all") {
            val providers = repository.getLocalProvidersSnapshot()
                .filter { it.enabled && repository.isProviderConfigured(it) }
            val results = JSONArray()
            providers.forEach { p ->
                val check = repository.checkProvider(p)
                results.put(
                    JSONObject()
                        .put("id", p.id)
                        .put("name", p.name)
                        .put("ok", check.ok)
                        .put("status", check.statusLabel)
                        .put("message", check.message)
                        .put("latency_ms", check.latencyMs)
                )
            }
            writeJson(
                output,
                200,
                "OK",
                JSONObject().put("ok", true).put("checked", results.length()).put("results", results)
            )
            return 200
        }

        if (req.method == "POST" && path == "/api/v1/providers/reset_health") {
            repository.resetAllProviderHealth()
            writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", "reset_health"))
            return 200
        }

        if (req.method == "POST" && path == "/api/v1/providers/restore_defaults") {
            val added = repository.restoreDefaultProviders()
            writeJson(output, 200, "OK", JSONObject().put("ok", true).put("added", added))
            return 200
        }

        if (req.method == "POST" && path == "/api/v1/providers") {
            return handleCreateProvider(req, output)
        }

        if (req.method == "POST" && path.startsWith("/api/v1/providers/") && path.endsWith("/toggle")) {
            val id = path.removePrefix("/api/v1/providers/").removeSuffix("/toggle").toLongOrNull()
                ?: return badRequest(output, "Invalid provider ID.")
            val bodyJson = runCatching { JSONObject(req.body) }.getOrNull()
                ?: return badRequest(output, "Invalid JSON body.")
            val enabled = bodyJson.optBoolean("enabled", true)
            repository.setLocalProviderEnabled(id, enabled)
            writeJson(output, 200, "OK", JSONObject().put("ok", true).put("provider_id", id).put("enabled", enabled))
            return 200
        }

        if (req.method == "POST" && path.startsWith("/api/v1/providers/") && path.endsWith("/key")) {
            val id = path.removePrefix("/api/v1/providers/").removeSuffix("/key").toLongOrNull()
                ?: return badRequest(output, "Invalid provider ID.")
            val bodyJson = runCatching { JSONObject(req.body) }.getOrNull()
                ?: return badRequest(output, "Invalid JSON body.")
            val key = bodyJson.optString("api_key", bodyJson.optString("key", "")).trim()
            repository.updateProviderApiKey(id, key)
            writeJson(output, 200, "OK", JSONObject().put("ok", true).put("provider_id", id).put("has_key", key.isNotBlank()))
            return 200
        }

        if (req.method == "POST" && path.startsWith("/api/v1/providers/") && path.endsWith("/check")) {
            val id = path.removePrefix("/api/v1/providers/").removeSuffix("/check").toLongOrNull()
                ?: return badRequest(output, "Invalid provider ID.")
            val provider = repository.getLocalProvidersSnapshot().firstOrNull { it.id == id }
                ?: return notFound(output, "Provider $id not found.")
            val check = repository.checkProvider(provider)
            writeJson(
                output,
                200,
                "OK",
                JSONObject()
                    .put("ok", check.ok)
                    .put("provider_id", id)
                    .put("name", provider.name)
                    .put("status", check.statusLabel)
                    .put("message", check.message)
                    .put("latency_ms", check.latencyMs)
            )
            return 200
        }

        if (req.method == "POST" && path.startsWith("/api/v1/providers/") && path.endsWith("/reset_usage")) {
            val id = path.removePrefix("/api/v1/providers/").removeSuffix("/reset_usage").toLongOrNull()
                ?: return badRequest(output, "Invalid provider ID.")
            repository.resetProviderUsage(id)
            writeJson(output, 200, "OK", JSONObject().put("ok", true).put("provider_id", id))
            return 200
        }

        if (req.method == "DELETE" && path.startsWith("/api/v1/providers/")) {
            val id = path.removePrefix("/api/v1/providers/").toLongOrNull()
                ?: return badRequest(output, "Invalid provider ID.")
            repository.deleteLocalProvider(id)
            writeJson(output, 200, "OK", JSONObject().put("ok", true).put("deleted_provider_id", id))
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

        val skipDuplicates = bodyJson?.optBoolean("skip_duplicates", prefs.skipDuplicateDownloads)
            ?: req.queryParams["skip_duplicates"]?.toBooleanStrictOrNull()
            ?: prefs.skipDuplicateDownloads
        val skipWatched = bodyJson?.optBoolean("skip_watched", prefs.skipWatchedVideos)
            ?: req.queryParams["skip_watched"]?.toBooleanStrictOrNull()
            ?: prefs.skipWatchedVideos
        val forceFreeDirect = bodyJson?.optBoolean("force_free_direct", false) == true ||
            req.queryParams["force_free_direct"]?.equals("true", ignoreCase = true) == true
        val effectiveOptions = if (forceFreeDirect) {
            options.copy(selectedProvider = FreeYouTubeExtractor.PROVIDER_NAME)
        } else {
            options
        }

        val hasUpstream = repository.hasEnabledLocalProvider() ||
            prefs.companionServerUrl.isNotBlank() ||
            prefs.freeDirectEnabled
        var savedOnlyInQueue = false
        var skippedDuplicate = false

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
                        options = effectiveOptions,
                        serverUrl = prefs.companionServerUrl,
                        apiToken = prefs.apiToken,
                        skipDuplicates = skipDuplicates
                    )
                } else {
                    savedOnlyInQueue = true
                    repository.saveBulkCliQueueReturningIds(cleanedUrls, channelTab, effectiveOptions)
                }
            } else {
                val watchedReason = if (skipWatched) repository.watchedSkipReason(parsed.canonicalUrl, singleUrl) else null
                if (watchedReason != null) {
                    writeJson(
                        output = output,
                        status = 200,
                        reason = "OK",
                        json = JSONObject()
                            .put("ok", true)
                            .put("status", "watched_skipped")
                            .put("skipped_watched", true)
                            .put("message", watchedReason)
                    )
                    return 200
                }
                val existing = if (skipDuplicates) repository.findDuplicateDownload(singleUrl, effectiveOptions.format) else null
                if (existing != null) {
                    skippedDuplicate = true
                    listOf(existing.id)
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
                    val canFreeDirect = prefs.freeDirectEnabled && repository.supportsFreeDirect(media.canonicalUrl)
                    val id = when {
                        media.linkType.isDirectMedia -> repository.startDirectDownload(media, effectiveOptions)
                        hasUpstream || canFreeDirect -> repository.startRoutedDownload(
                            media = media,
                            options = effectiveOptions,
                            serverUrl = prefs.companionServerUrl,
                            apiToken = prefs.apiToken
                        )
                        else -> {
                            savedOnlyInQueue = true
                            repository.saveQueuedCliItem(media, effectiveOptions)
                        }
                    }
                    listOf(id)
                }
            }
        } else {
            val hasOnlyDirect = cleanedUrls.all {
                UrlParserAndCommandBuilder.parseLink(it)?.linkType?.isDirectMedia == true
            }
            if (hasUpstream || hasOnlyDirect) {
                repository.startBulkBatchReturningIds(
                    urls = cleanedUrls,
                    channelTargetTab = channelTab,
                    options = effectiveOptions,
                    serverUrl = prefs.companionServerUrl,
                    apiToken = prefs.apiToken,
                    skipDuplicates = skipDuplicates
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
                .put("status", when {
                    skippedDuplicate -> "duplicate_skipped"
                    savedOnlyInQueue -> "saved_in_app"
                    else -> "downloading"
                })
                .put("skipped_duplicate", skippedDuplicate)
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
                    when {
                        skippedDuplicate -> "Duplicate link skipped; returning existing job."
                        savedOnlyInQueue -> "Saved in ClipFetch app queue. Configure a provider or KeyCut server to fetch stream automatically."
                        else -> "Download started automatically inside ClipFetch."
                    }
                )
        )
        return 202
    }

    private suspend fun handleCreateProvider(
        req: ParsedHttpRequest,
        output: OutputStream
    ): Int {
        val body = runCatching { JSONObject(req.body) }.getOrNull()
            ?: return badRequest(output, "Invalid JSON request body.")
        val name = body.optString("name").trim()
        val requestUrl = body.optString("request_url", body.optString("url", "")).trim()
        if (name.isBlank() || requestUrl.isBlank()) {
            return badRequest(output, "'name' and 'request_url' are required.")
        }
        val matchArr = body.optJSONArray("match")?.toString()
            ?: JSONArray().put("youtube\\.com").put("youtu\\.be").toString()
        val entity = CustomProviderEntity(
            name = name,
            enabled = body.optBoolean("enabled", true),
            priority = body.optInt("priority", 20),
            matchPatternsJson = matchArr,
            apiKey = body.optString("api_key", body.optString("key", "")).trim(),
            keyEnv = body.optString("key_env", ""),
            authType = body.optString("auth_type", "none").trim().lowercase(Locale.US),
            authName = body.optString("auth_name", "").trim(),
            method = body.optString("method", "GET").trim().uppercase(Locale.US),
            requestUrl = requestUrl,
            paramsJson = body.optJSONObject("params")?.toString() ?: "{}",
            headersJson = body.optJSONObject("headers")?.toString() ?: "{}",
            bodyJson = body.optJSONObject("body")?.toString() ?: "{}",
            extractFileUrl = body.optString("extract_file_url", "data.url"),
            extractAudioUrl = body.optString("extract_audio_url", ""),
            extractTitle = body.optString("extract_title", "data.title"),
            extractThumbnail = body.optString("extract_thumbnail", "data.thumbnail"),
            extractExt = body.optString("extract_ext", "data.ext"),
            healthCheckUrl = body.optString("health_check_url", "")
        )
        val id = repository.upsertLocalProvider(entity)
        writeJson(output, 201, "Created", JSONObject().put("ok", true).put("id", id).put("name", name))
        return 201
    }

    private suspend fun handleUpdateSettings(
        req: ParsedHttpRequest,
        prefs: AppPreferences,
        output: OutputStream
    ): Int {
        val body = runCatching { JSONObject(req.body) }.getOrNull()
            ?: return badRequest(output, "Invalid JSON request body.")
        if (body.has("default_format")) {
            val raw = body.optString("default_format")
            val fmt = if (raw.equals("mp3", true) || raw.equals("audio", true)) DownloadFormat.MP3 else DownloadFormat.MP4
            repository.saveDefaultFormat(fmt)
        }
        if (body.has("default_quality")) {
            val raw = body.optString("default_quality")
            val q = VideoQuality.entries.firstOrNull {
                it.keycutValue.equals(raw, true) || it.label.equals(raw, true) || it.name.equals(raw, true)
            } ?: prefs.defaultQuality
            repository.saveDefaultQuality(q)
        }
        if (body.has("default_subtitles")) repository.saveDefaultSubtitles(body.optBoolean("default_subtitles"))
        if (body.has("default_embed_thumbnail")) repository.saveDefaultEmbedThumbnail(body.optBoolean("default_embed_thumbnail"))
        if (body.has("default_number_playlist")) repository.saveDefaultNumberPlaylist(body.optBoolean("default_number_playlist"))
        if (body.has("auto_inspect_on_share")) repository.saveAutoInspectOnShare(body.optBoolean("auto_inspect_on_share"))
        if (body.has("auto_download_after_select")) repository.saveAutoDownloadAfterSelect(body.optBoolean("auto_download_after_select"))
        if (body.has("skip_duplicate_downloads")) repository.saveSkipDuplicateDownloads(body.optBoolean("skip_duplicate_downloads"))
        if (body.has("skip_watched_videos")) repository.saveSkipWatchedVideos(body.optBoolean("skip_watched_videos"))
        if (body.has("wifi_only_downloads")) repository.saveWifiOnlyDownloads(body.optBoolean("wifi_only_downloads"))
        if (body.has("free_direct_enabled")) repository.saveFreeDirectEnabled(body.optBoolean("free_direct_enabled"))
        if (body.has("auto_rotate_on_fail")) repository.saveAutoRotateOnFail(body.optBoolean("auto_rotate_on_fail"))
        if (body.has("rotation_cooldown_seconds")) {
            repository.saveRotationCooldownSeconds(body.optInt("rotation_cooldown_seconds", 60).coerceIn(5, 3600))
        }
        if (body.has("external_api_enabled")) repository.saveExternalApiEnabled(body.optBoolean("external_api_enabled"))
        if (body.has("external_api_auto_start")) repository.saveExternalApiAutoStart(body.optBoolean("external_api_auto_start"))
        if (body.has("external_api_key")) repository.saveExternalApiKey(body.optString("external_api_key"))
        if (body.has("local_api_allow_lan")) repository.saveLocalApiServerAllowLan(body.optBoolean("local_api_allow_lan"))
        if (body.has("local_api_port")) {
            repository.saveLocalApiServerPort(body.optInt("local_api_port", AppPreferences.DEFAULT_LOCAL_API_PORT).coerceIn(1024, 65535))
        }
        if (body.has("companion_server_url") || body.has("companion_token")) {
            repository.saveServerConfig(
                serverUrl = if (body.has("companion_server_url")) body.optString("companion_server_url") else prefs.companionServerUrl,
                apiToken = if (body.has("companion_token")) body.optString("companion_token") else prefs.apiToken
            )
        }
        if (body.has("theme_mode")) {
            val raw = body.optString("theme_mode")
            val mode = ThemeMode.entries.firstOrNull { it.name.equals(raw, true) || it.label.equals(raw, true) }
            if (mode != null) repository.saveThemeMode(mode)
        }
        val updated = repository.preferencesFlow.first()
        writeJson(output, 200, "OK", updated.toSettingsJson())
        return 200
    }

    private fun handleUiControl(
        req: ParsedHttpRequest,
        output: OutputStream
    ): Int {
        val body = runCatching { JSONObject(req.body) }.getOrNull()
            ?: return badRequest(output, "Invalid JSON request body.")
        return dispatchUiAction(body, output)
    }

    private fun dispatchUiAction(body: JSONObject, output: OutputStream): Int {
        val action = body.optString("action").trim().lowercase(Locale.US)
        when (action) {
            "navigate" -> {
                val tab = body.optString("tab").trim().lowercase(Locale.US)
                if (tab !in setOf("fetch", "library", "queue", "files", "downloads", "folder", "server", "api", "settings")) {
                    return badRequest(output, "Invalid tab '$tab'. Use: fetch, library, files, server.")
                }
                _uiCommands.tryEmit(RemoteUiCommand.NavigateTab(tab))
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("tab", tab))
                return 200
            }
            "play" -> {
                val fileName = body.optString("file_name").takeIf { it.isNotBlank() }
                val jobId = if (body.has("job_id")) body.optLong("job_id").takeIf { it > 0L } else null
                val latest = body.optBoolean("latest", fileName == null && jobId == null)
                _uiCommands.tryEmit(RemoteUiCommand.PlayOffline(fileName = fileName, jobId = jobId, latest = latest))
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action))
                return 200
            }
            "close_player" -> {
                _uiCommands.tryEmit(RemoteUiCommand.ClosePlayer)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action))
                return 200
            }
            "load_url" -> {
                val url = body.optString("url").trim()
                if (url.isBlank()) return badRequest(output, "'url' is required.")
                val inspect = body.optBoolean("inspect", true)
                _uiCommands.tryEmit(RemoteUiCommand.LoadUrlInFetch(url = url, inspect = inspect))
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("url", url).put("inspect", inspect))
                return 200
            }
            "notify" -> {
                val message = body.optString("message").trim()
                if (message.isBlank()) return badRequest(output, "'message' is required.")
                _uiCommands.tryEmit(RemoteUiCommand.Notify(message))
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("message", message))
                return 200
            }
            else -> return badRequest(
                output,
                "Unsupported UI action '$action'. Use: navigate, play, close_player, load_url, notify."
            )
        }
    }

    private fun AppPreferences.toSettingsJson(): JSONObject = JSONObject()
        .put("ok", true)
        .put("default_format", defaultFormat.extension)
        .put("default_quality", defaultQuality.keycutValue)
        .put("default_subtitles", defaultSubtitles)
        .put("default_embed_thumbnail", defaultEmbedThumbnail)
        .put("default_number_playlist", defaultNumberPlaylist)
        .put("auto_inspect_on_share", autoInspectOnShare)
        .put("auto_download_after_select", autoDownloadAfterSelect)
        .put("skip_duplicate_downloads", skipDuplicateDownloads)
        .put("skip_watched_videos", skipWatchedVideos)
        .put("wifi_only_downloads", wifiOnlyDownloads)
        .put("free_direct_enabled", freeDirectEnabled)
        .put("auto_rotate_on_fail", autoRotateOnFail)
        .put("rotation_cooldown_seconds", rotationCooldownSeconds)
        .put("theme_mode", themeMode.name.lowercase(Locale.US))
        .put("companion_server_url", companionServerUrl)
        .put("has_companion_token", apiToken.isNotBlank())
        .put("external_api_enabled", externalApiEnabled)
        .put("external_api_auto_start", externalApiAutoStart)
        .put("has_external_api_key", externalApiKey.isNotBlank())
        .put("local_api_enabled", localApiServerEnabled)
        .put("local_api_port", localApiServerPort)
        .put("local_api_allow_lan", localApiServerAllowLan)

    private suspend fun handleRemoteControl(
        req: ParsedHttpRequest,
        prefs: AppPreferences,
        output: OutputStream
    ): Int {
        val bodyJson = runCatching { JSONObject(req.body) }.getOrNull()
            ?: return badRequest(output, "Invalid JSON request body.")
        val action = bodyJson.optString("action").trim().lowercase(Locale.US)
        when (action) {
            "pause_all" -> {
                val paused = repository.pauseAllActive()
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("paused", paused))
                return 200
            }
            "resume_paused" -> {
                if (prefs.wifiOnlyDownloads && !repository.isOnWifiOrUnmetered()) {
                    writeJson(
                        output,
                        200,
                        "OK",
                        JSONObject()
                            .put("ok", true)
                            .put("action", action)
                            .put("resumed", 0)
                            .put("waiting_for_wifi", true)
                            .put("message", "Wi-Fi only mode is enabled and device is not on Wi-Fi.")
                    )
                    return 200
                }
                val resumed = repository.resumeAllPaused(prefs.companionServerUrl, prefs.apiToken)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("resumed", resumed))
                return 200
            }
            "delete_jobs" -> {
                val arr = bodyJson.optJSONArray("job_ids") ?: return badRequest(output, "'job_ids' array is required.")
                val ids = mutableListOf<Long>()
                for (i in 0 until arr.length()) {
                    val id = arr.optLong(i, -1L)
                    if (id > 0L) ids.add(id)
                }
                if (ids.isEmpty()) return badRequest(output, "'job_ids' must contain at least one positive ID.")
                repository.deleteItems(ids)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("deleted", ids.size))
                return 200
            }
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
                val enabled = bodyJson.optBoolean("enabled", false)
                repository.saveAutoDownloadAfterSelect(enabled)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("auto_download_after_select", enabled))
                return 200
            }
            "set_skip_duplicates" -> {
                val enabled = bodyJson.optBoolean("enabled", true)
                repository.saveSkipDuplicateDownloads(enabled)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("skip_duplicate_downloads", enabled))
                return 200
            }
            "set_skip_watched" -> {
                val enabled = bodyJson.optBoolean("enabled", true)
                repository.saveSkipWatchedVideos(enabled)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("skip_watched_videos", enabled))
                return 200
            }
            "set_wifi_only" -> {
                val enabled = bodyJson.optBoolean("enabled", false)
                repository.saveWifiOnlyDownloads(enabled)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("wifi_only_downloads", enabled))
                return 200
            }
            "mark_watched" -> {
                val url = bodyJson.optString("url").trim()
                if (url.isBlank()) return badRequest(output, "'url' is required.")
                repository.markWatched(url)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("url", url))
                return 200
            }
            "unmark_watched" -> {
                val url = bodyJson.optString("url").trim()
                if (url.isBlank()) return badRequest(output, "'url' is required.")
                repository.unmarkWatched(url)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("url", url))
                return 200
            }
            "clear_watched" -> {
                repository.clearWatchedVideos()
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action))
                return 200
            }
            "set_free_direct" -> {
                val enabled = bodyJson.optBoolean("enabled", true)
                repository.saveFreeDirectEnabled(enabled)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("free_direct_enabled", enabled))
                return 200
            }
            "set_theme" -> {
                val raw = bodyJson.optString("theme", bodyJson.optString("theme_mode", ""))
                val mode = ThemeMode.entries.firstOrNull { it.name.equals(raw, true) || it.label.equals(raw, true) }
                    ?: return badRequest(output, "Invalid theme '$raw'. Use: system, light, dark.")
                repository.saveThemeMode(mode)
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("theme_mode", mode.name.lowercase(Locale.US)))
                return 200
            }
            "reset_provider_health" -> {
                repository.resetAllProviderHealth()
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action))
                return 200
            }
            "restore_defaults" -> {
                val added = repository.restoreDefaultProviders()
                writeJson(output, 200, "OK", JSONObject().put("ok", true).put("action", action).put("added", added))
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
            "navigate", "play", "close_player", "load_url", "notify" -> {
                return dispatchUiAction(bodyJson, output)
            }
            else -> return badRequest(
                output,
                "Unsupported action '$action'. Use: pause_all, resume_paused, delete_jobs, cancel_all, retry_failed, clear_history, set_auto_download, set_skip_duplicates, set_skip_watched, set_wifi_only, mark_watched, unmark_watched, clear_watched, set_free_direct, set_theme, set_defaults, reset_provider_health, restore_defaults, navigate, play, close_player, load_url, notify."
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
        .put("remaining_bytes", UrlParserAndCommandBuilder.computeRemainingBytes(downloadedBytes, totalBytes))
        .put("speed_bytes_per_sec", speedBytesPerSec)
        .put("eta_seconds", UrlParserAndCommandBuilder.computeEtaSeconds(downloadedBytes, totalBytes, speedBytesPerSec))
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
            append("Access-Control-Allow-Methods: GET, POST, PATCH, DELETE, OPTIONS\r\n")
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
            append("Access-Control-Allow-Methods: GET, POST, PATCH, DELETE, OPTIONS\r\n")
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
