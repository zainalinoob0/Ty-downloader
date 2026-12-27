package com.example

import android.app.Application
import com.example.data.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ClipFetchApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.downloadRepository.ensureDefaultProvidersSeeded()
            val prefs = container.preferencesRepository.preferencesFlow.first()
            if (prefs.localApiServerEnabled) {
                container.localApiServer.start(
                    port = prefs.localApiServerPort,
                    allowLan = prefs.localApiServerAllowLan
                )
            }
        }
    }
}
