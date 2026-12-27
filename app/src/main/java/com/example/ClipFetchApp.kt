package com.example

import android.app.Application
import android.util.Log
import com.example.data.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ClipFetchApp : Application() {
    lateinit var container: AppContainer
        private set

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("ClipFetchApp", "Background startup error", throwable)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            try {
                container.downloadRepository.ensureDefaultProvidersSeeded()
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Throwable) {
                Log.e("ClipFetchApp", "Failed to seed default providers", ex)
            }

            try {
                val prefs = container.preferencesRepository.preferencesFlow.first()
                if (prefs.localApiServerEnabled) {
                    container.localApiServer.start(
                        port = prefs.localApiServerPort,
                        allowLan = prefs.localApiServerAllowLan
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Throwable) {
                Log.e("ClipFetchApp", "Failed to start local API server", ex)
            }
        }
    }
}
