package com.rawatube.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local watch history (#54).
 *
 * Until now the Library history came only from the signed-in YouTube account
 * (InnerTube FEhistory): signed-out users saw an empty Library no matter what
 * they played, and nothing on the device ever recorded a play. This store
 * records every video/Short actually opened, on-device, account or not. The
 * Library shows it when signed out, and it is also the fallback when the
 * account history comes back empty.
 */
object WatchHistory {
    private const val PREFS = "watch_history"
    private const val KEY = "videos"
    private const val MAX = 200

    private val prefs by lazy {
        RawaTubeApplication.appContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    }

    var videos by mutableStateOf<List<VideoItem>>(emptyList())
        private set

    // record() is called from playback on every video open, clear() from Settings, and both
    // read-modify-write the list, so the state is guarded: without it two quick plays lost an
    // entry and a clear during a play resurrected the list.
    private val lock = Any()

    // record() runs inside the tap handler that opens a video, so the 200-entry JSON is built
    // and written on a background scope instead of on the frame the user is waiting for.
    private val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var writeJob: Job? = null

    @Volatile
    private var loaded = false

    /** What the envelope read, so a failed read can never be written over. */
    @Volatile
    private var stored: StoreEnvelope.Loaded<VideoItem>? = null

    fun load() {
        synchronized(lock) { loadLocked() }
    }

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        val result = StoreSchema.load(prefs, StoreSchema.WATCH_HISTORY, ::decode)
        stored = result
        videos = result.items
    }

    /** Re-reads the stored history; used after an import. */
    fun reload() {
        synchronized(lock) {
            loaded = false
            videos = emptyList()
            loadLocked()
        }
    }

    private fun decode(array: JSONArray): List<VideoItem> {
        val out = ArrayList<VideoItem>(array.length())
        for (i in 0 until array.length()) {
            val json = array.optJSONObject(i) ?: continue
            val id = json.optString("id")
            if (id.isBlank()) continue
            out += VideoItem(
                id = id,
                title = json.optString("title"),
                channel = json.optString("channel"),
                channelUrl = json.optString("channelUrl").takeIf { it.isNotBlank() && it != "null" },
                thumbnail = json.optString("thumb").takeIf { it.isNotBlank() && it != "null" },
                avatar = json.optString("avatar").takeIf { it.isNotBlank() && it != "null" },
                durationSec = json.optLong("duration"),
                views = json.optLong("views", -1),
                uploaded = json.optString("uploaded").takeIf { it.isNotBlank() && it != "null" },
                isLive = json.optBoolean("live"),
                isShort = json.optBoolean("short"),
            )
        }
        return out
    }

    fun record(video: VideoItem) {
        if (video.id.isBlank() || video.id.length != 11) return
        synchronized(lock) {
            loadLocked()
            val fresh = video.copy(localUri = null)
            videos = (listOf(fresh) + videos.filter { it.id != fresh.id }).take(MAX)
            val snapshot = videos
            writeJob?.cancel()
            writeJob = writeScope.launch { write(snapshot) }
        }
    }

    /**
     * Writes the pending change now. Called when the app leaves the foreground: the debounced
     * write loses the newest entry if the process is killed or stopped right after a tap.
     */
    fun flush() {
        val snapshot = synchronized(lock) {
            writeJob?.cancel()
            writeJob = null
            // Nothing was ever read, so there is nothing to drain - and writing now would
            // replace the stored history with an empty list.
            if (!loaded) return
            videos
        }
        write(snapshot)
    }

    /** Shorts get their own Library history row, split from video history. */
    fun recordShort(video: VideoItem) = record(video.copy(isShort = true))

    fun clear() {
        synchronized(lock) {
            loadLocked()
            videos = emptyList()
            writeJob?.cancel()
            // A deliberate wipe: drop the protected copy as well, or the envelope would refuse
            // the empty write and the cleared history would come back on the next launch.
            StoreEnvelope.dropKeptRaw(PrefsKeyValue(prefs), KEY)
            stored = null
            writeScope.launch { runCatching { prefs.edit().remove(KEY).apply() } }
        }
    }

    private fun write(snapshot: List<VideoItem>) {
        runCatching {
            StoreSchema.save(prefs, StoreSchema.WATCH_HISTORY, snapshot, stored) { item ->
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("channel", item.channel)
                    .put("channelUrl", item.channelUrl ?: "")
                    .put("thumb", item.thumbnail ?: "")
                    .put("avatar", item.avatar ?: "")
                    .put("duration", item.durationSec)
                    .put("views", item.views)
                    .put("uploaded", item.uploaded ?: "")
                    .put("live", item.isLive)
                    .put("short", item.isShort)
            }
        }
    }
}
