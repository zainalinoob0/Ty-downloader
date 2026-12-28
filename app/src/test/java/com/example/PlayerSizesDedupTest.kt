package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.DownloadRepository
import com.example.data.download.DownloadEngine
import com.example.data.local.ClipFetchDatabase
import com.example.data.local.DownloadItemEntity
import com.example.data.local.DownloadedFolderScanner
import com.example.data.local.PreferencesRepository
import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadStatus
import com.example.data.model.InspectedMedia
import com.example.data.model.LinkType
import com.example.data.model.VideoQuality
import com.example.data.remote.CompanionServerClient
import com.example.data.remote.CustomProviderEngine
import com.example.data.remote.FreeYouTubeExtractor
import com.example.data.remote.MediaInspector
import com.example.ui.components.formatDurationMs
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerSizesDedupTest {

    private lateinit var context: Context
    private lateinit var db: ClipFetchDatabase
    private lateinit var extractor: FreeYouTubeExtractor
    private lateinit var repository: DownloadRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ClipFetchDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val okHttp = OkHttpClient()
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        extractor = FreeYouTubeExtractor(okHttp)
        val prefs = PreferencesRepository(context)
        val inspector = MediaInspector(okHttp, moshi, extractor)
        val companion = CompanionServerClient(okHttp, moshi)
        val customEngine = CustomProviderEngine(okHttp)
        val scanner = DownloadedFolderScanner(context)
        val downloadEngine = DownloadEngine(context, okHttp, db.downloadItemDao())
        repository = DownloadRepository(
            dao = db.downloadItemDao(),
            providerDao = db.customProviderDao(),
            preferencesRepository = prefs,
            mediaInspector = inspector,
            companionClient = companion,
            customProviderEngine = customEngine,
            freeYouTubeExtractor = extractor,
            downloadEngine = downloadEngine,
            folderScanner = scanner
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun parseFormatSizesComputesExactCombinedAdaptiveAndProgressiveTotals() {
        val raw = """
            {
              "videoDetails": { "lengthSeconds": "120" },
              "streamingData": {
                "formats": [
                  { "mimeType": "video/mp4; codecs=\"avc1\"", "height": 360, "contentLength": "5000000" }
                ],
                "adaptiveFormats": [
                  { "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "contentLength": "2000000" },
                  { "mimeType": "video/mp4; codecs=\"avc1\"", "height": 1080, "contentLength": "30000000" },
                  { "mimeType": "video/mp4; codecs=\"avc1\"", "height": 720, "contentLength": "15000000" },
                  { "mimeType": "video/mp4; codecs=\"avc1\"", "height": 480, "contentLength": "8000000" }
                ]
              }
            }
        """.trimIndent()

        val result = extractor.parseFormatSizes(raw).getOrThrow()
        assertEquals(120, result.durationSeconds)
        assertFalse(result.estimated)
        assertEquals(2_000_000L, result.audioSizeBytes)
        assertEquals(32_000_000L, result.videoSizes[VideoQuality.Q1080])
        assertEquals(17_000_000L, result.videoSizes[VideoQuality.Q720])
        assertEquals(10_000_000L, result.videoSizes[VideoQuality.Q480])
        assertEquals(32_000_000L, result.videoSizes[VideoQuality.BEST])
    }

    @Test
    fun parseFormatSizesFallsBackToBitrateEstimateWhenContentLengthMissing() {
        val raw = """
            {
              "videoDetails": { "lengthSeconds": "100" },
              "streamingData": {
                "adaptiveFormats": [
                  { "mimeType": "audio/mp4", "bitrate": 160000, "approxDurationMs": "100000" },
                  { "mimeType": "video/mp4", "height": 720, "bitrate": 1600000, "approxDurationMs": "100000" }
                ]
              }
            }
        """.trimIndent()

        val result = extractor.parseFormatSizes(raw).getOrThrow()
        assertTrue(result.estimated)
        assertEquals(2_000_000L, result.audioSizeBytes)
        assertEquals(22_000_000L, result.videoSizes[VideoQuality.Q720])
        assertEquals(22_000_000L, result.videoSizes[VideoQuality.BEST])
    }

    @Test
    fun inspectedMediaSizeBytesForResolvesQualityAndAudioFallback() {
        val media = InspectedMedia(
            originalUrl = "https://youtu.be/dQw4w9WgXcQ",
            canonicalUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = "Sample",
            author = "Author",
            thumbnailUrl = null,
            linkType = LinkType.YOUTUBE_VIDEO,
            videoId = "dQw4w9WgXcQ",
            playlistId = null,
            contentLengthBytes = 50_000_000L,
            qualitySizes = mapOf(
                VideoQuality.BEST to 50_000_000L,
                VideoQuality.Q720 to 20_000_000L
            ),
            audioSizeBytes = 3_500_000L
        )

        assertEquals(3_500_000L, media.sizeBytesFor(DownloadFormat.MP3, VideoQuality.Q720))
        assertEquals(20_000_000L, media.sizeBytesFor(DownloadFormat.MP4, VideoQuality.Q720))
        // Missing 480p falls back to BEST
        assertEquals(50_000_000L, media.sizeBytesFor(DownloadFormat.MP4, VideoQuality.Q480))
    }

    @Test
    fun findDuplicateDownloadMatchesSameYouTubeIdAcrossFormatsAndIgnoresFailed() = runBlocking {
        val dao = db.downloadItemDao()
        dao.insert(
            DownloadItemEntity(
                url = "https://youtu.be/dQw4w9WgXcQ",
                canonicalUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                title = "Existing Completed",
                author = "Channel",
                thumbnailUrl = null,
                linkType = LinkType.YOUTUBE_VIDEO.name,
                format = DownloadFormat.MP4.name,
                quality = VideoQuality.Q1080.name,
                includeSubtitles = false,
                embedThumbnail = true,
                numberPlaylist = false,
                status = DownloadStatus.COMPLETED.name
            )
        )
        dao.insert(
            DownloadItemEntity(
                url = "https://youtu.be/abc123DEF45",
                canonicalUrl = "https://www.youtube.com/watch?v=abc123DEF45",
                title = "Failed Item",
                author = "Channel",
                thumbnailUrl = null,
                linkType = LinkType.YOUTUBE_VIDEO.name,
                format = DownloadFormat.MP4.name,
                quality = VideoQuality.BEST.name,
                includeSubtitles = false,
                embedThumbnail = true,
                numberPlaylist = false,
                status = DownloadStatus.FAILED.name
            )
        )

        // Same YouTube video ID via watch URL + same MP4 format -> duplicate detected
        val dup = repository.findDuplicateDownload(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            DownloadFormat.MP4
        )
        assertNotNull(dup)

        // Different format (MP3) -> allowed
        val mp3Allowed = repository.findDuplicateDownload(
            "https://youtu.be/dQw4w9WgXcQ",
            DownloadFormat.MP3
        )
        assertNull(mp3Allowed)

        // Failed item -> retry allowed, not treated as duplicate
        val failedAllowed = repository.findDuplicateDownload(
            "https://www.youtube.com/watch?v=abc123DEF45",
            DownloadFormat.MP4
        )
        assertNull(failedAllowed)
    }

    @Test
    fun formatDurationMsFormatsSecondsMinutesAndHours() {
        assertEquals("00:00", formatDurationMs(0L))
        assertEquals("01:05", formatDurationMs(65_000L))
        assertEquals("1:01:01", formatDurationMs(3_661_000L))
    }
}
