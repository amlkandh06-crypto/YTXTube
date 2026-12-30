@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rawatube.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateMapOf
import androidx.media3.common.C
import androidx.media3.common.Player






object ResumeStore {
    private const val MAX_ENTRIES = 500

    private const val EDGE_MS = 10_000L

    private var prefs: SharedPreferences? = null

    val positions = mutableStateMapOf<String, Pair<Long, Long>>()

    fun init(context: Context) {
        val p = context.getSharedPreferences("resume", Context.MODE_PRIVATE).also { prefs = it }
        read(p)
    }

    /** Re-reads every saved position; used after an import. */
    fun reload(context: Context) {
        init(context)
    }

    private fun read(p: SharedPreferences) {
        positions.clear()
        p.all.forEach { (id, value) ->
            val parts = (value as? String)?.split(',') ?: return@forEach
            val pos = parts.getOrNull(0)?.toLongOrNull() ?: return@forEach
            val dur = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            positions[id] = pos to dur
        }
        // One key per video, so the version lives in the file itself. Nothing is rewritten
        // here: an entry this build cannot parse is left exactly as it is.
        StoreEnvelope.markFileSchema(p, StoreSchema.RESUME.version)
    }


    fun startPosition(id: String): Long = positions[id]?.first ?: 0L


    fun progress(id: String): Float? {
        val (pos, dur) = positions[id] ?: return null
        return if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else null
    }

    fun save(id: String, positionMs: Long, durationMs: Long) {
        if (id.isBlank() || durationMs <= 0 || durationMs == C.TIME_UNSET) return
        if (positionMs < EDGE_MS || positionMs > durationMs - EDGE_MS) {

            if (positions.remove(id) != null) prefs?.edit()?.remove(id)?.apply()
            return
        }
        positions[id] = positionMs to durationMs
        prefs?.edit()?.putString(id, "$positionMs,$durationMs")?.apply()
        if (positions.size > MAX_ENTRIES) trim()
    }

    private fun trim() {

        val extra = positions.keys.take(positions.size - MAX_ENTRIES)
        val edit = prefs?.edit()
        extra.forEach { positions.remove(it); edit?.remove(it) }
        edit?.apply()
    }
}





class ResumeSaver(private val player: Player) : Player.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private var lastId: String? = null
    private val tick = object : Runnable {
        override fun run() {
            saveNow()
            if (player.isPlaying) handler.postDelayed(this, 5_000)
        }
    }

    // Kept because player.duration is already the new item's duration by the time a
    // transition is reported, and a 0 there made the save for the video just left be skipped.
    private var lastDuration = 0L

    fun saveNow() {
        val id = player.currentMediaItem?.mediaId ?: return
        // A different item has its own length. Carrying the previous one over would write
        // the last video's duration onto this one and corrupt its saved progress.
        if (id != lastId) {
            lastId = id
            lastDuration = 0L
        }
        player.duration.takeIf { it > 0 }?.let { lastDuration = it }
        ResumeStore.save(id, player.currentPosition, lastDuration)
    }

    /** Stops the five-second save tick so no callback outlives the service. */
    fun detach() {
        handler.removeCallbacks(tick)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        handler.removeCallbacks(tick)
        if (isPlaying) handler.postDelayed(tick, 5_000) else saveNow()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {

        val oldId = oldPosition.mediaItem?.mediaId
        if (oldId != null && oldId != newPosition.mediaItem?.mediaId) {
            val duration = if (lastId == oldId) {
                player.duration.takeIf { it > 0 } ?: lastDuration
            } else {
                lastDuration
            }
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) ResumeStore.save(oldId, Long.MAX_VALUE, Long.MAX_VALUE)
            else if (duration > 0) ResumeStore.save(oldId, oldPosition.positionMs, duration)
        } else saveNow()
    }

    override fun onPlaybackStateChanged(state: Int) {
        if (state == Player.STATE_ENDED) player.currentMediaItem?.mediaId?.let { ResumeStore.save(it, Long.MAX_VALUE, Long.MAX_VALUE) }
    }
}
