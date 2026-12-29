package com.example

import com.example.data.model.DownloadStatus
import com.example.domain.UrlParserAndCommandBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadControlsTest {

    @Test
    fun pausedStatusFlagsAreConsistent() {
        assertTrue(DownloadStatus.PAUSED.isPaused)
        assertFalse(DownloadStatus.PAUSED.isActive)
        assertFalse(DownloadStatus.DOWNLOADING.isPaused)
        assertTrue(DownloadStatus.DOWNLOADING.isActive)
    }

    @Test
    fun computeRemainingBytesClampsAtZeroAndHandlesUnknownTotal() {
        assertEquals(600L, UrlParserAndCommandBuilder.computeRemainingBytes(400L, 1000L))
        assertEquals(0L, UrlParserAndCommandBuilder.computeRemainingBytes(1200L, 1000L))
        assertEquals(-1L, UrlParserAndCommandBuilder.computeRemainingBytes(400L, -1L))
        assertEquals(-1L, UrlParserAndCommandBuilder.computeRemainingBytes(400L, 0L))
    }

    @Test
    fun computeEtaSecondsAndFormatEta() {
        assertEquals(10L, UrlParserAndCommandBuilder.computeEtaSeconds(500L, 1000L, 50L))
        assertEquals(-1L, UrlParserAndCommandBuilder.computeEtaSeconds(500L, 1000L, 0L))
        assertEquals(-1L, UrlParserAndCommandBuilder.computeEtaSeconds(500L, -1L, 50L))
        assertEquals("<1s", UrlParserAndCommandBuilder.formatEta(0L))
        assertEquals("45s", UrlParserAndCommandBuilder.formatEta(45L))
        assertEquals("2m 05s", UrlParserAndCommandBuilder.formatEta(125L))
        assertEquals("1h 02m", UrlParserAndCommandBuilder.formatEta(3725L))
    }

    @Test
    fun extractPlaybackTimestampSecondsParsesCommonYouTubeFormats() {
        assertEquals(142, UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds("https://www.youtube.com/watch?v=abc123&t=142"))
        assertEquals(90, UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds("https://youtu.be/abc123?t=1m30s"))
        assertEquals(3723, UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds("https://www.youtube.com/watch?v=abc123&t=1h2m3s"))
        assertEquals(45, UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds("https://www.youtube.com/watch?v=abc123&time_continue=45"))
        assertEquals(120, UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds("https://www.youtube.com/watch?v=abc123#t=2m"))
        assertEquals(30, UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds("https://www.youtube.com/watch?v=abc123&start=30s"))
        assertEquals(0, UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds("https://www.youtube.com/watch?v=abc123&t=0"))
        assertEquals(0, UrlParserAndCommandBuilder.extractPlaybackTimestampSeconds("https://www.youtube.com/watch?v=abc123"))
    }

    @Test
    fun isShortVideoPlaybackDistinguishesLongVideosFromShorts() {
        // Vertical 45s video -> Short
        assertTrue(
            com.example.ui.components.isShortVideoPlayback(
                declaredShort = false,
                isAudio = false,
                videoWidth = 1080,
                videoHeight = 1920,
                pixelWidthHeightRatio = 1f,
                durationMs = 45_000L
            )
        )
        // Landscape 10m video even if declaredShort=true -> NOT a Short
        assertFalse(
            com.example.ui.components.isShortVideoPlayback(
                declaredShort = true,
                isAudio = false,
                videoWidth = 1920,
                videoHeight = 1080,
                pixelWidthHeightRatio = 1f,
                durationMs = 600_000L
            )
        )
        // Landscape 30s clip even if declaredShort=true -> NOT a Short
        assertFalse(
            com.example.ui.components.isShortVideoPlayback(
                declaredShort = true,
                isAudio = false,
                videoWidth = 1280,
                videoHeight = 720,
                pixelWidthHeightRatio = 1f,
                durationMs = 30_000L
            )
        )
        // Vertical 10m long video -> NOT a Short
        assertFalse(
            com.example.ui.components.isShortVideoPlayback(
                declaredShort = false,
                isAudio = false,
                videoWidth = 1080,
                videoHeight = 1920,
                pixelWidthHeightRatio = 1f,
                durationMs = 600_000L
            )
        )
        // Anamorphic video whose effective width exceeds height -> NOT a Short
        assertFalse(
            com.example.ui.components.isShortVideoPlayback(
                declaredShort = true,
                isAudio = false,
                videoWidth = 960,
                videoHeight = 1080,
                pixelWidthHeightRatio = 2f,
                durationMs = 60_000L
            )
        )
        // Audio -> NEVER a Short
        assertFalse(
            com.example.ui.components.isShortVideoPlayback(
                declaredShort = true,
                isAudio = true,
                videoWidth = 0,
                videoHeight = 0,
                pixelWidthHeightRatio = 1f,
                durationMs = 30_000L
            )
        )
    }
}
