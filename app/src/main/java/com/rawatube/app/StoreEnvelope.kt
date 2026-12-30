package com.rawatube.app

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * A versioned envelope for the app's SharedPreferences stores.
 *
 * Every store used to parse its stored JSON inside `runCatching { }` and keep the result in a
 * `mutableStateOf`. When the shape changed, or a write was cut off, the parse threw or produced
 * nothing, the state became an empty list, and the next write replaced the user's data with
 * `[]`. The failure was silent: nothing logged, nothing kept, nothing to recover from.
 *
 * This envelope changes that in three ways:
 *
 *  1. Each store records a schema version next to its value. A store that finds an older version
 *     can migrate the raw text through its own hook before anything is parsed.
 *  2. The raw text is copied to a `#raw` key whenever it cannot be read - a parse failure, or a
 *     non-empty value that yields no items. The bytes the user had are never lost that way.
 *  3. A store that is in that protected state refuses to write. Emptying a list because the
 *     stored value could not be read is exactly the silent wipe this exists to stop.
 *
 * [KeyValueStore] keeps the logic free of Android so it can be unit-tested on the JVM; the
 * `*Prefs` helpers at the bottom are the thin adapter the real stores use.
 */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

/** The real store: one SharedPreferences file. */
class PrefsKeyValue(private val prefs: SharedPreferences) : KeyValueStore {
    override fun getString(key: String): String? =
        runCatching { prefs.getString(key, null) }.getOrNull()

    override fun putString(key: String, value: String?) {
        runCatching {
            val edit = prefs.edit()
            if (value == null) edit.remove(key) else edit.putString(key, value)
            edit.apply()
        }
    }
}

/** In-memory store: the unit tests use it, and it documents the contract. */
class MemoryKeyValue(initial: Map<String, String> = emptyMap()) : KeyValueStore {
    private val values = LinkedHashMap<String, String>(initial)

    override fun getString(key: String): String? = values[key]

    override fun putString(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }

    fun snapshot(): Map<String, String> = LinkedHashMap(values)
}

object StoreEnvelope {

    /** Suffix of the key that holds the schema version, e.g. "videos#schema". */
    const val SCHEMA_SUFFIX = "#schema"

    /** Suffix of the key that holds the raw text kept when a value could not be read. */
    const val RAW_SUFFIX = "#raw"

    /**
     * What a store loaded: the items, the version that produced them, the raw text they came
     * from, and whether [items] is empty because the stored value was unreadable rather than
     * genuinely empty. Pass the whole thing back to [savePrefs] so a protected store cannot be
     * overwritten by accident.
     */
    data class Loaded<T>(
        val items: List<T>,
        val version: Int,
        val raw: String?,
        val keptRaw: Boolean,
    ) {
        /** True when there is stored data this build could not read. */
        val hasUnreadableData: Boolean get() = keptRaw
    }

    /**
     * Reads [key] through the envelope.
     *
     * [migrate] receives the version found on disk (0 when the key predates versioning) and the
     * raw text, and returns replacement text, or null when the shape is already current.
     */
    fun <T> load(
        store: KeyValueStore,
        key: String,
        version: Int,
        decode: (JSONArray) -> List<T>,
        migrate: ((from: Int, raw: String) -> String?)? = null,
    ): Loaded<T> {
        val stored = store.getString(key)
        val found = schemaOf(store, key)
        if (stored == null) {
            // Fresh install (or the user cleared the store): nothing to read, nothing to keep.
            if (found != version) store.putString(key + SCHEMA_SUFFIX, version.toString())
            return Loaded(emptyList(), version, null, false)
        }

        var raw = stored
        if (found < version) {
            val migrated = runCatching { migrate?.invoke(found, raw) }.getOrNull()
            if (!migrated.isNullOrEmpty() && migrated != raw) {
                // Keep the pre-migration text. A migration that guessed the old shape wrong is
                // then recoverable instead of final.
                store.putString(key + RAW_SUFFIX, raw)
                raw = migrated
                store.putString(key, raw)
            }
            store.putString(key + SCHEMA_SUFFIX, version.toString())
        }

        val items = runCatching { decode(JSONArray(raw)) }.getOrNull()
        if (items == null) {
            keep(store, key, raw)
            return Loaded(emptyList(), version, raw, true)
        }
        if (items.isEmpty() && looksLikeData(raw)) {
            // The text is not empty, yet it decoded to nothing. Either the shape moved under us
            // or the tail was cut off. Keep the bytes and let the store report an empty state
            // without being allowed to write over them.
            keep(store, key, raw)
            return Loaded(emptyList(), version, raw, true)
        }
        return Loaded(items, version, raw, false)
    }

    /**
     * Writes [items]. Returns false - and writes nothing - when [loaded] says the stored value
     * held data this build could not read, because an empty list written over it would destroy
     * the only copy.
     */
    fun <T> save(
        store: KeyValueStore,
        key: String,
        version: Int,
        items: List<T>,
        loaded: Loaded<*>?,
        encode: (T) -> JSONObject,
    ): Boolean {
        if (items.isEmpty() && loaded?.hasUnreadableData == true) return false
        val array = JSONArray()
        items.forEach { array.put(encode(it)) }
        store.putString(key, array.toString())
        store.putString(key + SCHEMA_SUFFIX, version.toString())
        return true
    }

    /** The raw text kept aside for [key], if a read ever failed on it. */
    fun keptRaw(store: KeyValueStore, key: String): String? = store.getString(key + RAW_SUFFIX)

    /** Drops the raw copy once the store has been rebuilt from a good source (import, repair). */
    fun dropKeptRaw(store: KeyValueStore, key: String) = store.putString(key + RAW_SUFFIX, null)

    /** The schema version stored for [key]; 0 means the value predates versioning. */
    fun schemaOf(store: KeyValueStore, key: String): Int =
        store.getString(key + SCHEMA_SUFFIX)?.trim()?.toIntOrNull() ?: 0

    /** Key inside a multi-key store (one entry per setting or per video) that holds its version. */
    const val FILE_SCHEMA_KEY = "__schema"

    /**
     * Records [version] for a store that keeps one key per entry rather than a single JSON
     * value, and returns the version it found. Nothing is rewritten; this only gives a later
     * shape change something to migrate from.
     */
    fun markFileSchema(store: KeyValueStore, version: Int): Int {
        val before = store.getString(FILE_SCHEMA_KEY)?.trim()?.toIntOrNull() ?: 0
        if (before != version) store.putString(FILE_SCHEMA_KEY, version.toString())
        return before
    }

    fun markFileSchema(prefs: SharedPreferences, version: Int): Int =
        markFileSchema(PrefsKeyValue(prefs), version)

    /**
     * Records [version] for [key] and returns what was there before. Scalar stores (one key per
     * setting, no JSON) use this so a later change has a version to migrate from.
     */
    fun markSchema(store: KeyValueStore, key: String, version: Int): Int {
        val before = schemaOf(store, key)
        if (before != version) store.putString(key + SCHEMA_SUFFIX, version.toString())
        return before
    }

    /**
     * True when the text looks like it holds something. "[]", "{}", "" and "null" are the ways
     * an empty store is written; anything else that decodes to zero items is suspicious.
     */
    fun looksLikeData(raw: String?): Boolean {
        val text = raw?.trim().orEmpty()
        return text.isNotEmpty() && text != "[]" && text != "{}" && text != "null"
    }

    private fun keep(store: KeyValueStore, key: String, raw: String) {
        store.putString(key + RAW_SUFFIX, raw)
    }

    // ---- SharedPreferences helpers: what the real stores call -------------------------------

    fun <T> loadPrefs(
        prefs: SharedPreferences,
        key: String,
        version: Int,
        decode: (JSONArray) -> List<T>,
        migrate: ((from: Int, raw: String) -> String?)? = null,
    ): Loaded<T> = load(PrefsKeyValue(prefs), key, version, decode, migrate)

    fun <T> savePrefs(
        prefs: SharedPreferences,
        key: String,
        version: Int,
        items: List<T>,
        loaded: Loaded<*>?,
        encode: (T) -> JSONObject,
    ): Boolean = save(PrefsKeyValue(prefs), key, version, items, loaded, encode)

    fun markSchema(prefs: SharedPreferences, key: String, version: Int): Int =
        markSchema(PrefsKeyValue(prefs), key, version)

    fun keptRaw(prefs: SharedPreferences, key: String): String? =
        keptRaw(PrefsKeyValue(prefs), key)
}
