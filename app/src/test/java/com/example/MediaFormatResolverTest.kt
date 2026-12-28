package com.example

import com.example.data.download.MediaFormatResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaFormatResolverTest {

    @Test
    fun octetStreamWithMp4MagicBytesResolvesToMp4NeverBin() {
        val mp4Header = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00, 0x00, 0x02, 0x00
        )
        val resolved = MediaFormatResolver.resolve(
            headerMime = "application/octet-stream",
            contentDisposition = null,
            responseUrl = "https://cdn.example.com/download?id=123",
            originalUrl = "https://cdn.example.com/download?id=123",
            requestedExtension = "mp4",
            headerBytes = mp4Header
        )
        assertEquals("mp4", resolved.extension)
        assertEquals("video/mp4", resolved.mimeType)
    }

    @Test
    fun octetStreamWithoutMagicBytesFallsBackToRequestedMp4NeverBin() {
        val resolved = MediaFormatResolver.resolve(
            headerMime = "application/octet-stream",
            contentDisposition = null,
            responseUrl = "https://cdn.example.com/stream",
            originalUrl = "https://cdn.example.com/stream",
            requestedExtension = "mp4",
            headerBytes = ByteArray(16) { 0x01 }
        )
        assertEquals("mp4", resolved.extension)
        assertEquals("video/mp4", resolved.mimeType)
    }

    @Test
    fun octetStreamWithM4aBrandResolvesToM4aAudio() {
        val m4aHeader = byteArrayOf(
            0x00, 0x00, 0x00, 0x1C,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte()
        )
        val resolved = MediaFormatResolver.resolve(
            headerMime = "application/octet-stream",
            contentDisposition = null,
            responseUrl = "https://rr1---sn.googlevideo.com/videoplayback",
            originalUrl = "https://rr1---sn.googlevideo.com/videoplayback",
            requestedExtension = "m4a",
            headerBytes = m4aHeader
        )
        assertEquals("m4a", resolved.extension)
        assertEquals("audio/mp4", resolved.mimeType)
    }

    @Test
    fun contentDispositionFilenameOverridesGenericOctetStream() {
        val resolved = MediaFormatResolver.resolve(
            headerMime = "binary/octet-stream",
            contentDisposition = """attachment; filename="my_clip.webm"""",
            responseUrl = "https://cdn.example.com/dl",
            originalUrl = "https://cdn.example.com/dl",
            requestedExtension = "mp4",
            headerBytes = ByteArray(16) { 0x02 }
        )
        assertEquals("webm", resolved.extension)
        assertEquals("video/webm", resolved.mimeType)
    }

    @Test
    fun id3AndAudioMpegResolveToMp3() {
        val id3Header = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 0x04, 0x00, 0x00)
        val fromMagic = MediaFormatResolver.resolve(
            headerMime = "application/octet-stream",
            contentDisposition = null,
            responseUrl = "https://cdn.example.com/audio",
            originalUrl = "https://cdn.example.com/audio",
            requestedExtension = "mp3",
            headerBytes = id3Header
        )
        assertEquals("mp3", fromMagic.extension)
        assertEquals("audio/mpeg", fromMagic.mimeType)

        val fromMime = MediaFormatResolver.resolve(
            headerMime = "audio/mpeg; charset=binary",
            contentDisposition = null,
            responseUrl = "https://cdn.example.com/audio",
            originalUrl = "https://cdn.example.com/audio",
            requestedExtension = "mp4",
            headerBytes = ByteArray(0)
        )
        assertEquals("mp3", fromMime.extension)
        assertEquals("audio/mpeg", fromMime.mimeType)
    }

    @Test
    fun errorResponsesDetectedWhileRealMediaPasses() {
        assertTrue(MediaFormatResolver.isErrorResponse("text/html; charset=utf-8", ByteArray(0)))
        assertTrue(MediaFormatResolver.isErrorResponse("application/json", ByteArray(0)))
        assertTrue(
            MediaFormatResolver.isErrorResponse(
                "application/octet-stream",
                "<!DOCTYPE html><html>error</html>".toByteArray()
            )
        )
        val mp4Header = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte()
        )
        assertFalse(MediaFormatResolver.isErrorResponse("application/octet-stream", mp4Header))
    }

    @Test
    fun buildOutputFileNameAndSanitizeExtensionPreventBinAndDoubleExtensions() {
        assertEquals("mp4", MediaFormatResolver.sanitizeExtension("bin", "mp4"))
        assertEquals("mkv", MediaFormatResolver.sanitizeExtension(".MKV", "mp4"))
        assertEquals("my_video.mp4", MediaFormatResolver.buildOutputFileName("my_video.bin", "mp4"))
        assertEquals("my_video.mp4", MediaFormatResolver.buildOutputFileName("my_video.mp4", "mp4"))
        assertEquals("song.m4a", MediaFormatResolver.buildOutputFileName("song.mp4", "m4a"))
    }
}
