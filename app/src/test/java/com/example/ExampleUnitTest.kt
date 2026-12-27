package com.example

import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadOptions
import com.example.data.model.LinkType
import com.example.data.model.VideoQuality
import com.example.domain.UrlParserAndCommandBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun parsesStandardYouTubeWatchUrl() {
        val parsed = UrlParserAndCommandBuilder.parseLink("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=12s")
        assertNotNull(parsed)
        assertEquals(LinkType.YOUTUBE_VIDEO, parsed!!.linkType)
        assertEquals("dQw4w9WgXcQ", parsed.videoId)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", parsed.canonicalUrl)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", parsed.thumbnailUrl)
    }

    @Test
    fun parsesSocialLinksAndBuildsKeyCutCliCommand() {
        val tiktok = UrlParserAndCommandBuilder.parseLink("https://www.tiktok.com/@creator/video/12345")
        assertNotNull(tiktok)
        assertEquals(LinkType.TIKTOK, tiktok!!.linkType)

        val ig = UrlParserAndCommandBuilder.parseLink("https://www.instagram.com/reel/ABC123/")
        assertNotNull(ig)
        assertEquals(LinkType.INSTAGRAM, ig!!.linkType)

        val cmd = UrlParserAndCommandBuilder.buildKeyCutCliCommand(
            url = "https://youtu.be/dQw4w9WgXcQ",
            options = DownloadOptions(
                format = DownloadFormat.MP4,
                quality = VideoQuality.Q720,
                selectedProvider = "myapi"
            )
        )
        assertTrue(cmd.contains("python keycut.py"))
        assertTrue(cmd.contains("-q 720"))
        assertTrue(cmd.contains("--provider 'myapi'"))
    }

    @Test
    fun formatsBytesReadable() {
        assertEquals("512 B", UrlParserAndCommandBuilder.formatBytes(512))
        assertEquals("1.0 KB", UrlParserAndCommandBuilder.formatBytes(1024))
        assertEquals("2.5 MB", UrlParserAndCommandBuilder.formatBytes((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun extractsAndDeduplicatesBulkUrls() {
        val raw = """
            https://youtu.be/dQw4w9WgXcQ
            https://www.youtube.com/@OpenAI/shorts,
            https://youtu.be/dQw4w9WgXcQ
            https://www.youtube.com/playlist?list=PL1234567890
        """.trimIndent()
        val urls = UrlParserAndCommandBuilder.extractAllUrls(raw)
        assertEquals(3, urls.size)
        assertEquals("https://youtu.be/dQw4w9WgXcQ", urls[0])
        assertEquals("https://www.youtube.com/@OpenAI/shorts", urls[1])
        assertEquals("https://www.youtube.com/playlist?list=PL1234567890", urls[2])
    }

    @Test
    fun parsesYouTubeChannelAndShortsUrls() {
        val channel = UrlParserAndCommandBuilder.parseLink("https://www.youtube.com/@OpenAI")
        assertNotNull(channel)
        assertEquals(LinkType.YOUTUBE_CHANNEL, channel!!.linkType)
        assertTrue(channel.linkType.isBulkTarget)

        val shorts = UrlParserAndCommandBuilder.parseLink("https://www.youtube.com/@OpenAI/shorts/")
        assertNotNull(shorts)
        assertEquals(LinkType.YOUTUBE_CHANNEL_SHORTS, shorts!!.linkType)
        assertTrue(shorts.linkType.isBulkTarget)
    }

    @Test
    fun normalizesChannelTargetTab() {
        assertEquals(
            "https://www.youtube.com/@OpenAI/shorts",
            UrlParserAndCommandBuilder.normalizeChannelTab("https://www.youtube.com/@OpenAI/videos", "shorts")
        )
        assertEquals(
            "https://www.youtube.com/@OpenAI/videos",
            UrlParserAndCommandBuilder.normalizeChannelTab("https://www.youtube.com/@OpenAI/shorts/", "videos")
        )
        assertEquals(
            "https://www.youtube.com/@OpenAI",
            UrlParserAndCommandBuilder.normalizeChannelTab("https://www.youtube.com/@OpenAI/streams", "all")
        )
    }

    @Test
    fun buildsBulkCliCommandWithLimitAndAudio() {
        val urls = listOf(
            "https://www.youtube.com/@OpenAI/videos",
            "https://youtu.be/dQw4w9WgXcQ"
        )
        val cmd = UrlParserAndCommandBuilder.buildBulkCliCommand(
            urls = urls,
            options = DownloadOptions(
                format = DownloadFormat.MP3,
                maxItems = 25
            )
        )
        assertTrue(cmd.contains("-a batch_urls.txt"))
        assertTrue(cmd.contains("-x --audio-format mp3"))
        assertTrue(cmd.contains("--playlist-end 25"))
        assertTrue(cmd.contains("https://www.youtube.com/@OpenAI/videos"))
    }
}
