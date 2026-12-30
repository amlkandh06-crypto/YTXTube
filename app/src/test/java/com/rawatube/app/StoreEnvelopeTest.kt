package com.rawatube.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The store envelope is the only thing standing between a shape change and a silently emptied
 * store, so its behaviour is pinned here: what it keeps, what it refuses to write, and how a
 * version 0 value is migrated.
 */
class StoreEnvelopeTest {

    private val key = "items"

    private fun decodeStrings(array: JSONArray): List<String> =
        (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.optString("q")?.takeIf { it.isNotBlank() } }

    private fun encodeString(value: String): JSONObject = JSONObject().put("q", value)

    @Test
    fun legacyValueIsReadAndVersionRecorded() {
        val store = MemoryKeyValue(mapOf(key to """[{"q":"first"},{"q":"second"}]"""))

        val loaded = StoreEnvelope.load(store, key, 1, ::decodeStrings)

        assertEquals(listOf("first", "second"), loaded.items)
        assertEquals(1, loaded.version)
        assertFalse(loaded.hasUnreadableData)
        // The version is written so the next launch knows which shape it is looking at.
        assertEquals("1", store.getString(key + StoreEnvelope.SCHEMA_SUFFIX))
    }

    @Test
    fun normalSaveRoundTrips() {
        val store = MemoryKeyValue()
        val first = StoreEnvelope.load(store, key, 1, ::decodeStrings)
        assertTrue(first.items.isEmpty())

        assertTrue(StoreEnvelope.save(store, key, 1, listOf("a", "b"), first, ::encodeString))

        val again = StoreEnvelope.load(store, key, 1, ::decodeStrings)
        assertEquals(listOf("a", "b"), again.items)
    }

    @Test
    fun emptyArrayIsEmptyNotSuspicious() {
        val store = MemoryKeyValue(mapOf(key to "[]"))

        val loaded = StoreEnvelope.load(store, key, 1, ::decodeStrings)

        assertTrue(loaded.items.isEmpty())
        assertFalse(loaded.hasUnreadableData)
        // A genuinely empty store can still be written to.
        assertTrue(StoreEnvelope.save(store, key, 1, emptyList(), loaded, ::encodeString))
    }

    @Test
    fun valueThatDecodesToNothingIsKeptAndNotOverwritten() {
        // The shape changed: these items no longer carry the field the decoder reads.
        val stored = """[{"id":"abc","title":"kept"}]"""
        val store = MemoryKeyValue(mapOf(key to stored))

        val loaded = StoreEnvelope.load(store, key, 1, ::decodeStrings)

        assertTrue(loaded.items.isEmpty())
        assertTrue(loaded.hasUnreadableData)
        // The bytes are still there, and writing an empty list is refused.
        assertEquals(stored, store.getString(key))
        assertEquals(stored, StoreEnvelope.keptRaw(store, key))
        assertFalse(StoreEnvelope.save(store, key, 1, emptyList(), loaded, ::encodeString))
        assertEquals(stored, store.getString(key))
    }

    @Test
    fun unparseableValueIsKept() {
        val store = MemoryKeyValue(mapOf(key to "{not json"))

        val loaded = StoreEnvelope.load(store, key, 1, ::decodeStrings)

        assertTrue(loaded.hasUnreadableData)
        assertEquals("{not json", StoreEnvelope.keptRaw(store, key))
    }

    @Test
    fun migrationRewritesTheValueAndKeepsTheOriginal() {
        val store = MemoryKeyValue(mapOf(key to "one\ntwo"))
        val migrate: (Int, String) -> String? = { from, raw ->
            if (from < 1) {
                val array = JSONArray()
                raw.split('\n').forEach { array.put(JSONObject().put("q", it)) }
                array.toString()
            } else {
                null
            }
        }

        val loaded = StoreEnvelope.load(store, key, 1, ::decodeStrings, migrate)

        assertEquals(listOf("one", "two"), loaded.items)
        assertEquals("one\ntwo", StoreEnvelope.keptRaw(store, key))
        assertEquals(1, StoreEnvelope.schemaOf(store, key))
    }

    @Test
    fun migrationIsNotRunTwice() {
        val store = MemoryKeyValue(mapOf(key to """[{"q":"x"}]"""))
        var calls = 0
        val migrate: (Int, String) -> String? = { _, _ -> calls++; null }

        StoreEnvelope.load(store, key, 1, ::decodeStrings, migrate)
        StoreEnvelope.load(store, key, 1, ::decodeStrings, migrate)

        assertEquals(1, calls)
    }

    @Test
    fun keptRawCanBeDroppedForADeliberateClear() {
        val stored = """[{"id":"abc"}]"""
        val store = MemoryKeyValue(mapOf(key to stored))
        val loaded = StoreEnvelope.load(store, key, 1, ::decodeStrings)
        assertTrue(loaded.hasUnreadableData)

        StoreEnvelope.dropKeptRaw(store, key)

        assertNull(StoreEnvelope.keptRaw(store, key))
        assertTrue(StoreEnvelope.save(store, key, 1, emptyList(), null, ::encodeString))
    }

    @Test
    fun schemaIsZeroWhenTheKeyPredatesVersioning() {
        val store = MemoryKeyValue(mapOf(key to """[{"q":"a"}]"""))

        assertEquals(0, StoreEnvelope.schemaOf(store, key))
        assertNotNull(StoreEnvelope.load(store, key, 2, ::decodeStrings).raw)
    }
}
