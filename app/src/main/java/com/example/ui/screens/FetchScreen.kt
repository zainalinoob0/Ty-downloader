package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CustomProviderEntity
import com.example.data.local.DownloadItemEntity
import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadOptions
import com.example.data.model.InspectedMedia
import com.example.data.model.LinkType
import com.example.data.model.LocalApiServerStatus
import com.example.data.model.ServerHealth
import com.example.data.model.ServerHealthState
import com.example.data.model.VideoQuality
import com.example.domain.UrlParserAndCommandBuilder
import com.example.ui.FetchUiState
import com.example.ui.InspectUiState
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.components.CodeSnippetBox
import com.example.ui.components.DownloadProgressTelemetry
import com.example.ui.components.DownloadStatusBadge
import com.example.ui.components.LinkTypeBadge
import com.example.ui.components.LocalBannerImage
import com.example.ui.components.MediaThumbnail
import com.example.ui.components.ServerStatusChip
import com.example.ui.components.formatDurationMs
import com.example.ui.linkTypeEnum
import com.example.ui.statusEnum
import com.example.ui.theme.HeroDarkScrimEnd
import com.example.ui.theme.HeroDarkScrimStart

@Composable
fun FetchScreen(
    fetchState: FetchUiState,
    localApiStatus: LocalApiServerStatus,
    serverHealth: ServerHealth,
    localProviders: List<CustomProviderEntity>,
    recentItems: List<DownloadItemEntity>,
    onUrlChanged: (String) -> Unit,
    onClearUrl: () -> Unit,
    onInspect: () -> Unit,
    onFormatChanged: (DownloadFormat) -> Unit,
    onQualityChanged: (VideoQuality) -> Unit,
    onSelectedProviderChanged: (String?) -> Unit,
    onSubtitlesChanged: (Boolean) -> Unit,
    onEmbedThumbChanged: (Boolean) -> Unit,
    onNumberPlaylistChanged: (Boolean) -> Unit,
    onStartDirectDownload: () -> Unit,
    onStartKeyCutDownload: () -> Unit,
    onStartFreeDirectDownload: () -> Unit,
    onSaveAndCopyCommand: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onBulkModeChanged: (Boolean) -> Unit,
    onBulkInputChanged: (String) -> Unit,
    onChannelTargetTabChanged: (String) -> Unit,
    onMaxItemsChanged: (Int?) -> Unit,
    onStartBulkDownload: () -> Unit,
    onSaveBulkCli: () -> Unit,
    autoDownloadAfterSelect: Boolean,
    skipDuplicateDownloads: Boolean,
    skipWatchedVideos: Boolean,
    wifiOnlyDownloads: Boolean,
    freeDirectEnabled: Boolean,
    onAutoDownloadChanged: (Boolean) -> Unit,
    onSkipDuplicatesChanged: (Boolean) -> Unit,
    onSkipWatchedChanged: (Boolean) -> Unit,
    onWifiOnlyChanged: (Boolean) -> Unit,
    onPauseItem: (Long) -> Unit,
    onPauseAll: () -> Unit,
    onResumeItem: (DownloadItemEntity) -> Unit,
    onResumeAllPaused: () -> Unit,
    onCancelItem: (Long) -> Unit,
    onCancelAll: () -> Unit,
    onRetryItem: (DownloadItemEntity) -> Unit,
    onRetryAllFailed: () -> Unit,
    onOpenServerTab: () -> Unit,
    onOpenLibraryTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current

    val availableProviders = remember(localProviders, serverHealth.remoteProviders) {
        val localNames = localProviders.filter { it.enabled }.map { it.name }
        val remoteNames = serverHealth.remoteProviders.filter { it.enabled }.map { it.name }
        (localNames + remoteNames).distinct()
    }
    val configuredLocalCount = remember(localProviders) {
        localProviders.count { it.enabled && (it.authType == "none" || it.apiKey.isNotBlank()) }
    }
    val activeItems = remember(recentItems) {
        recentItems.filter { it.statusEnum().isActive }
    }
    val pausedItems = remember(recentItems) {
        recentItems.filter { it.statusEnum().isPaused }
    }
    val failedCount = remember(recentItems) {
        recentItems.count { it.status == "FAILED" || it.status == "CANCELLED" }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                HeroStudioCard(
                    localApiStatus = localApiStatus,
                    serverHealth = serverHealth,
                    configuredProviderCount = configuredLocalCount,
                    totalProviderCount = localProviders.size,
                    freeDirectEnabled = freeDirectEnabled,
                    onServerChipClick = onOpenServerTab
                )
            }

            item {
                LinkInputCard(
                    fetchState = fetchState,
                    onUrlChanged = onUrlChanged,
                    onPasteClick = {
                        val pasted = clipboard.getText()?.text.orEmpty()
                        if (pasted.isNotBlank()) {
                            onUrlChanged(pasted.trim())
                            onInspect()
                        }
                    },
                    onClearClick = onClearUrl,
                    onInspectClick = {
                        keyboard?.hide()
                        onInspect()
                    },
                    onBulkModeChanged = onBulkModeChanged,
                    onBulkInputChanged = onBulkInputChanged,
                    onBulkPasteClick = {
                        val pasted = clipboard.getText()?.text.orEmpty().trim()
                        if (pasted.isNotBlank()) {
                            val updated = if (fetchState.bulkInput.isBlank()) {
                                pasted
                            } else {
                                "${fetchState.bulkInput.trimEnd()}\n$pasted"
                            }
                            onBulkInputChanged(updated)
                        }
                    },
                    onChannelTargetTabChanged = onChannelTargetTabChanged,
                    onFormatChanged = onFormatChanged,
                    onQualityChanged = onQualityChanged,
                    onMaxItemsChanged = onMaxItemsChanged,
                    onStartBulkDownload = {
                        keyboard?.hide()
                        onStartBulkDownload()
                    },
                    onSaveBulkCli = {
                        keyboard?.hide()
                        onSaveBulkCli()
                    },
                    autoDownloadAfterSelect = autoDownloadAfterSelect,
                    onAutoDownloadChanged = onAutoDownloadChanged,
                    skipDuplicateDownloads = skipDuplicateDownloads,
                    onSkipDuplicatesChanged = onSkipDuplicatesChanged,
                    skipWatchedVideos = skipWatchedVideos,
                    onSkipWatchedChanged = onSkipWatchedChanged,
                    wifiOnlyDownloads = wifiOnlyDownloads,
                    onWifiOnlyChanged = onWifiOnlyChanged
                )
            }

            item {
                AnimatedVisibility(
                    visible = !fetchState.bulkMode && fetchState.inspectState is InspectUiState.Error,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val errorMsg = (fetchState.inspectState as? InspectUiState.Error)?.message.orEmpty()
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(
                    visible = !fetchState.bulkMode && fetchState.inspectState is InspectUiState.Success,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val media = (fetchState.inspectState as? InspectUiState.Success)?.media
                    if (media != null) {
                        val hasConfiguredLocalProvider = configuredLocalCount > 0
                        InspectedMediaCard(
                            media = media,
                            options = fetchState.options,
                            serverHealth = serverHealth,
                            availableProviders = availableProviders,
                            hasLocalProvider = hasConfiguredLocalProvider,
                            freeDirectEnabled = freeDirectEnabled,
                            isSubmitting = fetchState.isSubmittingAction,
                            onFormatChanged = onFormatChanged,
                            onQualityChanged = onQualityChanged,
                            onSelectedProviderChanged = onSelectedProviderChanged,
                            onSubtitlesChanged = onSubtitlesChanged,
                            onEmbedThumbChanged = onEmbedThumbChanged,
                            onNumberPlaylistChanged = onNumberPlaylistChanged,
                            onMaxItemsChanged = onMaxItemsChanged,
                            onStartDirectDownload = onStartDirectDownload,
                            onStartKeyCutDownload = onStartKeyCutDownload,
                            onStartFreeDirectDownload = onStartFreeDirectDownload,
                            onSaveAndCopyCommand = onSaveAndCopyCommand,
                            onCopyCommand = onCopyCommand,
                            onOpenFreeWeb = {
                                AndroidIntentHelpers.openFreeWebDownloader(context, media.canonicalUrl)
                            },
                            onShareLink = {
                                AndroidIntentHelpers.shareText(
                                    context = context,
                                    title = media.title,
                                    text = media.canonicalUrl
                                )
                            },
                            onOpenServerSetup = onOpenServerTab
                        )
                    }
                }
            }

            if (activeItems.isNotEmpty()) {
                item {
                    ActiveDownloadsControlCard(
                        activeItems = activeItems,
                        onPauseItem = onPauseItem,
                        onPauseAll = onPauseAll,
                        onCancelItem = onCancelItem,
                        onCancelAll = onCancelAll,
                        onOpenLibraryTab = onOpenLibraryTab
                    )
                }
            }

            if (pausedItems.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paused_summary_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${pausedItems.size} paused${if (wifiOnlyDownloads) " · Wi-Fi only" else ""}",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FilledTonalButton(
                                onClick = onResumeAllPaused,
                                modifier = Modifier.testTag("resume_all_paused_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Resume All")
                            }
                        }
                    }
                }
            }

            if (recentItems.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Recent Activity",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (failedCount > 0) {
                                TextButton(
                                    onClick = onRetryAllFailed,
                                    modifier = Modifier.testTag("retry_all_failed_button")
                                ) {
                                    Text("Retry ($failedCount)")
                                }
                            }
                            TextButton(
                                onClick = onOpenLibraryTab,
                                modifier = Modifier.testTag("see_all_library_button")
                            ) {
                                Text("See all")
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                items(recentItems.take(4), key = { it.id }) { item ->
                    RecentItemRow(
                        item = item,
                        onClick = onOpenLibraryTab,
                        onPause = { onPauseItem(item.id) },
                        onResume = { onResumeItem(item) },
                        onCancel = { onCancelItem(item.id) },
                        onRetry = { onRetryItem(item) }
                    )
                }
            } else {
                item {
                    QuickTipsCard(onOpenServerTab = onOpenServerTab)
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun HeroStudioCard(
    localApiStatus: LocalApiServerStatus,
    serverHealth: ServerHealth,
    configuredProviderCount: Int,
    totalProviderCount: Int,
    freeDirectEnabled: Boolean,
    onServerChipClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF14171D)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
        ) {
            LocalBannerImage(
                drawableRes = R.drawable.img_hero_studio,
                contentDescription = stringResource(R.string.cd_hero_banner),
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to HeroDarkScrimStart,
                                0.65f to Color(0xB813151A),
                                1.0f to HeroDarkScrimEnd
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "KeyCut",
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White
                    )
                    ServerStatusChip(
                        health = serverHealth,
                        onClick = onServerChipClick,
                        modifier = Modifier.testTag("hero_server_status_chip")
                    )
                }
                Column {
                    Text(
                        text = "Plug in custom HTTP providers, route by priority, or fall back to yt-dlp.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFDDE2EC),
                        modifier = Modifier.widthIn(max = 290.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = buildString {
                            if (localApiStatus.running) {
                                append("Local API ${localApiStatus.host}:${localApiStatus.port}")
                            } else {
                                append("Local API off")
                            }
                            append(" · $configuredProviderCount/$totalProviderCount APIs")
                            if (freeDirectEnabled) append(" · Free Direct On")
                            serverHealth.providerCount?.let { append(" · $it remote") }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF3CD8C8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LinkInputCard(
    fetchState: FetchUiState,
    onUrlChanged: (String) -> Unit,
    onPasteClick: () -> Unit,
    onClearClick: () -> Unit,
    onInspectClick: () -> Unit,
    onBulkModeChanged: (Boolean) -> Unit,
    onBulkInputChanged: (String) -> Unit,
    onBulkPasteClick: () -> Unit,
    onChannelTargetTabChanged: (String) -> Unit,
    onFormatChanged: (DownloadFormat) -> Unit,
    onQualityChanged: (VideoQuality) -> Unit,
    onMaxItemsChanged: (Int?) -> Unit,
    onStartBulkDownload: () -> Unit,
    onSaveBulkCli: () -> Unit,
    autoDownloadAfterSelect: Boolean,
    onAutoDownloadChanged: (Boolean) -> Unit,
    skipDuplicateDownloads: Boolean,
    onSkipDuplicatesChanged: (Boolean) -> Unit,
    skipWatchedVideos: Boolean,
    onSkipWatchedChanged: (Boolean) -> Unit,
    wifiOnlyDownloads: Boolean,
    onWifiOnlyChanged: (Boolean) -> Unit
) {
    val isLoading = fetchState.inspectState is InspectUiState.Loading
    val detectedCount = fetchState.bulkUrlsDetected.size

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (fetchState.bulkMode) "Bulk Channel, Shorts & Batch" else "Paste Video or Channel Link",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                if (fetchState.bulkMode) {
                    Surface(
                        color = if (detectedCount > 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "$detectedCount link${if (detectedCount == 1) "" else "s"} detected",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (detectedCount > 0) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    fetchState.detectedLinkType?.let { type ->
                        LinkTypeBadge(linkType = type)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !fetchState.bulkMode,
                    onClick = { onBulkModeChanged(false) },
                    label = { Text("Single") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("mode_single_chip")
                )
                FilterChip(
                    selected = fetchState.bulkMode,
                    onClick = { onBulkModeChanged(true) },
                    label = { Text("Bulk Batch") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("mode_bulk_chip")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable { onAutoDownloadChanged(!autoDownloadAfterSelect) }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-download after select",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = if (autoDownloadAfterSelect) "Starts saving on share (never on paste)" else "Preview link first before downloading",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = autoDownloadAfterSelect,
                    onCheckedChange = onAutoDownloadChanged,
                    modifier = Modifier.testTag("auto_download_switch")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable { onSkipDuplicatesChanged(!skipDuplicateDownloads) }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Skip duplicate downloads",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = if (skipDuplicateDownloads) "Blocks re-queueing the same video & format" else "Allows downloading the same link multiple times",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = skipDuplicateDownloads,
                    onCheckedChange = onSkipDuplicatesChanged,
                    modifier = Modifier.testTag("skip_duplicates_switch")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable { onSkipWatchedChanged(!skipWatchedVideos) }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Skip watching & watched videos",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = if (skipWatchedVideos) "Blocks active playback, watched items, & ?t= links" else "Allows downloading watching or watched videos",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = skipWatchedVideos,
                    onCheckedChange = onSkipWatchedChanged,
                    modifier = Modifier.testTag("skip_watched_switch")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable { onWifiOnlyChanged(!wifiOnlyDownloads) }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Wi-Fi only downloads",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = if (wifiOnlyDownloads) "Waits for Wi-Fi or unmetered network" else "Downloads on Wi-Fi and mobile data",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = wifiOnlyDownloads,
                    onCheckedChange = onWifiOnlyChanged,
                    modifier = Modifier.testTag("wifi_only_switch")
                )
            }

            if (!fetchState.bulkMode) {
                OutlinedTextField(
                    value = fetchState.urlInput,
                    onValueChange = onUrlChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("url_input"),
                    placeholder = {
                        Text(
                            "YouTube, Channel, Shorts, TikTok, or .mp4",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingIcon = {
                        if (fetchState.urlInput.isNotEmpty()) {
                            IconButton(
                                onClick = onClearClick,
                                modifier = Modifier.testTag("clear_url_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.cd_clear)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onPasteClick,
                                modifier = Modifier.testTag("paste_url_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = stringResource(R.string.cd_paste)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(onSearch = { onInspectClick() })
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onPasteClick,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("paste_action_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Paste")
                    }

                    Button(
                        onClick = onInspectClick,
                        enabled = !isLoading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("inspect_link_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Inspecting...")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Inspect Link")
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = fetchState.bulkInput,
                    onValueChange = onBulkInputChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_url_input"),
                    placeholder = {
                        Text(
                            "Paste one URL per line:\nhttps://www.youtube.com/@channel\nhttps://www.youtube.com/@channel/shorts\nhttps://youtu.be/VIDEO_ID"
                        )
                    },
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onBulkPasteClick,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("bulk_paste_button")
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paste")
                    }
                    OutlinedButton(
                        onClick = { onBulkInputChanged("") },
                        enabled = fetchState.bulkInput.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("bulk_clear_button")
                    ) {
                        Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.cd_clear), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear")
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Channel Target Tab", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("videos" to "Videos", "shorts" to "Shorts", "all" to "All").forEach { (key, label) ->
                            FilterChip(
                                selected = fetchState.channelTargetTab == key,
                                onClick = { onChannelTargetTabChanged(key) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("channel_tab_$key")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Format & Quality", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DownloadFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = fetchState.options.format == fmt,
                                onClick = { onFormatChanged(fmt) },
                                label = { Text(fmt.label) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (fmt == DownloadFormat.MP4) Icons.Rounded.VideoFile else Icons.Rounded.AudioFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("bulk_format_${fmt.extension}")
                            )
                        }
                    }
                    AnimatedVisibility(visible = fetchState.options.format == DownloadFormat.MP4) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VideoQuality.entries.forEach { q ->
                                FilterChip(
                                    selected = fetchState.options.quality == q,
                                    onClick = { onQualityChanged(q) },
                                    label = { Text(q.label) },
                                    modifier = Modifier.testTag("bulk_quality_${q.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                MaxItemsLimitRow(
                    selectedMaxItems = fetchState.options.maxItems,
                    onMaxItemsChanged = onMaxItemsChanged,
                    tagPrefix = "bulk_max_items"
                )

                Button(
                    onClick = onStartBulkDownload,
                    enabled = detectedCount > 0 && !fetchState.isSubmittingAction,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("bulk_download_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (detectedCount > 0) "Queue $detectedCount Download${if (detectedCount == 1) "" else "s"}"
                        else "Queue Bulk Downloads"
                    )
                }

                OutlinedButton(
                    onClick = onSaveBulkCli,
                    enabled = detectedCount > 0 && !fetchState.isSubmittingAction,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("bulk_save_cli_button")
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save & Copy Bulk Script")
                }
            }
        }
    }
}

@Composable
private fun MaxItemsLimitRow(
    selectedMaxItems: Int?,
    onMaxItemsChanged: (Int?) -> Unit,
    tagPrefix: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Max Items per Channel / Playlist", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val options = listOf(null to "All", 10 to "10", 25 to "25", 50 to "50", 100 to "100")
            options.forEach { (value, label) ->
                val tagSuffix = value?.toString() ?: "all"
                FilterChip(
                    selected = selectedMaxItems == value,
                    onClick = { onMaxItemsChanged(value) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("${tagPrefix}_$tagSuffix")
                )
            }
        }
    }
}

@Composable
private fun InspectedMediaCard(
    media: InspectedMedia,
    options: DownloadOptions,
    serverHealth: ServerHealth,
    availableProviders: List<String>,
    hasLocalProvider: Boolean,
    freeDirectEnabled: Boolean,
    isSubmitting: Boolean,
    onFormatChanged: (DownloadFormat) -> Unit,
    onQualityChanged: (VideoQuality) -> Unit,
    onSelectedProviderChanged: (String?) -> Unit,
    onSubtitlesChanged: (Boolean) -> Unit,
    onEmbedThumbChanged: (Boolean) -> Unit,
    onNumberPlaylistChanged: (Boolean) -> Unit,
    onMaxItemsChanged: (Int?) -> Unit,
    onStartDirectDownload: () -> Unit,
    onStartKeyCutDownload: () -> Unit,
    onStartFreeDirectDownload: () -> Unit,
    onSaveAndCopyCommand: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onOpenFreeWeb: () -> Unit,
    onShareLink: () -> Unit,
    onOpenServerSetup: () -> Unit
) {
    var showCommand by remember(media.canonicalUrl) { mutableStateOf(media.linkType.isSocialVideo) }
    val keycutCommand = remember(media.canonicalUrl, options) {
        UrlParserAndCommandBuilder.buildKeyCutCliCommand(media.canonicalUrl, options)
    }
    val supportsFreeDirect = media.linkType == LinkType.YOUTUBE_VIDEO || media.linkType == LinkType.YOUTUBE_SHORT
    val canRunRoutedDownload = hasLocalProvider ||
        serverHealth.state == ServerHealthState.CONNECTED ||
        (freeDirectEnabled && supportsFreeDirect)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                MediaThumbnail(
                    thumbnailUrl = media.thumbnailUrl,
                    linkType = media.linkType,
                    modifier = Modifier.fillMaxSize()
                )
                LinkTypeBadge(
                    linkType = media.linkType,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )
                if (media.metadataLoadedFromNetwork) {
                    Surface(
                        color = Color(0xD90F1115),
                        contentColor = Color(0xFF3CD8C8),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (media.linkType.isYouTube) "oEmbed Live" else "Header Verified",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = media.author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (media.contentLengthBytes > 0L) {
                        val prefix = if (media.qualitySizesEstimated) "~" else ""
                        Text(
                            text = "· $prefix${UrlParserAndCommandBuilder.formatBytes(media.contentLengthBytes)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (media.durationSeconds > 0) {
                        Text(
                            text = "· ${formatDurationMs(media.durationSeconds * 1000L)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Format selection
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Format & Quality", style = MaterialTheme.typography.labelLarge)
                val sizePrefix = if (media.qualitySizesEstimated) "~" else ""
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DownloadFormat.entries.forEach { fmt ->
                        val fmtBytes = media.sizeBytesFor(fmt, options.quality)
                        val fmtLabel = if (fmtBytes > 0L) {
                            "${fmt.label} · $sizePrefix${UrlParserAndCommandBuilder.formatBytes(fmtBytes)}"
                        } else {
                            fmt.label
                        }
                        FilterChip(
                            selected = options.format == fmt,
                            onClick = { onFormatChanged(fmt) },
                            label = { Text(fmtLabel, maxLines = 1) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (fmt == DownloadFormat.MP4) Icons.Rounded.VideoFile else Icons.Rounded.AudioFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("format_chip_${fmt.extension}")
                        )
                    }
                }

                AnimatedVisibility(visible = options.format == DownloadFormat.MP4) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoQuality.entries.forEach { q ->
                            val qBytes = media.qualitySizes[q] ?: -1L
                            val qLabel = if (qBytes > 0L) {
                                "${q.label} · $sizePrefix${UrlParserAndCommandBuilder.formatBytes(qBytes)}"
                            } else {
                                q.label
                            }
                            FilterChip(
                                selected = options.quality == q,
                                onClick = { onQualityChanged(q) },
                                label = { Text(qLabel, maxLines = 1) },
                                modifier = Modifier.testTag("quality_chip_${q.name.lowercase()}")
                            )
                        }
                    }
                }

                val selectedTotalBytes = media.sizeBytesFor(options.format, options.quality)
                if (selectedTotalBytes > 0L || media.durationSeconds > 0) {
                    val summaryParts = buildList {
                        if (selectedTotalBytes > 0L) {
                            val kind = if (media.qualitySizesEstimated) "Est. total" else "Total size"
                            add("$kind: $sizePrefix${UrlParserAndCommandBuilder.formatBytes(selectedTotalBytes)}")
                        }
                        if (media.durationSeconds > 0) {
                            add("Duration ${formatDurationMs(media.durationSeconds * 1000L)}")
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("selected_size_summary")
                    ) {
                        Text(
                            text = summaryParts.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                if (media.linkType.isBulkTarget) {
                    Spacer(Modifier.height(4.dp))
                    MaxItemsLimitRow(
                        selectedMaxItems = options.maxItems,
                        onMaxItemsChanged = onMaxItemsChanged,
                        tagPrefix = "single_max_items"
                    )
                }
            }

            // KeyCut Provider Routing selector
            if (!media.linkType.isDirectMedia) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Provider Routing", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = options.selectedProvider == null,
                            onClick = { onSelectedProviderChanged(null) },
                            label = { Text("Auto (Priority)") },
                            leadingIcon = {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("provider_chip_auto")
                        )
                        if (supportsFreeDirect) {
                            FilterChip(
                                selected = options.selectedProvider == com.example.data.remote.FreeYouTubeExtractor.PROVIDER_NAME,
                                onClick = {
                                    onSelectedProviderChanged(com.example.data.remote.FreeYouTubeExtractor.PROVIDER_NAME)
                                },
                                label = { Text("Free Direct") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.testTag("provider_chip_free_direct")
                            )
                        }
                        availableProviders.forEach { name ->
                            FilterChip(
                                selected = options.selectedProvider == name,
                                onClick = { onSelectedProviderChanged(name) },
                                label = { Text(name) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Api, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.testTag("provider_chip_$name")
                            )
                        }
                    }
                }
            }

            if (media.linkType == LinkType.YOUTUBE_PLAYLIST || media.linkType.isYouTube) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        OptionToggleRow(
                            label = "Include subtitles (.srt)",
                            checked = options.includeSubtitles,
                            onCheckedChange = onSubtitlesChanged,
                            tag = "toggle_subtitles"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        OptionToggleRow(
                            label = "Embed thumbnail & metadata",
                            checked = options.embedThumbnail,
                            onCheckedChange = onEmbedThumbChanged,
                            tag = "toggle_thumbnail"
                        )
                        if (media.linkType == LinkType.YOUTUBE_PLAYLIST) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            OptionToggleRow(
                                label = "Number playlist files (01, 02...)",
                                checked = options.numberPlaylist,
                                onCheckedChange = onNumberPlaylistChanged,
                                tag = "toggle_number_playlist"
                            )
                        }
                    }
                }
            }

            // Action Buttons
            if (media.linkType.isDirectMedia) {
                Button(
                    onClick = onStartDirectDownload,
                    enabled = !isSubmitting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("download_direct_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Download to Device")
                }
            } else {
                if (canRunRoutedDownload) {
                    val label = options.selectedProvider?.let { "Download via $it" }
                        ?: when {
                            hasLocalProvider -> "Download via Provider"
                            serverHealth.state == ServerHealthState.CONNECTED -> "Download via KeyCut"
                            else -> "Download Free (No Key)"
                        }
                    Button(
                        onClick = onStartKeyCutDownload,
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("send_to_server_button")
                    ) {
                        Icon(
                            imageVector = if (hasLocalProvider || serverHealth.state == ServerHealthState.CONNECTED) {
                                Icons.Rounded.CloudUpload
                            } else {
                                Icons.Rounded.Download
                            },
                            contentDescription = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(label)
                    }
                } else if (supportsFreeDirect) {
                    Button(
                        onClick = onStartFreeDirectDownload,
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("download_free_direct_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Download Free (No Key)")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenFreeWeb,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_free_web_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Free Web", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = onSaveAndCopyCommand,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_copy_cli_button")
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Queue CLI", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onShareLink,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("share_media_link_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.cd_share), modifier = Modifier.size(18.dp))
                    }
                }

                if (!canRunRoutedDownload) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenServerSetup)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Add a custom HTTP API provider or connect your keycut.py server in the Server tab. Tap to configure.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showCommand = !showCommand }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Generated keycut.py command",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Text(
                        text = if (showCommand) "Hide" else "Show",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                AnimatedVisibility(visible = showCommand) {
                    CodeSnippetBox(
                        label = "keycut command",
                        code = keycutCommand,
                        onCopy = { onCopyCommand(keycutCommand) },
                        copyTag = "copy_generated_command_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun ActiveDownloadsControlCard(
    activeItems: List<DownloadItemEntity>,
    onPauseItem: (Long) -> Unit,
    onPauseAll: () -> Unit,
    onCancelItem: (Long) -> Unit,
    onCancelAll: () -> Unit,
    onOpenLibraryTab: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_downloads_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Column {
                        Text(
                            text = "Active (${activeItems.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val knownTotal = activeItems.filter { it.totalBytes > 0L }.sumOf { it.totalBytes }
                        if (knownTotal > 0L) {
                            val knownDone = activeItems.filter { it.totalBytes > 0L }.sumOf { it.downloadedBytes.coerceAtMost(it.totalBytes) }
                            val aggPct = ((knownDone * 100L) / knownTotal).toInt().coerceIn(0, 100)
                            val aggRem = UrlParserAndCommandBuilder.computeRemainingBytes(knownDone, knownTotal)
                            Text(
                                text = "$aggPct% · ${UrlParserAndCommandBuilder.formatBytes(aggRem)} left",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onPauseAll,
                        modifier = Modifier.testTag("pause_all_downloads_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text("Pause")
                    }
                    TextButton(
                        onClick = onCancelAll,
                        modifier = Modifier.testTag("cancel_all_downloads_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cancel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text("Cancel", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            activeItems.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenLibraryTab),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.providerUsed ?: item.statusEnum().label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onPauseItem(item.id) },
                                modifier = Modifier.testTag("pause_active_item_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = "Pause ${item.title}",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { onCancelItem(item.id) },
                                modifier = Modifier.testTag("cancel_active_item_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cancel,
                                    contentDescription = "Cancel ${item.title}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    DownloadProgressTelemetry(
                        progress = item.progress,
                        downloadedBytes = item.downloadedBytes,
                        totalBytes = item.totalBytes,
                        speedBytesPerSec = item.speedBytesPerSec,
                        fallbackLabel = item.statusEnum().label,
                        modifier = Modifier.testTag("active_progress_${item.id}")
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentItemRow(
    item: DownloadItemEntity,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    val status = item.statusEnum()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MediaThumbnail(
                    thumbnailUrl = item.thumbnailUrl,
                    linkType = item.linkTypeEnum(),
                    modifier = Modifier.size(width = 72.dp, height = 50.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DownloadStatusBadge(status = status)
                        Text(
                            text = if (status.isPaused && !item.errorMessage.isNullOrBlank()) {
                                item.errorMessage
                            } else {
                                item.providerUsed ?: item.author
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (status.isActive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onPause,
                            modifier = Modifier.testTag("recent_pause_${item.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = "Pause ${item.title}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("recent_cancel_${item.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cancel,
                                contentDescription = "Cancel ${item.title}",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                } else if (status.isPaused) {
                    IconButton(
                        onClick = onResume,
                        modifier = Modifier.testTag("recent_resume_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Resume ${item.title}",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                } else if (status.name == "FAILED" || status.name == "CANCELLED") {
                    IconButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("recent_retry_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Retry ${item.title}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            if (status.isActive || status.isPaused) {
                DownloadProgressTelemetry(
                    progress = item.progress,
                    downloadedBytes = item.downloadedBytes,
                    totalBytes = item.totalBytes,
                    speedBytesPerSec = item.speedBytesPerSec,
                    fallbackLabel = if (status.isPaused) (item.errorMessage ?: "Paused") else status.label,
                    compact = true,
                    paused = status.isPaused,
                    modifier = Modifier.testTag("recent_progress_${item.id}")
                )
            }
        }
    }
}

@Composable
private fun QuickTipsCard(onOpenServerTab: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("KeyCut Routing Priority", style = MaterialTheme.typography.titleMedium)
            TipRow(
                icon = Icons.Rounded.Download,
                title = "1. Free Direct (No API Key)",
                body = "Built-in on-device YouTube extractor works right away for single videos and Shorts with no API key required."
            )
            TipRow(
                icon = Icons.Rounded.Api,
                title = "2. Custom HTTP APIs (HD / Bulk)",
                body = "Add free API keys in Server to try FastSaver, Apify, SaverAPI, and more in priority order before Free Direct."
            )
            TipRow(
                icon = Icons.Rounded.CloudUpload,
                title = "3. keycut.py Fallback & Free Web",
                body = "Connect a local yt-dlp server for full channels, or tap Free Web (cobalt.tools) any time as a backup."
            )
            TextButton(
                onClick = onOpenServerTab,
                modifier = Modifier.testTag("open_bridge_guide_button")
            ) {
                Text("Configure Providers & KeyCut Server")
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun TipRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
