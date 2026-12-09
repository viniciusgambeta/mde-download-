package com.medaumexemplo.downloader

import android.app.Application
import com.medaumexemplo.downloader.download.Engine
import com.medaumexemplo.downloader.notify.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {

    /** Work that outlives a single screen (engine setup, updates). */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        scope.launch {
            Engine.ready(this@App)
            Engine.updateInBackground(this@App)
        }
    }
}
