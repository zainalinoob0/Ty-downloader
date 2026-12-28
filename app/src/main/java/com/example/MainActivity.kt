package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Queue
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Queue
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.ClipFetchViewModel
import com.example.ui.UiEvent
import com.example.ui.components.ClipFetchRoutes
import com.example.ui.components.OfflineVideoPlayerOverlay
import com.example.ui.screens.FetchScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ServerScreen
import com.example.ui.statusEnum
import com.example.ui.theme.ClipFetchTheme

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val Destinations = listOf(
    NavDestination(
        route = ClipFetchRoutes.FETCH,
        labelRes = R.string.nav_fetch,
        selectedIcon = Icons.Rounded.Download,
        unselectedIcon = Icons.Outlined.Download,
        testTag = "nav_fetch"
    ),
    NavDestination(
        route = ClipFetchRoutes.LIBRARY,
        labelRes = R.string.nav_library,
        selectedIcon = Icons.Rounded.Queue,
        unselectedIcon = Icons.Outlined.Queue,
        testTag = "nav_library"
    ),
    NavDestination(
        route = ClipFetchRoutes.FILES,
        labelRes = R.string.nav_files,
        selectedIcon = Icons.Rounded.FolderOpen,
        unselectedIcon = Icons.Outlined.FolderOpen,
        testTag = "nav_files"
    ),
    NavDestination(
        route = ClipFetchRoutes.SERVER,
        labelRes = R.string.nav_server,
        selectedIcon = Icons.Rounded.Terminal,
        unselectedIcon = Icons.Outlined.Terminal,
        testTag = "nav_server"
    )
)

class MainActivity : ComponentActivity() {

    private val viewModel: ClipFetchViewModel by viewModels {
        val app = application as ClipFetchApp
        ClipFetchViewModel.factory(
            repository = app.container.downloadRepository,
            preferencesRepository = app.container.preferencesRepository,
            localApiServer = app.container.localApiServer
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            ClipFetchTheme(themeMode = preferences.themeMode) {
                ClipFetchRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        runCatching {
            when (intent?.action) {
                Intent.ACTION_SEND -> {
                    if (intent.type == "text/plain") {
                        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                        if (!sharedText.isNullOrBlank()) {
                            viewModel.handleIncomingSharedText(sharedText)
                        }
                    }
                }
                Intent.ACTION_VIEW -> {
                    val data = intent.data
                    if (data != null && data.scheme == "clipfetch") {
                        viewModel.handleDeepLink(data)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipFetchRoot(viewModel: ClipFetchViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val localApiStatus by viewModel.localApiStatus.collectAsStateWithLifecycle()
    val fetchState by viewModel.fetchState.collectAsStateWithLifecycle()
    val items by viewModel.libraryItems.collectAsStateWithLifecycle()
    val localProviders by viewModel.customProviders.collectAsStateWithLifecycle()
    val folderFiles by viewModel.folderFiles.collectAsStateWithLifecycle()
    val isScanningFolder by viewModel.isScanningFolder.collectAsStateWithLifecycle()
    val filter by viewModel.libraryFilter.collectAsStateWithLifecycle()
    val search by viewModel.librarySearch.collectAsStateWithLifecycle()
    val selectedDetailId by viewModel.selectedDetailItemId.collectAsStateWithLifecycle()
    val serverHealth by viewModel.serverHealth.collectAsStateWithLifecycle()
    val checkingProviderIds by viewModel.checkingProviderIds.collectAsStateWithLifecycle()
    val isCheckingAllProviders by viewModel.isCheckingAllProviders.collectAsStateWithLifecycle()
    val watchedKeys by viewModel.watchedVideoKeys.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ClipFetchRoutes.FETCH

    val activeCount = remember(items) {
        items.count { it.statusEnum().isActive }
    }

    val navigateTo: (String) -> Unit = { route ->
        if (route == ClipFetchRoutes.FILES) {
            viewModel.refreshDownloadedFolder()
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.CopyText -> {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText(event.label, event.text))
                        snackbarHostState.showSnackbar("${event.label} copied to clipboard")
                    }
                }
                is UiEvent.SwitchToLibrary -> navigateTo(ClipFetchRoutes.LIBRARY)
                is UiEvent.SwitchToFetch -> navigateTo(ClipFetchRoutes.FETCH)
                is UiEvent.SwitchToFiles -> navigateTo(ClipFetchRoutes.FILES)
                is UiEvent.SwitchToServer -> navigateTo(ClipFetchRoutes.SERVER)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        Destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    NavIconWithBadge(
                                        dest = dest,
                                        selected = selected,
                                        activeCount = activeCount
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                    ) {
                        Destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    NavIconWithBadge(
                                        dest = dest,
                                        selected = selected,
                                        activeCount = activeCount
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ClipFetchRoutes.FETCH,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    composable(ClipFetchRoutes.FETCH) {
                        FetchScreen(
                            fetchState = fetchState,
                            localApiStatus = localApiStatus,
                            serverHealth = serverHealth,
                            localProviders = localProviders,
                            recentItems = items,
                            onUrlChanged = viewModel::onUrlChanged,
                            onClearUrl = viewModel::clearUrlInput,
                            onInspect = { viewModel.inspectCurrentUrl(allowAutoDownload = false) },
                            onFormatChanged = viewModel::updateFormat,
                            onQualityChanged = viewModel::updateQuality,
                            onSelectedProviderChanged = viewModel::updateSelectedProvider,
                            onSubtitlesChanged = viewModel::updateIncludeSubtitles,
                            onEmbedThumbChanged = viewModel::updateEmbedThumbnail,
                            onNumberPlaylistChanged = viewModel::updateNumberPlaylist,
                            onStartDirectDownload = viewModel::startDirectDownload,
                            onStartKeyCutDownload = { viewModel.startKeyCutDownload(forceFreeDirect = false) },
                            onStartFreeDirectDownload = { viewModel.startKeyCutDownload(forceFreeDirect = true) },
                            onSaveAndCopyCommand = viewModel::saveToCliQueueAndCopy,
                            onCopyCommand = { cmd -> viewModel.copyArbitraryText("KeyCut Command", cmd) },
                            onBulkModeChanged = viewModel::setBulkMode,
                            onBulkInputChanged = viewModel::onBulkInputChanged,
                            onChannelTargetTabChanged = viewModel::setChannelTargetTab,
                            onMaxItemsChanged = viewModel::updateMaxItems,
                            onStartBulkDownload = viewModel::startBulkDownload,
                            onSaveBulkCli = viewModel::saveBulkCliAndCopy,
                            autoDownloadAfterSelect = preferences.autoDownloadAfterSelect,
                            skipDuplicateDownloads = preferences.skipDuplicateDownloads,
                            skipWatchedVideos = preferences.skipWatchedVideos,
                            wifiOnlyDownloads = preferences.wifiOnlyDownloads,
                            freeDirectEnabled = preferences.freeDirectEnabled,
                            onAutoDownloadChanged = viewModel::saveAutoDownloadAfterSelect,
                            onSkipDuplicatesChanged = viewModel::saveSkipDuplicateDownloads,
                            onSkipWatchedChanged = viewModel::saveSkipWatchedVideos,
                            onWifiOnlyChanged = viewModel::saveWifiOnlyDownloads,
                            onPauseItem = viewModel::pauseItem,
                            onPauseAll = viewModel::pauseAllDownloads,
                            onResumeItem = viewModel::resumeItem,
                            onResumeAllPaused = viewModel::resumeAllPaused,
                            onCancelItem = viewModel::cancelItem,
                            onCancelAll = viewModel::cancelAllDownloads,
                            onRetryItem = viewModel::retryItem,
                            onRetryAllFailed = viewModel::retryAllFailed,
                            onOpenServerTab = { navigateTo(ClipFetchRoutes.SERVER) },
                            onOpenLibraryTab = { navigateTo(ClipFetchRoutes.LIBRARY) }
                        )
                    }

                    composable(ClipFetchRoutes.LIBRARY) {
                        LibraryScreen(
                            items = items,
                            filter = filter,
                            searchQuery = search,
                            selectedItemId = selectedDetailId,
                            serverHealth = serverHealth,
                            watchedKeys = watchedKeys,
                            onFilterChanged = viewModel::setLibraryFilter,
                            onSearchChanged = viewModel::setLibrarySearch,
                            onSelectDetail = viewModel::selectDetailItem,
                            onPause = viewModel::pauseItem,
                            onResume = viewModel::resumeItem,
                            onCancel = viewModel::cancelItem,
                            onRetry = viewModel::retryItem,
                            onRetryFreeDirect = viewModel::retryItemFreeDirect,
                            onSendToServer = viewModel::sendQueuedItemToKeyCut,
                            onCopyCommand = { cmd -> viewModel.copyArbitraryText("KeyCut Command", cmd) },
                            onToggleWatched = viewModel::toggleWatched,
                            onDelete = viewModel::deleteItem,
                            onDeleteMultiple = viewModel::deleteItems,
                            onPauseMultiple = viewModel::pauseItems,
                            onResumeMultiple = viewModel::resumeItems,
                            onPlayOffline = viewModel::openPlayer,
                            onGoToFetch = { navigateTo(ClipFetchRoutes.FETCH) }
                        )
                    }

                    composable(ClipFetchRoutes.FILES) {
                        FilesScreen(
                            folderPath = viewModel.folderDisplayPath,
                            files = folderFiles,
                            isScanning = isScanningFolder,
                            onRefresh = viewModel::refreshDownloadedFolder,
                            onDeleteFile = viewModel::deleteDownloadedFile,
                            onDeleteMultipleFiles = viewModel::deleteDownloadedFiles,
                            onPlayOffline = viewModel::openPlayer,
                            onGoToFetch = { navigateTo(ClipFetchRoutes.FETCH) }
                        )
                    }

                    composable(ClipFetchRoutes.SERVER) {
                        ServerScreen(
                            preferences = preferences,
                            localApiStatus = localApiStatus,
                            serverHealth = serverHealth,
                            localProviders = localProviders,
                            checkingProviderIds = checkingProviderIds,
                            isCheckingAllProviders = isCheckingAllProviders,
                            onLocalApiEnabledChanged = viewModel::setLocalApiServerEnabled,
                            onLocalApiAllowLanChanged = viewModel::setLocalApiAllowLan,
                            onFreeDirectEnabledChanged = viewModel::saveFreeDirectEnabled,
                            onRestartLocalApiServer = viewModel::restartLocalApiServer,
                            onSaveAndTestServer = viewModel::saveAndTestServer,
                            onReloadRemoteProviders = viewModel::reloadRemoteProviders,
                            onSaveLocalProvider = viewModel::saveLocalProvider,
                            onUpdateLocalProvider = viewModel::updateLocalProvider,
                            onSaveProviderApiKey = viewModel::saveProviderApiKey,
                            onCheckProvider = viewModel::checkProvider,
                            onCheckAllProviders = viewModel::checkAllProviders,
                            onResetProviderUsage = viewModel::resetProviderUsage,
                            onRestoreDefaultProviders = viewModel::restoreDefaultProviders,
                            onToggleLocalProvider = viewModel::setLocalProviderEnabled,
                            onDeleteLocalProvider = viewModel::deleteLocalProvider,
                            onResetProviderHealth = viewModel::resetAllProviderHealth,
                            onImportProvidersJson = viewModel::importProvidersJson,
                            onExportProvidersJson = viewModel::exportProvidersJson,
                            onAutoRotateChanged = viewModel::saveAutoRotateOnFail,
                            onCooldownSecondsChanged = viewModel::saveRotationCooldownSeconds,
                            onExternalApiEnabledChanged = viewModel::saveExternalApiEnabled,
                            onExternalApiAutoStartChanged = viewModel::saveExternalApiAutoStart,
                            onSaveExternalApiKey = viewModel::saveExternalApiKey,
                            onGenerateExternalApiKey = viewModel::generateExternalApiKey,
                            onCopyText = viewModel::copyArbitraryText,
                            onDefaultFormatChanged = viewModel::saveDefaultFormat,
                            onDefaultQualityChanged = viewModel::saveDefaultQuality,
                            onDefaultSubtitlesChanged = viewModel::saveDefaultSubtitles,
                            onDefaultEmbedThumbChanged = viewModel::saveDefaultEmbedThumbnail,
                            onDefaultNumberPlaylistChanged = viewModel::saveDefaultNumberPlaylist,
                            onAutoInspectOnShareChanged = viewModel::saveAutoInspectOnShare,
                            onAutoDownloadChanged = viewModel::saveAutoDownloadAfterSelect,
                            onSkipDuplicatesChanged = viewModel::saveSkipDuplicateDownloads,
                            onSkipWatchedChanged = viewModel::saveSkipWatchedVideos,
                            onWifiOnlyChanged = viewModel::saveWifiOnlyDownloads,
                            onClearWatchedVideos = viewModel::clearWatchedVideos,
                            onThemeModeChanged = viewModel::saveThemeMode,
                            onClearHistory = viewModel::clearAllHistory
                        )
                    }
                }
            }
        }
        }

        playerState?.let { (playlist, startIndex) ->
            OfflineVideoPlayerOverlay(
                playlist = playlist,
                initialIndex = startIndex,
                onClose = viewModel::closePlayer,
                onWatchingItemChanged = viewModel::onWatchingPlayerItemChanged,
                onItemMarkedWatched = viewModel::onPlayerItemMarkedWatched,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun NavIconWithBadge(
    dest: NavDestination,
    selected: Boolean,
    activeCount: Int
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    if (dest.route == ClipFetchRoutes.LIBRARY && activeCount > 0) {
        BadgedBox(
            badge = {
                Badge { Text(activeCount.toString()) }
            }
        ) {
            Icon(imageVector = icon, contentDescription = stringResource(dest.labelRes))
        }
    } else {
        Icon(imageVector = icon, contentDescription = stringResource(dest.labelRes))
    }
}
