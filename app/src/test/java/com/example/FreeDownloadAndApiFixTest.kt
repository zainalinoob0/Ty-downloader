package com.example

import com.example.data.DownloadRepository
import com.example.data.local.CustomProviderEntity
import com.example.data.model.DownloadFormat
import com.example.data.model.VideoQuality
import com.example.data.remote.CustomProviderEngine
import com.example.data.remote.DefaultProvidersCatalog
import com.example.data.remote.FreeYouTubeExtractor
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FreeDownloadAndApiFixTest {

    private val okHttp = OkHttpClient()
    private val engine = CustomProviderEngine(okHttp)
    private val extractor = FreeYouTubeExtractor(okHttp)

    @Test
    fun renderJsonObjectSubstitutesPlaceholdersInsideNestedArrays() {
        val body = JSONObject("""{"videos":[{"url":"{url}"}],"preferredQuality":"{quality_label}","preferredFormat":"{format}","storeInKVStore":true}""")
        val rendered = engine.renderJsonObject(
            body,
            mapOf(
                "url" to "https://youtu.be/abc123DEF45",
                "quality_label" to "720p",
                "format" to "mp4"
            )
        )
        assertEquals(
            "https://youtu.be/abc123DEF45",
            rendered.getJSONArray("videos").getJSONObject(0).getString("url")
        )
        assertEquals("720p", rendered.getString("preferredQuality"))
        assertEquals("mp4", rendered.getString("preferredFormat"))
        assertTrue(rendered.getBoolean("storeInKVStore"))
    }

    @Test
    fun extractErrorMessageUnwrapsNestedJsonAndStripsNewlines() {
        val apifyError = """
            {
              "error": {
                "type": "invalid-input",
                "message": "Input is not valid:\nField input.videos is required"
              }
            }
        """.trimIndent()
        val parsed = engine.extractErrorMessage(apifyError)
        assertEquals("Input is not valid: Field input.videos is required", parsed)
        assertFalse(parsed.contains("{"))
        assertFalse(parsed.contains("\n"))
    }

    @Test
    fun digExtractsFromJsonArrayDatasetItems() {
        val array = JSONArray("""[{"title":"Demo","downloadUrl":"https://cdn.example.com/v.mp4","ext":"mp4"}]""")
        assertEquals("https://cdn.example.com/v.mp4", engine.dig(array, "0.downloadUrl"))
        assertEquals("Demo", engine.dig(array, "0.title"))
    }

    @Test
    fun repairBuiltInProviderDefinitionsPreservesApiKeyAndStats() {
        val oldApify = CustomProviderEntity(
            id = 6L,
            name = "Apify",
            enabled = true,
            priority = 35,
            matchPatternsJson = """["youtube\\.com","youtu\\.be"]""",
            apiKey = "apify_api_user_secret_token",
            keyEnv = "APIFY_TOKEN",
            authType = "query",
            authName = "token",
            method = "POST",
            requestUrl = "https://api.apify.com/v2/actors/streamers~youtube-video-downloader/runs",
            paramsJson = "{}",
            headersJson = "{}",
            bodyJson = """{"startUrls":[{"url":"{url}"}]}""",
            extractFileUrl = "data.downloadUrl",
            creditsUsed = 42,
            totalRequests = 50,
            consecutiveFailures = 3,
            cooldownUntil = 999999L,
            lastError = "HTTP 400",
            isBuiltInDefault = true
        )

        val repaired = DefaultProvidersCatalog.repairedDefinitionFor(oldApify)
        assertNotNull(repaired)
        assertEquals("apify_api_user_secret_token", repaired!!.apiKey)
        assertEquals(42, repaired.creditsUsed)
        assertEquals(50, repaired.totalRequests)
        assertTrue(repaired.requestUrl.endsWith("/run-sync-get-dataset-items"))
        assertTrue(repaired.bodyJson.contains("\"videos\""))
        assertEquals("0.downloadUrl", repaired.extractFileUrl)
        assertEquals(0, repaired.consecutiveFailures)
        assertNull(repaired.lastError)

        // Calling again on already-repaired entity returns null (idempotent)
        assertNull(DefaultProvidersCatalog.repairedDefinitionFor(repaired))

        val oldFastSaver = oldApify.copy(
            id = 2L,
            name = "FastSaver",
            apiKey = "fs_live_key",
            method = "GET",
            requestUrl = "https://api.fastsaver.io/v1/fetch",
            bodyJson = "{}"
        )
        val repairedFs = DefaultProvidersCatalog.repairedDefinitionFor(oldFastSaver)
        assertNotNull(repairedFs)
        assertEquals("fs_live_key", repairedFs!!.apiKey)
        assertEquals("POST", repairedFs.method)
        assertEquals("https://api.fastsaver.io/v1/youtube/download", repairedFs.requestUrl)
    }

    @Test
    fun freeYouTubeExtractorParsesProgressiveVideoAndAdaptiveAudio() {
        val sampleJson = """
            {
              "playabilityStatus": {"status": "OK"},
              "videoDetails": {"title": "Test Video", "author": "Test Channel"},
              "streamingData": {
                "formats": [
                  {
                    "itag": 18,
                    "url": "https://rr1.googlevideo.com/v360.mp4",
                    "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
                    "height": 360,
                    "bitrate": 500000,
                    "qualityLabel": "360p",
                    "contentLength": "1234567"
                  },
                  {
                    "itag": 22,
                    "url": "https://rr1.googlevideo.com/v720.mp4",
                    "mimeType": "video/mp4; codecs=\"avc1.64001F, mp4a.40.2\"",
                    "height": 720,
                    "bitrate": 1500000,
                    "qualityLabel": "720p",
                    "contentLength": "4567890"
                  }
                ],
                "adaptiveFormats": [
                  {
                    "itag": 140,
                    "url": "https://rr1.googlevideo.com/audio.m4a",
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "bitrate": 128000,
                    "contentLength": "987654"
                  }
                ]
              }
            }
        """.trimIndent()

        val videoBest = extractor.parsePlayerResponse(sampleJson, DownloadFormat.MP4, VideoQuality.BEST).getOrThrow()
        assertEquals("Test Video", videoBest.title)
        assertEquals("https://rr1.googlevideo.com/v720.mp4", videoBest.streamUrl)
        assertEquals("mp4", videoBest.ext)
        assertEquals("720p", videoBest.qualityLabel)

        val video480 = extractor.parsePlayerResponse(sampleJson, DownloadFormat.MP4, VideoQuality.Q480).getOrThrow()
        assertEquals("360p", video480.qualityLabel)

        val audio = extractor.parsePlayerResponse(sampleJson, DownloadFormat.MP3, VideoQuality.BEST).getOrThrow()
        assertEquals("https://rr1.googlevideo.com/audio.m4a", audio.streamUrl)
        assertEquals("m4a", audio.ext)
        assertEquals("audio/mp4", audio.mimeType)
    }

    @Test
    fun freeYouTubeExtractorSurfacesPlayabilityError() {
        val blocked = """
            {
              "playabilityStatus": {
                "status": "LOGIN_REQUIRED",
                "reason": "Sign in to confirm you're not a bot"
              }
            }
        """.trimIndent()
        val result = extractor.parsePlayerResponse(blocked, DownloadFormat.MP4, VideoQuality.BEST)
        assertTrue(result.isFailure)
        assertEquals("Sign in to confirm you're not a bot", result.exceptionOrNull()?.message)
    }

    @Test
    fun routeSymbolsAvoidMissingFontGlyphs() {
        val combined = DownloadRepository.ROUTE_SEP + DownloadRepository.ROUTE_OK + DownloadRepository.ROUTE_FAIL
        assertFalse(combined.contains('→'))
        assertFalse(combined.contains('✓'))
        assertFalse(combined.contains('✗'))
    }
}
