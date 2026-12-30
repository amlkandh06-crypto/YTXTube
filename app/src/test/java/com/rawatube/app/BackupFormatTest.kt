package com.rawatube.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Export and import have to be exactly reversible: a setting that comes back as the wrong type,
 * or a history that comes back empty, is worse than no backup at all because the user has already
 * trusted it. The whole document round trip is pinned here.
 */
class BackupFormatTest {

    private fun sample(): BackupFormat.Document = BackupFormat.Document(
        created = "2026-12-30T18:00:00+0200",
        appVersion = "2.3.0 (231)",
        stores = mapOf(
            "watch_history" to mapOf(
                "videos" to BackupFormat.Value.Text("""[{"id":"dQw4w9WgXcQ","title":"A video"}]"""),
                "videos#schema" to BackupFormat.Value.Text("1"),
            ),
            "playback" to mapOf(
                "hdr_enabled" to BackupFormat.Value.Flag(true),
                "speed_saved" to BackupFormat.Value.Ratio(1.25f),
                "audio_track_key" to BackupFormat.Value.Text("id:abc"),
                "some_count" to BackupFormat.Value.Count(42L),
                "labels" to BackupFormat.Value.Texts(listOf("a", "b")),
            ),
            "resume" to mapOf(
                "dQw4w9WgXcQ" to BackupFormat.Value.Text("120000,240000"),
            ),
        ),
        subscriptionsCsv = "Channel ID,Channel URL,Channel title\n\"UCabc\",\"https://www.youtube.com/channel/UCabc\",\"A channel\"",
    )

    @Test
    fun roundTripKeepsEveryValueAndItsType() {
        val restored = BackupFormat.decode(BackupFormat.encode(sample()))

        assertEquals("2026-12-30T18:00:00+0200", restored.created)
        assertEquals("2.3.0 (231)", restored.appVersion)
        assertEquals(setOf("watch_history", "playback", "resume"), restored.stores.keys)

        val playback = restored.stores.getValue("playback")
        assertEquals(BackupFormat.Value.Flag(true), playback.getValue("hdr_enabled"))
        assertEquals(BackupFormat.Value.Ratio(1.25f), playback.getValue("speed_saved"))
        assertEquals(BackupFormat.Value.Text("id:abc"), playback.getValue("audio_track_key"))
        assertEquals(BackupFormat.Value.Count(42L), playback.getValue("some_count"))
        assertEquals(BackupFormat.Value.Texts(listOf("a", "b")), playback.getValue("labels"))

        val history = restored.stores.getValue("watch_history").getValue("videos")
        assertTrue(history is BackupFormat.Value.Text && history.value.contains("dQw4w9WgXcQ"))
    }

    @Test
    fun subscriptionsCsvSurvivesTheRoundTrip() {
        val restored = BackupFormat.decode(BackupFormat.encode(sample()))

        val csv = restored.subscriptionsCsv
        assertTrue(csv != null && csv.contains("UCabc") && csv.startsWith("Channel ID"))
    }

    @Test
    fun anEmptyDocumentIsStillAValidDocument() {
        val empty = BackupFormat.Document("now", "2.3.0 (231)", emptyMap(), null)

        val restored = BackupFormat.decode(BackupFormat.encode(empty))

        assertTrue(restored.stores.isEmpty())
        assertNull(restored.subscriptionsCsv)
    }

    @Test(expected = IllegalArgumentException::class)
    fun anotherAppsJsonIsRefused() {
        BackupFormat.decode("""{"hello":"world"}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun aNewerDocumentIsRefused() {
        BackupFormat.decode("""{"format":"rawatube-backup","version":99,"stores":{}}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun garbageIsRefused() {
        BackupFormat.decode("not json at all")
    }
}
