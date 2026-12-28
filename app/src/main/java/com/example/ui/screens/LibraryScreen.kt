package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DownloadItemEntity
import com.example.data.model.DownloadFormat
import com.example.data.model.DownloadStatus
import com.example.data.model.LinkType
import com.example.data.model.PlayableMediaItem
import com.example.data.model.ServerHealth
import com.example.data.model.ServerHealthState
import com.example.domain.UrlParserAndCommandBuilder
import com.example.ui.LibraryFilter
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.components.CodeSnippetBox
import com.example.ui.components.DownloadProgressTelemetry
import com.example.ui.components.DownloadStatusBadge
import com.example.ui.components.LinkTypeBadge
import com.example.ui.components.LocalBannerImage
import com.example.ui.components.MediaThumbnail
import com.example.ui.formatEnum
import com.example.ui.linkTypeEnum
import com.example.ui.qualityEnum
import com.example.ui.statusEnum

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    items: List<DownloadItemEntity>,
    filter: LibraryFilter,
    searchQuery: String,
    selectedItemId: Long?,
    serverHealth: ServerHealth,
    watchedKeys: Set<String>,
    onFilterChanged: (LibraryFilter) -> Unit,
    onSearchChanged: (String) -> Unit,
    onSelectDetail: (Long?) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (DownloadItemEntity) -> Unit,
    onCancel: (Long) -> Unit,
    onRetry: (DownloadItemEntity) -> Unit,
    onRetryFreeDirect: (DownloadItemEntity) -> Unit,
    onSendToServer: (DownloadItemEntity) -> Unit,
    onCopyCommand: (String) -> Unit,
    onToggleWatched: (DownloadItemEntity) -> Unit,
    onDelete: (Long) -> Unit,
    onDeleteMultiple: (Set<Long>) -> Unit,
    onPauseMultiple: (Set<Long>) -> Unit,
    onResumeMultiple: (Set<Long>) -> Unit,
    onPlayOffline: (List<PlayableMediaItem>, Int) -> Unit,
    onGoToFetch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }

    val exitSelection = {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler(enabled = selectionMode) {
        exitSelection()
    }

    val filteredItems = remember(items, filter, searchQuery) {
        items.filter { item ->
            val status = item.statusEnum()
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.ACTIVE -> status.isActive
                LibraryFilter.PAUSED -> status.isPaused
                LibraryFilter.SAVED -> status == DownloadStatus.COMPLETED
                LibraryFilter.CLI_QUEUE -> status == DownloadStatus.QUEUED_CLI
                LibraryFilter.FAILED -> status == DownloadStatus.FAILED || status == DownloadStatus.CANCELLED
            }
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.author.contains(searchQuery, ignoreCase = true) ||
                item.url.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    val selectedItem = remember(items, selectedItemId) {
        items.firstOrNull { it.id == selectedItemId }
    }

    val toggleSelected: (Long) -> Unit = { id ->
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
        if (selectedIds.isEmpty()) selectionMode = false
    }

    val isItemWatched: (DownloadItemEntity) -> Boolean = remember(watchedKeys) {
        { item ->
            if (watchedKeys.isEmpty()) false
            else {
                val vid = UrlParserAndCommandBuilder.parseLink(item.canonicalUrl)?.videoId?.lowercase()
                (vid != null && ("yt:$vid" in watchedKeys || vid in watchedKeys)) ||
                    item.canonicalUrl.trim().trimEnd('/').lowercase() in watchedKeys ||
                    item.url.trim().trimEnd('/').lowercase() in watchedKeys
            }
        }
    }

    val playableCompleted = remember(filteredItems, items) {
        val source = filteredItems.filter { it.statusEnum() == DownloadStatus.COMPLETED && !it.localUri.isNullOrBlank() }
            .ifEmpty { items.filter { it.statusEnum() == DownloadStatus.COMPLETED && !it.localUri.isNullOrBlank() } }
        source.mapNotNull { it.toPlayableItemOrNull() }
    }

    val playItemOffline: (DownloadItemEntity) -> Unit = { target ->
        val playable = target.toPlayableItemOrNull()
        if (playable != null) {
            val idx = playableCompleted.indexOfFirst { it.id == playable.id }
            if (idx >= 0) {
                onPlayOffline(playableCompleted, idx)
            } else {
                onPlayOffline(listOf(playable), 0)
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp

        if (isExpanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                LibraryListPane(
                    filteredItems = filteredItems,
                    totalCount = items.size,
                    filter = filter,
                    searchQuery = searchQuery,
                    selectedItemId = selectedItemId,
                    selectionMode = selectionMode,
                    selectedIds = selectedIds,
                    isItemWatched = isItemWatched,
                    onToggleSelectionMode = {
                        if (selectionMode) exitSelection() else selectionMode = true
                    },
                    onSelectAllToggle = {
                        val visibleIds = filteredItems.map { it.id }.toSet()
                        selectedIds = if (visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }) {
                            emptySet()
                        } else {
                            visibleIds
                        }
                    },
                    onPauseSelected = {
                        onPauseMultiple(selectedIds)
                        exitSelection()
                    },
                    onResumeSelected = {
                        onResumeMultiple(selectedIds)
                        exitSelection()
                    },
                    onDeleteSelectedClick = { confirmBulkDelete = true },
                    onFilterChanged = onFilterChanged,
                    onSearchChanged = onSearchChanged,
                    onItemClick = { item ->
                        if (selectionMode) toggleSelected(item.id) else onSelectDetail(item.id)
                    },
                    onItemLongClick = { item ->
                        selectionMode = true
                        selectedIds = selectedIds + item.id
                    },
                    onPause = onPause,
                    onResume = onResume,
                    onCancel = onCancel,
                    onRetry = onRetry,
                    onRetryFreeDirect = onRetryFreeDirect,
                    onCopyCommand = onCopyCommand,
                    onToggleWatched = onToggleWatched,
                    onDelete = onDelete,
                    onPlayOffline = playItemOffline,
                    onGoToFetch = onGoToFetch,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(380.dp)
                        .fillMaxHeight()
                ) {
                    if (selectedItem != null) {
                        ItemDetailContent(
                            item = selectedItem,
                            serverHealth = serverHealth,
                            isWatched = isItemWatched(selectedItem),
                            onPause = { onPause(selectedItem.id) },
                            onResume = { onResume(selectedItem) },
                            onCancel = { onCancel(selectedItem.id) },
                            onRetry = { onRetry(selectedItem) },
                            onRetryFreeDirect = { onRetryFreeDirect(selectedItem) },
                            onOpenFreeWeb = {
                                AndroidIntentHelpers.openFreeWebDownloader(context, selectedItem.canonicalUrl)
                            },
                            onSendToServer = { onSendToServer(selectedItem) },
                            onCopyCommand = onCopyCommand,
                            onToggleWatched = { onToggleWatched(selectedItem) },
                            onOpenLocal = { playItemOffline(selectedItem) },
                            onOpenLocalExternal = {
                                selectedItem.localUri?.let { uri ->
                                    AndroidIntentHelpers.openLocalMedia(context, uri, selectedItem.mimeType)
                                }
                            },
                            onShareFile = {
                                selectedItem.localUri?.let { uri ->
                                    AndroidIntentHelpers.shareLocalFile(context, uri, selectedItem.mimeType, selectedItem.title)
                                }
                            },
                            onOpenExternal = {
                                AndroidIntentHelpers.openExternalUrl(context, selectedItem.canonicalUrl)
                            },
                            onDelete = { onDelete(selectedItem.id) }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Select an item to inspect its transfer details and pH-7 command.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        } else {
            LibraryListPane(
                filteredItems = filteredItems,
                totalCount = items.size,
                filter = filter,
                searchQuery = searchQuery,
                selectedItemId = null,
                selectionMode = selectionMode,
                selectedIds = selectedIds,
                isItemWatched = isItemWatched,
                onToggleSelectionMode = {
                    if (selectionMode) exitSelection() else selectionMode = true
                },
                onSelectAllToggle = {
                    val visibleIds = filteredItems.map { it.id }.toSet()
                    selectedIds = if (visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }) {
                        emptySet()
                    } else {
                        visibleIds
                    }
                },
                onPauseSelected = {
                    onPauseMultiple(selectedIds)
                    exitSelection()
                },
                onResumeSelected = {
                    onResumeMultiple(selectedIds)
                    exitSelection()
                },
                onDeleteSelectedClick = { confirmBulkDelete = true },
                onFilterChanged = onFilterChanged,
                onSearchChanged = onSearchChanged,
                onItemClick = { item ->
                    if (selectionMode) toggleSelected(item.id) else onSelectDetail(item.id)
                },
                onItemLongClick = { item ->
                    selectionMode = true
                    selectedIds = selectedIds + item.id
                },
                onPause = onPause,
                onResume = onResume,
                onCancel = onCancel,
                onRetry = onRetry,
                onRetryFreeDirect = onRetryFreeDirect,
                onCopyCommand = onCopyCommand,
                onToggleWatched = onToggleWatched,
                onDelete = onDelete,
                onPlayOffline = playItemOffline,
                onGoToFetch = onGoToFetch,
                modifier = Modifier.fillMaxSize()
            )

            if (selectedItem != null) {
                ModalBottomSheet(
                    onDismissRequest = { onSelectDetail(null) },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ) {
                    ItemDetailContent(
                        item = selectedItem,
                        serverHealth = serverHealth,
                        isWatched = isItemWatched(selectedItem),
                        onPause = { onPause(selectedItem.id) },
                        onResume = { onResume(selectedItem) },
                        onCancel = { onCancel(selectedItem.id) },
                        onRetry = { onRetry(selectedItem) },
                        onRetryFreeDirect = { onRetryFreeDirect(selectedItem) },
                        onOpenFreeWeb = {
                            AndroidIntentHelpers.openFreeWebDownloader(context, selectedItem.canonicalUrl)
                        },
                        onSendToServer = { onSendToServer(selectedItem) },
                        onCopyCommand = onCopyCommand,
                        onToggleWatched = { onToggleWatched(selectedItem) },
                        onOpenLocal = {
                            onSelectDetail(null)
                            playItemOffline(selectedItem)
                        },
                        onOpenLocalExternal = {
                            selectedItem.localUri?.let { uri ->
                                AndroidIntentHelpers.openLocalMedia(context, uri, selectedItem.mimeType)
                            }
                        },
                        onShareFile = {
                            selectedItem.localUri?.let { uri ->
                                AndroidIntentHelpers.shareLocalFile(context, uri, selectedItem.mimeType, selectedItem.title)
                            }
                        },
                        onOpenExternal = {
                            AndroidIntentHelpers.openExternalUrl(context, selectedItem.canonicalUrl)
                        },
                        onDelete = {
                            onDelete(selectedItem.id)
                            onSelectDetail(null)
                        }
                    )
                }
            }
        }
    }

    if (confirmBulkDelete && selectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            title = { Text("Delete ${selectedIds.size} item${if (selectedIds.size == 1) "" else "s"}?") },
            text = { Text("This removes the selected entries from your library and cancels any active transfers.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMultiple(selectedIds)
                        confirmBulkDelete = false
                        exitSelection()
                    },
                    modifier = Modifier.testTag("confirm_library_bulk_delete_button")
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBulkDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LibraryListPane(
    filteredItems: List<DownloadItemEntity>,
    totalCount: Int,
    filter: LibraryFilter,
    searchQuery: String,
    selectedItemId: Long?,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    isItemWatched: (DownloadItemEntity) -> Boolean,
    onToggleSelectionMode: () -> Unit,
    onSelectAllToggle: () -> Unit,
    onPauseSelected: () -> Unit,
    onResumeSelected: () -> Unit,
    onDeleteSelectedClick: () -> Unit,
    onFilterChanged: (LibraryFilter) -> Unit,
    onSearchChanged: (String) -> Unit,
    onItemClick: (DownloadItemEntity) -> Unit,
    onItemLongClick: (DownloadItemEntity) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (DownloadItemEntity) -> Unit,
    onCancel: (Long) -> Unit,
    onRetry: (DownloadItemEntity) -> Unit,
    onRetryFreeDirect: (DownloadItemEntity) -> Unit,
    onCopyCommand: (String) -> Unit,
    onToggleWatched: (DownloadItemEntity) -> Unit,
    onDelete: (Long) -> Unit,
    onPlayOffline: (DownloadItemEntity) -> Unit,
    onGoToFetch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Library", style = MaterialTheme.typography.headlineLarge)
                Text(
                    text = if (totalCount == 0) "No items yet" else "$totalCount saved in queue & history",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (filteredItems.isNotEmpty() || selectionMode) {
                IconButton(
                    onClick = onToggleSelectionMode,
                    modifier = Modifier.testTag("library_select_mode_button")
                ) {
                    Icon(
                        imageVector = if (selectionMode) Icons.Rounded.Close else Icons.Rounded.CheckBox,
                        contentDescription = if (selectionMode) "Exit selection" else "Select multiple"
                    )
                }
            }
        }

        if (selectionMode) {
            val allVisibleSelected = filteredItems.isNotEmpty() && filteredItems.all { it.id in selectedIds }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_selection_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        TextButton(
                            onClick = onSelectAllToggle,
                            modifier = Modifier.testTag("library_select_all_button")
                        ) {
                            Text(if (allVisibleSelected) "None" else "All")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onPauseSelected,
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier.testTag("library_bulk_pause_button")
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause selected")
                        }
                        IconButton(
                            onClick = onResumeSelected,
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier.testTag("library_bulk_resume_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume selected")
                        }
                        IconButton(
                            onClick = onDeleteSelectedClick,
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier.testTag("library_bulk_delete_button")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete selected",
                                tint = if (selectedIds.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChanged,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("library_search_input"),
            placeholder = { Text("Search title, channel, or URL") },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.cd_search))
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChanged("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.cd_clear))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LibraryFilter.entries.forEach { option ->
                FilterChip(
                    selected = filter == option,
                    onClick = { onFilterChanged(option) },
                    label = { Text(option.label) },
                    modifier = Modifier.testTag("library_filter_${option.name.lowercase()}")
                )
            }
        }

        if (filteredItems.isEmpty()) {
            EmptyLibraryState(
                hasAnyItems = totalCount > 0,
                onGoToFetch = onGoToFetch,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredItems, key = { it.id }) { item ->
                    LibraryItemCard(
                        item = item,
                        isSelected = if (selectionMode) item.id in selectedIds else item.id == selectedItemId,
                        selectionMode = selectionMode,
                        isWatched = isItemWatched(item),
                        onClick = { onItemClick(item) },
                        onLongClick = { onItemLongClick(item) },
                        onPause = { onPause(item.id) },
                        onResume = { onResume(item) },
                        onCancel = { onCancel(item.id) },
                        onRetry = { onRetry(item) },
                        onRetryFreeDirect = { onRetryFreeDirect(item) },
                        onCopyCommand = {
                            if (item.generatedCommand.isNotBlank()) onCopyCommand(item.generatedCommand)
                        },
                        onToggleWatched = { onToggleWatched(item) },
                        onPlayOffline = { onPlayOffline(item) },
                        onDelete = { onDelete(item.id) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryItemCard(
    item: DownloadItemEntity,
    isSelected: Boolean,
    selectionMode: Boolean,
    isWatched: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRetryFreeDirect: () -> Unit,
    onCopyCommand: () -> Unit,
    onToggleWatched: () -> Unit,
    onPlayOffline: () -> Unit,
    onDelete: () -> Unit
) {
    val status = item.statusEnum()
    val context = LocalContext.current
    val animatedProgress by animateFloatAsState(
        targetValue = (item.progress.coerceIn(0, 100)) / 100f,
        label = "dl_progress"
    )

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("library_item_card_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onClick() },
                        modifier = Modifier.testTag("library_checkbox_${item.id}")
                    )
                }
                MediaThumbnail(
                    thumbnailUrl = item.thumbnailUrl,
                    linkType = item.linkTypeEnum(),
                    modifier = Modifier.size(width = 88.dp, height = 60.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.author} · ${item.formatEnum().extension.uppercase()}${if (item.formatEnum().extension == "mp4") " ${item.qualityEnum().label}" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DownloadStatusBadge(status = status)
                        if (isWatched) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "Watched",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        } else if (!item.providerUsed.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = item.providerUsed,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (status.isActive || status.isPaused) {
                val displayProgress = (animatedProgress * 100f).toInt().coerceIn(0, 100)
                DownloadProgressTelemetry(
                    progress = if (item.progress > 0) displayProgress else 0,
                    downloadedBytes = item.downloadedBytes,
                    totalBytes = item.totalBytes,
                    speedBytesPerSec = item.speedBytesPerSec,
                    fallbackLabel = if (status.isPaused) (item.errorMessage ?: "Paused") else status.label,
                    paused = status.isPaused,
                    modifier = Modifier.testTag("library_progress_${item.id}")
                )
            }

            if (!item.rotationLog.isNullOrBlank()) {
                Text(
                    text = "Route: ${item.rotationLog}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!item.errorMessage.isNullOrBlank() && (status == DownloadStatus.FAILED || status == DownloadStatus.CANCELLED || status == DownloadStatus.PAUSED)) {
                Text(
                    text = item.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status == DownloadStatus.PAUSED) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!selectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleWatched,
                        modifier = Modifier.testTag("watched_toggle_item_${item.id}")
                    ) {
                        Icon(
                            imageVector = if (isWatched) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (isWatched) "Mark unwatched" else "Mark watched",
                            tint = if (isWatched) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    when (status) {
                        DownloadStatus.COMPLETED -> {
                            if (!item.localUri.isNullOrBlank()) {
                                IconButton(
                                    onClick = onPlayOffline,
                                    modifier = Modifier.testTag("open_item_${item.id}")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.cd_open_file))
                                }
                                IconButton(
                                    onClick = { AndroidIntentHelpers.shareLocalFile(context, item.localUri, item.mimeType, item.title) },
                                    modifier = Modifier.testTag("share_item_${item.id}")
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.cd_share))
                                }
                            }
                        }
                        DownloadStatus.DOWNLOADING, DownloadStatus.PROCESSING, DownloadStatus.SUBMITTING -> {
                            IconButton(
                                onClick = onPause,
                                modifier = Modifier.testTag("pause_item_${item.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.Pause,
                                    contentDescription = "Pause ${item.title}",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = onCancel,
                                modifier = Modifier.testTag("cancel_item_${item.id}")
                            ) {
                                Icon(Icons.Rounded.Cancel, contentDescription = stringResource(R.string.cd_cancel))
                            }
                        }
                        DownloadStatus.PAUSED -> {
                            FilledTonalButton(
                                onClick = onResume,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .height(48.dp)
                                    .testTag("resume_item_${item.id}")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume", maxLines = 1)
                            }
                        }
                        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                            val isYouTubeSingle = item.linkTypeEnum() == LinkType.YOUTUBE_VIDEO ||
                                item.linkTypeEnum() == LinkType.YOUTUBE_SHORT
                            if (isYouTubeSingle) {
                                FilledTonalButton(
                                    onClick = onRetryFreeDirect,
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .height(48.dp)
                                        .testTag("free_direct_item_${item.id}")
                                ) {
                                    Text("Free Direct", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = { AndroidIntentHelpers.openFreeWebDownloader(context, item.canonicalUrl) },
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .height(48.dp)
                                    .testTag("free_web_item_${item.id}")
                            ) {
                                Text("Free Web", maxLines = 1)
                            }
                            IconButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("retry_item_${item.id}")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.cd_retry))
                            }
                        }
                        DownloadStatus.QUEUED_CLI -> {
                            IconButton(
                                onClick = onCopyCommand,
                                modifier = Modifier.testTag("copy_cmd_item_${item.id}")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.cd_copy))
                            }
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_item_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemDetailContent(
    item: DownloadItemEntity,
    serverHealth: ServerHealth,
    isWatched: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRetryFreeDirect: () -> Unit,
    onOpenFreeWeb: () -> Unit,
    onSendToServer: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onToggleWatched: () -> Unit,
    onOpenLocal: () -> Unit,
    onOpenLocalExternal: () -> Unit,
    onShareFile: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit
) {
    val status = item.statusEnum()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        MediaThumbnail(
            thumbnailUrl = item.thumbnailUrl,
            linkType = item.linkTypeEnum(),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkTypeBadge(linkType = item.linkTypeEnum())
            DownloadStatusBadge(status = status)
        }

        Text(item.title, style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "${item.author} · ${item.formatEnum().label} · ${item.qualityEnum().label}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (item.totalBytes > 0L) {
            Text(
                text = "File size: ${UrlParserAndCommandBuilder.formatBytes(item.totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        if (!item.rotationLog.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Auto-rotation trace: ${item.rotationLog}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        if (!item.errorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = item.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (status == DownloadStatus.COMPLETED && !item.localUri.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenLocal,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_open_file_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play Offline")
                }
                FilledTonalButton(
                    onClick = onOpenLocalExternal,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("detail_open_external_player_button")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = "Open in external player")
                }
                FilledTonalButton(
                    onClick = onShareFile,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("detail_share_file_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.cd_share))
                }
            }
        } else if (status.isActive) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("detail_progress_card")
            ) {
                DownloadProgressTelemetry(
                    progress = item.progress,
                    downloadedBytes = item.downloadedBytes,
                    totalBytes = item.totalBytes,
                    speedBytesPerSec = item.speedBytesPerSec,
                    fallbackLabel = status.label,
                    modifier = Modifier.padding(14.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPause,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_pause_button")
                ) {
                    Icon(Icons.Rounded.Pause, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Pause")
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_cancel_button")
                ) {
                    Icon(Icons.Rounded.Cancel, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel")
                }
            }
        } else if (status.isPaused) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("detail_paused_progress_card")
            ) {
                DownloadProgressTelemetry(
                    progress = item.progress,
                    downloadedBytes = item.downloadedBytes,
                    totalBytes = item.totalBytes,
                    speedBytesPerSec = 0L,
                    fallbackLabel = item.errorMessage ?: "Paused",
                    paused = true,
                    modifier = Modifier.padding(14.dp)
                )
            }
            Button(
                onClick = onResume,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("detail_resume_button")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Resume Download")
            }
        } else if (status == DownloadStatus.QUEUED_CLI && item.linkTypeEnum().isYouTube) {
            if (serverHealth.state == ServerHealthState.CONNECTED) {
                Button(
                    onClick = onSendToServer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Send to Bridge Server")
                }
            }
        } else if (status == DownloadStatus.FAILED || status == DownloadStatus.CANCELLED) {
            val isYouTubeSingle = item.linkTypeEnum() == com.example.data.model.LinkType.YOUTUBE_VIDEO ||
                item.linkTypeEnum() == com.example.data.model.LinkType.YOUTUBE_SHORT
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isYouTubeSingle) {
                    Button(
                        onClick = onRetryFreeDirect,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("detail_free_direct_button")
                    ) {
                        Text("Try Free Direct", maxLines = 1)
                    }
                }
                FilledTonalButton(
                    onClick = onOpenFreeWeb,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_free_web_button")
                ) {
                    Text("Free Web", maxLines = 1)
                }
            }
            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Retry via API Pool")
            }
        }

        if (item.generatedCommand.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("pH-7 / yt-dlp Command", style = MaterialTheme.typography.labelLarge)
            }
            CodeSnippetBox(
                label = "command",
                code = item.generatedCommand,
                onCopy = { onCopyCommand(item.generatedCommand) },
                copyTag = "detail_copy_command_button"
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onOpenExternal,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open Link")
            }
            FilledTonalButton(
                onClick = onToggleWatched,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("detail_watched_toggle_button")
            ) {
                Icon(
                    imageVector = if (isWatched) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (isWatched) "Mark unwatched" else "Mark watched",
                    modifier = Modifier.size(18.dp)
                )
            }
            OutlinedButton(
                onClick = onDelete,
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete))
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun EmptyLibraryState(
    hasAnyItems: Boolean,
    onGoToFetch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .widthIn(max = 360.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LocalBannerImage(
            drawableRes = R.drawable.img_empty_queue,
            contentDescription = stringResource(R.string.cd_empty_queue),
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(22.dp))
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = if (hasAnyItems) "No matching items" else "Your media tray is empty",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasAnyItems) {
                "Try switching filters or clearing your search query."
            } else {
                "Paste a direct video link or YouTube URL in the Fetch tab to start building your library."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!hasAnyItems) {
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onGoToFetch,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("empty_go_fetch_button")
            ) {
                Text("Inspect a Link")
            }
        }
    }
}

private fun DownloadItemEntity.toPlayableItemOrNull(): PlayableMediaItem? {
    val uri = localUri?.takeIf { it.isNotBlank() } ?: return null
    val isAudio = formatEnum() == DownloadFormat.MP3 || mimeType?.startsWith("audio/", ignoreCase = true) == true
    val isShort = linkTypeEnum() == LinkType.YOUTUBE_SHORT
    return PlayableMediaItem(
        id = "lib_$id",
        title = title,
        subtitle = "$author · ${formatEnum().extension.uppercase()}${if (!isAudio) " ${qualityEnum().label}" else ""}",
        uri = uri,
        mimeType = mimeType,
        isShort = isShort,
        isAudio = isAudio,
        sizeBytes = totalBytes,
        thumbnailUrl = thumbnailUrl
    )
}
