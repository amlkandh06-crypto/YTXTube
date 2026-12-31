@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rawatube.app

import androidx.lifecycle.viewModelScope
import android.content.ComponentName
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext





@Stable
class PlayerState(private val scope: CoroutineScope) {
    private companion object {
        /** How long before the end of a track the next one is warmed. */
        const val WARM_WINDOW_MS = 20_000L

        /** Delay before a request that nothing on the first frame depends on is sent. */
        const val SIDE_REQUEST_DELAY_MS = 1_500L

        /** Delay before the next item is warmed, so it does not compete with this one. */
        const val WARM_DELAY_MS = 2_500L
    }

    var controller by mutableStateOf<MediaController?>(null)
        internal set


    var current by mutableStateOf<VideoItem?>(null)
        private set
    var details by mutableStateOf<VideoDetails?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var bufferedMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set

    var speed by mutableFloatStateOf(1f)
        private set
    var loopEnabled by mutableStateOf(false)
        private set
    var shuffleEnabled by mutableStateOf(false)
        private set
    var isMusicMode by mutableStateOf(false)
    var autoPlayEnabled by mutableStateOf(true)
        private set

    /**
     * Seconds left before autoplay opens the next video, or null when nothing is counting down.
     * Autoplay used to switch the instant the video ended, so a video the user had stopped
     * watching still carried him into the next one with no way to stop it.
     */
    var nextInSeconds by mutableStateOf<Int?>(null)
        private set
    private var nextCountdown: Job? = null

    /** Stops the countdown and stays on the video that just ended. */
    fun cancelNextUp() {
        nextCountdown?.cancel()
        nextCountdown = null
        nextInSeconds = null
        actionMessage = I18n.t("ui_autoplay_cancelled", "Autoplay cancelled")
    }

    private fun startNextCountdown() {
        nextCountdown?.cancel()
        nextCountdown = scope.launch {
            try {
                for (left in 5 downTo 1) {
                    nextInSeconds = left
                    kotlinx.coroutines.delay(1_000)
                }
                nextInSeconds = null
                autoPlayNext()
            } finally {
                nextInSeconds = null
            }
        }
    }

    private fun stopNextCountdown() {
        nextCountdown?.cancel()
        nextCountdown = null
        nextInSeconds = null
    }
    var videoZoom by mutableFloatStateOf(1f)

    /** Fit / Zoom-to-fill / Stretch (#47: stretch was requested alongside zoom). */
    var aspectMode by mutableStateOf(VideoAspectMode.FIT)

    val zoomToFill: Boolean get() = aspectMode == VideoAspectMode.FILL

    fun resetZoom() { videoZoom = 1f; aspectMode = VideoAspectMode.FIT }

    fun toggleZoomToFill() {
        aspectMode = when (aspectMode) {
            VideoAspectMode.FIT -> VideoAspectMode.FILL
            VideoAspectMode.FILL -> VideoAspectMode.STRETCH
            VideoAspectMode.STRETCH -> VideoAspectMode.FIT
        }
        actionMessage = when (aspectMode) {
            VideoAspectMode.FILL -> I18n.t("ui_zoom_fill", "Zoomed to fill screen")
            VideoAspectMode.STRETCH -> I18n.t("ui_zoom_stretch", "Stretched to fill screen")
            VideoAspectMode.FIT -> I18n.t("ui_zoom_fit", "Fit to screen")
        }
    }

    fun toggleAutoPlay() {
        autoPlayEnabled = !autoPlayEnabled
        actionMessage = if (autoPlayEnabled) I18n.t("ui_autoplay_on", "Autoplay on") else I18n.t("ui_autoplay_off", "Autoplay off")
    }

    // --- Sleep timer (#37) -------------------------------------------------
    /** Minutes remaining on the sleep timer, or null when no timer is set. */
    var sleepTimerMinutes by mutableStateOf<Int?>(null)
        private set

    /** Stop when the current video/track ends instead of after N minutes. */
    var sleepAtEndOfVideo by mutableStateOf(false)
        private set

    private var sleepJob: Job? = null
    private var sleepEndsAtMs = 0L

    val sleepTimerLabel: String
        get() = when {
            sleepAtEndOfVideo -> I18n.t("ui_end_of_video", "End of video")
            sleepTimerMinutes != null -> {
                val remainMs = (sleepEndsAtMs - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0)
                val mins = kotlin.math.ceil(remainMs / 60_000.0).toInt()
                "$mins min"
            }
            else -> "Off"
        }

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel(); sleepJob = null
        sleepAtEndOfVideo = false
        sleepTimerMinutes = minutes
        if (minutes == null) { actionMessage = I18n.t("ui_sleep_off", "Sleep timer off"); return }
        sleepEndsAtMs = android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
        actionMessage = "Sleep timer: $minutes minutes"
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            sleepTimerMinutes = null
            // Stop playback and do not let autoplay continue afterwards.
            controller?.pause()
            actionMessage = I18n.t("ui_sleep_ended", "Sleep timer ended")
        }
    }

    fun enableSleepAtEndOfVideo(enabled: Boolean) {
        sleepJob?.cancel(); sleepJob = null
        sleepTimerMinutes = null
        sleepAtEndOfVideo = enabled
        actionMessage = if (enabled) I18n.t("ui_sleep_end_video", "Will stop at end of video") else I18n.t("ui_sleep_off", "Sleep timer off")
    }

    fun clearSleepTimer() {
        sleepJob?.cancel(); sleepJob = null
        sleepTimerMinutes = null
        sleepAtEndOfVideo = false
    }

    fun toggleShuffle() {
        val player = controller ?: return
        val next = !player.shuffleModeEnabled
        player.shuffleModeEnabled = next
        shuffleEnabled = next
        actionMessage = if (shuffleEnabled) I18n.t("ui_shuffle_on", "Shuffle on") else I18n.t("ui_shuffle_off", "Shuffle off")
    }

    fun skipNext() {
        if (isMusicMode && musicQueue.isNotEmpty()) {
            openMusicQueue(musicQueue, 0, expanded)
            return
        }
        if (!isMusicMode && queue.isNotEmpty()) {
            playFromQueue(0)
        } else {
            autoPlayNext()
        }
    }

    /** Set only when Shorts paused playback, so a manual pause is never auto-resumed. */
    private var pausedForShorts = false

    /** Pauses the main player when a Short takes over the screen. */
    fun pauseForShorts() {
        val p = controller ?: return
        if (p.isPlaying) {
            pausedForShorts = true
            p.pause()
        }
    }

    /** Undoes exactly the pause that pauseForShorts made, and nothing else. */
    fun resumeAfterShorts() {
        if (!pausedForShorts) return
        pausedForShorts = false
        val p = controller ?: return
        if (p.playbackState == androidx.media3.common.Player.STATE_IDLE) p.prepare()
        p.play()
    }

    fun skipPrevious() {
        val player = controller ?: return
        // In music mode the player holds a single item, so the player queue has no previous
        // track: the app's own queue is the only place the previous song exists.
        // Past three seconds the button restarts the track; before that it goes to the
        // previous item. In music mode that item is on the player's own timeline now.
        if (player.currentPosition > 3000 || !player.hasPreviousMediaItem()) {
            player.seekTo(0)
        } else {
            player.seekToPreviousMediaItem()
        }
    }

    fun toggleLoop() {
        val player = controller ?: return
        val next = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
        player.repeatMode = next
        loopEnabled = next == Player.REPEAT_MODE_ONE
        actionMessage = if (loopEnabled) I18n.t("ui_loop_on", "Loop on") else I18n.t("ui_loop_off", "Loop off")
    }
    var speedPanelOpen by mutableStateOf(false)

    var holdSpeedActive by mutableStateOf(false)
        internal set

    var scrubPreviewMs by mutableStateOf<Long?>(null)
        internal set
    var scrubDragging by mutableStateOf(false)
        internal set
    private var resumePlayAfterScrub = false
    private var speedBeforeHold: Float? = null
    var videoControlsVisible by mutableStateOf(false)
        internal set

    init {

        scope.launch {
            snapshotFlow { StreamRecovery.recovering to StreamRecovery.failed }.collect { (_, failed) ->
                syncFromPlayer()
                if (failed != null && failed.first == current?.id) {
                    error = failed.second
                    isBuffering = false
                }
            }
        }
    }
    var videoAspect by mutableFloatStateOf(16f / 9f)
        private set

    private var aspectFromFrames = false

    



    val stageAspect: Float get() = if (AudioOnly.enabled) AudioStageAspect else {
        min(videoAspect.coerceIn(StageMinAspect, StageMaxAspect), StageFrameAspect)
    }
    var firstFrameRendered by mutableStateOf(false)
        private set

    var playingFormat by mutableStateOf<String?>(null)

    /** True while the stream actually on screen is an HDR rendition. */
    var playingHdr by mutableStateOf(false)
        private set

    var decodedHeight by mutableStateOf<Int?>(null)
        private set

    var expanded by mutableStateOf(false)

    var fullscreen by mutableStateOf(false)

    /** Screen lock (#51): blocks player touch controls to prevent mistouches. */
    var screenLocked by mutableStateOf(false)

    fun setScreenLock(locked: Boolean) {
        screenLocked = locked
        actionMessage = if (locked) "Screen locked" else "Screen unlocked"
    }

    /** Portrait videos go edge-to-edge without rotating the device, exactly like YouTube. */
    var portraitFullscreen by mutableStateOf(false)

    val portraitVideo get() = videoAspect < 1.02f

    var sheet by mutableStateOf<PlayerSheet?>(null)

    var downloadFor by mutableStateOf<VideoItem?>(null)

    val comments = CommentsState(scope)

    /** Polled only while a live stream's chat sheet is open. */
    val liveChat = LiveChatState(scope)



    var accountState by mutableStateOf<VideoAccountState?>(null)
        private set
    private var originalLike = LikeStatus.None
    var inWatchLater by mutableStateOf(false)
        private set

    /** Audio tracks offered by the current video, Original first. */
    var audioOptions by mutableStateOf<List<AudioTrackOption>>(emptyList())
        private set

    /** The cue text Media3's text renderer is currently showing, or null when captions are off. */
    var captionText by mutableStateOf<String?>(null)
        private set

    private var likeOverrides by mutableStateOf<Map<String, LikeStatus>>(emptyMap())
    private var likeDeltas by mutableStateOf<Map<String, Long>>(emptyMap())
    private var dislikeDeltas by mutableStateOf<Map<String, Long>>(emptyMap())

    val currentLike: LikeStatus
        get() = current?.id?.let { likeOverrides[it] } ?: accountState?.like ?: LikeStatus.None

    var actionMessage by mutableStateOf<String?>(null)

    private var loadJob: Job? = null

    private var pendingStart: VideoItem? = null





    private val known = HashMap<String, VideoItem>()

    var queue by mutableStateOf<List<VideoItem>>(emptyList())
        private set

    var musicQueue by mutableStateOf<List<VideoItem>>(emptyList())
        private set

    fun open(item: VideoItem, expand: Boolean = true) {
        // Opening anything by hand cancels a pending autoplay switch.
        stopNextCountdown()
        // Playing video over mobile data burns a plan fast. Audio-only is the sensible default
        // there, and the message says it happened and where to undo it.
        if (Connectivity.onMobile && AudioOnly.autoForMobile()) {
            actionMessage = I18n.t("ui_audio_only_mobile", "Audio only while on mobile data · change it in Settings")
        }
        if (isMusicMode) {
            // A video opened after music must not drag the rest of the album behind it: the
            // player's timeline is emptied so Up next and the notification start clean.
            musicQueue = emptyList()
            runCatching { controller?.clearMediaItems() }
        }
        isMusicMode = false
        AudioOnly.set(false)
        runCatching { applyVideoTrack() }
        if (expand) expanded = true
        if (current?.id == item.id && error == null) return
        known[item.id] = item
        show(item, startPlayback = true)
    }

    fun openMusic(item: VideoItem, expand: Boolean = true) {
        openMusicQueue(listOf(item), 0, expand)
    }

    



    fun openMusicQueue(items: List<VideoItem>, index: Int, expand: Boolean = true) {
        val item = items.getOrNull(index) ?: return
        isMusicMode = true
        // One item on the player's timeline, not the whole album. Putting the queue there made
        // setMediaItems resolve a stream for every track before prepare ran, so a tap waited on
        // the whole album and one unavailable track rejected the command and killed the tap.
        // The app's own musicQueue walks the album instead (see skipNext/skipPrevious).
        musicQueue = items.drop(index + 1).filter { it.id != item.id }
        if (expand) expanded = true
        items.forEach { known[it.id] = it }
        applyVideoTrack()
        // Tapping the track that is already playing must not restart it: the queue above is
        // still updated so next/previous follow the album that was tapped.
        if (current?.id == item.id && error == null) return
        show(item, startPlayback = true)
    }

    fun playNextMusic(item: VideoItem) {
        val player = controller ?: return
        known[item.id] = item
        if (current == null || player.mediaItemCount == 0) { openMusic(item, expand = false); return }
        player.addMediaItem(player.currentMediaItemIndex + 1, mediaItemFor(item))
        actionMessage = "Playing next"
        continueIfEnded(player)
    }

    




    private var openedAt = 0L
    private var warmedFor: String? = null

    /**
     * Warms the item that plays next, so a switch does not pay for its extraction. A tap on an
     * arbitrary feed item still extracts on demand, but the queue walk, the auto-advance and
     * the end of a track no longer do.
     */
    /**
     * The HDR merge waits on its own prefetch, so it runs after playback has started and then
     * refreshes the quality lists instead of holding up prepare().
     */
    private fun installHdrAfterStart(id: String) {
        scope.launch(Dispatchers.IO) {
            val info = StreamCache.get(id) ?: return@launch
            runCatching { HdrFormats.install(id, info) }
                .onSuccess { withContext(Dispatchers.Main.immediate) { refreshQualitiesAfterHdr(id) } }
        }
    }

    /** Re-reads the quality rows once the HDR renditions have been merged into the cache. */
    private fun refreshQualitiesAfterHdr(id: String) {
        if (current?.id != id) return
        val info = StreamCache.get(id) ?: return
        val d = details ?: return
        details = d.copy(
            qualities = StreamSelection.heights(info),
            hdrQualities = StreamSelection.hdrHeights(info),
        )
        refreshTracks()
    }

    private fun warmUpNext() {
        val ids = if (isMusicMode) {
            musicQueue.take(2).map { it.id }
        } else {
            buildList {
                queue.firstOrNull()?.let { add(it.id) }
                details?.related?.firstOrNull { !it.isShort && it.id != current?.id }?.let { add(it.id) }
            }.distinct()
        }
        if (ids.isEmpty()) return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // Two extra extractions leaving at the same instant as the one the user is waiting
            // for is exactly the wrong trade; the next item is not needed for a few seconds.
            kotlinx.coroutines.delay(WARM_DELAY_MS)
            ids.forEach { id -> runCatching { StreamCache.prefetch(id) } }
        }
    }

    private fun show(item: VideoItem, startPlayback: Boolean) {
        endHoldSpeed()
        openedAt = android.os.SystemClock.elapsedRealtime()
        warmedFor = null
        Log.i("RawaTubeTime", "open ${item.id}")
        if (startPlayback) Net.prewarmMediaConnection()
        current = item
        screenLocked = false
        // Record every play locally so Watch History works signed out too (#54).
        WatchHistory.record(item)
        if (isMusicMode) RecentMusic.record(item)
        details = null
        error = null
        firstFrameRendered = false
        videoAspect = 16f / 9f
        aspectFromFrames = false
        decodedHeight = null
        playingFormat = null
        loading = true
        sheet = null
        comments.clearFor(item.id)
        liveChat.stop()
        accountState = null
        inWatchLater = false
        audioOptions = emptyList()
        captionText = null
        speedPanelOpen = false
        // A new item starts fitted: the zoom was reset here but the aspect mode was not,
        // so a "fill" choice carried over to the next video.
        videoZoom = 1f
        aspectMode = VideoAspectMode.FIT
        portraitFullscreen = false
        if (item.localUri != null) {

            details = VideoDetails(
                item = item,
                description = "",
                likes = 0,
                dislikes = -1,
                subscribers = 0,
                related = emptyList(),
                playable = true,
                quality = null,
                qualities = emptyList(),
                aspect = null,
            )
            loading = false
            if (startPlayback) startPlayback(item)
            return
        }
        if (Account.signedIn) {
            scope.launch {
                // Six to eight requests used to leave together the moment a video opened, all
                // competing with the stream the user is waiting for. This one is not needed
                // until the like row is looked at, so it waits for playback to settle.
                kotlinx.coroutines.delay(SIDE_REQUEST_DELAY_MS)
                if (current?.id != item.id) return@launch
                runCatching { InnerTube.videoState(item.id) }
                    .onSuccess { if (current?.id == item.id) { accountState = it; originalLike = it.like } }
                    .onFailure { Log.w(TAG, "account state for ${item.id}", it) }
            }
        }
        loadJob?.cancel()
        val hdrWanted = !isMusicMode && QualityPreference.hdrEnabled
        loadJob = scope.launch {
            runCatching { YouTube.details(item.id, wantHdr = hdrWanted, waitForHdr = false) }
                .onSuccess { d ->
                    // A slow load for the previous video must not overwrite the video the
                    // user has since opened: the same guard the error path uses.
                    if (current?.id != item.id) return@onSuccess
                    Log.i("RawaTubeTime", "details +${android.os.SystemClock.elapsedRealtime() - openedAt}ms")
                    details = d
                    refreshTracks()

                    if (!aspectFromFrames) d.aspect?.let { videoAspect = it }


                    scope.launch {
                        kotlinx.coroutines.delay(SIDE_REQUEST_DELAY_MS)
                        if (current?.id == item.id) comments.load(item.id)
                    }
                    known[item.id] = d.item
                    d.related.forEach { known[it.id] = it }
                    if (!d.playable) error = "No playable stream was found for this video."
                    else if (startPlayback) {
                        startPlayback(d.item)
                        Log.i("RawaTubeTime", "play +${android.os.SystemClock.elapsedRealtime() - openedAt}ms")
                        if (hdrWanted) installHdrAfterStart(item.id)
                        // The wait the user sees on a switch is this extraction. Warm what
                        // plays next so the queue walk and the auto-advance are instant.
                        warmUpNext()
                    }

                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val dislikes = fetchDislikeCount(item.id)
                        // Compose state is written on the main thread, and the id is checked
                        // again there so a slow response for the previous video cannot land
                        // on the video the user has already switched to.
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                            if (current?.id == item.id && dislikes >= 0) {
                                details = details?.copy(dislikes = dislikes)
                            }
                        }
                    }
                }
                .onFailure { e ->
                    // Switching video cancels the previous load; that is not an error, and
                    // it must not paint a panel over the video the user just opened.
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.w(TAG, "details failed for ${item.id}", e)
                    if (current?.id == item.id) {
                        error = YouTube.friendlyError(e)
                        comments.load(item.id)
                    }
                }
            loading = false
        }
    }

    private fun mediaItemFor(item: VideoItem): MediaItem {
        val localUri = item.localUri
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.channel)
            .setArtworkUri(item.thumbnail?.toUri())
            .apply {
                if (localUri != null) {
                    setExtras(android.os.Bundle().apply { putString("local_uri", localUri) })
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(item.id)
            .setMediaMetadata(metadata)
            .apply {
                if (localUri != null) {


                    setRequestMetadata(
                        MediaItem.RequestMetadata.Builder().setMediaUri(localUri.toUri()).build(),
                    )
                }
            }
            .build()
    }

    private fun startPlayback(item: VideoItem) {
        val player = controller ?: run { pendingStart = item; return }

        // A song starts at the beginning: the saved position belongs to the video, and
        // resuming a song at the video's timestamp is what made music start mid-track.
        val startAt = if (isMusicMode) 0L else ResumeStore.startPosition(item.id)
        replaceCurrent(player, item, positionMs = startAt)
        player.play()
        if (selectedSubtitleLanguage != null) setSubtitleLanguage(selectedSubtitleLanguage)
        refreshTracks()
    }

    




    private fun replaceCurrent(player: MediaController, item: VideoItem, positionMs: Long) {
        if (player.mediaItemCount == 0) {
            player.setMediaItem(mediaItemFor(item), positionMs)
        } else {


            swapping = true
            try {
                // The index can move under us (a queue change, a session command). The insert
                // point is clamped, and the old item is removed only after the seek and only
                // when it is not the item we just added: removeMediaItem on a stale index
                // would otherwise remove the new one.
                val index = player.currentMediaItemIndex.coerceIn(0, player.mediaItemCount - 1)
                val insertIndex = (index + 1).coerceAtMost(player.mediaItemCount)
                player.addMediaItem(insertIndex, mediaItemFor(item))
                player.seekTo(insertIndex, positionMs)
                val oldIndex = player.currentMediaItemIndex - 1
                if (oldIndex in 0 until player.mediaItemCount &&
                    oldIndex != player.currentMediaItemIndex &&
                    player.getMediaItemAt(oldIndex).mediaId != item.id
                ) {
                    player.removeMediaItem(oldIndex)
                }
            } finally {
                swapping = false
            }
        }
        player.prepare()
    }


    fun playNext(item: VideoItem) {
        val player = controller ?: return
        known[item.id] = item
        if (current == null || player.mediaItemCount == 0) { open(item, expand = false); return }
        player.addMediaItem(player.currentMediaItemIndex + 1, mediaItemFor(item))
        actionMessage = "Playing next"
        continueIfEnded(player)
    }


    private fun continueIfEnded(player: MediaController) {
        if (player.playbackState == Player.STATE_ENDED && player.currentMediaItemIndex + 1 < player.mediaItemCount) {
            player.seekTo(player.currentMediaItemIndex + 1, 0L)
            player.play()
        }
    }

    fun addToQueue(item: VideoItem) {
        val player = controller ?: return
        known[item.id] = item
        if (current == null || player.mediaItemCount == 0) { open(item, expand = false); return }
        player.addMediaItem(mediaItemFor(item))
        actionMessage = "Added to queue"
        continueIfEnded(player)
    }


    fun playFromQueue(index: Int) {
        val player = controller ?: return
        player.seekTo(player.currentMediaItemIndex + 1 + index, 0L)
        player.play()
    }

    fun removeFromQueue(index: Int) {
        val player = controller ?: return
        player.removeMediaItem(player.currentMediaItemIndex + 1 + index)
    }

    fun clearQueue() {
        val player = controller ?: return
        val from = player.currentMediaItemIndex + 1
        if (from < player.mediaItemCount) player.removeMediaItems(from, player.mediaItemCount)
    }

    private fun rebuildQueue() {
        val player = controller ?: return
        val from = player.currentMediaItemIndex + 1
        queue = (from until player.mediaItemCount).map { i -> itemFor(player.getMediaItemAt(i)) }
    }

    private fun itemFor(media: MediaItem): VideoItem = known[media.mediaId] ?: VideoItem(
        id = media.mediaId,
        title = media.mediaMetadata.title?.toString().orEmpty(),
        channel = media.mediaMetadata.artist?.toString().orEmpty(),
        channelUrl = null,
        thumbnail = media.mediaMetadata.artworkUri?.toString(),
        avatar = null,
        durationSec = 0,
        views = -1,
        uploaded = null,
    ).also { known[media.mediaId] = it }

    private fun autoPlayNext() {
        val curr = current ?: return
        val currId = curr.id

        if (isMusicMode && musicQueue.isNotEmpty()) {
            skipNext()
            return
        }
        val relList = details?.related.orEmpty().filter { it.id != currId }

        val next = if (isMusicMode) {
            relList.firstOrNull { isMusicTrack(it) } ?: relList.firstOrNull()
        } else {
            relList.firstOrNull { it.channel.equals(curr.channel, ignoreCase = true) } ?: relList.firstOrNull()
        }
        if (next != null) {
            actionMessage = "Up next: ${next.title}"
            if (isMusicMode) openMusic(next, expand = expanded) else open(next, expand = expanded)
        } else {
            scope.launch {
                runCatching { YouTube.details(currId) }
                    .onSuccess { d ->
                        val list = d.related.filter { it.id != currId }
                        val rel = if (isMusicMode) {
                            list.firstOrNull { isMusicTrack(it) } ?: list.firstOrNull()
                        } else {
                            list.firstOrNull { it.channel.equals(curr.channel, ignoreCase = true) } ?: list.firstOrNull()
                        }
                        if (rel != null) {
                            actionMessage = "Up next: ${rel.title}"
                            if (isMusicMode) openMusic(rel, expand = expanded) else open(rel, expand = expanded)
                        }
                    }
            }
        }
    }


    private var swapping = false

    private fun onPlayerMovedTo(media: MediaItem) {
        val player = controller ?: return
        if (swapping || media.mediaId.isBlank()) return

        // In music mode the timeline is the album/playlist the user chose: pruning what is
        // behind the current index would make the notification's previous do nothing.
        if (!isMusicMode && player.currentMediaItemIndex > 0) {
            player.removeMediaItems(0, player.currentMediaItemIndex)
        }
        if (media.mediaId != current?.id) show(itemFor(media), startPlayback = false)
    }


    val segments: List<SponsorBlock.Segment>
        get() = current?.id?.let { SponsorBlock.forUi[it] }.orEmpty()


    val askSegment: SponsorBlock.Segment?
        get() = if (!SponsorBlock.enabled) null else segments.firstOrNull {
            it.action == SponsorBlock.Action.Button && positionMs in it.startMs until it.endMs - 500
        }

    fun skipSegment(segment: SponsorBlock.Segment) = seekTo(segment.endMs)

    fun undoSkip(skip: SponsorBlock.Skip) {
        if (skip.videoId == current?.id) seekTo(skip.segment.startMs)
        SponsorBlock.lastSkip = null
    }


    fun refreshAccountState() {
        val item = current ?: return
        accountState = null
        inWatchLater = false
        if (!Account.signedIn) return
        scope.launch {
            runCatching { InnerTube.videoState(item.id) }
                .onSuccess { if (current?.id == item.id) { accountState = it; originalLike = it.like } }
                .onFailure { Log.w(TAG, "account state for ${item.id}", it) }
        }
    }


    val displayLikes: Long
        get() {
            val base = details?.likes ?: return -1
            val delta = current?.id?.let { likeDeltas[it] } ?: 0L
            return (base + delta).coerceAtLeast(0)
        }

    val displayDislikes: Long
        get() {
            val base = details?.dislikes ?: return -1
            if (base < 0) return -1
            val delta = current?.id?.let { dislikeDeltas[it] } ?: 0L
            return (base + delta).coerceAtLeast(0)
        }

    private fun likeWeight(status: LikeStatus): Long = when (status) {
        LikeStatus.Like -> 1L
        LikeStatus.Dislike -> -1L
        LikeStatus.None -> 0L
    }

    private fun dislikeWeight(status: LikeStatus): Long = if (status == LikeStatus.Dislike) 1L else 0L

    /**
     * Tapping a thumb is optimistic for everyone, signed in or not. The visible count moves
     * immediately; the network call only decides whether the choice survives a restart.
     */
    fun setLike(target: LikeStatus) {
        val id = current?.id ?: return
        val before = currentLike
        val next = if (before == target) LikeStatus.None else target
        likeOverrides = likeOverrides + (id to next)
        likeDeltas = likeDeltas + (id to ((likeDeltas[id] ?: 0L) + likeWeight(next) - likeWeight(before)))
        dislikeDeltas = dislikeDeltas + (id to ((dislikeDeltas[id] ?: 0L) + dislikeWeight(next) - dislikeWeight(before)))
        actionMessage = when (next) {
            LikeStatus.Like -> I18n.t("ui_liked", "Liked")
            LikeStatus.Dislike -> I18n.t("ui_not_for_me", "Not for me")
            LikeStatus.None -> I18n.t("ui_rating_removed", "Rating removed")
        }

        if (!Account.signedIn) return
        val previousAccount = accountState
        accountState = previousAccount?.copy(like = next)
        scope.launch {
            runCatching { InnerTube.setLike(id, next) }
                .onFailure {
                    if (current?.id == id) {
                        likeOverrides = likeOverrides + (id to before)
                        likeDeltas = likeDeltas + (id to ((likeDeltas[id] ?: 0L) - likeWeight(next) + likeWeight(before)))
                        dislikeDeltas = dislikeDeltas + (id to ((dislikeDeltas[id] ?: 0L) - dislikeWeight(next) + dislikeWeight(before)))
                        accountState = previousAccount
                        actionMessage = "Couldn't update your like."
                    }
                }
        }
    }

    fun toggleLike() = setLike(LikeStatus.Like)

    fun toggleDislike() = setLike(LikeStatus.Dislike)

    fun toggleSubscribe() {
        val before = accountState ?: return
        val channelId = before.channelId
            ?: details?.item?.channelUrl?.substringAfter("/channel/", "")?.takeIf { it.startsWith("UC") }
            ?: return
        val subscribe = before.subscribed != true
        accountState = before.copy(subscribed = subscribe, channelId = channelId)
        scope.launch {
            runCatching { InnerTube.setSubscribed(channelId, subscribe) }
                .onFailure { accountState = before; actionMessage = "Couldn't update your subscription." }
        }
    }

    fun toggleWatchLater() {
        val id = current?.id ?: return
        val add = !inWatchLater
        inWatchLater = add
        scope.launch {
            runCatching { InnerTube.setInWatchLater(id, add) }
                .onSuccess { actionMessage = if (add) "Saved to Watch later" else "Removed from Watch later" }
                .onFailure { inWatchLater = !add; actionMessage = "Couldn't update Watch later."; Log.w(TAG, "watch later $id", it) }
        }
    }


    fun saveToWatchLater(video: VideoItem) {
        scope.launch {
            runCatching { InnerTube.setInWatchLater(video.id, true) }
                .onSuccess {
                    if (current?.id == video.id) inWatchLater = true
                    actionMessage = "Saved to Watch later"
                }
                .onFailure { actionMessage = "Couldn't save to Watch later."; Log.w(TAG, "watch later ${video.id}", it) }
        }
    }

    



    fun setQuality(height: Int?, preferHdr: Boolean = QualityPreference.hdr) {
        QualityPreference.set(height, preferHdr)
        val player = controller ?: return
        val item = details?.item ?: current ?: return

        // The service rebuilds the source from the exact rendition StreamSelection
        // picked. Forcing a min/max height here would filter that rendition out when
        // an HDR row falls back to a lower SDR height, leaving the player with no
        // video track at all.
        if (item.isLive) {
            details = details?.copy(quality = height?.let { "${it}p" } ?: "Live")
            return
        }

        val position = player.currentPosition
        val playWhenReady = player.playWhenReady
        replaceCurrent(player, item, position)
        player.playWhenReady = playWhenReady
        val info = StreamCache.get(item.id) ?: return
        val picked = StreamSelection.pick(info)
        playingHdr = picked.hdr
        RawaTubeApplication.notePlaybackHappened()
        details = details?.copy(
            quality = picked.playedHeight?.let { "${it}p${if (picked.hdr) " HDR" else ""}" },
        )
    }

    /** Refresh the audio-track list from the resolved stream info. */
    fun refreshTracks() {
        val id = current?.id ?: return
        val cached = StreamCache.get(id)
        if (cached != null) {
            syncAudioPreference(cached)
            audioOptions = StreamSelection.audioOptions(cached)
            if (selectedSubtitleLanguage != null) setSubtitleLanguage(selectedSubtitleLanguage)
            return
        }
        scope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching { StreamCache.getOrLoad(id) }.getOrNull()
            } ?: return@launch
            if (current?.id != id) return@launch
            syncAudioPreference(info)
            audioOptions = StreamSelection.audioOptions(info)
            if (selectedSubtitleLanguage != null) setSubtitleLanguage(selectedSubtitleLanguage)
        }
    }

    /** A saved language that this video does not offer falls back to Original, not silence. */
    private fun syncAudioPreference(info: org.schabi.newpipe.extractor.stream.StreamInfo) {
        val wanted = AudioTrackPreference.key ?: return
        val offered = StreamSelection.audioTracks(info)
        if (offered.none { it.key == wanted || wanted.startsWith(it.key) }) AudioTrackPreference.reset()
    }

    /**
     * Swap the audio rendition without losing the place. The service re-reads the persisted
     * preference when it builds the next media source.
     */
    fun setAudioTrack(option: AudioTrackOption?) {
        AudioTrackPreference.set(if (option == null || option.isOriginal) null else option.key, option?.label ?: "Original")
        val player = controller ?: return
        val item = details?.item ?: current ?: return
        val position = player.currentPosition
        val playWhenReady = player.playWhenReady
        replaceCurrent(player, item, position)
        player.playWhenReady = playWhenReady
        actionMessage = "Audio: ${option?.label ?: "Original"}"
    }

    var selectedSubtitleLanguage by mutableStateOf<String?>(null)
        private set

    private var activeCues by mutableStateOf<List<ParsedCue>>(emptyList())
    private var subtitleFetchJob: kotlinx.coroutines.Job? = null

    fun setSubtitleLanguage(code: String?, trackUrl: String? = null) {
        selectedSubtitleLanguage = code
        subtitleFetchJob?.cancel()
        val p = controller
        try {
            if (code == null) {
                p?.trackSelectionParameters = p?.trackSelectionParameters
                    ?.buildUpon()
                    ?.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    ?.build() ?: return
                activeCues = emptyList()
                captionText = null
                actionMessage = "Captions off"
                return
            } else {
                p?.trackSelectionParameters = p?.trackSelectionParameters
                    ?.buildUpon()
                    ?.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    ?.setPreferredTextLanguage(code)
                    ?.build() ?: return
                actionMessage = "Captions on"
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting subtitle language", e)
        }

        val videoId = current?.id ?: return
        val url = trackUrl ?: run {
            val info = StreamCache.get(videoId)
            info?.subtitles?.firstOrNull { it.languageTag == code }?.content
                ?: CaptionTracks.get(videoId)?.firstOrNull { it.languageTag == code }?.url
        }

        if (url != null) {
            subtitleFetchJob = scope.launch(Dispatchers.IO) {
                val cues = SubtitleParser.fetchAndParse(url)
                withContext(Dispatchers.Main) {
                    activeCues = cues
                    val pos = controller?.currentPosition ?: 0L
                    captionText = cues.firstOrNull { pos in it.startMs..it.endMs }?.text
                }
            }
        }
    }

    fun setCaptions(on: Boolean) {
        if (!on) {
            setSubtitleLanguage(null)
        } else {
            val videoId = current?.id
            val info = videoId?.let { StreamCache.get(it) }
            val firstCode = info?.subtitles?.firstOrNull { it.isUrl && it.content.isNotBlank() }?.languageTag
                ?: CaptionTracks.get(videoId.orEmpty())?.firstOrNull()?.languageTag
                ?: "en"
            setSubtitleLanguage(firstCode)
        }
    }


    fun retry() = current?.let { item -> StreamCache.invalidate(item.id); current = null; open(item) }

    fun togglePlay() {
        val player = controller ?: return
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }


    fun seekBy(deltaMs: Long): Long {
        val player = controller ?: return 0L
        val from = player.currentPosition
        seekTo(from + deltaMs)
        return positionMs - from
    }

    fun seekTo(ms: Long) {
        val player = controller ?: return
        val max = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = ms.coerceIn(0L, max)
        positionMs = target
        player.seekTo(target)
    }

    fun beginScrubDragging() {
        if (scrubDragging) return
        val player = controller
        resumePlayAfterScrub = player?.isPlaying == true
        if (resumePlayAfterScrub) player?.pause()
        scrubDragging = true
    }


    fun endScrubDragging(seekMs: Long? = null) {
        if (!scrubDragging) return
        val player = controller
        val resume = resumePlayAfterScrub
        resumePlayAfterScrub = false
        scrubDragging = false
        scrubPreviewMs = null
        if (seekMs != null) seekTo(seekMs)
        if (resume) player?.play()
    }


    fun beginHoldSpeed(): Boolean {
        val player = controller ?: return false
        if (scrubDragging || speedBeforeHold != null) return false
        if (!player.isPlaying) return false
        speedBeforeHold = player.playbackParameters.speed
        holdSpeedActive = true
        previewSpeed(2f)
        return true
    }

    fun endHoldSpeed() {
        val restore = speedBeforeHold ?: return
        speedBeforeHold = null
        holdSpeedActive = false
        previewSpeed(restore)
    }


    fun previewSpeed(value: Float) {
        val player = controller ?: return
        val s = PlaybackSpeed.snap(value)
        if (player.playbackParameters.speed != s) player.setPlaybackSpeed(s)
        speed = s
    }

    




    fun commitSpeed(value: Float) {
        previewSpeed(value)
        val s = PlaybackSpeed.snap(value)
        if (!PlaybackSpeed.remember) return
        if (PlaybackSpeed.isNormal(s) && !PlaybackSpeed.isNormal(PlaybackSpeed.saved)) PlaybackSpeed.setRemember(false, 1f)
        else PlaybackSpeed.save(s)
    }

    fun toggleRememberSpeed() = PlaybackSpeed.setRemember(!PlaybackSpeed.remember, speed)


    fun setAudioOnly(on: Boolean) {
        AudioOnly.set(on)
        applyVideoTrack()
    }

    




    fun setBackground(background: Boolean) {
        if (wantBackground == background) return
        wantBackground = background
        if (isMusicMode) return
        applyVideoTrack()
    }

    





    private var wantBackground = false


    private fun applyVideoTrack() {
        runCatching {
            // Music mode has nothing on screen, so the video track is switched off instead of
            // decoding frames nobody sees. The old early return here kept it running.
            val off = isMusicMode || AudioOnly.enabled || wantBackground
            val player = controller ?: return
            if (player.trackSelectionParameters.disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_VIDEO) == off) return
            Log.i(
                TAG,
                if (off) {
                    "video off (${when { isMusicMode -> "music"; AudioOnly.enabled -> "audio only"; else -> "background" }})"
                } else {
                    "video on"
                },
            )
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, off)
                .build()
        }
    }

    fun close() {
        loadJob?.cancel()
        controller?.run { stop(); clearMediaItems() }
        queue = emptyList()
        expanded = false
        fullscreen = false
        portraitFullscreen = false
        sheet = null
        current = null
        details = null
        error = null
        loading = false
    }

    




    internal fun onConnected() {
        syncFromPlayer()
        applyVideoTrack()
        controller?.videoSize?.let(::takeVideoSize)
        pendingStart?.let { pendingStart = null; startPlayback(it); return }
        val player = controller ?: return
        rebuildQueue()
        val playing = player.currentMediaItem ?: return
        if (current != null || playing.mediaId.isBlank()) return
        val meta = playing.mediaMetadata
        val item = VideoItem(
            id = playing.mediaId,
            title = meta.title?.toString().orEmpty(),
            channel = meta.artist?.toString().orEmpty(),
            channelUrl = null,
            thumbnail = meta.artworkUri?.toString(),
            avatar = null,
            durationSec = player.duration.takeIf { it > 0 }?.div(1000) ?: 0L,
            views = -1,
            uploaded = null,
        )
        current = item
        loadJob = scope.launch {
            runCatching { YouTube.details(item.id) }.onSuccess { details = it; current = it.item; refreshTracks() }
        }
    }

    internal fun syncFromPlayer() {
        val player = controller ?: return
        isPlaying = player.isPlaying

        isBuffering = player.playbackState == Player.STATE_BUFFERING || StreamRecovery.recovering == current?.id
        positionMs = player.currentPosition.coerceAtLeast(0L)
        bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
        durationMs = player.duration.takeIf { it > 0 } ?: ((current?.durationSec ?: 0L) * 1000L)
        // Warm the next track once, just before this one ends, so the hand-off is not an
        // extraction. Prefetch is a no-op when the item is already cached.
        if (durationMs > 0 && durationMs - positionMs in 1..WARM_WINDOW_MS && warmedFor != current?.id) {
            warmedFor = current?.id
            warmUpNext()
        }
        speed = player.playbackParameters.speed
        loopEnabled = player.repeatMode == Player.REPEAT_MODE_ONE

        if (selectedSubtitleLanguage != null && activeCues.isNotEmpty()) {
            val pos = positionMs
            // Writing the same text again still invalidates every reader of captionText, so
            // the caption row was rebuilt four times a second while nothing on screen moved.
            val cue = activeCues.firstOrNull { pos in it.startMs..it.endMs }?.text
            if (cue != captionText) captionText = cue
        } else if (selectedSubtitleLanguage == null) {
            captionText = null
        }
    }

    internal val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncFromPlayer()
            if (events.contains(Player.EVENT_TIMELINE_CHANGED) || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) rebuildQueue()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                val p = controller ?: return
                if (sleepAtEndOfVideo) {
                    // Sleep timer I18n.t("ui_end_of_video", "End of video") (#37): stop here, no autoplay.
                    sleepAtEndOfVideo = false
                    p.pause()
                    actionMessage = I18n.t("ui_sleep_ended", "Sleep timer ended")
                    return
                }
                if (p.repeatMode == Player.REPEAT_MODE_ONE) return
                // Media3 advances the timeline itself, so ENDED means the last item finished.
                // Seeking and playing here as well could advance twice, and it could start
                // playing again after a stop the user made by hand.
                if (p.currentMediaItemIndex + 1 < p.mediaItemCount) return
                if (p.playWhenReady && autoPlayEnabled) startNextCountdown()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem != null) onPlayerMovedTo(mediaItem)
            val lang = selectedSubtitleLanguage
            if (lang != null) {
                setSubtitleLanguage(lang)
            } else {
                captionText = null
                activeCues = emptyList()
            }
        }

        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
            val text = cueGroup.cues
                .mapNotNull { cue -> cue.text?.toString()?.takeIf { it.isNotBlank() } }
                .joinToString("\n")
            if (text.isNotBlank()) {
                captionText = text
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) = takeVideoSize(videoSize)

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            val vs = controller?.videoSize ?: return
            if (vs.width <= 0 || vs.height <= 0) return
            val w = (vs.width * vs.pixelWidthHeightRatio).roundToInt()
            describeFormat(w, vs.height)
        }

        override fun onRenderedFirstFrame() {
            Log.i("RawaTubeTime", "first frame +${android.os.SystemClock.elapsedRealtime() - openedAt}ms")
            firstFrameRendered = true
            // A recovery that succeeded must take its error panel with it, or the message
            // sits over a video that is already playing.
            if (error != null) error = null
        }

        override fun onPlayerError(e: PlaybackException) {
            val status = (e.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
            Log.w(TAG, "playback error ${e.errorCodeName}${status?.let { " (HTTP $it)" } ?: ""} for ${current?.id}", e)

            if (e.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && StreamRecovery.recovering == current?.id) return
            error = when (e.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    I18n.t("ui_err_connection_lost", "Lost the connection. Check your network and try again.")
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                    I18n.t("ui_err_stream_refused", "YouTube refused the stream. Try again.")
                else -> I18n.t("ui_err_cant_play", "This video couldn't be played.")
            }
        }
    }

    private fun takeVideoSize(videoSize: VideoSize) {
        if (videoSize.width <= 0 || videoSize.height <= 0) return
        videoAspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
        aspectFromFrames = true

        val w = (videoSize.width * videoSize.pixelWidthHeightRatio).roundToInt()
        describeFormat(w, videoSize.height)
    }


    private fun describeFormat(width: Int, height: Int) {
        val tier = qualityTier(width, height)
        if (decodedHeight != tier) {
            Log.i("RawaTubeTime", "now ${tier}p (${width}×${height}) at +${android.os.SystemClock.elapsedRealtime() - openedAt}ms")
        }
        decodedHeight = tier
        val formats = controller?.currentTracks?.groups.orEmpty()
            .filter { it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO }
            .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it) } }
        val format = formats.firstOrNull { it.height == height }
        if (format == null) {
            playingFormat = "${tier}p"
            return
        }
        run {
            val codec = when {
                format.codecs?.startsWith("avc") == true -> "H.264"
                format.codecs?.startsWith("vp9") == true || format.codecs?.startsWith("vp09") == true -> "VP9"
                format.codecs?.startsWith("av01") == true -> "AV1"
                else -> format.codecs ?: format.sampleMimeType ?: "?"
            }
            val auto = if (formats.size > 1) "Auto" else null
            val labelTier = qualityTier(format.width, format.height)
            val codecText = format.codecs?.lowercase(java.util.Locale.US).orEmpty()
            val hdr = format.colorInfo?.let {
                it.colorTransfer == C.COLOR_TRANSFER_ST2084 || it.colorTransfer == C.COLOR_TRANSFER_HLG ||
                    it.hdrStaticInfo != null
            } == true || codecText.contains("vp09.02") || codecText.contains("vp9.2") ||
                (codecText.startsWith("av01") &&
                    (codecText.split('.').getOrNull(3)?.take(2)?.toIntOrNull() ?: 0) >= 10)
            playingFormat = listOfNotNull(
                auto,
                "${labelTier}p",
                if (hdr) "HDR" else null,
                codec,
                format.id?.substringAfterLast(":")?.let { "itag $it" },
            ).joinToString(" · ")
        }
    }
}

/**
 * Holds [PlayerState] for the lifetime of the activity instead of a composition.
 * Rotation used to build a brand-new PlayerState (and drop its scope) while the
 * MediaController was still attached to the old one; a ViewModel keeps the same
 * instance across configuration changes, which is what the rest of the app assumes.
 */
class PlayerViewModel : androidx.lifecycle.ViewModel() {
    val player: PlayerState = PlayerState(viewModelScope)
}

@Composable
fun rememberPlayerState(): PlayerState {
    val context = LocalContext.current
    val state = androidx.lifecycle.viewmodel.compose.viewModel<PlayerViewModel>().player
    DisposableEffect(context) {
        // The bind used to be delayed 300 ms to keep it off the first frame. A delayed bind
        // that is cancelled by a dispose inside those 300 ms leaves the app with no controller
        // for the rest of its life, and nothing plays. Bind now, and keep pendingStart for a
        // play request that arrives before the controller is ready.
        var released = false
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val pending = MediaController.Builder(context, token).buildAsync()
        pending.addListener({
            if (released) return@addListener
            runCatching { pending.get() }.getOrNull()?.let { controller ->
                state.controller = controller
                controller.addListener(state.listener)
                state.onConnected()
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            released = true
            state.controller?.removeListener(state.listener)
            MediaController.releaseFuture(pending)
            state.controller = null
        }
    }

    LaunchedEffect(state.isPlaying) {
        while (isActive && state.isPlaying) {
            state.syncFromPlayer()
            delay(250)
        }
    }
    return state
}

enum class PlayerSheet { Quality, Comments, Queue, Settings, Speed, Audio, Subtitles }

/** How the video surface is fitted into its box. STRETCH distorts to fill (#47). */
enum class VideoAspectMode { FIT, FILL, STRETCH }

private const val TAG = "RawaTube"
