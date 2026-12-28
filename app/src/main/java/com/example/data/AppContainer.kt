package com.example.data

import android.content.Context
import com.example.data.download.DownloadEngine
import com.example.data.local.ClipFetchDatabase
import com.example.data.local.DownloadedFolderScanner
import com.example.data.local.PreferencesRepository
import com.example.data.remote.CompanionServerClient
import com.example.data.remote.CustomProviderEngine
import com.example.data.remote.FreeYouTubeExtractor
import com.example.data.remote.LocalApiServer
import com.example.data.remote.MediaInspector
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    val database: ClipFetchDatabase = ClipFetchDatabase.getInstance(appContext)
    val preferencesRepository: PreferencesRepository = PreferencesRepository(appContext)
    val freeYouTubeExtractor: FreeYouTubeExtractor = FreeYouTubeExtractor(okHttpClient)
    val mediaInspector: MediaInspector = MediaInspector(okHttpClient, moshi, freeYouTubeExtractor)
    val companionClient: CompanionServerClient = CompanionServerClient(okHttpClient, moshi)
    val customProviderEngine: CustomProviderEngine = CustomProviderEngine(okHttpClient)
    val folderScanner: DownloadedFolderScanner = DownloadedFolderScanner(appContext)
    val downloadEngine: DownloadEngine = DownloadEngine(
        context = appContext,
        okHttpClient = okHttpClient,
        dao = database.downloadItemDao()
    )

    val downloadRepository: DownloadRepository = DownloadRepository(
        dao = database.downloadItemDao(),
        providerDao = database.customProviderDao(),
        preferencesRepository = preferencesRepository,
        mediaInspector = mediaInspector,
        companionClient = companionClient,
        customProviderEngine = customProviderEngine,
        freeYouTubeExtractor = freeYouTubeExtractor,
        downloadEngine = downloadEngine,
        folderScanner = folderScanner
    )

    val localApiServer: LocalApiServer = LocalApiServer(downloadRepository)
}
