package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CustomProviderEntity
import com.example.data.model.AppPreferences
import com.example.data.model.DownloadFormat
import com.example.data.model.LocalApiServerStatus
import com.example.data.model.ProviderAuthType
import com.example.data.model.ServerHealth
import com.example.data.model.ServerHealthState
import com.example.data.model.ThemeMode
import com.example.data.model.VideoQuality
import com.example.domain.UrlParserAndCommandBuilder
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.components.CodeSnippetBox
import com.example.ui.components.LocalBannerImage
import com.example.ui.theme.HeroDarkScrimEnd
import com.example.ui.theme.HeroDarkScrimStart
import org.json.JSONArray

private enum class ApiRecipeTab(val label: String) {
    CURL("cURL"),
    CONTROL("Control"),
    PYTHON("Python"),
    JS("JS Fetch"),
    INTENT("Intent / Termux")
}

@Composable
fun ServerScreen(
    preferences: AppPreferences,
    localApiStatus: LocalApiServerStatus,
    serverHealth: ServerHealth,
    localProviders: List<CustomProviderEntity>,
    checkingProviderIds: Set<Long>,
    isCheckingAllProviders: Boolean,
    onLocalApiEnabledChanged: (Boolean) -> Unit,
    onLocalApiAllowLanChanged: (Boolean) -> Unit,
    onFreeDirectEnabledChanged: (Boolean) -> Unit,
    onRestartLocalApiServer: (String, Boolean) -> Unit,
    onSaveAndTestServer: (String, String) -> Unit,
    onReloadRemoteProviders: () -> Unit,
    onSaveLocalProvider: (CustomProviderEntity) -> Unit,
    onUpdateLocalProvider: (CustomProviderEntity) -> Unit,
    onSaveProviderApiKey: (Long, String, String) -> Unit,
    onCheckProvider: (CustomProviderEntity) -> Unit,
    onCheckAllProviders: () -> Unit,
    onResetProviderUsage: (Long, String) -> Unit,
    onRestoreDefaultProviders: () -> Unit,
    onToggleLocalProvider: (Long, Boolean) -> Unit,
    onDeleteLocalProvider: (Long, String) -> Unit,
    onResetProviderHealth: () -> Unit,
    onImportProvidersJson: (String) -> Unit,
    onExportProvidersJson: () -> Unit,
    onAutoRotateChanged: (Boolean) -> Unit,
    onCooldownSecondsChanged: (Int) -> Unit,
    onExternalApiEnabledChanged: (Boolean) -> Unit,
    onExternalApiAutoStartChanged: (Boolean) -> Unit,
    onSaveExternalApiKey: (String) -> Unit,
    onGenerateExternalApiKey: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onDefaultFormatChanged: (DownloadFormat) -> Unit,
    onDefaultQualityChanged: (VideoQuality) -> Unit,
    onDefaultSubtitlesChanged: (Boolean) -> Unit,
    onDefaultEmbedThumbChanged: (Boolean) -> Unit,
    onDefaultNumberPlaylistChanged: (Boolean) -> Unit,
    onAutoInspectOnShareChanged: (Boolean) -> Unit,
    onAutoDownloadChanged: (Boolean) -> Unit,
    onSkipDuplicatesChanged: (Boolean) -> Unit,
    onSkipWatchedChanged: (Boolean) -> Unit,
    onWifiOnlyChanged: (Boolean) -> Unit,
    onClearWatchedVideos: () -> Unit,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var serverUrlInput by remember { mutableStateOf(preferences.companionServerUrl) }
    var tokenInput by remember { mutableStateOf(preferences.apiToken) }
    var externalKeyInput by remember { mutableStateOf(preferences.externalApiKey) }
    var localPortInput by remember { mutableStateOf(preferences.localApiServerPort.toString()) }
    var tokenVisible by remember { mutableStateOf(false) }
    var showTemplate by remember { mutableStateOf(false) }
    var showBulkSnippet by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showAddProviderDialog by remember { mutableStateOf(false) }
    var showImportJsonDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<CustomProviderEntity?>(null) }
    var activeRecipeTab by remember { mutableStateOf(ApiRecipeTab.CURL) }

    LaunchedEffect(preferences.companionServerUrl, preferences.apiToken, preferences.externalApiKey, preferences.localApiServerPort) {
        if (serverUrlInput.isEmpty() && preferences.companionServerUrl.isNotEmpty()) {
            serverUrlInput = preferences.companionServerUrl
        }
        if (tokenInput.isEmpty() && preferences.apiToken.isNotEmpty()) {
            tokenInput = preferences.apiToken
        }
        externalKeyInput = preferences.externalApiKey
        localPortInput = preferences.localApiServerPort.toString()
    }

    val setupSnippet = remember { UrlParserAndCommandBuilder.buildKeyCutSetupSnippet() }
    val bulkServerSnippet = remember { UrlParserAndCommandBuilder.buildBulkServerSnippet() }
    val templateJson = remember { UrlParserAndCommandBuilder.buildProviderTemplateJson() }
    val localBaseUrl = localApiStatus.baseUrl
    val recipeCode = remember(activeRecipeTab, localBaseUrl, preferences.externalApiKey) {
        when (activeRecipeTab) {
            ApiRecipeTab.CURL -> UrlParserAndCommandBuilder.buildCurlRecipe(localBaseUrl, preferences.externalApiKey)
            ApiRecipeTab.CONTROL -> UrlParserAndCommandBuilder.buildRemoteControlRecipe(localBaseUrl, preferences.externalApiKey)
            ApiRecipeTab.PYTHON -> UrlParserAndCommandBuilder.buildPythonApiRecipe(localBaseUrl, preferences.externalApiKey)
            ApiRecipeTab.JS -> UrlParserAndCommandBuilder.buildJsFetchRecipe(localBaseUrl, preferences.externalApiKey)
            ApiRecipeTab.INTENT -> UrlParserAndCommandBuilder.buildAndroidIntentRecipe(preferences.externalApiKey)
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF14171D)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                    ) {
                        LocalBannerImage(
                            drawableRes = R.drawable.img_companion_banner,
                            contentDescription = stringResource(R.string.cd_companion_banner),
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colorStops = arrayOf(
                                            0.0f to HeroDarkScrimStart,
                                            0.75f to Color(0xB013151A),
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
                            Text(
                                text = "API Control & Rotation",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = "Use ClipFetch/KeyCut from any other app, plug in backup APIs, and auto-rotate on failure.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFDDE2EC),
                                modifier = Modifier.widthIn(max = 320.dp)
                            )
                        }
                    }
                }
            }

            // Built-in Localhost API Server (other apps connect to ClipFetch directly)
            item {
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
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Rounded.Api,
                                    contentDescription = null,
                                    tint = if (localApiStatus.running) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Remote Control API (Built-in)", style = MaterialTheme.typography.titleLarge)
                            }
                            Surface(
                                color = if (localApiStatus.running) {
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (localApiStatus.running) "Running" else "Stopped",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (localApiStatus.running) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = "ClipFetch hosts this API for remote control from any app, script, or browser. All requests, queue records, and downloaded media are saved right inside the app (Library & Download/ClipFetch).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val statusBg = if (localApiStatus.running) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        } else if (!localApiStatus.lastError.isNullOrBlank()) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }

                        Surface(
                            color = statusBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = localApiStatus.baseUrl,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${localApiStatus.requestsServed} request${if (localApiStatus.requestsServed == 1) "" else "s"} served" +
                                                (localApiStatus.lastRequestSummary?.let { " · $it" } ?: ""),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = { onCopyText("Local API URL", localApiStatus.baseUrl) },
                                        modifier = Modifier.testTag("copy_local_api_url_button")
                                    ) {
                                        Text("Copy")
                                    }
                                }
                                if (!localApiStatus.lastError.isNullOrBlank()) {
                                    Text(
                                        text = localApiStatus.lastError,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        PrefsSwitchRow(
                            label = "Enable built-in localhost API server",
                            checked = preferences.localApiServerEnabled,
                            onCheckedChange = onLocalApiEnabledChanged
                        )

                        PrefsSwitchRow(
                            label = "Allow LAN devices (bind 0.0.0.0)",
                            checked = preferences.localApiServerAllowLan,
                            onCheckedChange = onLocalApiAllowLanChanged
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = localPortInput,
                                onValueChange = { value ->
                                    localPortInput = value.filter { it.isDigit() }.take(5)
                                },
                                label = { Text("Port") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("local_api_port_input")
                            )
                            Button(
                                onClick = {
                                    onRestartLocalApiServer(localPortInput, preferences.localApiServerAllowLan)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("local_api_restart_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (localApiStatus.running) "Restart" else "Start")
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Remote Control Endpoints", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    text = "POST /api/v1/youtube  ·  POST /api/v1/download\nPOST /api/v1/control  ·  POST|PATCH /api/v1/settings\nGET  /api/v1/status  ·  GET  /api/v1/watched\nGET  /api/v1/jobs  ·  /pause  ·  /resume  ·  /retry\nGET  /api/v1/files  ·  GET/DELETE /api/v1/files/{name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // External API Control Card (use in any other app)
            item {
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(8.dp))
                                Text("API Control (Any App)", style = MaterialTheme.typography.titleLarge)
                            }
                            IconButton(
                                onClick = {
                                    AndroidIntentHelpers.shareText(
                                        context = context,
                                        title = "ClipFetch / KeyCut API Control",
                                        text = recipeCode
                                    )
                                },
                                modifier = Modifier.testTag("share_api_recipe_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share API config")
                            }
                        }

                        PrefsSwitchRow(
                            label = "Accept clipfetch:// external app calls",
                            checked = preferences.externalApiEnabled,
                            onCheckedChange = onExternalApiEnabledChanged
                        )
                        PrefsSwitchRow(
                            label = "Auto-start download on incoming call",
                            checked = preferences.externalApiAutoStart,
                            onCheckedChange = onExternalApiAutoStartChanged
                        )

                        OutlinedTextField(
                            value = externalKeyInput,
                            onValueChange = { externalKeyInput = it },
                            label = { Text("API Control Key (optional)") },
                            placeholder = { Text("Protect external deep-link triggers") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            trailingIcon = {
                                TextButton(onClick = onGenerateExternalApiKey) {
                                    Text("Gen")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("external_api_key_input")
                        )

                        if (externalKeyInput != preferences.externalApiKey) {
                            Button(
                                onClick = { onSaveExternalApiKey(externalKeyInput) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Save API Key")
                            }
                        }

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ApiRecipeTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = activeRecipeTab == tab,
                                    onClick = { activeRecipeTab = tab },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("api_recipe_${tab.name.lowercase()}")
                                )
                            }
                        }

                        CodeSnippetBox(
                            label = "${activeRecipeTab.label} recipe",
                            code = recipeCode,
                            onCopy = { onCopyText("${activeRecipeTab.label} API", recipeCode) },
                            copyTag = "copy_api_recipe_button"
                        )
                    }
                }
            }

            // Free Download (No API Key) Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Rounded.FileDownload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Free Download (No Key)", style = MaterialTheme.typography.titleLarge)
                            }
                            Surface(
                                color = if (preferences.freeDirectEnabled) {
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (preferences.freeDirectEnabled) "Active" else "Off",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (preferences.freeDirectEnabled) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = "Built-in Free Direct pulls single YouTube videos and Shorts directly from your phone with zero API keys (progressive MP4 or M4A audio). If a video needs sign-in or HD muxing, use Free Web (cobalt.tools).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        PrefsSwitchRow(
                            label = "Enable Free Direct YouTube fallback",
                            checked = preferences.freeDirectEnabled,
                            onCheckedChange = onFreeDirectEnabledChanged
                        )

                        FilledTonalButton(
                            onClick = { AndroidIntentHelpers.openFreeWebDownloader(context, "") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_cobalt_web_button")
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Free Web Downloader (cobalt.tools)")
                        }
                    }
                }
            }

            // Auto-Rotation Failover Controls + Custom Providers
            item {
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
                        val totalRequests = localProviders.sumOf { it.totalRequests }
                        val totalSuccesses = localProviders.sumOf { it.totalSuccesses }
                        val configuredCount = localProviders.count { it.authType == "none" || it.apiKey.isNotBlank() }
                        val healthyCount = localProviders.count {
                            it.lastCheckStatus == "Healthy" || it.lastCheckStatus == "Reachable"
                        }
                        val defaultsPresent = localProviders.count { it.isBuiltInDefault }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Autorenew, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Auto-Rotation API Pool", style = MaterialTheme.typography.titleLarge)
                            }
                            Text(
                                text = "$configuredCount/${localProviders.size} keyed",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        // Compact usage & checker summary strip
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                UsageStatItem(label = "Total Calls", value = totalRequests.toString())
                                UsageStatItem(label = "Succeeded", value = totalSuccesses.toString(), accent = MaterialTheme.colorScheme.secondary)
                                UsageStatItem(label = "Keys Set", value = "$configuredCount/${localProviders.size}")
                                UsageStatItem(label = "Checked OK", value = healthyCount.toString(), accent = MaterialTheme.colorScheme.primary)
                            }
                        }

                        PrefsSwitchRow(
                            label = "Auto-rotate to next API if one fails",
                            checked = preferences.autoRotateOnFail,
                            onCheckedChange = onAutoRotateChanged
                        )

                        Text("Failure Cooldown", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(30 to "30s", 60 to "60s", 300 to "5m").forEach { (sec, label) ->
                                    FilterChip(
                                        selected = preferences.rotationCooldownSeconds == sec,
                                        onClick = { onCooldownSecondsChanged(sec) },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            TextButton(
                                onClick = onResetProviderHealth,
                                modifier = Modifier.testTag("reset_provider_health_button")
                            ) {
                                Text("Reset Health")
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onCheckAllProviders,
                                enabled = !isCheckingAllProviders && localProviders.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("check_all_apis_button")
                            ) {
                                if (isCheckingAllProviders) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Checking...")
                                } else {
                                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Check All APIs")
                                }
                            }
                            if (defaultsPresent < 6) {
                                OutlinedButton(
                                    onClick = onRestoreDefaultProviders,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("restore_default_apis_button")
                                ) {
                                    Icon(Icons.Rounded.Restore, contentDescription = "Restore default APIs", modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showAddProviderDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("add_provider_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add API")
                            }
                            FilledTonalButton(
                                onClick = { showImportJsonDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("import_providers_json_button")
                            ) {
                                Icon(Icons.Rounded.DataObject, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import JSON")
                            }
                            if (localProviders.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = onExportProvidersJson,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("export_providers_json_button")
                                ) {
                                    Icon(Icons.Rounded.FileDownload, contentDescription = "Export providers.json", modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        if (localProviders.isEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Add custom APIs or restore the 6 pre-configured free-tier services (SaverAPI, FastSaver, SaveAPI, TrueScrape, HuntAPI, Apify).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = onRestoreDefaultProviders) {
                                        Text("Restore Default APIs")
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Default APIs are pre-loaded below. Tap Key/Edit on any service to paste your free key and verify it with Check.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            localProviders.forEach { provider ->
                                LocalProviderCard(
                                    provider = provider,
                                    isChecking = checkingProviderIds.contains(provider.id),
                                    onCheck = { onCheckProvider(provider) },
                                    onEdit = { editingProvider = provider },
                                    onToggle = { enabled -> onToggleLocalProvider(provider.id, enabled) },
                                    onDelete = { onDeleteLocalProvider(provider.id, provider.name) }
                                )
                            }
                        }
                    }
                }
            }

            // KeyCut Remote Server Card
            item {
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
                        Text("KeyCut API Server (yt-dlp)", style = MaterialTheme.typography.titleLarge)

                        val statusColor = when (serverHealth.state) {
                            ServerHealthState.CONNECTED -> MaterialTheme.colorScheme.secondary
                            ServerHealthState.ERROR -> MaterialTheme.colorScheme.error
                            ServerHealthState.CHECKING -> MaterialTheme.colorScheme.tertiary
                            ServerHealthState.UNCONFIGURED -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Surface(
                            color = statusColor.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                when (serverHealth.state) {
                                    ServerHealthState.CHECKING -> CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = statusColor
                                    )
                                    ServerHealthState.CONNECTED -> Icon(
                                        Icons.Rounded.CloudDone,
                                        contentDescription = null,
                                        tint = statusColor
                                    )
                                    else -> Icon(
                                        Icons.Rounded.CloudOff,
                                        contentDescription = null,
                                        tint = statusColor
                                    )
                                }
                                Column {
                                    Text(
                                        text = serverHealth.message,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = statusColor
                                    )
                                    val meta = buildList {
                                        serverHealth.latencyMs?.let { add("${it}ms") }
                                        serverHealth.providerCount?.let { add("$it providers") }
                                    }.joinToString(" · ")
                                    if (meta.isNotEmpty()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (serverHealth.remoteProviders.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                serverHealth.remoteProviders.forEach { rp ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "${rp.name} (p${rp.priority})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Localhost Presets", style = MaterialTheme.typography.labelLarge)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    Triple("preset_termux", "Termux / Local", "http://127.0.0.1:8000"),
                                    Triple("preset_emulator", "Emulator Host", "http://10.0.2.2:8000"),
                                    Triple("preset_lan", "LAN PC", "http://192.168.1.100:8000")
                                ).forEach { (tag, label, presetUrl) ->
                                    FilterChip(
                                        selected = serverUrlInput.trimEnd('/') == presetUrl,
                                        onClick = { serverUrlInput = presetUrl },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag(tag)
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = serverUrlInput,
                            onValueChange = { serverUrlInput = it },
                            label = { Text("Server URL") },
                            placeholder = { Text("http://127.0.0.1:8000") },
                            leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("server_url_input")
                        )

                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it },
                            label = { Text("API Token (optional)") },
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { tokenVisible = !tokenVisible }) {
                                    Icon(
                                        imageVector = if (tokenVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle token visibility"
                                    )
                                }
                            },
                            visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("server_token_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onSaveAndTestServer(serverUrlInput, tokenInput) },
                                shape = RoundedCornerShape(14.dp),
                                enabled = serverHealth.state != ServerHealthState.CHECKING,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("save_test_server_button")
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Save & Test")
                            }
                            OutlinedButton(
                                onClick = onReloadRemoteProviders,
                                shape = RoundedCornerShape(14.dp),
                                enabled = serverHealth.state == ServerHealthState.CONNECTED,
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("reload_remote_providers_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Reload providers.json", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // KeyCut Quick Setup & providers.json template
            item {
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("keycut.py Quick Run", style = MaterialTheme.typography.titleLarge)
                        }

                        CodeSnippetBox(
                            label = "keycut.py setup",
                            code = setupSnippet,
                            onCopy = { onCopyText("KeyCut Setup", setupSnippet) },
                            copyTag = "copy_ph7_setup_button"
                        )

                        FilledTonalButton(
                            onClick = { showBulkSnippet = !showBulkSnippet },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("toggle_bulk_snippet_button")
                        ) {
                            Text(if (showBulkSnippet) "Hide Bulk Channel & Shorts Snippet" else "Show Bulk Channel & Shorts Snippet")
                        }

                        AnimatedVisibility(visible = showBulkSnippet) {
                            CodeSnippetBox(
                                label = "bulk channel & shorts helper",
                                code = bulkServerSnippet,
                                onCopy = { onCopyText("Bulk keycut.py Snippet", bulkServerSnippet) },
                                copyTag = "copy_bulk_snippet_button"
                            )
                        }

                        FilledTonalButton(
                            onClick = { showTemplate = !showTemplate },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("toggle_template_button")
                        ) {
                            Text(if (showTemplate) "Hide providers.json Template" else "Show providers.json Template")
                        }

                        AnimatedVisibility(visible = showTemplate) {
                            CodeSnippetBox(
                                label = "providers.json template",
                                code = templateJson,
                                onCopy = { onCopyText("providers.json template", templateJson) },
                                copyTag = "copy_template_button"
                            )
                        }
                    }
                }
            }

            // Preferences Card
            item {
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
                        Text("Defaults & Appearance", style = MaterialTheme.typography.titleLarge)

                        Text("Theme", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = preferences.themeMode == mode,
                                    onClick = { onThemeModeChanged(mode) },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                )
                            }
                        }

                        Text("Default Format", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DownloadFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = preferences.defaultFormat == fmt,
                                    onClick = { onDefaultFormatChanged(fmt) },
                                    label = { Text(fmt.label) }
                                )
                            }
                        }

                        Text("Default Video Quality", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VideoQuality.entries.forEach { q ->
                                FilterChip(
                                    selected = preferences.defaultQuality == q,
                                    onClick = { onDefaultQualityChanged(q) },
                                    label = { Text(q.label) }
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        PrefsSwitchRow("Include subtitles by default", preferences.defaultSubtitles, onDefaultSubtitlesChanged)
                        PrefsSwitchRow("Embed thumbnail by default", preferences.defaultEmbedThumbnail, onDefaultEmbedThumbChanged)
                        PrefsSwitchRow("Number playlist items", preferences.defaultNumberPlaylist, onDefaultNumberPlaylistChanged)
                        PrefsSwitchRow("Auto-inspect shared links", preferences.autoInspectOnShare, onAutoInspectOnShareChanged)
                        PrefsSwitchRow("Auto-download after select", preferences.autoDownloadAfterSelect, onAutoDownloadChanged)
                        PrefsSwitchRow("Skip duplicate auto-downloads", preferences.skipDuplicateDownloads, onSkipDuplicatesChanged)
                        PrefsSwitchRow("Skip watching & watched videos", preferences.skipWatchedVideos, onSkipWatchedChanged)
                        PrefsSwitchRow("Wi-Fi only downloads", preferences.wifiOnlyDownloads, onWifiOnlyChanged)

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        OutlinedButton(
                            onClick = onClearWatchedVideos,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("clear_watched_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Clear Watched Video List")
                        }

                        OutlinedButton(
                            onClick = { showClearDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("clear_library_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Clear Library History")
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showAddProviderDialog) {
        AddProviderDialog(
            onDismiss = { showAddProviderDialog = false },
            onSave = { entity ->
                onSaveLocalProvider(entity)
                showAddProviderDialog = false
            }
        )
    }

    if (showImportJsonDialog) {
        ImportProvidersJsonDialog(
            template = templateJson,
            onDismiss = { showImportJsonDialog = false },
            onImport = { raw ->
                onImportProvidersJson(raw)
                showImportJsonDialog = false
            }
        )
    }

    editingProvider?.let { target ->
        EditProviderDialog(
            provider = target,
            onDismiss = { editingProvider = null },
            onSave = { updated ->
                if (updated.apiKey != target.apiKey &&
                    updated.requestUrl == target.requestUrl &&
                    updated.healthCheckUrl == target.healthCheckUrl
                ) {
                    onSaveProviderApiKey(target.id, target.name, updated.apiKey)
                } else {
                    onUpdateLocalProvider(updated)
                }
                editingProvider = null
            },
            onResetUsage = {
                onResetProviderUsage(target.id, target.name)
                editingProvider = null
            },
            onCheck = {
                onCheckProvider(target)
                editingProvider = null
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Library History?") },
            text = { Text("This removes all queue records. Files already saved in Download/ClipFetch stay on your device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearHistory()
                    },
                    modifier = Modifier.testTag("confirm_clear_library_button")
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun UsageStatItem(
    label: String,
    value: String,
    accent: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = accent
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LocalProviderCard(
    provider: CustomProviderEntity,
    isChecking: Boolean,
    onCheck: () -> Unit,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val now = System.currentTimeMillis()
    val remainingSec = ((provider.cooldownUntil - now) / 1000L).coerceAtLeast(0L)
    val inCooldown = remainingSec > 0L
    val needsKey = provider.authType != "none" && provider.apiKey.isBlank()

    val (statusLabel, statusColor) = when {
        inCooldown -> "Cooldown · ${remainingSec}s" to MaterialTheme.colorScheme.error
        provider.lastCheckStatus == "Healthy" || provider.lastCheckStatus == "Reachable" -> {
            val lat = provider.lastCheckLatencyMs?.takeIf { it > 0L }?.let { " · ${it}ms" }.orEmpty()
            "${provider.lastCheckStatus}$lat" to MaterialTheme.colorScheme.secondary
        }
        !provider.lastCheckStatus.isNullOrBlank() && provider.lastCheckStatus != "Key needed" -> {
            provider.lastCheckStatus to MaterialTheme.colorScheme.error
        }
        needsKey -> "Key needed" to MaterialTheme.colorScheme.tertiary
        provider.totalSuccesses > 0 && provider.consecutiveFailures == 0 -> "Ready" to MaterialTheme.colorScheme.secondary
        else -> "Configured" to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                inCooldown -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                needsKey -> MaterialTheme.colorScheme.outlineVariant
                provider.lastCheckStatus == "Healthy" -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("provider_card_${provider.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "p${provider.priority} · ${provider.method}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Surface(
                            color = statusColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (provider.freeTierLabel.isNotBlank()) {
                        Text(
                            text = "Free tier: ${provider.freeTierLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = provider.requestUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = provider.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("toggle_provider_${provider.name.lowercase()}")
                )
            }

            // Usage bar and call statistics
            val usageLine = if (provider.monthlyQuotaCredits > 0) {
                val pct = ((provider.creditsUsed * 100f) / provider.monthlyQuotaCredits).toInt().coerceIn(0, 100)
                "Usage: ${provider.creditsUsed} / ${provider.monthlyQuotaCredits} credits ($pct%) · ${provider.totalSuccesses} OK · ${provider.totalFailures} fail"
            } else {
                "Usage: ${provider.totalRequests} call${if (provider.totalRequests == 1) "" else "s"} · ${provider.totalSuccesses} OK · ${provider.totalFailures} fail"
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = usageLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (provider.monthlyQuotaCredits > 0) {
                    val ratio = (provider.creditsUsed.toFloat() / provider.monthlyQuotaCredits.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = if (ratio > 0.85f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            }

            if (!provider.lastError.isNullOrBlank()) {
                Text(
                    text = provider.lastError,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Actions bar with 48dp touch targets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onCheck,
                    enabled = !isChecking,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("check_provider_${provider.name.lowercase()}")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Checking")
                    } else {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Check")
                    }
                }
                FilledTonalButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_provider_${provider.name.lowercase()}")
                ) {
                    Icon(
                        imageVector = if (needsKey) Icons.Rounded.Key else Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (needsKey) "Add Key" else "Key / Edit")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_provider_${provider.name.lowercase()}")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ${provider.name}")
                }
            }
        }
    }
}

@Composable
private fun EditProviderDialog(
    provider: CustomProviderEntity,
    onDismiss: () -> Unit,
    onSave: (CustomProviderEntity) -> Unit,
    onResetUsage: () -> Unit,
    onCheck: () -> Unit
) {
    var apiKey by remember(provider.id) { mutableStateOf(provider.apiKey) }
    var requestUrl by remember(provider.id) { mutableStateOf(provider.requestUrl) }
    var healthUrl by remember(provider.id) { mutableStateOf(provider.healthCheckUrl) }
    var priority by remember(provider.id) { mutableStateOf(provider.priority.toString()) }
    var keyVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure ${provider.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (provider.freeTierLabel.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Free Tier: ${provider.freeTierLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (provider.docsUrl.isNotBlank()) {
                                Text(
                                    text = "Get key: ${provider.docsUrl}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key (${provider.authName.ifBlank { "token" }})") },
                    placeholder = { Text("Paste your free API key") },
                    singleLine = true,
                    visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { keyVisible = !keyVisible }) {
                            Icon(
                                imageVector = if (keyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle key visibility"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_provider_key_input")
                )

                OutlinedTextField(
                    value = requestUrl,
                    onValueChange = { requestUrl = it },
                    label = { Text("Download Endpoint URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = healthUrl,
                    onValueChange = { healthUrl = it },
                    label = { Text("Health / Balance URL (optional)") },
                    placeholder = { Text("Used by API Checker") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = priority,
                    onValueChange = { priority = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("Priority (lower runs first)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onCheck) {
                        Text("Check Now")
                    }
                    TextButton(onClick = onResetUsage) {
                        Text("Reset Usage")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = requestUrl.startsWith("http"),
                onClick = {
                    onSave(
                        provider.copy(
                            apiKey = apiKey.trim(),
                            requestUrl = requestUrl.trim(),
                            healthCheckUrl = healthUrl.trim(),
                            priority = priority.toIntOrNull() ?: provider.priority,
                            consecutiveFailures = 0,
                            cooldownUntil = 0L,
                            lastError = null
                        )
                    )
                },
                modifier = Modifier.testTag("save_provider_edit_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddProviderDialog(
    onDismiss: () -> Unit,
    onSave: (CustomProviderEntity) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("10") }
    var matchRegex by remember { mutableStateOf("youtube\\.com,youtu\\.be,tiktok\\.com") }
    var method by remember { mutableStateOf("GET") }
    var requestUrl by remember { mutableStateOf("https://") }
    var authType by remember { mutableStateOf(ProviderAuthType.QUERY) }
    var authName by remember { mutableStateOf("apikey") }
    var apiKey by remember { mutableStateOf("") }
    var paramsJson by remember { mutableStateOf("""{"url": "{url}"}""") }
    var bodyJson by remember { mutableStateOf("{}") }
    var extractFileUrl by remember { mutableStateOf("data.video_url") }
    var extractTitle by remember { mutableStateOf("data.title") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Custom HTTP Provider") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = priority, onValueChange = { priority = it }, label = { Text("Priority (lower = first)") }, singleLine = true)
                OutlinedTextField(value = matchRegex, onValueChange = { matchRegex = it }, label = { Text("Match regex (comma-separated)") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("GET", "POST").forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                    }
                }
                OutlinedTextField(value = requestUrl, onValueChange = { requestUrl = it }, label = { Text("Endpoint URL") }, singleLine = true)
                Text("Auth Type", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProviderAuthType.entries.forEach { t ->
                        FilterChip(selected = authType == t, onClick = { authType = t }, label = { Text(t.label) })
                    }
                }
                if (authType != ProviderAuthType.NONE) {
                    OutlinedTextField(value = authName, onValueChange = { authName = it }, label = { Text("Auth param/header name") }, singleLine = true)
                    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("API Key") }, singleLine = true)
                }
                OutlinedTextField(value = paramsJson, onValueChange = { paramsJson = it }, label = { Text("Params JSON") })
                if (method == "POST") {
                    OutlinedTextField(value = bodyJson, onValueChange = { bodyJson = it }, label = { Text("Body JSON") })
                }
                OutlinedTextField(value = extractFileUrl, onValueChange = { extractFileUrl = it }, label = { Text("extract.file_url path") }, singleLine = true)
                OutlinedTextField(value = extractTitle, onValueChange = { extractTitle = it }, label = { Text("extract.title path") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && requestUrl.startsWith("http"),
                onClick = {
                    val patterns = JSONArray()
                    matchRegex.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { patterns.put(it) }
                    onSave(
                        CustomProviderEntity(
                            name = name.trim(),
                            enabled = true,
                            priority = priority.toIntOrNull() ?: 50,
                            matchPatternsJson = patterns.toString(),
                            apiKey = apiKey.trim(),
                            authType = authType.apiValue,
                            authName = authName.trim(),
                            method = method,
                            requestUrl = requestUrl.trim(),
                            paramsJson = paramsJson.ifBlank { "{}" },
                            headersJson = "{}",
                            bodyJson = bodyJson.ifBlank { "{}" },
                            extractFileUrl = extractFileUrl.trim(),
                            extractTitle = extractTitle.trim()
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ImportProvidersJsonDialog(
    template: String,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var jsonText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import providers.json") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste a full providers.json object, an array, or a single provider dict.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    placeholder = { Text(template.take(120) + "...") },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { jsonText = template }) {
                    Text("Load example template")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = jsonText.isNotBlank(),
                onClick = { onImport(jsonText) }
            ) { Text("Import") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PrefsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
