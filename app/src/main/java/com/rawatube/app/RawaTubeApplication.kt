package com.rawatube.app

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache

class RawaTubeApplication : Application(), ImageLoaderFactory {

    companion object {
        lateinit var appContext: Context
            private set

        /** Kept for the one flag that has to be readable before any store is initialised. */
        private lateinit var prefs: android.content.SharedPreferences

        /** Called on the first playback of a session; unlocks the next launch's pre-warm. */
        fun notePlaybackHappened() {
            if (::prefs.isInitialized && !prefs.getBoolean(Startup.KEY_PLAYED_BEFORE, false)) {
                prefs.edit().putBoolean(Startup.KEY_PLAYED_BEFORE, true).apply()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        prefs = getSharedPreferences("app_state", MODE_PRIVATE)
        // Versioned like every other store, so a later change to what this file holds has
        // something to migrate from. It is written before the start-up phases because the
        // pre-warm flag below is read from it.
        StoreEnvelope.markFileSchema(prefs, StoreSchema.APP_STATE.version)
        // The whole start-up order lives in Startup, in named phases with the dependency that
        // justifies each one. It never throws: a failed phase is logged and the rest still run.
        Startup.run(this)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(180)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        .build()
}
