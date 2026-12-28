package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.LocalDownloadedFile
import com.example.data.model.PlayableMediaItem
import com.example.domain.UrlParserAndCommandBuilder
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.components.LocalBannerImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class FolderFilter(val label: String) {
    ALL("All"),
    VIDEO("Videos"),
    AUDIO("Audio")
}

@Composable
fun FilesScreen(
    folderPath: String,
    files: List<LocalDownloadedFile>,
    isScanning: Boolean,
    onRefresh: () -> Unit,
    onDeleteFile: (LocalDownloadedFile) -> Unit,
    onDeleteMultipleFiles: (List<LocalDownloadedFile>) -> Unit,
    onPlayOffline: (List<PlayableMediaItem>, Int) -> Unit,
    onGoToFetch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(FolderFilter.ALL) }
    var gridMode by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<LocalDownloadedFile?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }

    val exitSelection = {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler(enabled = selectionMode) {
        exitSelection()
    }

    val filtered = remember(files, search, filter) {
        files.filter { file ->
            val matchesFilter = when (filter) {
                FolderFilter.ALL -> true
                FolderFilter.VIDEO -> !file.isAudio
                FolderFilter.AUDIO -> file.isAudio
            }
            val matchesSearch = search.isBlank() || file.displayName.contains(search, ignoreCase = true)
            matchesFilter && matchesSearch
        }
    }

    val playableFiles = remember(filtered) {
        filtered.map { file ->
            PlayableMediaItem(
                id = "file_${file.id}",
                title = file.displayName,
                subtitle = "${file.extension} · ${UrlParserAndCommandBuilder.formatBytes(file.sizeBytes)}",
                uri = file.uri,
                mimeType = file.mimeType,
                isShort = file.displayName.contains("short", ignoreCase = true),
                isAudio = file.isAudio,
                sizeBytes = file.sizeBytes
            )
        }
    }

    val totalBytes = remember(files) { files.sumOf { it.sizeBytes.coerceAtLeast(0L) } }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 920.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            // Folder Header Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Downloaded Folder",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = folderPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${files.size} file${if (files.size == 1) "" else "s"} · ${UrlParserAndCommandBuilder.formatBytes(totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row {
                        if (filtered.isNotEmpty() || selectionMode) {
                            IconButton(
                                onClick = {
                                    if (selectionMode) exitSelection() else selectionMode = true
                                },
                                modifier = Modifier.testTag("files_select_mode_button")
                            ) {
                                Icon(
                                    imageVector = if (selectionMode) Icons.Rounded.Close else Icons.Rounded.CheckBox,
                                    contentDescription = if (selectionMode) "Exit selection" else "Select multiple"
                                )
                            }
                        }
                        IconButton(
                            onClick = { gridMode = !gridMode },
                            modifier = Modifier.testTag("files_toggle_view_button")
                        ) {
                            Icon(
                                imageVector = if (gridMode) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                                contentDescription = if (gridMode) "List view" else "Grid view"
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("files_refresh_button")
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.cd_refresh_folder)
                                )
                            }
                        }
                    }
                }
            }

            if (selectionMode) {
                val allVisibleSelected = filtered.isNotEmpty() && filtered.all { it.id in selectedIds }
                val selectedFiles = filtered.filter { it.id in selectedIds }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("files_selection_bar")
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
                                onClick = {
                                    val visibleIds = filtered.map { it.id }.toSet()
                                    selectedIds = if (allVisibleSelected) emptySet() else visibleIds
                                },
                                modifier = Modifier.testTag("files_select_all_button")
                            ) {
                                Text(if (allVisibleSelected) "None" else "All")
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    AndroidIntentHelpers.shareMultipleLocalFiles(
                                        context,
                                        selectedFiles.map { it.uri to it.mimeType }
                                    )
                                },
                                enabled = selectedFiles.isNotEmpty(),
                                modifier = Modifier.testTag("files_bulk_share_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share selected")
                            }
                            IconButton(
                                onClick = { confirmBulkDelete = true },
                                enabled = selectedFiles.isNotEmpty(),
                                modifier = Modifier.testTag("files_bulk_delete_button")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete selected",
                                    tint = if (selectedFiles.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search downloaded files") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.cd_clear))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("files_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FolderFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text(option.label) },
                        modifier = Modifier.testTag("files_filter_${option.name.lowercase()}")
                    )
                }
            }

            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    LocalBannerImage(
                        drawableRes = R.drawable.img_empty_queue,
                        contentDescription = stringResource(R.string.cd_empty_queue),
                        modifier = Modifier
                            .fillMaxWidth(0.65f)
                            .widthIn(max = 260.dp)
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(22.dp))
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (files.isEmpty()) "No downloaded files yet" else "No files match your filter",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (files.isEmpty()) {
                            "Videos and audio saved to $folderPath will show up here automatically."
                        } else {
                            "Try clearing your search or switching to All files."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (files.isEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onGoToFetch,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Download a Video")
                        }
                    }
                }
            } else if (gridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(filtered, key = { _, file -> file.id }) { index, file ->
                        val isSelected = file.id in selectedIds
                        FileGridCard(
                            file = file,
                            selectionMode = selectionMode,
                            isSelected = isSelected,
                            onPlay = {
                                if (selectionMode) {
                                    selectedIds = if (isSelected) selectedIds - file.id else selectedIds + file.id
                                    if (selectedIds.isEmpty()) selectionMode = false
                                } else {
                                    onPlayOffline(playableFiles, index)
                                }
                            },
                            onLongClick = {
                                selectionMode = true
                                selectedIds = selectedIds + file.id
                            },
                            onShare = { AndroidIntentHelpers.shareLocalFile(context, file.uri, file.mimeType, file.displayName) },
                            onDelete = { pendingDelete = file }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(filtered, key = { _, file -> file.id }) { index, file ->
                        val isSelected = file.id in selectedIds
                        FileListCard(
                            file = file,
                            selectionMode = selectionMode,
                            isSelected = isSelected,
                            onPlay = {
                                if (selectionMode) {
                                    selectedIds = if (isSelected) selectedIds - file.id else selectedIds + file.id
                                    if (selectedIds.isEmpty()) selectionMode = false
                                } else {
                                    onPlayOffline(playableFiles, index)
                                }
                            },
                            onLongClick = {
                                selectionMode = true
                                selectedIds = selectedIds + file.id
                            },
                            onShare = { AndroidIntentHelpers.shareLocalFile(context, file.uri, file.mimeType, file.displayName) },
                            onDelete = { pendingDelete = file }
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete File?") },
            text = { Text("Remove '${target.displayName}' permanently from $folderPath?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteFile(target)
                        pendingDelete = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (confirmBulkDelete && selectedIds.isNotEmpty()) {
        val selectedFiles = files.filter { it.id in selectedIds }
        AlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            title = { Text("Delete ${selectedFiles.size} file${if (selectedFiles.size == 1) "" else "s"}?") },
            text = { Text("Remove the selected files permanently from $folderPath?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMultipleFiles(selectedFiles)
                        confirmBulkDelete = false
                        exitSelection()
                    },
                    modifier = Modifier.testTag("confirm_files_bulk_delete_button")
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListCard(
    file: LocalDownloadedFile,
    selectionMode: Boolean,
    isSelected: Boolean,
    onPlay: () -> Unit,
    onLongClick: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val dateText = remember(file.dateModifiedMs) {
        SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(file.dateModifiedMs))
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onPlay, onLongClick = onLongClick)
            .testTag("file_list_card_${file.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onPlay() },
                    modifier = Modifier.testTag("file_list_checkbox_${file.id}")
                )
            }
            Surface(
                color = if (file.isAudio) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (file.isAudio) Icons.Rounded.AudioFile else Icons.Rounded.VideoFile,
                        contentDescription = null,
                        tint = if (file.isAudio) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = file.extension,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${UrlParserAndCommandBuilder.formatBytes(file.sizeBytes)} · $dateText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!selectionMode) {
                Row {
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.cd_share), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete), modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    file: LocalDownloadedFile,
    selectionMode: Boolean,
    isSelected: Boolean,
    onPlay: () -> Unit,
    onLongClick: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onPlay, onLongClick = onLongClick)
            .testTag("file_grid_card_${file.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (file.isAudio) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (file.isAudio) Icons.Rounded.AudioFile else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = if (file.isAudio) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp)
                )
                if (selectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onPlay() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .testTag("file_grid_checkbox_${file.id}")
                    )
                }
            }
            Text(
                text = file.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${file.extension} · ${UrlParserAndCommandBuilder.formatBytes(file.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!selectionMode) {
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.cd_share), modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
