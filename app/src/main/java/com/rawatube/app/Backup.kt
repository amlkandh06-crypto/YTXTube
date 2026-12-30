package com.rawatube.app

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Export and import of everything the app keeps on the device.
 *
 * `allowBackup` is false, so uninstalling lost the subscriptions, playlists, history and every
 * setting with no way back and nothing to move to a new phone. This writes one file the user can
 * keep (see [BackupUi] for the file picker) and reads it back.
 *
 * What is in it: every store in [StoreSchema.EXPORTED] - watch history, Shorts history, local
 * playlists, subscriptions, recent music, search history, resume positions, SponsorBlock
 * settings, playback and appearance settings, language - plus the subscriptions again as a
 * Takeout-style CSV block, so a restore can also be done by importing that CSV by hand.
 *
 * What is not: the downloaded video files and their rows. The rows point at files that are not in
 * the document, so restoring them on another device would show downloads that cannot be played.
 */
object Backup {

    data class Report(
        val stores: Int,
        val subscriptionsAdded: Int,
        val skipped: List<String>,
        val error: String? = null,
    ) {
        val ok: Boolean get() = error == null
    }

    /** Builds the document. Run it off the main thread: it reads every store. */
    fun export(context: Context): String {
        val stores = LinkedHashMap<String, Map<String, BackupFormat.Value>>()
        StoreSchema.EXPORTED.forEach { spec ->
            val prefs = context.getSharedPreferences(spec.prefsName, Context.MODE_PRIVATE)
            val all: Map<String, *> = runCatching { prefs.all as Map<String, *> }.getOrNull()
                ?: emptyMap<String, Any?>()
            if (all.isEmpty()) return@forEach
            val values = LinkedHashMap<String, BackupFormat.Value>()
            all.forEach { (key, raw) -> toValue(raw)?.let { values[key] = it } }
            if (values.isNotEmpty()) stores[spec.prefsName] = values
        }
        val doc = BackupFormat.Document(
            created = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date()),
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            stores = stores,
            subscriptionsCsv = subscriptionsCsv(),
        )
        return BackupFormat.encode(doc)
    }

    /**
     * Restores a document. Each store in it replaces what is on the device, because a restore is
     * not a merge; subscriptions are the exception and go through the same CSV import the app
     * already uses, which merges by channel id and never duplicates.
     *
     * (`import` is a Kotlin keyword, hence the name.)
     */
    fun restore(context: Context, text: String): Report {
        val doc = try {
            BackupFormat.decode(text)
        } catch (e: IllegalArgumentException) {
            return Report(0, 0, emptyList(), e.message ?: "unreadable backup")
        }
        var restored = 0
        val skipped = ArrayList<String>()
        doc.stores.forEach { (name, values) ->
            val spec = StoreSchema.of(name)
            if (spec == null || !spec.exportable) {
                skipped += name
                return@forEach
            }
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val edit = prefs.edit()
            // A restore replaces the file: a key left over from the current install would
            // otherwise survive and make the imported snapshot only half true.
            edit.clear()
            values.forEach { (key, value) -> put(edit, key, value) }
            if (!runCatching { edit.commit() }.getOrDefault(false)) {
                return@forEach
            }
            restored++
        }
        var added = 0
        val csv = doc.subscriptionsCsv
        if (!csv.isNullOrBlank()) added = runCatching { LocalSubscriptions.importCsv(csv) }.getOrDefault(0)
        StoreSchema.reloadAll(context)
        return Report(restored, added, skipped, null)
    }

    /** The name to suggest in the save dialog. */
    fun fileName(): String =
        "RawaTube-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"

    /** The subscriptions as a Takeout-compatible CSV block, quoted properly. */
    private fun subscriptionsCsv(): String? {
        val channels = LocalSubscriptions.channels
        if (channels.isEmpty()) return null
        val lines = ArrayList<String>(channels.size + 1)
        lines += "Channel ID,Channel URL,Channel title"
        channels.forEach { ref ->
            lines += listOf(quote(ref.id), quote("https://www.youtube.com/channel/${ref.id}"), quote(ref.name)).joinToString(",")
        }
        return lines.joinToString("\n")
    }

    private fun quote(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""

    private fun toValue(raw: Any?): BackupFormat.Value? = when (raw) {
        is String -> BackupFormat.Value.Text(raw)
        is Boolean -> BackupFormat.Value.Flag(raw)
        is Int -> BackupFormat.Value.Count(raw.toLong())
        is Long -> BackupFormat.Value.Count(raw)
        is Float -> BackupFormat.Value.Ratio(raw)
        is Set<*> -> BackupFormat.Value.Texts(raw.mapNotNull { it as? String })
        else -> null
    }

    private fun put(edit: SharedPreferences.Editor, key: String, value: BackupFormat.Value) {
        when (value) {
            is BackupFormat.Value.Text -> edit.putString(key, value.value)
            is BackupFormat.Value.Flag -> edit.putBoolean(key, value.value)
            is BackupFormat.Value.Count -> edit.putLong(key, value.value)
            is BackupFormat.Value.Ratio -> edit.putFloat(key, value.value)
            is BackupFormat.Value.Texts -> edit.putStringSet(key, LinkedHashSet(value.value))
        }
    }
}
