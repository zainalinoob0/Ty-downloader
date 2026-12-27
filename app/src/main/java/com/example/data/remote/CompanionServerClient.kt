package com.example.data.remote

import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadOptions
import com.example.data.model.RemoteProviderInfo
import com.example.data.model.ServerHealth
import com.example.data.model.ServerHealthState
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@JsonClass(generateAdapter = true)
data class KeyCutHealthDto(
    @Json(name = "ok") val ok: Boolean? = null,
    @Json(name = "ffmpeg") val ffmpeg: Boolean? = null,
    @Json(name = "providers") val providers: Int? = null
)

@JsonClass(generateAdapter = true)
data class KeyCutProviderItemDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "priority") val priority: Int = 50,
    @Json(name = "match") val match: List<String> = emptyList(),
    @Json(name = "enabled") val enabled: Boolean = true
)

@JsonClass(generateAdapter = true)
data class KeyCutProvidersResponseDto(
    @Json(name = "providers") val providers: List<KeyCutProviderItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class KeyCutReloadResponseDto(
    @Json(name = "loaded") val loaded: Int = 0,
    @Json(name = "providers") val providers: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class KeyCutDownloadRequestDto(
    @Json(name = "url") val url: String,
    @Json(name = "quality") val quality: String,
    @Json(name = "audio_only") val audioOnly: Boolean,
    @Json(name = "cookies_browser") val cookiesBrowser: String? = null,
    @Json(name = "provider") val provider: String? = null,
    @Json(name = "max_items") val maxItems: Int? = null,
    @Json(name = "is_channel") val isChannel: Boolean = false,
    @Json(name = "is_shorts") val isShorts: Boolean = false
)

@JsonClass(generateAdapter = true)
data class KeyCutDownloadCreatedDto(
    @Json(name = "job_id") val jobId: String? = null,
    @Json(name = "status") val status: String? = null
)

@JsonClass(generateAdapter = true)
data class KeyCutJobStatusDto(
    @Json(name = "status") val status: String? = null,
    @Json(name = "provider") val provider: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "file") val file: String? = null,
    @Json(name = "bytes") val bytes: Long? = null,
    @Json(name = "error") val error: String? = null
)

class CompanionServerClient(
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi
) {
    private val healthAdapter = moshi.adapter(KeyCutHealthDto::class.java)
    private val providersAdapter = moshi.adapter(KeyCutProvidersResponseDto::class.java)
    private val reloadAdapter = moshi.adapter(KeyCutReloadResponseDto::class.java)
    private val downloadReqAdapter = moshi.adapter(KeyCutDownloadRequestDto::class.java)
    private val createdAdapter = moshi.adapter(KeyCutDownloadCreatedDto::class.java)
    private val jobAdapter = moshi.adapter(KeyCutJobStatusDto::class.java)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun checkHealth(serverUrl: String, apiToken: String): ServerHealth =
        withContext(Dispatchers.IO) {
            val base = serverUrl.trim().trimEnd('/')
            if (base.isBlank()) {
                return@withContext ServerHealth(
                    state = ServerHealthState.UNCONFIGURED,
                    message = "Enter your KeyCut server URL (e.g. http://127.0.0.1:8000)"
                )
            }
            if (!base.startsWith("http://") && !base.startsWith("https://")) {
                return@withContext ServerHealth(
                    state = ServerHealthState.ERROR,
                    message = "URL must start with http:// or https://"
                )
            }

            val start = System.currentTimeMillis()
            val req = Request.Builder()
                .url("$base/api/v1/health")
                .apply {
                    if (apiToken.isNotBlank()) header("Authorization", "Bearer $apiToken")
                }
                .get()
                .build()

            runCatching {
                okHttpClient.newCall(req).execute().use { res ->
                    val latency = System.currentTimeMillis() - start
                    if (!res.isSuccessful) {
                        return@withContext ServerHealth(
                            state = ServerHealthState.ERROR,
                            message = "KeyCut responded HTTP ${res.code}",
                            latencyMs = latency
                        )
                    }
                    val dto = res.body?.string()?.takeIf { it.isNotBlank() }?.let {
                        runCatching { healthAdapter.fromJson(it) }.getOrNull()
                    }
                    val remoteList = fetchProvidersInternal(base, apiToken)
                    val ffmpegText = when (dto?.ffmpeg) {
                        true -> "FFmpeg ready"
                        false -> "No FFmpeg"
                        null -> "KeyCut v1"
                    }
                    ServerHealth(
                        state = ServerHealthState.CONNECTED,
                        message = "KeyCut Live · $ffmpegText",
                        latencyMs = latency,
                        version = "1.0",
                        hasFfmpeg = dto?.ffmpeg,
                        providerCount = dto?.providers ?: remoteList.size,
                        remoteProviders = remoteList
                    )
                }
            }.getOrElse { ex ->
                ServerHealth(
                    state = ServerHealthState.ERROR,
                    message = ex.message ?: "Could not reach KeyCut server"
                )
            }
        }

    suspend fun reloadProviders(serverUrl: String, apiToken: String): Result<KeyCutReloadResponseDto> =
        withContext(Dispatchers.IO) {
            val base = serverUrl.trim().trimEnd('/')
            val req = Request.Builder()
                .url("$base/api/v1/providers/reload")
                .apply {
                    if (apiToken.isNotBlank()) header("Authorization", "Bearer $apiToken")
                }
                .post("".toRequestBody(jsonMediaType))
                .build()

            runCatching {
                okHttpClient.newCall(req).execute().use { res ->
                    val body = res.body?.string().orEmpty()
                    if (!res.isSuccessful) {
                        throw IOException("Reload failed HTTP ${res.code}")
                    }
                    reloadAdapter.fromJson(body) ?: KeyCutReloadResponseDto()
                }
            }
        }

    suspend fun submitJob(
        serverUrl: String,
        apiToken: String,
        targetUrl: String,
        options: DownloadOptions,
        explicitProvider: String? = null
    ): Result<KeyCutDownloadCreatedDto> = withContext(Dispatchers.IO) {
        val base = serverUrl.trim().trimEnd('/')
        if (base.isBlank()) {
            return@withContext Result.failure(IllegalStateException("KeyCut server is not configured"))
        }

        val isShorts = targetUrl.contains("/shorts", ignoreCase = true)
        val isChannel = targetUrl.contains("/@") || targetUrl.contains("/channel/") || targetUrl.contains("/c/")

        val payload = KeyCutDownloadRequestDto(
            url = targetUrl,
            quality = if (options.format == DownloadFormat.MP3) "audio" else options.quality.keycutValue,
            audioOnly = options.format == DownloadFormat.MP3,
            provider = explicitProvider?.takeIf { it.isNotBlank() },
            maxItems = options.maxItems,
            isChannel = isChannel,
            isShorts = isShorts
        )

        val request = Request.Builder()
            .url("$base/api/v1/download")
            .apply {
                if (apiToken.isNotBlank()) header("Authorization", "Bearer $apiToken")
            }
            .post(downloadReqAdapter.toJson(payload).toRequestBody(jsonMediaType))
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Server error HTTP ${response.code}: ${body.take(120)}")
                }
                createdAdapter.fromJson(body) ?: throw IOException("Empty response from KeyCut")
            }
        }
    }

    suspend fun pollJob(
        serverUrl: String,
        apiToken: String,
        jobId: String
    ): Result<KeyCutJobStatusDto> = withContext(Dispatchers.IO) {
        val base = serverUrl.trim().trimEnd('/')
        val request = Request.Builder()
            .url("$base/api/v1/jobs/$jobId")
            .apply {
                if (apiToken.isNotBlank()) header("Authorization", "Bearer $apiToken")
            }
            .get()
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Poll failed HTTP ${response.code}")
                }
                jobAdapter.fromJson(body) ?: throw IOException("Invalid KeyCut job status JSON")
            }
        }
    }

    fun jobFileUrl(serverUrl: String, jobId: String): String {
        val base = serverUrl.trim().trimEnd('/')
        return "$base/api/v1/jobs/$jobId/file"
    }

    private fun fetchProvidersInternal(base: String, apiToken: String): List<RemoteProviderInfo> {
        val req = Request.Builder()
            .url("$base/api/v1/providers")
            .apply {
                if (apiToken.isNotBlank()) header("Authorization", "Bearer $apiToken")
            }
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return emptyList()
                val body = res.body?.string().orEmpty()
                providersAdapter.fromJson(body)?.providers?.map { dto ->
                    RemoteProviderInfo(
                        name = dto.name,
                        priority = dto.priority,
                        match = dto.match,
                        enabled = dto.enabled
                    )
                }.orEmpty()
            }
        }.getOrDefault(emptyList())
    }
}
