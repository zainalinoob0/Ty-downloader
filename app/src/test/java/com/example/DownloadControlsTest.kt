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
}
