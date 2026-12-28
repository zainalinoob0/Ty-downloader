package com.example.data.remote

import com.example.data.local.CustomProviderEntity
import com.example.data.model.DownloadFormat
import com.example.data.model.ProviderAuthType
import com.example.data.model.VideoQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class ProviderCallResult(
    val provider: String,
    val fileUrl: String,
    val title: String,
    val ext: String,
    val audioUrl: String? = null,
    val thumbnail: String? = null
)

data class ProviderCheckResult(
    val ok: Boolean,
    val statusLabel: String,
    val latencyMs: Long,
    val message: String,
    val remoteCreditsRemaining: Int? = null
)

class CustomProviderEngine(
    private val okHttpClient: OkHttpClient
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val placeholderRegex = Regex("""\{(\w+)\}""")

    private val fallbackFilePaths = listOf(
        "download_url",
        "downloadUrl",
        "file_url",
        "video_url",
        "videoUrl",
        "url",
        "link",
        "data.download_url",
        "data.downloadUrl",
        "data.video_url",
        "data.videoUrl",
        "data.url",
        "0.downloadUrl",
        "0.download_url",
        "0.videoUrl",
        "0.video_url",
        "0.fileUrl",
        "0.audioUrl",
        "0.kvStoreUrl",
        "0.url",
        "items.0.downloadUrl",
        "items.0.url",
        "results.0.url"
    )

    fun parseMatchPatterns(patternsJson: String): List<String> {
        return runCatching {
            val arr = JSONArray(patternsJson.ifBlank { "[]" })
            (0 until arr.length()).mapNotNull { idx ->
                arr.optString(idx).takeIf { it.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun matchingProviders(
        url: String,
        providers: List<CustomProviderEntity>
    ): List<CustomProviderEntity> {
        return providers
            .filter { it.enabled }
            .filter { provider ->
                val patterns = parseMatchPatterns(provider.matchPatternsJson)
                patterns.isEmpty() || patterns.any { pat ->
                    runCatching { Regex(pat).containsMatchIn(url) }.getOrDefault(false)
                }
            }
            .sortedBy { it.priority }
    }

    fun isConfigured(entry: CustomProviderEntity): Boolean {
        val authType = ProviderAuthType.fromApi(entry.authType)
        return authType == ProviderAuthType.NONE || entry.apiKey.isNotBlank()
    }

    /**
     * Orders matching configured providers for resilient auto-rotation:
     * 1. Skips providers that require an API key when no key has been entered yet.
     * 2. Healthy providers (not currently in cooldown) come before cooling-down providers.
     * 3. Within each group, sorted by priority ASC, then fewest consecutive failures ASC.
     */
    fun orderProvidersForRotation(
        url: String,
        providers: List<CustomProviderEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): List<CustomProviderEntity> {
        val matched = matchingProviders(url, providers).filter { isConfigured(it) }
        val healthy = matched
            .filter { it.cooldownUntil <= nowMs }
            .sortedWith(compareBy<CustomProviderEntity> { it.priority }.thenBy { it.consecutiveFailures })
        val cooling = matched
            .filter { it.cooldownUntil > nowMs }
            .sortedWith(compareBy<CustomProviderEntity> { it.cooldownUntil }.thenBy { it.priority })
        return healthy + cooling
    }

    suspend fun checkProviderHealth(entry: CustomProviderEntity): ProviderCheckResult =
        withContext(Dispatchers.IO) {
            if (!isConfigured(entry)) {
                return@withContext ProviderCheckResult(
                    ok = false,
                    statusLabel = "Key needed",
                    latencyMs = 0L,
                    message = "Add your free API key to enable ${entry.name}."
                )
            }

            val probeUrl = entry.healthCheckUrl.trim().ifBlank { entry.requestUrl.trim() }
            val baseHttpUrl = probeUrl.toHttpUrlOrNull()
                ?: return@withContext ProviderCheckResult(
                    ok = false,
                    statusLabel = "Invalid URL",
                    latencyMs = 0L,
                    message = "${entry.name}: invalid endpoint URL"
                )

            val urlBuilder = baseHttpUrl.newBuilder()
            val headers = parseStringMap(entry.headersJson).toMutableMap()
            val authType = ProviderAuthType.fromApi(entry.authType)
            val authName = entry.authName.trim()
            val key = entry.apiKey.trim()

            if (authName.isNotEmpty() && key.isNotEmpty()) {
                when (authType) {
                    ProviderAuthType.QUERY -> urlBuilder.setQueryParameter(authName, key)
                    ProviderAuthType.HEADER -> headers[authName] = key
                    ProviderAuthType.BODY -> Unit
                    ProviderAuthType.NONE -> Unit
                }
            }

            val reqBuilder = Request.Builder().url(urlBuilder.build()).get()
            headers.forEach { (k, v) ->
                reqBuilder.header(k, v)
            }
            if (!headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
                reqBuilder.header("User-Agent", "ClipFetch/1.0")
            }

            val startNs = System.nanoTime()
            try {
                okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val code = response.code
                    val rawBody = response.body?.string().orEmpty()
                    val json = runCatching { parseAnyJson(rawBody) }.getOrNull()
                    val hasDedicatedHealthUrl = entry.healthCheckUrl.isNotBlank()

                    when {
                        code in 200..299 -> {
                            val remaining = extractRemainingCredits(json)
                            val msg = if (remaining != null) {
                                "${entry.name} healthy (${latencyMs}ms) · $remaining credits left"
                            } else {
                                "${entry.name} healthy (${latencyMs}ms)"
                            }
                            ProviderCheckResult(
                                ok = true,
                                statusLabel = "Healthy",
                                latencyMs = latencyMs,
                                message = msg,
                                remoteCreditsRemaining = remaining
                            )
                        }
                        code == 401 || code == 403 -> ProviderCheckResult(
                            ok = false,
                            statusLabel = "Auth error",
                            latencyMs = latencyMs,
                            message = "${entry.name}: API key rejected (HTTP $code)"
                        )
                        code == 429 -> ProviderCheckResult(
                            ok = false,
                            statusLabel = "Rate limited",
                            latencyMs = latencyMs,
                            message = "${entry.name}: quota or rate limit reached (HTTP 429)"
                        )
                        !hasDedicatedHealthUrl && (code == 400 || code == 422 || (code == 405 && entry.method.equals("POST", true))) -> {
                            ProviderCheckResult(
                                ok = true,
                                statusLabel = "Reachable",
                                latencyMs = latencyMs,
                                message = "${entry.name} reachable (${latencyMs}ms · HTTP $code)"
                            )
                        }
                        else -> {
                            val cleanErr = extractErrorMessage(rawBody)
                            val detail = if (cleanErr.isNotBlank()) " · $cleanErr" else ""
                            ProviderCheckResult(
                                ok = false,
                                statusLabel = "HTTP $code",
                                latencyMs = latencyMs,
                                message = "${entry.name} returned HTTP $code$detail"
                            )
                        }
                    }
                }
            } catch (ex: Exception) {
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                ProviderCheckResult(
                    ok = false,
                    statusLabel = "Unreachable",
                    latencyMs = latencyMs,
                    message = "${entry.name}: ${ex.message ?: "connection failed"}"
                )
            }
        }

    private fun extractRemainingCredits(root: Any?): Int? {
        if (root == null) return null
        val paths = listOf(
            "remaining",
            "credits_remaining",
            "credits",
            "balance",
            "data.remaining",
            "data.credits_remaining",
            "data.credits",
            "data.balance"
        )
        for (path in paths) {
            val value = dig(root, path) ?: continue
            val asInt = when (value) {
                is Number -> value.toInt()
                is String -> value.toDoubleOrNull()?.toInt()
                else -> null
            }
            if (asInt != null && asInt >= 0) return asInt
        }
        return null
    }

    suspend fun callProvider(
        entry: CustomProviderEntity,
        url: String,
        format: DownloadFormat = DownloadFormat.MP4,
        quality: VideoQuality = VideoQuality.BEST
    ): Result<ProviderCallResult> = withContext(Dispatchers.IO) {
        runCatching {
            val isYouTubeUrl = url.contains("youtube.com", ignoreCase = true) ||
                url.contains("youtu.be", ignoreCase = true)
            val useFastSaverSocial = !isYouTubeUrl &&
                entry.requestUrl.contains("api.fastsaver.io/v1/youtube/download", ignoreCase = true)

            val effectiveMethod = if (useFastSaverSocial) "GET" else entry.method.uppercase().ifBlank { "GET" }
            val effectiveUrlTemplate = if (useFastSaverSocial) {
                "https://api.fastsaver.io/v1/fetch"
            } else {
                entry.requestUrl.trim()
            }
            val effectiveParamsJson = if (useFastSaverSocial) """{"url":"{url}"}""" else entry.paramsJson
            val effectiveBodyJson = if (useFastSaverSocial) "{}" else entry.bodyJson

            val key = entry.apiKey
            val qualityLabel = if (quality == VideoQuality.BEST) "720p" else quality.label
            val fastSaverFormat = when {
                format == DownloadFormat.MP3 -> "mp3"
                quality == VideoQuality.BEST -> "720p"
                else -> quality.label
            }
            val ctx = mapOf(
                "url" to url,
                "url_encoded" to URLEncoder.encode(url, StandardCharsets.UTF_8.name()),
                "key" to key,
                "format" to format.extension,
                "quality" to quality.keycutValue,
                "quality_label" to qualityLabel,
                "fastsaver_format" to fastSaverFormat
            )

            val renderedUrl = renderTemplate(effectiveUrlTemplate, ctx)
            val baseHttpUrl = renderedUrl.toHttpUrlOrNull()
                ?: throw IOException("${entry.name}: invalid request URL")

            val params = parseStringMap(effectiveParamsJson).toMutableMap()
            val headers = parseStringMap(entry.headersJson).toMutableMap()
            val bodyObj = runCatching {
                JSONObject(effectiveBodyJson.ifBlank { "{}" })
            }.getOrElse { JSONObject() }

            val authType = ProviderAuthType.fromApi(entry.authType)
            val authName = entry.authName.trim()
            if (authName.isNotEmpty() && key.isNotEmpty()) {
                when (authType) {
                    ProviderAuthType.QUERY -> params[authName] = key
                    ProviderAuthType.HEADER -> headers[authName] = key
                    ProviderAuthType.BODY -> bodyObj.put(authName, key)
                    ProviderAuthType.NONE -> Unit
                }
            }

            val urlBuilder = baseHttpUrl.newBuilder()
            params.forEach { (k, v) ->
                urlBuilder.addQueryParameter(k, renderTemplate(v, ctx))
            }

            val reqBuilder = Request.Builder().url(urlBuilder.build())
            headers.forEach { (k, v) ->
                reqBuilder.header(k, renderTemplate(v, ctx))
            }
            if (!headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
                reqBuilder.header("User-Agent", "ClipFetch/1.0")
            }

            when (effectiveMethod) {
                "GET" -> reqBuilder.get()
                "POST" -> {
                    val renderedBody = renderJsonObject(bodyObj, ctx)
                    reqBuilder.post(renderedBody.toString().toRequestBody(jsonMediaType))
                }
                else -> throw IOException("Unsupported method $effectiveMethod")
            }

            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(rawBody)
                    val suffix = if (detail.isNotBlank()) " - $detail" else ""
                    throw IOException("HTTP ${response.code}$suffix")
                }
                val json = runCatching { parseAnyJson(rawBody) }.getOrNull()
                    ?: throw IOException("Returned non-JSON: ${cleanWhitespace(rawBody).take(140)}")

                var fileUrl = entry.extractFileUrl
                    .takeIf { it.isNotBlank() }
                    ?.let { dig(json, it)?.toString()?.takeIf { s -> s.isNotBlank() } }

                if (fileUrl.isNullOrBlank()) {
                    for (candidate in fallbackFilePaths) {
                        val hit = dig(json, candidate)?.toString()?.takeIf { it.isNotBlank() }
                        if (!hit.isNullOrBlank()) {
                            fileUrl = hit
                            break
                        }
                    }
                }

                if (fileUrl.isNullOrBlank()) {
                    val keys = if (json is JSONObject) json.keys().asSequence().take(8).joinToString() else "array"
                    throw IOException("${entry.name} could not extract file_url (keys: $keys)")
                }

                val audioUrl = entry.extractAudioUrl
                    .takeIf { it.isNotBlank() }
                    ?.let { dig(json, it)?.toString()?.takeIf { s -> s.isNotBlank() } }
                val title = entry.extractTitle
                    .takeIf { it.isNotBlank() }
                    ?.let { dig(json, it)?.toString()?.takeIf { s -> s.isNotBlank() } }
                    ?: "download"
                val thumb = entry.extractThumbnail
                    .takeIf { it.isNotBlank() }
                    ?.let { dig(json, it)?.toString()?.takeIf { s -> s.isNotBlank() } }
                val rawExt = entry.extractExt
                    .takeIf { it.isNotBlank() }
                    ?.let { dig(json, it)?.toString()?.trimStart('.')?.takeIf { s -> s.isNotBlank() } }
                val ext = com.example.data.download.MediaFormatResolver.sanitizeExtension(
                    rawExt,
                    fallback = format.extension
                )

                ProviderCallResult(
                    provider = entry.name,
                    fileUrl = fileUrl,
                    title = title.take(120),
                    ext = ext,
                    audioUrl = audioUrl,
                    thumbnail = thumb
                )
            }
        }
    }

    fun dig(root: Any?, path: String): Any? {
        if (path.isBlank()) return null
        var cur: Any? = root
        for (part in path.split(".")) {
            if (cur == null || cur === JSONObject.NULL) return null
            cur = when (cur) {
                is JSONArray -> {
                    val idx = part.toIntOrNull() ?: return null
                    if (idx in 0 until cur.length()) cur.opt(idx) else null
                }
                is JSONObject -> if (cur.has(part)) cur.opt(part) else null
                else -> return null
            }
        }
        return if (cur === JSONObject.NULL) null else cur
    }

    fun renderTemplate(template: String, ctx: Map<String, String>): String {
        return placeholderRegex.replace(template) { m ->
            ctx[m.groupValues[1]].orEmpty()
        }
    }

    fun parseProvidersJson(rawJson: String): Result<List<CustomProviderEntity>> = runCatching {
        val trimmed = rawJson.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                if (obj.has("providers")) obj.getJSONArray("providers")
                else JSONArray().put(obj)
            }
            else -> throw IllegalArgumentException("Expected a JSON object or array matching providers.json")
        }

        val parsed = mutableListOf<CustomProviderEntity>()
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val name = item.optString("name").trim()
            val req = item.optJSONObject("request")
                ?: throw IllegalArgumentException("Provider #$i is missing 'request' block")
            val reqUrl = req.optString("url").trim()
            if (name.isBlank() || reqUrl.isBlank()) {
                throw IllegalArgumentException("Provider #$i requires both 'name' and 'request.url'")
            }
            val auth = item.optJSONObject("auth")
            val extract = item.optJSONObject("extract")
            parsed.add(
                CustomProviderEntity(
                    name = name,
                    enabled = item.optBoolean("enabled", true),
                    priority = item.optInt("priority", 50),
                    matchPatternsJson = item.optJSONArray("match")?.toString() ?: "[]",
                    apiKey = item.optString("key", ""),
                    keyEnv = item.optString("key_env", ""),
                    authType = auth?.optString("type", "none").orEmpty().ifBlank { "none" },
                    authName = auth?.optString("name", "").orEmpty(),
                    method = req.optString("method", "GET").uppercase(),
                    requestUrl = reqUrl,
                    paramsJson = req.optJSONObject("params")?.toString() ?: "{}",
                    headersJson = req.optJSONObject("headers")?.toString() ?: "{}",
                    bodyJson = req.optJSONObject("body")?.toString() ?: "{}",
                    extractFileUrl = extract?.optString("file_url", "").orEmpty(),
                    extractAudioUrl = extract?.optString("audio_url", "").orEmpty(),
                    extractTitle = extract?.optString("title", "").orEmpty(),
                    extractThumbnail = extract?.optString("thumbnail", "").orEmpty(),
                    extractExt = extract?.optString("ext", "").orEmpty()
                )
            )
        }
        parsed
    }

    fun exportProvidersJson(providers: List<CustomProviderEntity>): String {
        val arr = JSONArray()
        providers.forEach { p ->
            val obj = JSONObject().apply {
                put("name", p.name)
                put("enabled", p.enabled)
                put("priority", p.priority)
                put("match", JSONArray(p.matchPatternsJson.ifBlank { "[]" }))
                if (p.keyEnv.isNotBlank()) put("key_env", p.keyEnv)
                if (p.apiKey.isNotBlank()) put("key", p.apiKey)
                if (p.authType != "none" && p.authName.isNotBlank()) {
                    put("auth", JSONObject().apply {
                        put("type", p.authType)
                        put("name", p.authName)
                    })
                }
                put("request", JSONObject().apply {
                    put("method", p.method)
                    put("url", p.requestUrl)
                    put("params", runCatching { JSONObject(p.paramsJson.ifBlank { "{}" }) }.getOrElse { JSONObject() })
                    put("headers", runCatching { JSONObject(p.headersJson.ifBlank { "{}" }) }.getOrElse { JSONObject() })
                    put("body", runCatching { JSONObject(p.bodyJson.ifBlank { "{}" }) }.getOrElse { JSONObject() })
                })
                put("extract", JSONObject().apply {
                    if (p.extractFileUrl.isNotBlank()) put("file_url", p.extractFileUrl)
                    if (p.extractAudioUrl.isNotBlank()) put("audio_url", p.extractAudioUrl)
                    if (p.extractTitle.isNotBlank()) put("title", p.extractTitle)
                    if (p.extractThumbnail.isNotBlank()) put("thumbnail", p.extractThumbnail)
                    if (p.extractExt.isNotBlank()) put("ext", p.extractExt)
                })
            }
            arr.put(obj)
        }
        return JSONObject().put("providers", arr).toString(2)
    }

    private fun parseStringMap(rawJson: String): Map<String, String> {
        return runCatching {
            val obj = JSONObject(rawJson.ifBlank { "{}" })
            val map = linkedMapOf<String, String>()
            obj.keys().forEach { key ->
                map[key] = obj.opt(key)?.toString().orEmpty()
            }
            map
        }.getOrDefault(emptyMap())
    }

    internal fun extractErrorMessage(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isBlank()) return ""
        val parsed = runCatching { parseAnyJson(trimmed) }.getOrNull()
        if (parsed != null) {
            val candidatePaths = listOf(
                "error.message",
                "error.error",
                "detail.message",
                "detail",
                "message",
                "error",
                "msg",
                "0.error",
                "0.message"
            )
            for (path in candidatePaths) {
                val found = dig(parsed, path)
                if (found is String && found.isNotBlank()) {
                    return cleanWhitespace(found).take(160)
                }
            }
        }
        return cleanWhitespace(trimmed).take(140)
    }

    internal fun renderJsonObject(obj: JSONObject, ctx: Map<String, String>): JSONObject {
        val out = JSONObject()
        obj.keys().forEach { key ->
            out.put(key, renderJsonValue(obj.opt(key), ctx))
        }
        return out
    }

    private fun renderJsonArray(arr: JSONArray, ctx: Map<String, String>): JSONArray {
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            out.put(renderJsonValue(arr.opt(i), ctx))
        }
        return out
    }

    private fun renderJsonValue(value: Any?, ctx: Map<String, String>): Any? {
        return when (value) {
            is String -> renderTemplate(value, ctx)
            is JSONObject -> renderJsonObject(value, ctx)
            is JSONArray -> renderJsonArray(value, ctx)
            else -> value
        }
    }

    private fun cleanWhitespace(text: String): String =
        text.replace(Regex("""\s+"""), " ").trim()

    private fun parseAnyJson(raw: String): Any {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
    }
}
