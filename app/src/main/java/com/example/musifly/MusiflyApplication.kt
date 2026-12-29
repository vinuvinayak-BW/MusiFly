package com.example.musifly

import android.app.Application
import com.example.musifly.streaming.ExtractorBootstrap

/**
 * Application entry point that installs the global crash/error monitor before any
 * service, activity, or broadcast receiver runs.
 */
class MusiflyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        AppExceptionMonitor.init(this)
        Thread({
            try {
                ExtractorBootstrap.ensureInitialized()
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "NewPipe startup initialization")
            }
        }, "NewPipeWarmup").start()
    }

    companion object {
        @Volatile
        private var appContext: android.content.Context? = null

        internal fun appContextOrNull(): android.content.Context? = appContext
    }
}
