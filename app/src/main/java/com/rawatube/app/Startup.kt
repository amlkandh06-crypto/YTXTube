package com.rawatube.app

import android.app.Application
import android.util.Log
import com.rawatube.app.potoken.PoTokenGenerator
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor

/**
 * The app's start-up order, written down in one place.
 *
 * [RawaTubeApplication.onCreate] used to be 25 initialiser calls in a flat list. Nothing said
 * which ones depended on which, so the order was load-bearing but invisible: NewPipe had to run
 * before LanguageSettings or every request went out as UK English, and nothing stopped a later
 * edit from moving one of them. A store read before its initialiser answered with its default,
 * which for a JSON store meant "no data" rather than "not loaded yet".
 *
 * The order below is grouped into named phases with the dependency that justifies each one. Two
 * guarantees come with it:
 *
 *  - A phase that throws is logged and the rest still run. Before, one bad initialiser took the
 *    whole process down before the first frame, and the crash log could not even be written
 *    because CrashLog might not have been installed yet; it is now the first phase.
 *  - Every store is registered under its name, so [isInitialised] can tell "not loaded yet" from
 *    "loaded and empty". The stores themselves never invent a value: they answer with their
 *    documented default and, for the JSON stores, keep any unreadable text instead of dropping
 *    it (see [StoreEnvelope]).
 */
object Startup {

    private const val TAG = "RawaTube"

    /** Names of the initialisers that have run, in the order they ran. */
    private val completed = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    @Volatile
    private var finished = false

    /** True once every phase has been attempted. */
    val ready: Boolean get() = finished

    /** What ran, for the diagnostics line in Settings and for the crash log. */
    fun trail(): List<String> = synchronized(completed) { completed.toList() }

    fun isInitialised(name: String): Boolean = completed.contains(name)

    fun run(app: Application) {
        if (finished) return
        val started = android.os.SystemClock.elapsedRealtime()

        // 1. Crash reporting first: everything below can fail, and a failure has to be recorded.
        phase("crash") { CrashLog.install(app) }

        // 2. Extraction. NewPipe.init() resets the extractor's preferred localisation to its own
        //    default (en/GB), so it must run before LanguageSettings.init() sets the chosen
        //    language and country; the other way round, every request went out as a UK English
        //    client until the user changed the language again. The HDR itag table has to exist
        //    before the first extraction, and the PO token provider before the first stream.
        phase("extractor") {
            NewPipe.init(NewPipeDownloader.instance)
            HdrItags.install()
            YoutubeStreamExtractor.setFetchIosClient(true)
            val generator = PoTokenGenerator()
            YoutubeStreamExtractor.setPoTokenProvider(RawaPoTokenProvider(generator))
            poToken = generator
        }

        // 3. Locale and theme, in that order: the theme's typography and the TV layout both read
        //    the language, and the language reads the extractor state set above.
        phase("locale") {
            TvMode.init(app)
            LanguageSettings.init(app)
            ThemeSettings.init(app)
        }

        // 4. Appearance. GlassQuality reads the user's switch, so it follows the settings store.
        phase("appearance") {
            GlassSettings.init(app)
            GlassQuality.init(app)
        }

        // 5. Player preferences. HdrSupport comes first because QualityPreference.effectiveHdr
        //    asks it whether this screen can show HDR at all.
        phase("player") {
            HdrSupport.init(app)
            QualityPreference.init(app)
            PlaybackSpeed.init(app)
            AudioOnly.init(app)
            AudioTrackPreference.init(app)
            CaptionPreference.init(app)
            VideoGestureSettings.init(app)
            PlayerControlSettings.init(app)
            PipSettings.init(app)
            MiniPlayerSettings.init(app)
            ShortsSuggestionSettings.init(app)
        }

        // 6. User data. These only read their own file, so they can run in any order among
        //    themselves; Downloads starts its own background restore and is deliberately last so
        //    nothing it does competes with the first frame.
        phase("data") {
            ResumeStore.init(app)
            Account.init(app)
            SponsorBlock.init(app)
            SearchHistory.init(app)
            WatchHistory.load()
            LocalPlaylists.load()
            LocalSubscriptions.load()
            RecentMusic.load()
            Downloads.init(app)
        }

        // 7. Network state last: Connectivity reads the current network, and the default-network
        //    callback is only useful once every consumer above exists.
        phase("network") {
            NetworkSpeed.init(app)
            PlaybackBandwidth.init(app)
            Connectivity.init(app)
            app.getSystemService(android.net.ConnectivityManager::class.java)
                ?.registerDefaultNetworkCallback(
                    object : android.net.ConnectivityManager.NetworkCallback() {
                        private var last: android.net.Network? = null

                        override fun onAvailable(network: android.net.Network) {
                            // A different network means every cached page belongs to the old one.
                            if (last != null && last != network) StreamCache.invalidateAll()
                            last = network
                        }
                    },
                )
        }

        // 8. Deferred work: nothing here is needed for the first frame.
        phase("deferred") {
            // Pre-warming a WebView costs startup time and holds it for the whole session, and it
            // only matters once something has actually played. Warm it on the first launch after
            // playback started; the on-demand path in RawaPoTokenProvider still covers a cold
            // first play, so correctness never depends on the pre-warm.
            val appPrefs = app.getSharedPreferences("app_state", android.content.Context.MODE_PRIVATE)
            val playedBefore = appPrefs.getBoolean(KEY_PLAYED_BEFORE, false)
            val generator = poToken
            if (playedBefore && generator != null) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    { runCatching { generator.initialize() } },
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
        }

        finished = true
        Log.i(TAG, "start-up phases done in ${android.os.SystemClock.elapsedRealtime() - started}ms: ${trail().joinToString(" ")}")
    }

    /** The PO token generator, created in the extractor phase and warmed in the deferred one. */
    @Volatile
    private var poToken: PoTokenGenerator? = null

    internal const val KEY_PLAYED_BEFORE = "played_before"

    /**
     * Runs one phase. A failure is logged with the phase name and does not stop the ones after
     * it: a single broken initialiser used to abort the whole process before the first frame.
     */
    private inline fun phase(name: String, crossinline block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log.e(TAG, "start-up phase '$name' failed", t)
        } finally {
            completed.add(name)
        }
    }
}
