package com.rawatube.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/**
 * The queries the user searched, newest first.
 *
 * The list used to be a newline-joined string with no version. It goes through the store
 * envelope now: the schema key records which shape is on disk, the version 0 migration turns an
 * old newline list into the JSON this build writes, and a value that cannot be read is kept
 * instead of being replaced by an empty list.
 */
object SearchHistory {
    private const val PREFS_NAME = "search_history_prefs"
    private const val KEY_HISTORY = "recent_queries"
    private const val MAX_HISTORY = 30

    private var prefs: SharedPreferences? = null

    /** What the envelope read, so a failed read can never be written over. */
    private var stored: StoreEnvelope.Loaded<String>? = null

    var queries by mutableStateOf<List<String>>(emptyList())
        private set

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        load()
    }

    /** Re-reads the stored queries; used after an import. */
    fun reload(context: Context) {
        prefs = null
        init(context)
    }

    private fun load() {
        val p = prefs ?: return
        val result = StoreSchema.load(p, StoreSchema.SEARCH_HISTORY) { array ->
            (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.optString("q")?.takeIf { it.isNotBlank() }
            }
        }
        stored = result
        queries = result.items
    }

    fun add(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        val current = queries.toMutableList()
        current.removeAll { it.equals(q, ignoreCase = true) }
        current.add(0, q)
        queries = current.take(MAX_HISTORY)
        persist()
    }

    fun remove(query: String) {
        queries = queries.filterNot { it.equals(query, ignoreCase = true) }
        persist()
    }

    fun clear() {
        queries = emptyList()
        val p = prefs
        if (p != null) {
            // Clearing is a deliberate wipe: drop the protected copy too, or the envelope would
            // refuse the empty write and the old queries would come back on the next launch.
            StoreEnvelope.dropKeptRaw(PrefsKeyValue(p), KEY_HISTORY)
        }
        stored = null
        p?.edit()?.remove(KEY_HISTORY)?.apply()
    }

    private fun persist() {
        val p = prefs ?: return
        StoreSchema.save(p, StoreSchema.SEARCH_HISTORY, queries, stored) { q -> JSONObject().put("q", q) }
    }
}
