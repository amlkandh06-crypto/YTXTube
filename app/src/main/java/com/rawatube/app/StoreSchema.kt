package com.rawatube.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * One entry per SharedPreferences file the app keeps user data in: where it lives, the key that
 * holds its value, the schema version this build writes, and how to migrate an older value.
 *
 * The list is the single place to look when a store's shape changes. Adding a field to a stored
 * item bumps that store's [StoreSpec.version] and adds a branch in its [StoreSpec.migrate]; a
 * store that forgets to do so now leaves its raw text behind (see [StoreEnvelope]) instead of
 * silently emptying.
 */
data class StoreSpec(
    /** SharedPreferences file name. */
    val prefsName: String,
    /** Key inside that file that holds the JSON value. Empty for stores keyed per entry. */
    val key: String,
    val version: Int = StoreSchema.VERSION,
    /** Included in the export document. Downloads are not: their files live outside it. */
    val exportable: Boolean = true,
    val migrate: ((from: Int, raw: String) -> String?)? = null,
)

object StoreSchema {

    /** Bump a store's version when the shape of what it writes changes. */
    const val VERSION = 1

    private fun newlineListToJson(raw: String): String {
        val array = JSONArray()
        raw.split('\n').map { it.trim() }.filter { it.isNotBlank() }.forEach { array.put(it) }
        return array.toString()
    }

    private fun csvIdsToJson(raw: String): String {
        val array = JSONArray()
        raw.split(',').map { it.trim() }.filter { it.isNotBlank() }
            .forEach { array.put(org.json.JSONObject().put("id", it)) }
        return array.toString()
    }

    val WATCH_HISTORY = StoreSpec("watch_history", "videos")
    val LOCAL_PLAYLISTS = StoreSpec("local_playlists", "playlists")
    val LOCAL_SUBSCRIPTIONS = StoreSpec("local_subscriptions", "channels")
    val RECENT_MUSIC = StoreSpec("recent_music", "tracks")

    /** Was a newline-joined list before versioning; the version 0 hook turns it into JSON. */
    val SEARCH_HISTORY = StoreSpec(
        prefsName = "search_history_prefs",
        key = "recent_queries",
        migrate = { from, raw -> if (from < 1 && !raw.trimStart().startsWith("[")) newlineListToJson(raw) else null },
    )

    /** Was a comma-joined list before versioning. */
    val SEEN_SHORTS = StoreSpec(
        prefsName = "seen_shorts_prefs",
        key = "seen_ids",
        migrate = { from, raw -> if (from < 1 && !raw.trimStart().startsWith("[")) csvIdsToJson(raw) else null },
    )

    /** One key per video ("id" -> "positionMs,durationMs"), so it has no single value key. */
    val RESUME = StoreSpec("resume", "")
    val SPONSOR_BLOCK = StoreSpec("sponsorblock", "")
    val PLAYBACK = StoreSpec("playback", "")
    val APPEARANCE = StoreSpec("appearance", "")
    val LANGUAGE = StoreSpec("language_settings", "")
    val APP_STATE = StoreSpec("app_state", "")

    /** Device-local: the rows point at files outside the export, so they are not exported. */
    val DOWNLOADS = StoreSpec("downloads", "tasks", exportable = false)

    /** The JSON stores, i.e. the ones that go through the envelope on read and write. */
    val JSON_STORES: List<StoreSpec> = listOf(
        WATCH_HISTORY,
        LOCAL_PLAYLISTS,
        LOCAL_SUBSCRIPTIONS,
        RECENT_MUSIC,
        SEARCH_HISTORY,
        SEEN_SHORTS,
    )

    val ALL: List<StoreSpec> = JSON_STORES + listOf(
        RESUME,
        SPONSOR_BLOCK,
        PLAYBACK,
        APPEARANCE,
        LANGUAGE,
        APP_STATE,
        DOWNLOADS,
    )

    val EXPORTED: List<StoreSpec> = ALL.filter { it.exportable }

    fun of(prefsName: String): StoreSpec? = ALL.firstOrNull { it.prefsName == prefsName }

    /** Reads [spec]'s value through the envelope. */
    fun <T> load(prefs: SharedPreferences, spec: StoreSpec, decode: (JSONArray) -> List<T>): StoreEnvelope.Loaded<T> =
        StoreEnvelope.loadPrefs(prefs, spec.key, spec.version, decode, spec.migrate)

    /** Records this build's schema version for a store (see [StoreEnvelope.markFileSchema]). */
    fun mark(prefs: SharedPreferences, spec: StoreSpec): Int =
        if (spec.key.isEmpty()) StoreEnvelope.markFileSchema(prefs, spec.version)
        else StoreEnvelope.markSchema(prefs, spec.key, spec.version)

    fun <T> save(
        prefs: SharedPreferences,
        spec: StoreSpec,
        items: List<T>,
        loaded: StoreEnvelope.Loaded<*>?,
        encode: (T) -> org.json.JSONObject,
    ): Boolean = StoreEnvelope.savePrefs(prefs, spec.key, spec.version, items, loaded, encode)

    /**
     * Re-reads every store after an import, so the new values show up without a restart.
     * Each store keeps its own guard against reading before its dependencies are ready.
     */
    fun reloadAll(context: Context) {
        runCatching { WatchHistory.reload() }
        runCatching { LocalPlaylists.reload() }
        runCatching { LocalSubscriptions.reload() }
        runCatching { RecentMusic.reload() }
        runCatching { SearchHistory.reload(context) }
        runCatching { ResumeStore.reload(context) }
        runCatching { SeenShorts.reload(context) }
        runCatching { SponsorBlock.init(context) }
        runCatching { ThemeSettings.init(context) }
        runCatching { GlassSettings.init(context) }
        runCatching { QualityPreference.init(context) }
        runCatching { PlaybackSpeed.init(context) }
        runCatching { AudioOnly.init(context) }
        runCatching { AudioTrackPreference.init(context) }
        runCatching { CaptionPreference.init(context) }
        runCatching { VideoGestureSettings.init(context) }
        runCatching { PlayerControlSettings.init(context) }
        runCatching { PipSettings.init(context) }
        runCatching { MiniPlayerSettings.init(context) }
        runCatching { ShortsSuggestionSettings.init(context) }
    }
}
