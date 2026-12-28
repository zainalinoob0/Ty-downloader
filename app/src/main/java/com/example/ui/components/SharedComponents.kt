package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.DownloadStatus
import com.example.data.model.LinkType
import com.example.data.model.ServerHealth
import com.example.data.model.ServerHealthState
import com.example.domain.UrlParserAndCommandBuilder
import com.example.ui.theme.JetBrainsMonoFontFamily

object ClipFetchRoutes {
    const val FETCH = "fetch"
    const val LIBRARY = "library"
    const val FILES = "files"
    const val SERVER = "server"
}

@Composable
fun LocalBannerImage(
    drawableRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(drawableRes)
    } else {
        null
    }
    AsyncImage(
        model = drawableRes,
        contentDescription = contentDescription,
        placeholder = previewPainter,
        error = previewPainter,
        contentScale = contentScale,
        modifier = modifier
    )
}

@Composable
fun MediaThumbnail(
    thumbnailUrl: String?,
    linkType: LinkType,
    modifier: Modifier = Modifier
) {
    val fallbackIcon = when (linkType) {
        LinkType.YOUTUBE_PLAYLIST, LinkType.YOUTUBE_CHANNEL, LinkType.YOUTUBE_CHANNEL_SHORTS -> Icons.Rounded.PlaylistPlay
        LinkType.DIRECT_AUDIO -> Icons.Rounded.AudioFile
        LinkType.DIRECT_VIDEO -> Icons.Rounded.VideoFile
        LinkType.YOUTUBE_VIDEO, LinkType.YOUTUBE_SHORT,
        LinkType.TIKTOK, LinkType.INSTAGRAM, LinkType.FACEBOOK, LinkType.TWITTER -> Icons.Rounded.PlayCircle
        LinkType.UNKNOWN -> Icons.Rounded.Link
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = fallbackIcon,
            contentDescription = stringResource(R.string.cd_thumbnail),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(32.dp)
        )
        if (!thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = stringResource(R.string.cd_thumbnail),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun LinkTypeBadge(linkType: LinkType, modifier: Modifier = Modifier) {
    val (bg, fg, icon) = when (linkType) {
        LinkType.YOUTUBE_VIDEO, LinkType.YOUTUBE_SHORT -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Rounded.PlayCircle
        )
        LinkType.TIKTOK, LinkType.INSTAGRAM, LinkType.FACEBOOK, LinkType.TWITTER -> Triple(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Rounded.PlayCircle
        )
        LinkType.YOUTUBE_PLAYLIST, LinkType.YOUTUBE_CHANNEL, LinkType.YOUTUBE_CHANNEL_SHORTS -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Rounded.PlaylistPlay
        )
        LinkType.DIRECT_VIDEO -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.VideoFile
        )
        LinkType.DIRECT_AUDIO -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.AudioFile
        )
        LinkType.UNKNOWN -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.Link
        )
    }

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = linkType.label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun DownloadStatusBadge(status: DownloadStatus, modifier: Modifier = Modifier) {
    val (bg, fg, icon) = when (status) {
        DownloadStatus.COMPLETED -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.CheckCircle
        )
        DownloadStatus.DOWNLOADING, DownloadStatus.PROCESSING, DownloadStatus.SUBMITTING -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Rounded.Download
        )
        DownloadStatus.QUEUED_CLI -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Rounded.Terminal
        )
        DownloadStatus.PAUSED -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.PauseCircle
        )
        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> Triple(
            MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
            MaterialTheme.colorScheme.error,
            Icons.Rounded.ErrorOutline
        )
    }

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun ServerStatusChip(
    health: ServerHealth,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dotColor: Color
    val label: String
    val icon: ImageVector
    when (health.state) {
        ServerHealthState.CONNECTED -> {
            dotColor = MaterialTheme.colorScheme.secondary
            label = if (health.latencyMs != null) "Bridge Live · ${health.latencyMs}ms" else "Bridge Live"
            icon = Icons.Rounded.CloudDone
        }
        ServerHealthState.CHECKING -> {
            dotColor = MaterialTheme.colorScheme.tertiary
            label = "Checking..."
            icon = Icons.Rounded.Sync
        }
        ServerHealthState.ERROR -> {
            dotColor = MaterialTheme.colorScheme.error
            label = "Bridge Offline"
            icon = Icons.Rounded.CloudOff
        }
        ServerHealthState.UNCONFIGURED -> {
            dotColor = MaterialTheme.colorScheme.onSurfaceVariant
            label = "No Bridge"
            icon = Icons.Rounded.CloudOff
        }
    }

    Surface(
        onClick = onClick,
        color = Color(0xCC14171D),
        contentColor = Color(0xFFF2F4F8),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            if (health.state == ServerHealthState.CHECKING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp,
                    color = dotColor
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Spacer(Modifier.width(7.dp))
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.cd_settings_status),
                tint = dotColor,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CodeSnippetBox(
    label: String,
    code: String,
    onCopy: () -> Unit,
    copyTag: String = "copy_code_button",
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF12151B),
        contentColor = Color(0xFFE6EAF2),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF282E3A)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp)
            ) {
                Text(
                    text = code,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    color = Color(0xFF8BE9DC)
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag(copyTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy) + " $label",
                    tint = Color(0xFFD5DCE8),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

object AndroidIntentHelpers {
    fun openExternalUrl(context: Context, url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "No app available to open this link", Toast.LENGTH_SHORT).show()
        }
    }

    fun openFreeWebDownloader(context: Context, mediaUrl: String) {
        runCatching {
            if (mediaUrl.isNotBlank()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Media URL", mediaUrl))
                Toast.makeText(context, "Link copied — paste it in cobalt.tools", Toast.LENGTH_LONG).show()
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(com.example.data.remote.FreeYouTubeExtractor.FREE_WEB_DOWNLOADER_URL))
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "No browser available to open cobalt.tools", Toast.LENGTH_SHORT).show()
        }
    }

    fun openLocalMedia(context: Context, uriString: String, mimeType: String?) {
        val uri = Uri.parse(uriString)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No media player found for this file", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareText(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun shareLocalFile(context: Context, uriString: String, mimeType: String?, title: String) {
        val uri = Uri.parse(uriString)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType ?: "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share media"))
    }

    fun shareMultipleLocalFiles(context: Context, items: List<Pair<String, String?>>) {
        if (items.isEmpty()) return
        if (items.size == 1) {
            shareLocalFile(context, items.first().first, items.first().second, "Share media")
            return
        }
        val uris = ArrayList<Uri>(items.map { Uri.parse(it.first) })
        val mimes = items.mapNotNull { it.second?.substringBefore('/') }.distinct()
        val resolvedType = if (mimes.size == 1) "${mimes.first()}/*" else "*/*"
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = resolvedType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${items.size} files"))
    }
}

@Composable
fun DownloadProgressTelemetry(
    progress: Int,
    downloadedBytes: Long,
    totalBytes: Long,
    speedBytesPerSec: Long,
    fallbackLabel: String,
    compact: Boolean = false,
    paused: Boolean = false,
    modifier: Modifier = Modifier
) {
    val computedPercent = when {
        totalBytes > 0L && downloadedBytes > 0L ->
            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
        else -> progress.coerceIn(0, 100)
    }
    val remainingBytes = UrlParserAndCommandBuilder.computeRemainingBytes(downloadedBytes, totalBytes)
    val etaSeconds = if (paused) -1L else UrlParserAndCommandBuilder.computeEtaSeconds(downloadedBytes, totalBytes, speedBytesPerSec)
    val etaText = UrlParserAndCommandBuilder.formatEta(etaSeconds)
    val speedText = if (paused) "" else UrlParserAndCommandBuilder.formatSpeed(speedBytesPerSec)
    val hasDeterminate = totalBytes > 0L || computedPercent > 0
    val indicatorColor = if (paused) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.secondary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        if (hasDeterminate || paused) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { computedPercent / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 5.dp else 7.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = indicatorColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 5.dp else 7.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = indicatorColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }

        val sizeSummary = when {
            downloadedBytes > 0L && totalBytes > 0L ->
                "${UrlParserAndCommandBuilder.formatBytes(downloadedBytes)} / ${UrlParserAndCommandBuilder.formatBytes(totalBytes)}"
            downloadedBytes > 0L ->
                "${UrlParserAndCommandBuilder.formatBytes(downloadedBytes)} downloaded"
            totalBytes > 0L ->
                "0 B / ${UrlParserAndCommandBuilder.formatBytes(totalBytes)}"
            else -> fallbackLabel
        }

        val remainingSummary = if (remainingBytes >= 0L) {
            "${UrlParserAndCommandBuilder.formatBytes(remainingBytes)} left"
        } else {
            ""
        }

        if (compact) {
            val compactRight = buildList {
                if (hasDeterminate) add("$computedPercent%")
                if (remainingSummary.isNotBlank()) add(remainingSummary)
                if (speedText.isNotBlank()) add(speedText)
                if (etaText.isNotBlank()) add("ETA $etaText")
            }.joinToString(" · ")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = sizeSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (compactRight.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = compactRight,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = sizeSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (hasDeterminate) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "$computedPercent%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (remainingSummary.isNotBlank() || speedText.isNotBlank() || etaText.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = remainingSummary.ifBlank { "Calculating remaining size..." },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val speedAndEta = buildList {
                        if (speedText.isNotBlank()) add(speedText)
                        if (etaText.isNotBlank()) add("ETA $etaText")
                    }.joinToString(" · ")
                    if (speedAndEta.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = speedAndEta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

