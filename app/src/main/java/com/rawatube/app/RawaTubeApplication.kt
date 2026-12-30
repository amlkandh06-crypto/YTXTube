package com.rawatube.app

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.rawatube.app.potoken.PoTokenGenerator
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor

class RawaTubeApplication : Application(), ImageLoaderFactory {

    companion object {
        lateinit var appContext: Context
            private set
        private const val KEY_PLAYED_BEFORE = "played_before"

        private lateinit var prefs: android.content.SharedPreferences

        /** Called on the first playback of a session; unlocks the next launch's pre-warm. */
        fun notePlaybackHappened() {
            if (::prefs.isInitialized && !prefs.getBoolean(KEY_PLAYED_BEFORE, false)) {
                prefs.edit().putBoolean(KEY_PLAYED_BEFORE, true).apply()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        prefs = getSharedPreferences("app_state", MODE_PRIVATE)
        CrashLog.install(this)
        // NewPipe.init() resets the extractor's preferred localization to its own default
        // (en/GB), so it has to run BEFORE LanguageSettings.init() sets the chosen language
        // and country. The other way round, every request went out as a UK English client
        // until the user changed the language again, and the choice was lost on restart.
        NewPipe.init(NewPipeDownloader.instance)
        TvMode.init(this)
        LanguageSettings.init(this)
        GlassQuality.init(this)
        GlassSettings.init(this)
        NetworkSpeed.init(this)
        PlaybackBandwidth.init(this)
        Connectivity.init(this)


        val poTokenGenerator = PoTokenGenerator()
        YoutubeStreamExtractor.setPoTokenProvider(RawaPoTokenProvider(poTokenGenerator))
        // Pre-warming a WebView costs startup time and holds it for the whole session, and
        // it only matters once something has actually played. Warm it on the first launch
        // after playback started; the on-demand path in RawaPoTokenProvider still covers a
        // cold first play, so correctness never depends on the pre-warm.
        if (prefs.getBoolean(KEY_PLAYED_BEFORE, false)) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                { runCatching { poTokenGenerator.initialize() } },
                2_500L,
            )
        }


        // The watch-history and seen-Shorts writes are debounced, so drain them when the app
        // leaves the foreground: a stop or a kill right after a tap would lose the newest one.
        runCatching {
            androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(
                object : androidx.lifecycle.DefaultLifecycleObserver {
                    override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                        runCatching { WatchHistory.flush() }
                        runCatching { SeenShorts.flush() }
                    }
                },
            )
        }

        YoutubeStreamExtractor.setFetchIosClient(true)
        HdrItags.install()
        ThemeSettings.init(this)
        HdrSupport.init(this)
        QualityPreference.init(this)
        PlaybackSpeed.init(this)
        AudioOnly.init(this)
        AudioTrackPreference.init(this)
        CaptionPreference.init(this)
        VideoGestureSettings.init(this)
        PlayerControlSettings.init(this)
        PipSettings.init(this)
        MiniPlayerSettings.init(this)
        ShortsSuggestionSettings.init(this)
        ResumeStore.init(this)
        Account.init(this)
        SponsorBlock.init(this)
        SearchHistory.init(this)
        Downloads.init(this)

        getSystemService(android.net.ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
            object : android.net.ConnectivityManager.NetworkCallback() {
                private var last: android.net.Network? = null
                override fun onAvailable(network: android.net.Network) {
                    if (last != null && last != network) StreamCache.invalidateAll()
                    last = network
                }
            },
        )
    }


    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(180)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        .build()
}
