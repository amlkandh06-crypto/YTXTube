package com.rawatube.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * The last good first page of a feed, kept on disk.
 *
 * The feed only ever lived in memory, so opening the app without a connection showed an empty
 * Home screen and stayed empty until the network came back. This is a cache and not a store:
 * it is replaced on every successful load, it is never merged with anything, and a cache that
 * cannot be read is ignored rather than reported.
 */
object FeedCache {
    private const val PREFS = "feed_cache"
    private const val MAX = 40

    private val prefs by lazy {
        RawaTubeApplication.appContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    }

    fun save(key: String, videos: List<VideoItem>) {
        if (videos.isEmpty()) return
        runCatching {
            val array = JSONArray()
            videos.take(MAX).forEach { v ->
                array.put(
                    JSONObject()
                        .put("id", v.id)
                        .put("title", v.title)
                        .put("channel", v.channel)
                        .put("channelUrl", v.channelUrl ?: "")
                        .put("thumb", v.thumbnail ?: "")
                        .put("avatar", v.avatar ?: "")
                        .put("duration", v.durationSec)
                        .put("views", v.views)
                        .put("uploaded", v.uploaded ?: "")
                        .put("live", v.isLive)
                        .put("short", v.isShort),
                )
            }
            prefs.edit().putString(key, array.toString()).apply()
        }
    }

    fun load(key: String): List<VideoItem> = runCatching {
        val raw = prefs.getString(key, null) ?: return emptyList()
        val array = JSONArray(raw)
        val out = ArrayList<VideoItem>(array.length())
        for (i in 0 until array.length()) {
            val json = array.optJSONObject(i) ?: continue
            val id = json.optString("id")
            if (id.isBlank()) continue
            out += VideoItem(
                id = id,
                title = json.optString("title"),
                channel = json.optString("channel"),
                channelUrl = json.optString("channelUrl").takeIf { it.isNotBlank() },
                thumbnail = json.optString("thumb").takeIf { it.isNotBlank() },
                avatar = json.optString("avatar").takeIf { it.isNotBlank() },
                durationSec = json.optLong("duration"),
                views = json.optLong("views", -1),
                uploaded = json.optString("uploaded").takeIf { it.isNotBlank() },
                isLive = json.optBoolean("live"),
                isShort = json.optBoolean("short"),
            )
        }
        out
    }.getOrDefault(emptyList())
}
