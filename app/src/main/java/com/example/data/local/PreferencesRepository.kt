package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppPreferences
import com.example.data.model.DownloadFormat
import com.example.data.model.ThemeMode
import com.example.data.model.VideoQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.clipFetchDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipfetch_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("companion_server_url")
        val API_TOKEN = stringPreferencesKey("api_token")
        val DEFAULT_FORMAT = stringPreferencesKey("default_format")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val DEFAULT_SUBTITLES = booleanPreferencesKey("default_subtitles")
        val DEFAULT_EMBED_THUMB = booleanPreferencesKey("default_embed_thumb")
        val DEFAULT_NUMBER_PLAYLIST = booleanPreferencesKey("default_number_playlist")
        val AUTO_INSPECT_ON_SHARE = booleanPreferencesKey("auto_inspect_on_share")
        val AUTO_ROTATE_ON_FAIL = booleanPreferencesKey("auto_rotate_on_fail")
        val ROTATION_COOLDOWN_SECONDS = intPreferencesKey("rotation_cooldown_seconds")
        val EXTERNAL_API_ENABLED = booleanPreferencesKey("external_api_enabled")
        val EXTERNAL_API_AUTO_START = booleanPreferencesKey("external_api_auto_start")
        val EXTERNAL_API_KEY = stringPreferencesKey("external_api_key")
        val AUTO_DOWNLOAD_AFTER_SELECT = booleanPreferencesKey("auto_download_after_select")
        val LOCAL_API_SERVER_ENABLED = booleanPreferencesKey("local_api_server_enabled")
        val LOCAL_API_SERVER_PORT = intPreferencesKey("local_api_server_port")
        val LOCAL_API_SERVER_ALLOW_LAN = booleanPreferencesKey("local_api_server_allow_lan")
        val FREE_DIRECT_ENABLED = booleanPreferencesKey("free_direct_enabled")
        val SKIP_DUPLICATE_DOWNLOADS = booleanPreferencesKey("skip_duplicate_downloads")
        val SKIP_WATCHED_VIDEOS = booleanPreferencesKey("skip_watched_videos")
        val WATCHED_VIDEO_KEYS = stringSetPreferencesKey("watched_video_keys")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val preferencesFlow: Flow<AppPreferences> = context.clipFetchDataStore.data
        .catch { ex ->
            if (ex is IOException) emit(emptyPreferences()) else throw ex
        }
        .map { prefs ->
        AppPreferences(
            companionServerUrl = prefs[Keys.SERVER_URL].orEmpty(),
            apiToken = prefs[Keys.API_TOKEN].orEmpty(),
            defaultFormat = prefs[Keys.DEFAULT_FORMAT]
                ?.let { name -> DownloadFormat.entries.firstOrNull { it.name == name } }
                ?: DownloadFormat.MP4,
            defaultQuality = prefs[Keys.DEFAULT_QUALITY]
                ?.let { name -> VideoQuality.entries.firstOrNull { it.name == name } }
                ?: VideoQuality.BEST,
            defaultSubtitles = prefs[Keys.DEFAULT_SUBTITLES] ?: false,
            defaultEmbedThumbnail = prefs[Keys.DEFAULT_EMBED_THUMB] ?: true,
            defaultNumberPlaylist = prefs[Keys.DEFAULT_NUMBER_PLAYLIST] ?: true,
            autoInspectOnShare = prefs[Keys.AUTO_INSPECT_ON_SHARE] ?: true,
            autoRotateOnFail = prefs[Keys.AUTO_ROTATE_ON_FAIL] ?: true,
            rotationCooldownSeconds = prefs[Keys.ROTATION_COOLDOWN_SECONDS] ?: 60,
            externalApiEnabled = prefs[Keys.EXTERNAL_API_ENABLED] ?: true,
            externalApiAutoStart = prefs[Keys.EXTERNAL_API_AUTO_START] ?: true,
            externalApiKey = prefs[Keys.EXTERNAL_API_KEY].orEmpty(),
            autoDownloadAfterSelect = prefs[Keys.AUTO_DOWNLOAD_AFTER_SELECT] ?: false,
            localApiServerEnabled = prefs[Keys.LOCAL_API_SERVER_ENABLED] ?: true,
            localApiServerPort = (prefs[Keys.LOCAL_API_SERVER_PORT] ?: AppPreferences.DEFAULT_LOCAL_API_PORT)
                .coerceIn(1024, 65535),
            localApiServerAllowLan = prefs[Keys.LOCAL_API_SERVER_ALLOW_LAN] ?: false,
            freeDirectEnabled = prefs[Keys.FREE_DIRECT_ENABLED] ?: true,
            skipDuplicateDownloads = prefs[Keys.SKIP_DUPLICATE_DOWNLOADS] ?: true,
            skipWatchedVideos = prefs[Keys.SKIP_WATCHED_VIDEOS] ?: true,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: false,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
                ?: ThemeMode.SYSTEM
        )
    }

    suspend fun saveServerConfig(serverUrl: String, apiToken: String) {
        context.clipFetchDataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = serverUrl.trim().trimEnd('/')
            prefs[Keys.API_TOKEN] = apiToken.trim()
        }
    }

    suspend fun saveDefaultFormat(format: DownloadFormat) {
        context.clipFetchDataStore.edit { it[Keys.DEFAULT_FORMAT] = format.name }
    }

    suspend fun saveDefaultQuality(quality: VideoQuality) {
        context.clipFetchDataStore.edit { it[Keys.DEFAULT_QUALITY] = quality.name }
    }

    suspend fun saveDefaultSubtitles(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.DEFAULT_SUBTITLES] = enabled }
    }

    suspend fun saveDefaultEmbedThumbnail(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.DEFAULT_EMBED_THUMB] = enabled }
    }

    suspend fun saveDefaultNumberPlaylist(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.DEFAULT_NUMBER_PLAYLIST] = enabled }
    }

    suspend fun saveAutoInspectOnShare(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.AUTO_INSPECT_ON_SHARE] = enabled }
    }

    suspend fun saveAutoRotateOnFail(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.AUTO_ROTATE_ON_FAIL] = enabled }
    }

    suspend fun saveRotationCooldownSeconds(seconds: Int) {
        context.clipFetchDataStore.edit { it[Keys.ROTATION_COOLDOWN_SECONDS] = seconds.coerceAtLeast(10) }
    }

    suspend fun saveExternalApiEnabled(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.EXTERNAL_API_ENABLED] = enabled }
    }

    suspend fun saveExternalApiAutoStart(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.EXTERNAL_API_AUTO_START] = enabled }
    }

    suspend fun saveExternalApiKey(key: String) {
        context.clipFetchDataStore.edit { it[Keys.EXTERNAL_API_KEY] = key.trim() }
    }

    suspend fun saveAutoDownloadAfterSelect(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.AUTO_DOWNLOAD_AFTER_SELECT] = enabled }
    }

    suspend fun saveLocalApiServerEnabled(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.LOCAL_API_SERVER_ENABLED] = enabled }
    }

    suspend fun saveLocalApiServerPort(port: Int) {
        context.clipFetchDataStore.edit { it[Keys.LOCAL_API_SERVER_PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun saveLocalApiServerAllowLan(allowLan: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.LOCAL_API_SERVER_ALLOW_LAN] = allowLan }
    }

    suspend fun saveFreeDirectEnabled(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.FREE_DIRECT_ENABLED] = enabled }
    }

    suspend fun saveSkipDuplicateDownloads(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.SKIP_DUPLICATE_DOWNLOADS] = enabled }
    }

    suspend fun saveSkipWatchedVideos(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.SKIP_WATCHED_VIDEOS] = enabled }
    }

    val watchedVideoKeysFlow: Flow<Set<String>> = context.clipFetchDataStore.data
        .catch { ex ->
            if (ex is IOException) emit(emptyPreferences()) else throw ex
        }
        .map { prefs -> prefs[Keys.WATCHED_VIDEO_KEYS] ?: emptySet() }

    suspend fun addWatchedVideoKey(key: String) {
        val normalized = key.trim().lowercase()
        if (normalized.isBlank()) return
        context.clipFetchDataStore.edit { prefs ->
            val current = prefs[Keys.WATCHED_VIDEO_KEYS]?.toMutableSet() ?: mutableSetOf()
            current.add(normalized)
            prefs[Keys.WATCHED_VIDEO_KEYS] = current
        }
    }

    suspend fun removeWatchedVideoKey(key: String) {
        val normalized = key.trim().lowercase()
        if (normalized.isBlank()) return
        context.clipFetchDataStore.edit { prefs ->
            val current = prefs[Keys.WATCHED_VIDEO_KEYS]?.toMutableSet() ?: mutableSetOf()
            current.remove(normalized)
            prefs[Keys.WATCHED_VIDEO_KEYS] = current
        }
    }

    suspend fun clearWatchedVideoKeys() {
        context.clipFetchDataStore.edit { prefs ->
            prefs[Keys.WATCHED_VIDEO_KEYS] = emptySet()
        }
    }

    suspend fun saveWifiOnlyDownloads(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.WIFI_ONLY_DOWNLOADS] = enabled }
    }

    suspend fun saveThemeMode(mode: ThemeMode) {
        context.clipFetchDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }
}
