package com.rawatube.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * The file format behind export and import: one JSON document holding every store the app keeps
 * on the device, plus the subscriptions as a CSV block.
 *
 * SharedPreferences values are typed (a Boolean is not the string "true"), so each one is written
 * with its type and read back as the same type. Strings stay plain so the file is still readable
 * by a person; the other types are wrapped in a single-key object.
 *
 * Encoding and decoding are pure functions on purpose: the round trip is unit-tested without a
 * device, which is the only way to be sure a restore does not quietly change a setting.
 */
object BackupFormat {

    const val FORMAT = "rawatube-backup"

    /** Bump when the document layout changes; older documents are still read. */
    const val VERSION = 1

    /** One stored value with the type it had in SharedPreferences. */
    sealed class Value {
        data class Text(val value: String) : Value()
        data class Flag(val value: Boolean) : Value()
        data class Count(val value: Long) : Value()
        data class Ratio(val value: Float) : Value()
        data class Texts(val value: List<String>) : Value()
    }

    data class Document(
        val created: String,
        val appVersion: String,
        val stores: Map<String, Map<String, Value>>,
        val subscriptionsCsv: String?,
    )

    fun encode(doc: Document): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("created", doc.created)
            .put("app", doc.appVersion)
        val stores = JSONObject()
        doc.stores.forEach { (name, values) ->
            val one = JSONObject()
            values.forEach { (key, value) -> one.put(key, encodeValue(value)) }
            stores.put(name, one)
        }
        root.put("stores", stores)
        if (!doc.subscriptionsCsv.isNullOrBlank()) root.put("subscriptionsCsv", doc.subscriptionsCsv)
        return root.toString(2)
    }

    /** Throws [IllegalArgumentException] with a readable reason when the file is not ours. */
    fun decode(text: String): Document {
        val root = runCatching { JSONObject(text) }
            .getOrElse { throw IllegalArgumentException("not a JSON file") }
        if (root.optString("format") != FORMAT) throw IllegalArgumentException("not a RawaTube backup")
        val version = root.optInt("version", 0)
        if (version > VERSION) throw IllegalArgumentException("made by a newer version of the app")
        val stores = LinkedHashMap<String, Map<String, Value>>()
        val stored = root.optJSONObject("stores")
        if (stored != null) {
            val names = stored.keys()
            while (names.hasNext()) {
                val name = names.next()
                val one = stored.optJSONObject(name) ?: continue
                val values = LinkedHashMap<String, Value>()
                val keys = one.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    values[key] = decodeValue(one.opt(key))
                }
                stores[name] = values
            }
        }
        return Document(
            created = root.optString("created"),
            appVersion = root.optString("app"),
            stores = stores,
            subscriptionsCsv = root.optString("subscriptionsCsv").takeIf { it.isNotBlank() },
        )
    }

    fun encodeValue(value: Value): Any = when (value) {
        is Value.Text -> value.value
        is Value.Flag -> JSONObject().put("bool", value.value)
        is Value.Count -> JSONObject().put("long", value.value)
        is Value.Ratio -> JSONObject().put("float", value.value.toDouble())
        is Value.Texts -> JSONObject().put("set", JSONArray(value.value))
    }

    fun decodeValue(raw: Any?): Value = when (raw) {
        null -> Value.Text("")
        is String -> Value.Text(raw)
        is Boolean -> Value.Flag(raw)
        is Int -> Value.Count(raw.toLong())
        is Long -> Value.Count(raw)
        is Double -> Value.Ratio(raw.toFloat())
        is Float -> Value.Ratio(raw)
        is JSONObject -> when {
            raw.has("bool") -> Value.Flag(raw.optBoolean("bool"))
            raw.has("long") -> Value.Count(raw.optLong("long"))
            raw.has("float") -> Value.Ratio(raw.optDouble("float").toFloat())
            raw.has("set") -> {
                val array = raw.optJSONArray("set") ?: JSONArray()
                Value.Texts((0 until array.length()).mapNotNull { i -> array.optString(i).takeIf { it.isNotBlank() } })
            }
            else -> Value.Text(raw.toString())
        }
        is JSONArray -> Value.Texts((0 until raw.length()).mapNotNull { i -> raw.optString(i) })
        else -> Value.Text(raw.toString())
    }
}
