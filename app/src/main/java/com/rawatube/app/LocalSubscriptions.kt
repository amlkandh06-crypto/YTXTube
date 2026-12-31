package com.rawatube.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

/**
 * On-device subscriptions for users who don't sign in (#45).
 *
 * Imported from a YouTube Takeout `subscriptions.csv` (columns:
 * "Channel ID, Channel URL, Channel title") and stored locally. The
 * Subscriptions tab uses these channels to build a feed from each
 * channel's public videos page — no Google account needed.
 */
object LocalSubscriptions {
    private const val PREFS = "local_subscriptions"
    private const val KEY = "channels"
    private const val MAX_CHANNELS = 500
    private const val FEED_CHANNELS = 25
    private const val FEED_PER_CHANNEL = 4

    /**
     * The feed fans out one request per channel. Twenty-five at once flooded the extractor and
     * YouTube and made the slowest channel set the pace for the whole feed; six lanes keep the
     * feed responsive without the burst.
     */
    private val feedLanes = Semaphore(6)

    private val prefs by lazy {
        RawaTubeApplication.appContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    }

    var channels by mutableStateOf<List<ChannelRef>>(emptyList())
        private set

    /**
     * True when the last import stopped at [MAX_CHANNELS] with channels still left over.
     * The import returned only "how many were added", so a full list reported "no new
     * channels" while the file plainly had more in it.
     */
    var lastImportCapped by mutableStateOf(false)
        private set

    private var loaded = false

    /** What the envelope read, so a failed read can never be written over. */
    private var stored: StoreEnvelope.Loaded<ChannelRef>? = null

    fun load() {
        if (loaded) return
        loaded = true
        val result = StoreSchema.load(prefs, StoreSchema.LOCAL_SUBSCRIPTIONS, ::decode)
        stored = result
        channels = result.items
    }

    /** Re-reads the stored channels; used after an import. */
    fun reload() {
        loaded = false
        channels = emptyList()
        load()
    }

    private fun decode(array: JSONArray): List<ChannelRef> {
        val out = ArrayList<ChannelRef>(array.length())
        for (i in 0 until array.length()) {
            val json = array.optJSONObject(i) ?: continue
            val id = json.optString("id")
            if (!id.startsWith("UC")) continue
            out += ChannelRef(id, json.optString("name"), json.optString("avatar").takeIf { it.isNotBlank() && it != "null" })
        }
        return out
    }

    fun add(channel: ChannelRef) {
        load()
        if (channels.any { it.id == channel.id }) return
        channels = (channels + channel).take(MAX_CHANNELS)
        persist()
    }

    fun remove(id: String) {
        load()
        channels = channels.filter { it.id != id }
        persist()
    }

    fun isSubscribed(id: String): Boolean {
        load()
        return channels.any { it.id == id }
    }

    /**
     * Parse a Takeout subscriptions CSV (also tolerates plain
     * "UC…, name" lines and URLs). Returns how many NEW channels were added.
     */
    fun importCsv(text: String): Int {
        load()
        val before = channels.size
        val found = LinkedHashMap<String, ChannelRef>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("Channel ID", ignoreCase = true)) continue
            val id = Regex("""UC[A-Za-z0-9_-]{22}""").find(line)?.value ?: continue
            // Title is the last CSV field in the Takeout format.
            val title = parseCsvLine(line).lastOrNull()?.trim()?.takeIf { it.isNotBlank() && !it.contains("youtube.com") && it != id } ?: ""
            found.putIfAbsent(id, ChannelRef(id, title, null))
        }
        val merged = LinkedHashMap<String, ChannelRef>()
        channels.forEach { merged[it.id] = it }
        found.forEach { (id, ref) ->
            val existing = merged[id]
            merged[id] = if (existing == null) ref else existing.copy(name = existing.name.ifBlank { ref.name })
        }
        channels = merged.values.take(MAX_CHANNELS)
        lastImportCapped = merged.size > MAX_CHANNELS
        persist()
        return channels.size - before
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                inQuotes && ch == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { out += sb.toString(); sb.clear() }
                else -> sb.append(ch)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    /**
     * Latest videos from the imported channels, round-robin merged.
     *
     * [next] is the offset into the channel list, so the feed pages through every imported
     * channel instead of showing the first twenty-five and stopping: with 300 channels on
     * disk the Subscriptions feed was 25 channels wide and never grew.
     */
    suspend fun feed(next: String? = null): FeedPage {
        load()
        val all = channels
        if (all.isEmpty()) return FeedPage(emptyList(), null)
        val start = next?.trim()?.toIntOrNull()?.coerceIn(0, all.size - 1) ?: 0
        val mine = ArrayList<ChannelRef>(FEED_CHANNELS)
        for (i in 0 until minOf(FEED_CHANNELS, all.size)) {
            mine += all[(start + i) % all.size]
        }
        if (mine.isEmpty()) return FeedPage(emptyList(), null)
        val perChannel: List<List<VideoItem>> = coroutineScope {
            mine.map { ref ->
                async {
                    feedLanes.withPermit {
                        runCatching {
                            val details = ChannelDetails(
                                url = ref.url, id = ref.id, name = ref.name, avatar = ref.avatar,
                                banner = null, subscribers = -1, description = "", videosTab = null,
                            )
                            YouTube.channelVideos(details, null).videos.take(FEED_PER_CHANNEL)
                        }.getOrDefault(emptyList())
                    }
                }
            }.awaitAll()
        }
        val merged = ArrayList<VideoItem>()
        val seen = HashSet<String>()
        var index = 0
        while (true) {
            var added = false
            for (list in perChannel) {
                val item = list.getOrNull(index) ?: continue
                if (seen.add(item.id)) { merged += item; added = true }
            }
            if (!added) break
            index++
        }
        val nextStart = (start + mine.size) % all.size
        // Stops when it has come back round to where it began, which is every channel once.
        return FeedPage(merged, if (mine.size < all.size) nextStart.toString() else null)
    }

    private fun persist() {
        runCatching {
            StoreSchema.save(prefs, StoreSchema.LOCAL_SUBSCRIPTIONS, channels, stored) { ref ->
                JSONObject().put("id", ref.id).put("name", ref.name).put("avatar", ref.avatar ?: "")
            }
        }
    }
}
