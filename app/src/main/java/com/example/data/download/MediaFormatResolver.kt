package com.example.data.download

import android.webkit.MimeTypeMap
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class ResolvedMediaFormat(
    val extension: String,
    val mimeType: String
)

/**
 * Resolves the true media file extension and MIME type for downloaded streams.
 *
 * Crucially ignores generic binary types such as `application/octet-stream`
 * (which Android's [MimeTypeMap] otherwise maps to `.bin`) and prefers
 * stream magic bytes -> explicit media Content-Type -> Content-Disposition ->
 * URL extension -> caller hint -> `mp4`.
 */
object MediaFormatResolver {

    val ALLOWED_MEDIA_EXTENSIONS: Set<String> = setOf(
        "mp4", "m4v", "webm", "mkv", "mov", "avi", "flv", "3gp", "ts",
        "mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac"
    )

    val AUDIO_EXTENSIONS: Set<String> = setOf(
        "mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac"
    )

    private val GENERIC_MIME_TYPES: Set<String> = setOf(
        "application/octet-stream",
        "binary/octet-stream",
        "application/force-download",
        "application/x-download",
        "application/download",
        "application/unknown",
        "application/binary",
        "application/x-binary",
        "*/*"
    )

    private val REJECTED_ERROR_MIME_PREFIXES: List<String> = listOf(
        "text/html",
        "application/xhtml",
        "application/json",
        "text/plain",
        "application/xml",
        "text/xml"
    )

    private val MIME_TO_EXT: Map<String, String> = mapOf(
        "video/mp4" to "mp4",
        "video/x-m4v" to "m4v",
        "video/webm" to "webm",
        "video/x-matroska" to "mkv",
        "video/matroska" to "mkv",
        "video/quicktime" to "mov",
        "video/x-msvideo" to "avi",
        "video/avi" to "avi",
        "video/x-flv" to "flv",
        "video/3gpp" to "3gp",
        "video/mp2t" to "ts",
        "audio/mpeg" to "mp3",
        "audio/mp3" to "mp3",
        "audio/x-mpeg" to "mp3",
        "audio/mp4" to "m4a",
        "audio/x-m4a" to "m4a",
        "audio/m4a" to "m4a",
        "audio/aac" to "aac",
        "audio/x-aac" to "aac",
        "audio/ogg" to "ogg",
        "application/ogg" to "ogg",
        "audio/opus" to "opus",
        "audio/webm" to "webm",
        "audio/wav" to "wav",
        "audio/x-wav" to "wav",
        "audio/wave" to "wav",
        "audio/flac" to "flac",
        "audio/x-flac" to "flac"
    )

    private val EXT_TO_MIME: Map<String, String> = mapOf(
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo",
        "flv" to "video/x-flv",
        "3gp" to "video/3gpp",
        "ts" to "video/mp2t",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "ogg" to "audio/ogg",
        "oga" to "audio/ogg",
        "opus" to "audio/opus",
        "wav" to "audio/wav",
        "flac" to "audio/flac"
    )

    private val DISPOSITION_EXT_REGEX = Regex(
        """filename\*?=(?:UTF-8''|")?([^";\r\n]+)"?""",
        RegexOption.IGNORE_CASE
    )

    fun normalizeMime(rawMime: String?): String? {
        val clean = rawMime?.substringBefore(';')?.trim()?.lowercase()
        return clean?.takeIf { it.isNotBlank() }
    }

    fun isErrorResponse(rawMime: String?, headerBytes: ByteArray): Boolean {
        val mime = normalizeMime(rawMime)
        if (mime != null && REJECTED_ERROR_MIME_PREFIXES.any { mime.startsWith(it) }) {
            return true
        }
        if (headerBytes.isNotEmpty()) {
            val prefix = String(
                headerBytes,
                0,
                headerBytes.size.coerceAtMost(64),
                Charsets.ISO_8859_1
            ).trimStart().lowercase()
            if (prefix.startsWith("<!doctype html") ||
                prefix.startsWith("<html") ||
                prefix.startsWith("<?xml") ||
                prefix.startsWith("{\"error")
            ) {
                return true
            }
        }
        return false
    }

    fun sanitizeExtension(rawExt: String?, fallback: String = "mp4"): String {
        val cleaned = rawExt
            ?.trim()
            ?.trimStart('.')
            ?.substringBefore(';')
            ?.substringBefore('?')
            ?.lowercase()
            .orEmpty()
        return if (cleaned in ALLOWED_MEDIA_EXTENSIONS) cleaned else fallback
    }

    fun mimeForExtension(ext: String, preferAudio: Boolean = false): String {
        val safeExt = sanitizeExtension(ext, if (preferAudio) "m4a" else "mp4")
        if (safeExt == "webm" && preferAudio) return "audio/webm"
        return EXT_TO_MIME[safeExt]
            ?: runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(safeExt) }.getOrNull()
                ?.takeIf { it.isNotBlank() && it !in GENERIC_MIME_TYPES }
            ?: if (preferAudio) "audio/mp4" else "video/mp4"
    }

    fun extractExtensionFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val path = runCatching { URI(url.trim()).path }.getOrNull()
            ?: url.substringBefore('?').substringBefore('#')
        val candidate = path.substringAfterLast('/', "").substringAfterLast('.', "").lowercase()
        return candidate.takeIf { it in ALLOWED_MEDIA_EXTENSIONS }
    }

    fun extractExtensionFromContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val rawName = DISPOSITION_EXT_REGEX.find(header)?.groupValues?.getOrNull(1)?.trim()
            ?: return null
        val decoded = runCatching {
            URLDecoder.decode(rawName, StandardCharsets.UTF_8.name())
        }.getOrDefault(rawName)
        val candidate = decoded.trim('"').substringAfterLast('.', "").lowercase()
        return candidate.takeIf { it in ALLOWED_MEDIA_EXTENSIONS }
    }

    fun detectFromMagicBytes(
        bytes: ByteArray,
        hintExt: String? = null,
        headerMime: String? = null,
        urlExt: String? = null
    ): ResolvedMediaFormat? {
        if (bytes.size < 4) return null

        val mime = normalizeMime(headerMime)
        val safeHint = hintExt?.trim()?.trimStart('.')?.lowercase()
        val isAudioHint = safeHint in AUDIO_EXTENSIONS || mime?.startsWith("audio/") == true

        // ISO Base Media File Format (MP4 / M4A / MOV)
        if (bytes.size >= 12 &&
            bytes[4] == 'f'.code.toByte() &&
            bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() &&
            bytes[7] == 'p'.code.toByte()
        ) {
            val brand = String(bytes, 8, 4, Charsets.ISO_8859_1).trim().lowercase()
            return when {
                brand.startsWith("m4a") || brand.startsWith("m4b") ->
                    ResolvedMediaFormat("m4a", "audio/mp4")
                brand == "qt" ->
                    ResolvedMediaFormat("mov", "video/quicktime")
                safeHint == "m4a" || mime == "audio/mp4" || mime == "audio/x-m4a" || urlExt == "m4a" ->
                    ResolvedMediaFormat("m4a", "audio/mp4")
                else ->
                    ResolvedMediaFormat("mp4", "video/mp4")
            }
        }

        // EBML (WebM / Matroska MKV)
        if (bytes[0] == 0x1A.toByte() &&
            bytes[1] == 0x45.toByte() &&
            bytes[2] == 0xDF.toByte() &&
            bytes[3] == 0xA3.toByte()
        ) {
            val headerAscii = String(bytes, 0, bytes.size.coerceAtMost(64), Charsets.ISO_8859_1).lowercase()
            val isMkv = !headerAscii.contains("webm") && (
                headerAscii.contains("matroska") ||
                    safeHint == "mkv" ||
                    urlExt == "mkv" ||
                    mime?.contains("matroska") == true
                )
            return if (isMkv) {
                ResolvedMediaFormat("mkv", "video/x-matroska")
            } else {
                ResolvedMediaFormat("webm", if (isAudioHint) "audio/webm" else "video/webm")
            }
        }

        // MP3 with ID3v2 header
        if (bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()
        ) {
            return ResolvedMediaFormat("mp3", "audio/mpeg")
        }

        // OGG
        if (bytes[0] == 'O'.code.toByte() &&
            bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() &&
            bytes[3] == 'S'.code.toByte()
        ) {
            return ResolvedMediaFormat("ogg", "audio/ogg")
        }

        // FLAC
        if (bytes[0] == 'f'.code.toByte() &&
            bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() &&
            bytes[3] == 'C'.code.toByte()
        ) {
            return ResolvedMediaFormat("flac", "audio/flac")
        }

        // WAV (RIFF....WAVE)
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() &&
            bytes[11] == 'E'.code.toByte()
        ) {
            return ResolvedMediaFormat("wav", "audio/wav")
        }

        // FLV
        if (bytes[0] == 'F'.code.toByte() &&
            bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'V'.code.toByte() &&
            bytes[3] == 0x01.toByte()
        ) {
            return ResolvedMediaFormat("flv", "video/x-flv")
        }

        // MPEG ADTS AAC or raw MP3 frame sync
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
            return if ((b1 and 0xF6) == 0xF0) {
                ResolvedMediaFormat("aac", "audio/aac")
            } else if ((b1 and 0x06) != 0x00) {
                ResolvedMediaFormat("mp3", "audio/mpeg")
            } else {
                null
            }
        }

        return null
    }

    fun resolve(
        headerMime: String?,
        contentDisposition: String?,
        responseUrl: String?,
        originalUrl: String?,
        requestedExtension: String?,
        headerBytes: ByteArray = ByteArray(0)
    ): ResolvedMediaFormat {
        val cleanMime = normalizeMime(headerMime)
        val nonGenericMime = cleanMime?.takeIf {
            it !in GENERIC_MIME_TYPES &&
                (it.startsWith("video/") || it.startsWith("audio/") || it == "application/ogg")
        }
        val urlExt = extractExtensionFromUrl(responseUrl) ?: extractExtensionFromUrl(originalUrl)
        val dispositionExt = extractExtensionFromContentDisposition(contentDisposition)
        val safeRequestedExt = requestedExtension
            ?.trim()
            ?.trimStart('.')
            ?.lowercase()
            ?.takeIf { it in ALLOWED_MEDIA_EXTENSIONS }

        // 1. Magic bytes from the actual stream are the most accurate source.
        detectFromMagicBytes(
            bytes = headerBytes,
            hintExt = safeRequestedExt ?: dispositionExt ?: urlExt,
            headerMime = nonGenericMime,
            urlExt = urlExt
        )?.let { return it }

        // 2. Specific non-generic media Content-Type header.
        if (nonGenericMime != null) {
            val mappedExt = MIME_TO_EXT[nonGenericMime]
                ?: runCatching { MimeTypeMap.getSingleton().getExtensionFromMimeType(nonGenericMime) }
                    .getOrNull()
                    ?.lowercase()
                    ?.takeIf { it in ALLOWED_MEDIA_EXTENSIONS }
            if (mappedExt != null) {
                val preferAudio = nonGenericMime.startsWith("audio/") || mappedExt in AUDIO_EXTENSIONS
                return ResolvedMediaFormat(mappedExt, mimeForExtension(mappedExt, preferAudio))
            }
        }

        // 3. Content-Disposition filename extension.
        if (dispositionExt != null) {
            val preferAudio = dispositionExt in AUDIO_EXTENSIONS || safeRequestedExt in AUDIO_EXTENSIONS
            return ResolvedMediaFormat(dispositionExt, mimeForExtension(dispositionExt, preferAudio))
        }

        // 4. URL path extension (after redirects, then original).
        if (urlExt != null) {
            val preferAudio = urlExt in AUDIO_EXTENSIONS || safeRequestedExt in AUDIO_EXTENSIONS
            return ResolvedMediaFormat(urlExt, mimeForExtension(urlExt, preferAudio))
        }

        // 5. Caller's requested media extension (never .bin).
        if (safeRequestedExt != null) {
            return ResolvedMediaFormat(
                extension = safeRequestedExt,
                mimeType = mimeForExtension(safeRequestedExt, safeRequestedExt in AUDIO_EXTENSIONS)
            )
        }

        // 6. Safe universal fallback.
        return ResolvedMediaFormat("mp4", "video/mp4")
    }

    /**
     * Strips any trailing `.bin` or known media extension from a base file name
     * before appending the resolved extension, avoiding `video.bin.mp4` or `video.mp4.mp4`.
     */
    fun buildOutputFileName(baseName: String, resolvedExt: String): String {
        val ext = sanitizeExtension(resolvedExt, "mp4")
        var stem = baseName.trim()
        val lastDot = stem.lastIndexOf('.')
        if (lastDot > 0) {
            val trailingExt = stem.substring(lastDot + 1).lowercase()
            if (trailingExt == "bin" || trailingExt == ext || trailingExt in ALLOWED_MEDIA_EXTENSIONS) {
                stem = stem.substring(0, lastDot)
            }
        }
        return "${stem.ifBlank { "clipfetch_media" }}.$ext"
    }
}
