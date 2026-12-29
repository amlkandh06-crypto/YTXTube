package com.rawatube.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    internal var playerHolder: PlayerState? = null
    internal var shortsPlayerHolder: androidx.media3.exoplayer.ExoPlayer? = null
    internal var pipController: PipController? = null
    internal var intentHandler: ((Intent) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Pin the system-bar icon colours to the APP theme from the start.
        // The default edge-to-edge style follows the PHONE's night mode, so
        // on a light-system phone running the app in dark mode the window
        // style fights the theme and the status icons flip dark (invisible)
        // after events like returning from landscape video.
        val darkBars = when (ThemeSettings.mode) {
            "dark", "amoled" -> true
            "light" -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
        val barStyle = if (darkBars) {
            androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            androidx.activity.SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            )
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        // Neither the top refresh rate nor the HDR colour mode is pinned at launch any
        // more: both are switched per playback (see applyPlaybackDisplayMode). A 120 Hz
        // panel used to run at 120 Hz on every static screen.
        applyPlaybackDisplayMode(playing = false, hdr = false)

        // The notification permission is asked for the first time something actually
        // needs it (first playback or download), not before the user has done anything.
        setContent {
            RawaTubeTheme {
                // The window background was a fixed colour in themes.xml, so with any theme
                // but the default there was a wrong-coloured frame before Compose drew. Keep
                // it on the theme surface instead.
                val window = (LocalView.current.context as? Activity)?.window
                // Read in the composition: SideEffect's lambda is not a composable scope.
                val surfaceColor = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect {
                    window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(surfaceColor))
                }
                RawaTubeApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyPlaybackDisplayMode(lastPlaying, lastHdr)
    }

    private var lastPlaying = false
    private var lastHdr = false
    private var askedForNotifications = false

    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /**
     * API 24-28 need WRITE_EXTERNAL_STORAGE before a finished download can be copied
     * into Download/. Newer versions publish through MediaStore and need nothing.
     */
    internal fun ensureLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT > 28) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching { storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
    }

    /** Asks once, the first time a notification would actually be posted. */
    internal fun ensureNotificationPermission() {
        if (askedForNotifications) return
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        askedForNotifications = true
        runCatching { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    /** Called while a video is on screen: high refresh rate and HDR only then. */
    internal fun applyPlaybackDisplayMode(playing: Boolean, hdr: Boolean) {
        lastPlaying = playing
        lastHdr = hdr
        setHighestRefreshRate(playing)
        setHdrOutput(playing && hdr)
    }

    override fun onPause() {
        super.onPause()
        shortsPlayerHolder?.pause()
    }

    override fun onStop() {
        super.onStop()
        shortsPlayerHolder?.pause()
    }

    override fun onDestroy() {
        // Leave the panel in its normal mode: a window that dies while pinned to a high
        // refresh rate or an HDR colour mode can leave the next activity flickering.
        runCatching {
            applyPlaybackDisplayMode(playing = false, hdr = false)
            // Window#setColorMode is API 26; below that there is no HDR colour mode to reset.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                window.colorMode = android.content.pm.ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!PipSettings.enabled) return
        val sp = shortsPlayerHolder
        if (sp != null && sp.isPlaying) {
            // Shorts should not enter PiP or play in background
            sp.pause()
            return
        }
        val pip = pipController ?: return
        if (!pip.supported) return
        val p = playerHolder
        if (p != null && p.isPlaying && !p.isMusicMode) {
            pip.enter(p.videoAspect.takeIf { it > 0 } ?: (16f / 9f))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentHandler?.invoke(intent)
    }

    private fun setHighestRefreshRate(playing: Boolean) {
        runCatching {
            if (!playing) {
                // 0 = the system's default mode, which is where the panel should sit
                // whenever nothing is playing.
                val lp = window.attributes
                lp.preferredDisplayModeId = 0
                window.attributes = lp
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val disp = display ?: return
                val currentMode = disp.mode
                val modes = disp.supportedModes
                val bestMode = modes
                    .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                    .maxByOrNull { it.refreshRate }
                    ?: modes.maxByOrNull { it.refreshRate }
                if (bestMode != null) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = bestMode.modeId
                    lp.preferredRefreshRate = bestMode.refreshRate
                    window.attributes = lp
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                @Suppress("DEPRECATION")
                val disp = windowManager.defaultDisplay ?: return
                val currentMode = disp.mode
                val modes = disp.supportedModes
                val bestMode = modes
                    .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                    .maxByOrNull { it.refreshRate }
                    ?: modes.maxByOrNull { it.refreshRate }
                if (bestMode != null) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = bestMode.modeId
                    window.attributes = lp
                }
            }
        }
    }

    /**
     * HDR video only reaches the panel when the window opts into the HDR color mode.
     * Without this the compositor tone-maps 10-bit BT.2020 frames back to SDR.
     */
    private fun setHdrOutput(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            // Context#getDisplay is API 30; below that the window manager owns the display.
            @Suppress("DEPRECATION")
            val disp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display
                else windowManager.defaultDisplay
            val canDoHdr = disp.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true
            window.colorMode = if (enabled && canDoHdr) {
                android.content.pm.ActivityInfo.COLOR_MODE_HDR
            } else {
                android.content.pm.ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
    }
}

enum class Tab(val defaultLabel: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("Home", Icons.Outlined.Home, Icons.Rounded.Home),
    Music("Music", Icons.Outlined.MusicNote, Icons.Rounded.MusicNote),
    Shorts("Shorts", Icons.Outlined.PlayCircle, Icons.Rounded.PlayCircle),
    Library("Library", Icons.Outlined.VideoLibrary, Icons.Rounded.VideoLibrary),
    Downloads("Saved", Icons.Outlined.Download, Icons.Rounded.Download);

    val label: String
        get() = when (this) {
            Home -> I18n.t("tab_home", defaultLabel)
            Music -> I18n.t("tab_music", defaultLabel)
            Shorts -> I18n.t("tab_shorts", defaultLabel)
            Library -> I18n.t("tab_library", defaultLabel)
            Downloads -> I18n.t("tab_downloads", defaultLabel)
        }
}


private val NavHeight = 64.dp
private val NavWidth = 368.dp
private val NavLift = 10.dp
private val MiniWidth = 368.dp
private val MiniGap = 8.dp

@Composable
fun RawaTubeApp() {
    val c = MaterialTheme.colorScheme
    val player = rememberPlayerState()
    val scope = rememberCoroutineScope()
    val search = remember { SearchState(scope) }
    val lib = remember { LibraryData(scope) }
    var signingIn by remember { mutableStateOf(false) }
    var openSettings by remember { mutableStateOf(false) }
    var openPlaylist by remember { mutableStateOf<PlaylistRef?>(null) }
    var openChannel by remember { mutableStateOf<String?>(null) }
    var shortsEntry by remember { mutableStateOf<VideoItem?>(null) }
    var openAllSubscriptions by remember { mutableStateOf(false) }
    var openSearch by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var isShortsCommentsOpen by remember { mutableStateOf(false) }
    // Tabs that are not on screen leave the composition to save memory; this holder keeps
    // their saveable state (scroll positions, filter chips) so they come back as they were.
    val tabState = rememberSaveableStateHolder()


    // Entering Shorts pauses playback; leaving it resumes only if Shorts was the reason it
    // stopped, so a pause the user made by hand stays paused. The check lives in
    // resumeAfterShorts itself (the pausedForShorts flag), so it runs on every exit
    // including the music tab, where the old music-mode condition skipped it.
    LaunchedEffect(tab) {
        if (tab == Tab.Shorts) player.pauseForShorts() else player.resumeAfterShorts()
    }
    LaunchedEffect(ShortsSuggestionSettings.enabled) {
        if (!ShortsSuggestionSettings.enabled && tab == Tab.Shorts) tab = Tab.Home
    }
    LaunchedEffect(openSearch) { if (openSearch) search.reset() }

    var channelState by remember { mutableStateOf<ChannelState?>(null) }
    val playlistFeed = remember(openPlaylist?.id) { openPlaylist?.let { lib.playlistFeed(it.id) } }
    val appFlipRotation = remember { androidx.compose.animation.core.Animatable(0f) }
    val appContext = LocalContext.current

    // One offline message for the whole app. Without this a dropped connection showed up as
    // whatever network error string the screen that happened to be loading produced.
    var offline by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val cm = appContext.getSystemService(android.net.ConnectivityManager::class.java)
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { offline = false }
            override fun onLost(network: android.net.Network) { offline = true }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(callback) } }
    }

    // In-app self-update was removed with the original developer's repo: it downloaded
    // releases from his GitHub. It comes back when RawaTube has a release repo of its own.
    // Warm the Shorts feed + the first few stream extractions in the
    // background so opening the Shorts tab is instant instead of waiting on
    // feed requests and per-Short extraction.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2_000)
        runCatching {
            val page = InnerTube.shorts()
            if (page.videos.isNotEmpty()) {
                ShortsWarmCache.store(page)
                StreamCache.prefetchAll(page.videos.take(3).map { it.id })
            }
        }
    }
    // TV: a D-pad remote is dead until something holds focus, and focus is
    // lost whenever the focused screen leaves composition. Give the bottom
    // bar focus on every tab change so the remote always has a starting
    // point — from the bar, spatial navigation reaches search, cards, rows.
    val tvBarFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(tab) {
        if (TvMode.isTv) {
            kotlinx.coroutines.delay(80)
            runCatching { tvBarFocus.requestFocus() }
        }
    }

    val scrollToTop = remember { mutableStateMapOf<Tab, Int>() }
    val reduced = rememberReducedMotion()
    val morph = remember { PlayerMorph(scope) { expanded -> player.expanded = expanded } }
    var miniOffsetX by remember { mutableFloatStateOf(0f) }
    var miniOffsetY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(player.current?.id) {
        miniOffsetX = 0f
        miniOffsetY = 0f
    }


    val pageBackdrop = rememberLayerBackdrop()
    val playerBackdrop = rememberLayerBackdrop()
    val glassBackdrop = rememberCombinedBackdrop(pageBackdrop, playerBackdrop)



    val rootView = LocalView.current
    DisposableEffect(player.isPlaying) {
        rootView.keepScreenOn = player.isPlaying
        onDispose { rootView.keepScreenOn = false }
    }




    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(player.expanded) {
        if (player.expanded) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }


    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> player.setBackground(true)
                androidx.lifecycle.Lifecycle.Event.ON_START -> player.setBackground(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val stackBottom = navBottom.coerceAtLeast(8.dp) +
        if (WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding() > 0.dp) 10.dp else 0.dp

    val navTop = stackBottom + NavLift + NavHeight
    var optionsFor by remember { mutableStateOf<VideoItem?>(null) }
    var downloadNotice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(downloadNotice) {
        if (downloadNotice != null) {
            kotlinx.coroutines.delay(4000)
            downloadNotice = null
        }
    }
    val hasMini = player.current != null

    val contentPadding = if (TvMode.isTv) {
        // TV navigates from a right-side rail instead of the bottom bar.
        PaddingValues(end = 92.dp, bottom = (if (hasMini) MiniHeight + MiniGap else 0.dp) + 24.dp)
    } else {
        PaddingValues(
            bottom = navTop + (if (hasMini) MiniHeight + MiniGap else 0.dp) + 16.dp,
        )
    }


    // LocalActivity is the supported way to reach the host activity; casting the context
    // is what lint's ContextCastToActivity warns about.
    val activity = androidx.activity.compose.LocalActivity.current
        ?: error("RawaTubeApp must be hosted by an Activity")
    val mainActivity = activity as? MainActivity
    val orientation = rememberOrientationController(activity)
    val playerOpen = player.current != null && player.expanded

    orientation.Bind(playerOpen && !AudioOnly.enabled && !player.isMusicMode)
    val pip = remember(activity) { PipController(activity as ComponentActivity) }

    SideEffect {
        mainActivity?.playerHolder = player
        mainActivity?.pipController = pip
    }

    val isVideoPlaying = player.isPlaying && !player.isMusicMode

    // Display mode (refresh rate + HDR colour mode) follows playback instead of being
    // pinned for the whole session, and the notification permission is asked for the
    // first time something is actually playing. Keyed so it runs when one of these
    // changes, not on every recomposition of the app shell.
    LaunchedEffect(isVideoPlaying, player.playingHdr, player.current?.id) {
        mainActivity?.applyPlaybackDisplayMode(playing = isVideoPlaying, hdr = player.playingHdr)
        if (player.current != null) mainActivity?.ensureNotificationPermission()
    }
    val isShortsPlaying = (tab == Tab.Shorts || shortsEntry != null) && mainActivity?.shortsPlayerHolder?.isPlaying == true

    LaunchedEffect(isVideoPlaying, isShortsPlaying, player.videoAspect) {
        if (isShortsPlaying) {
            pip.updateAutoPip(true, 9f / 16f)
        } else if (isVideoPlaying) {
            pip.updateAutoPip(true, player.videoAspect.takeIf { it > 0 } ?: (16f / 9f))
        } else {
            pip.updateAutoPip(false)
        }
    }

    fun handleIntent(inIntent: Intent?) {
        val target = parseIncomingIntent(inIntent) ?: return
        if (target.isShort) {
            shortsEntry = VideoItem(
                id = target.videoId,
                title = "",
                channel = "",
                channelUrl = null,
                thumbnail = "https://i.ytimg.com/vi/${target.videoId}/hqdefault.jpg",
                avatar = null,
                durationSec = 0L,
                views = 0L,
                uploaded = null,
            )
        } else {
            player.open(
                VideoItem(
                    id = target.videoId,
                    title = "",
                    channel = "",
                    channelUrl = null,
                    thumbnail = "https://i.ytimg.com/vi/${target.videoId}/hqdefault.jpg",
                    avatar = null,
                    durationSec = 0L,
                    views = 0L,
                    uploaded = null,
                )
            )
            player.expanded = true
        }
    }

    DisposableEffect(mainActivity) {
        mainActivity?.intentHandler = { handleIntent(it) }
        handleIntent(mainActivity?.intent)
        onDispose { mainActivity?.intentHandler = null }
    }

    pip.Bind(onClosed = { player.controller?.pause() })
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isTabletOrTv = TvMode.isTv || LocalConfiguration.current.smallestScreenWidthDp >= 600

    val fullscreenBeforePip = remember { mutableStateOf(false) }
    // Fixed-landscape devices (car head units, #50) cannot rotate to portrait,
    // so the automatic landscape fullscreen would instantly re-engage after
    // every exit and Minimize would look dead. Once the user leaves the
    // automatic fullscreen, suppress it until they ask for fullscreen again
    // or open another video.
    var autoFullscreenSuppressed by remember { mutableStateOf(false) }
    LaunchedEffect(player.current?.id) { autoFullscreenSuppressed = false }
    // TV: a video opens straight into the fullscreen player, like YouTube
    // TV. The inline expanded player never received D-pad focus on TV, so
    // opening a video from Home looked like nothing played.
    LaunchedEffect(player.current?.id, playerOpen) {
        if (TvMode.isTv && playerOpen && !player.isMusicMode) player.fullscreen = true
    }
    val showFullscreen = if (pip.active) fullscreenBeforePip.value
        else if (isTabletOrTv) (playerOpen && (player.fullscreen || player.portraitFullscreen) && !player.isMusicMode)
        else (playerOpen && ((landscape && !autoFullscreenSuppressed) || player.fullscreen || player.portraitFullscreen) && !player.isMusicMode)
    SideEffect { if (!pip.active) fullscreenBeforePip.value = showFullscreen }
    LaunchedEffect(showFullscreen) { player.fullscreen = showFullscreen }
    SystemBarsHidden(showFullscreen)

    fun exitFullscreen() {
        player.portraitFullscreen = false
        player.fullscreen = false
        // TV has no inline player page to fall back to — leaving the
        // fullscreen player closes it and returns to browsing.
        player.expanded = !TvMode.isTv
        if (landscape) autoFullscreenSuppressed = true
        orientation.exitFullscreen()
    }

    fun minimizeFromFullscreen() {
        // Minimize (#50): leave fullscreen AND collapse to the mini player so
        // the user can keep browsing while playback continues.
        player.portraitFullscreen = false
        player.fullscreen = false
        if (landscape) autoFullscreenSuppressed = true
        orientation.exitFullscreen()
        player.expanded = false
    }

    fun toggleFullscreen() {
        when {
            showFullscreen -> exitFullscreen()
            // A vertical video fills the portrait screen instead of being letterboxed in landscape.
            player.portraitVideo -> { autoFullscreenSuppressed = false; player.portraitFullscreen = true }
            isTabletOrTv -> { autoFullscreenSuppressed = false; player.fullscreen = true }
            else -> { autoFullscreenSuppressed = false; orientation.enterFullscreen() }
        }
    }

    AppBackHandlers(
        showFullscreen = showFullscreen,
        playerExpanded = player.expanded,
        openSettings = openSettings,
        openAllSubscriptions = openAllSubscriptions,
        openChannel = openChannel,
        openPlaylist = openPlaylist,
        openSearch = openSearch,
        signingIn = signingIn,
        shortsEntry = shortsEntry,
        updateVisible = false,
        playerSheetOpen = player.sheet != null,
        tab = tab,
        isVideoPlaying = isVideoPlaying,
        videoAspect = player.videoAspect.takeIf { it > 0 } ?: (16f / 9f),
        pipSupported = pip.supported,
        onExitFullscreen = { exitFullscreen() },
        onCollapsePlayer = { player.expanded = false },
        onCloseSettings = { openSettings = false },
        onCloseAllSubscriptions = { openAllSubscriptions = false },
        onCloseTab = {
            if (tab == Tab.Shorts && isShortsPlaying && pip.supported) {
                if (!pip.enter(9f / 16f)) tab = Tab.Home
            } else {
                tab = Tab.Home
            }
        },
        onCloseSearch = { openSearch = false },
        onClosePlaylist = { openPlaylist = null },
        onCloseSignIn = { signingIn = false },
        onCloseChannel = { openChannel = null },
        onCloseShortsEntry = {
            mainActivity?.shortsPlayerHolder?.pause()
            shortsEntry = null
        },
        onDismissUpdate = { },
        onClosePlayerSheet = { player.sheet = null },
        onEnterPip = { aspect -> pip.enter(aspect) },
        onLeaveApp = {
            mainActivity?.shortsPlayerHolder?.pause()
            pip.updateAutoPip(false)
            activity.moveTaskToBack(true)
        },
    )

    val density = LocalDensity.current



    LaunchedEffect(player.expanded, player.current?.id) {
        if (player.current == null) morph.progress.snapTo(0f) else morph.animateTo(player.expanded, reduced)
    }
    val showPlayer by remember {

        derivedStateOf { player.current != null && (player.expanded || morph.dragging || morph.progress.isRunning || morph.progress.value > 0f) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.surface)) {

        val stageAspect = player.stageAspect
        val stageTopPx = with(density) {
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx()
        }
        val isLiquidMini = player.isMusicMode || MiniPlayerSettings.useLiquidMiniPlayer
        val geometry = remember(constraints.maxWidth, constraints.maxHeight, stackBottom, density, stageAspect, stageTopPx, miniOffsetX, miniOffsetY, isLiquidMini) {
            with(density) {
                val w = constraints.maxWidth.toFloat()
                val h = constraints.maxHeight.toFloat()
                val miniBottom = h - (navTop + MiniGap).toPx()
                val side = StageSideGap.toPx()
                val stageTop = stageTopPx
                val stage = Rect(side, stageTop, w - side, stageTop + (w - 2 * side) / stageAspect)

                if (isLiquidMini) {
                    val miniW = minOf(w - 32.dp.toPx(), MiniWidth.toPx())
                    val miniLeft = (w - miniW) / 2f
                    val miniCard = Rect(miniLeft, miniBottom - MiniHeight.toPx(), miniLeft + miniW, miniBottom)
                    val thumb = Rect(
                        Offset(miniCard.left + MiniThumbStart.toPx(), miniCard.top + (MiniHeight - MiniThumbHeight).toPx() / 2f),
                        Size(MiniThumbWidth.toPx(), MiniThumbHeight.toPx()),
                    )
                    MorphGeometry(
                        screen = Size(w, h),
                        miniCard = miniCard,
                        miniThumb = thumb,
                        stage = stage,
                        miniRadius = MiniRadius.toPx(),
                        thumbRadius = MiniThumbRadius.toPx(),
                        stageRadius = StageRadius.toPx(),
                    )
                } else {
                    val cardWidth = 200.dp.toPx().coerceAtMost(w - 32.dp.toPx())
                    val cardHeight = cardWidth * 9f / 16f
                    val cardRight = w - 16.dp.toPx()
                    val baseCard = Rect(cardRight - cardWidth, miniBottom - cardHeight, cardRight, miniBottom)
                    val miniCard = baseCard.translate(miniOffsetX, miniOffsetY)
                    MorphGeometry(
                        screen = Size(w, h),
                        miniCard = miniCard,
                        miniThumb = miniCard,
                        stage = stage,
                        miniRadius = 12.dp.toPx(),
                        thumbRadius = 12.dp.toPx(),
                        stageRadius = StageRadius.toPx(),
                    )
                }
            }
        }
        SideEffect { morph.geometry = geometry }



        val sharedSurface = remember(player) {
            androidx.compose.runtime.movableContentOf { m: Modifier -> VideoSurface(player.controller, m) }
        }
        CompositionLocalProvider(
            LocalVideoSurface provides if (pip.active) NoVideoSurface else sharedSurface,
            LocalPictureInPicture provides pip,
            LocalVideoMenu provides { optionsFor = it },
            LocalChannelOpener provides { url ->

                player.expanded = false
                if (channelState?.url != url) channelState = ChannelState(url, scope)
                openChannel = url
            },
        ) {
        Box(
            Modifier
                .fillMaxSize()
                .glassSource(pageBackdrop)
                .background(c.surface)
                .graphicsLayer {
                    rotationY = appFlipRotation.value
                    cameraDistance = 16f
                }
        ) {
        // A tab that leaves the screen is disposed instead of being stacked in memory; its
        // saveable state goes to tabState and comes back when it returns, so Home, Library
        // and Downloads keep their scroll position. Music stays composed even when hidden
        // because MusicFeedState is not saveable and it owns the audio state.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = if (TvMode.isTv) 1280.dp else Dp.Unspecified)
                .fillMaxHeight(),
        ) {
            // Every tab used to enter the same way, with no sense of which way the bar was
            // moving. A tab to the right now comes in from the right, and the one leaving
            // goes out the other side, so the movement follows the order of the bar.
            val tabOrder = listOf(Tab.Home, Tab.Music, Tab.Library, Tab.Downloads)
            var previousTab by remember { mutableStateOf(tab) }
            // Keyed on the tab, so it is decided once per change: remembering the previous
            // tab afterwards must not flip the direction while the fade is still running.
            val tabDirection = remember(tab) {
                if (tabOrder.indexOf(tab) >= tabOrder.indexOf(previousTab)) 1f else -1f
            }
            LaunchedEffect(tab) { previousTab = tab }
            tabOrder.forEach { t ->
                val selected = tab == t
                val tabAlpha by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = tween(if (reduced) 0 else 180, easing = Motion.Emphasized),
                    label = "tabAlpha",
                )
                if (selected || t == Tab.Music) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = tabAlpha
                                translationX = (1f - tabAlpha) * tabDirection * 28.dp.toPx() *
                                    (if (selected) 1f else -1f)
                            },
                    ) {
                        tabState.SaveableStateProvider(t.name) {
                            when (t) {
                                Tab.Home -> HomeScreen(
                                    lib, contentPadding, onOpen = player::open, onSearch = { openSearch = true },
                                    onSignIn = { signingIn = true }, onAccount = { openSettings = true },
                                    onOpenShorts = { item -> shortsEntry = item },
                                    scrollToTop = scrollToTop[Tab.Home] ?: 0,
                                )
                                Tab.Music -> MusicScreen(
                                    lib, contentPadding, onOpen = player::openMusic, onSearch = { openSearch = true },
                                    onAccount = { openSettings = true },
                                    onPlayNext = player::playNextMusic,
                                    onOpenQueue = { items, index -> player.openMusicQueue(items, index) },
                                    scrollToTop = scrollToTop[Tab.Music] ?: 0,
                                )
                                Tab.Library -> LibraryScreen(
                                    lib, contentPadding, onOpen = player::open, onOpenPlaylist = { ref -> if (ref.id == "DL") tab = Tab.Downloads else openPlaylist = ref },
                                    onOpenShorts = { shortsEntry = it },
                                    onOpenChannel = { url ->
                                        player.expanded = false
                                        if (channelState?.url != url) channelState = ChannelState(url, scope)
                                        openChannel = url
                                    },
                                    onOpenAllSubscriptions = { openAllSubscriptions = true },
                                    onSearch = { openSearch = true },
                                    onSignIn = { signingIn = true }, onAccount = { openSettings = true },
                                    scrollToTop = scrollToTop[Tab.Library] ?: 0,
                                )
                                Tab.Downloads -> DownloadsScreen(
                                    contentPadding,
                                    onOpen = player::open,
                                    onOpenMusic = player::openMusic,
                                    onBrowse = { tab = Tab.Home },
                                    onBrowseMusic = { tab = Tab.Music },
                                    onSearch = { openSearch = true },
                                    onAccount = { openSettings = true },
                                    scrollToTop = scrollToTop[Tab.Downloads] ?: 0,
                                )
                                Tab.Shorts -> Unit
                            }
                        }
                    }
                }
            }
            // Shorts owns a player, so it is composed only while it is the selected tab.
            if (tab == Tab.Shorts) {
                ShortsScreen(
                    onBack = { tab = Tab.Home },
                    onSignIn = { signingIn = true },
                    onSearch = { openSearch = true },
                    bottomInset = navTop + 12.dp,
                    active = openChannel == null && !openSearch && !openSettings,
                    onOpenChannel = { url ->
                        player.expanded = false
                        if (channelState?.url != url) channelState = ChannelState(url, scope)
                        openChannel = url
                    },
                    onCommentsOpenChange = { isShortsCommentsOpen = it },
                )
            }
        }

        AnimatedVisibility(
            visible = openSearch,
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            SearchScreen(
                search,
                contentPadding,
                onBack = { openSearch = false },
                onOpen = player::open,
            )
        }


        AnimatedVisibility(
            visible = openPlaylist != null,
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            val pl = openPlaylist
            val feed = playlistFeed
            if (pl != null && feed != null) {
                PlaylistScreen(
                    pl, feed, contentPadding,
                    onBack = { openPlaylist = null },
                    onOpen = { video ->
                        if (pl.id == "MDL") player.openMusic(video)
                        else player.open(video)
                    },
                    channelAvatarSeed = lib.channels.associate { it.id to it.avatar },
                )
            }
        }


        AnimatedVisibility(
            visible = openAllSubscriptions,
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            AllSubscriptionsScreen(
                channels = lib.channels,
                contentPadding = contentPadding,
                onBack = { openAllSubscriptions = false },
            )
        }


        AnimatedVisibility(
            visible = openChannel != null,
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            channelState?.let { ch ->
                ChannelScreen(
                    ch,
                    contentPadding,
                    onBack = { openChannel = null },
                    onOpen = player::open,
                    onOpenShort = { video ->
                        player.expanded = false
                        shortsEntry = video
                    },
                    onMessage = { player.actionMessage = it },
                )
            }
        }


        AnimatedVisibility(
            visible = openSettings,
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            SettingsScreen(
                onBack = { openSettings = false },
                onSignIn = { signingIn = true },
                onSignedOut = { lib.reset(); lib.home.refresh(); player.refreshAccountState() },
                onAccountSwitched = {
                    scope.launch {
                        appFlipRotation.animateTo(90f, tween(if (reduced) 0 else 240, easing = androidx.compose.animation.core.FastOutLinearInEasing))
                        lib.reset()
                        lib.home.refresh()
                        player.refreshAccountState()
                        appFlipRotation.snapTo(-90f)
                        appFlipRotation.animateTo(0f, tween(if (reduced) 0 else 300, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                    }
                },
                contentPadding = PaddingValues(bottom = navBottom),
            )
        }


        BottomGestureGuard(Modifier.align(Alignment.BottomCenter))

        }

        if (hasMini && !openSettings && tab != Tab.Shorts && shortsEntry == null) {
            val dismiss = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(player.current?.id) { dismiss.snapTo(0f) }
            val dismissDistance = with(density) { 56.dp.toPx() }

            if (player.isMusicMode || MiniPlayerSettings.useLiquidMiniPlayer) {
                LiquidMiniPlayer(
                    player,
                    onExpand = { player.expanded = true },
                    showVideo = !showPlayer && !showFullscreen,
                    backdrop = pageBackdrop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, bottom = navTop + MiniGap)
                        .widthIn(max = MiniWidth)
                        .graphicsLayer {
                            translationY = dismiss.value
                            alpha = (if (showPlayer) 0f else 1f) * (1f - (dismiss.value / (dismissDistance * 1.6f)).coerceIn(0f, 1f))
                        }
                        .draggable(
                            state = rememberDraggableState { delta ->
                                if (morph.progress.value <= 0f && (delta > 0f || dismiss.value > 0f)) {
                                    scope.launch { dismiss.snapTo((dismiss.value + delta).coerceAtLeast(0f)) }
                                } else {
                                    morph.dragBy(delta)
                                }
                            },
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity ->
                                if (dismiss.value > 0f) {
                                    if (dismiss.value > dismissDistance || velocity > 800f) {
                                        scope.launch {
                                            if (!reduced) dismiss.animateTo(dismissDistance * 2.2f, tween(200, easing = Motion.Emphasized))
                                            player.close()
                                        }
                                    } else {
                                        scope.launch { dismiss.snapTo(0f) }
                                    }
                                } else {
                                    morph.settle(velocity, reduced)
                                }
                            },
                        ),
                )
            } else {
                val cardWidthPx = with(density) { 200.dp.toPx() }
                val screenW = constraints.maxWidth.toFloat()
                val screenH = constraints.maxHeight.toFloat()
                MiniPlayer(
                    state = player,
                    onExpand = { player.expanded = true },
                    showVideo = !showPlayer && !showFullscreen,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset { IntOffset(miniOffsetX.roundToInt(), miniOffsetY.roundToInt()) }
                        .padding(start = 16.dp, end = 16.dp, bottom = navTop + MiniGap)
                        .widthIn(max = 200.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val minX = -(screenW - cardWidthPx - 32.dp.toPx())
                                val maxX = 0f
                                miniOffsetX = (miniOffsetX + dragAmount.x).coerceIn(minX, maxX)
                                val minY = -(screenH - 240.dp.toPx())
                                val maxY = 80.dp.toPx()
                                miniOffsetY = (miniOffsetY + dragAmount.y).coerceIn(minY, maxY)
                            }
                        }
                        .graphicsLayer {
                            translationY = dismiss.value
                            alpha = (if (showPlayer) 0f else 1f) * (1f - (dismiss.value / (dismissDistance * 1.6f)).coerceIn(0f, 1f))
                        },
                )
            }
        }

        val selectTab: (Tab) -> Unit = { selected ->
            when {

                selected == tab && openSearch -> openSearch = false
                selected == tab && openChannel != null -> openChannel = null
                selected == tab && openPlaylist != null -> openPlaylist = null
                selected == tab && openAllSubscriptions -> openAllSubscriptions = false
                selected == tab -> scrollToTop[selected] = (scrollToTop[selected] ?: 0) + 1
                else -> {
                    openPlaylist = null
                    openChannel = null
                    openAllSubscriptions = false
                    openSearch = false
                    tab = selected
                }
            }
        }


        val showBottomBar = !openSettings && shortsEntry == null && !pip.active && (tab != Tab.Shorts || !isShortsCommentsOpen)
        // TV gets a YouTube-TV-style side rail (right edge) instead of the
        // bottom bar; phones/tablets keep the liquid bottom bar as-is.
        if (TvMode.isTv && showBottomBar) {
            val railTabs = Tab.entries.filter { it != Tab.Shorts || ShortsSuggestionSettings.enabled }
            TvSideRail(
                tabs = railTabs,
                selected = tab,
                focusRequester = tvBarFocus,
                onSelect = { selectTab(it) },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp),
            )
        }
        MotionVisibility(visible = offline) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(Corners.Sheet))
                    .background(c.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = c.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    I18n.t("offline_message", "You're offline. RawaTube will retry when the connection is back."),
                    color = c.onSurface,
                    fontSize = TextSize.Secondary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        MotionVisibility(
            visible = showBottomBar && !TvMode.isTv,
            enter = slideInVertically(tween(260, easing = Motion.Emphasized)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(200, easing = Motion.Emphasized)) { it } + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = stackBottom + NavLift)
                .widthIn(max = NavWidth)
                .fillMaxWidth(),
        ) {
            // The bar renders only the visible tabs (Shorts can be hidden by
            // the suggestions toggle), so the indicator index and the tab
            // count must come from that same filtered list — using the full
            // Tab.entries here shifted the pill one slot off its tab.
            val visibleTabs = Tab.entries.filter { it != Tab.Shorts || ShortsSuggestionSettings.enabled }
            LiquidBottomBar(
                selectedTabIndex = { visibleTabs.indexOf(tab).coerceAtLeast(0) },
                onTabSelected = { index -> visibleTabs.getOrNull(index)?.let(selectTab) },
                backdrop = pageBackdrop,
                tabsCount = visibleTabs.size,
                isDarkSurface = tab == Tab.Shorts,
                modifier = Modifier.fillMaxWidth(),
                focusRequester = tvBarFocus,
            ) {
                visibleTabs.forEach { t ->
                    LiquidNavTab(t, t == tab, isDarkSurface = tab == Tab.Shorts) { selectTab(t) }
                }
            }
        }



        // Opening a Short from the home feed or a channel must stop whatever the main
        // player is doing: only the tab switch used to pause it, so two videos played.
        LaunchedEffect(shortsEntry?.id) {
            if (shortsEntry != null) player.pauseForShorts()
        }
        shortsEntry?.let { entry ->
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                ShortsScreen(
                    onBack = { shortsEntry = null },
                    onSignIn = { signingIn = true },
                    onSearch = { openSearch = true },
                    bottomInset = 12.dp,
                    startItem = entry,
                    active = openChannel == null && !openSearch,
                    onOpenChannel = { url ->
                        shortsEntry = null
                        player.expanded = false
                        if (channelState?.url != url) channelState = ChannelState(url, scope)
                        openChannel = url
                    },
                )
            }
        }

        // Fullscreen used to swap in with no transition while the mini player had a full
        // morph. It now enters and leaves on the same spring the morph settles with, so
        // expanding reads as one movement instead of a cut.
        val stageMode = when {
            showFullscreen -> PlayerStageMode.Fullscreen
            showPlayer -> PlayerStageMode.Mini
            else -> PlayerStageMode.None
        }
        AnimatedContent(
            targetState = stageMode,
            transitionSpec = {
                if (reduced) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    (fadeIn(tween(160, easing = Motion.Emphasized)) +
                        scaleIn(
                            initialScale = 0.92f,
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                        )) togetherWith
                        (fadeOut(tween(140, easing = Motion.Emphasized)) +
                            scaleOut(targetScale = 0.97f, animationSpec = tween(180, easing = Motion.Emphasized)))
                }
            },
            label = "playerStage",
        ) { mode ->
            // The video surface is one shared texture, and a stage mounts it through
            // LocalVideoSurface. Two stages mounting it at once re-attach it to the incoming
            // one and the outgoing stage loses its picture mid-transition, so the stage that
            // is on its way out is given nothing to mount and only its chrome fades.
            val leaving = mode != stageMode
            CompositionLocalProvider(
                LocalVideoSurface provides if (pip.active || leaving) NoVideoSurface else sharedSurface,
            ) {
                when (mode) {
                    PlayerStageMode.Fullscreen -> Box(Modifier.fillMaxSize().glassSource(playerBackdrop)) {
                        FullscreenPlayer(player, onExit = { exitFullscreen() }, onMinimize = { minimizeFromFullscreen() })
                    }
                    PlayerStageMode.Mini -> Box(Modifier.fillMaxSize().glassSource(playerBackdrop)) {
                        PlayerScreen(
                            player, morph,
                            onOpen = player::open,
                            onCollapse = { player.expanded = false },
                            onFullscreen = { toggleFullscreen() },
                            onSignIn = { signingIn = true },
                        )
                    }
                    PlayerStageMode.None -> Unit
                }
            }
        }

        if (signingIn) {
            SignInScreen(
                onDone = {
                    signingIn = false
                    lib.reset()
                    lib.home.refresh()
                    lib.loadChannels()
                    player.refreshAccountState()
                },
                onCancel = { signingIn = false },
            )
        }

        // Every player sheet opens and closes the same way now; see PlayerSheetHost.
        PlayerSheetHost(player.sheet == PlayerSheet.Quality) {
            QualitySheet(player, onDismiss = { player.sheet = null })
        }
        PlayerSheetHost(player.sheet == PlayerSheet.Subtitles) {
            SubtitlesSheet(player, onDismiss = { player.sheet = null })
        }
        PlayerSheetHost(player.sheet == PlayerSheet.Queue) {
            QueueSheet(player, onDismiss = { player.sheet = null })
        }
        PlayerSheetHost(player.sheet == PlayerSheet.Settings) {
            PlayerSettingsSheet(player, glassBackdrop, onDismiss = { player.sheet = null })
        }
        PlayerSheetHost(player.sheet == PlayerSheet.Speed) {
            SpeedSheet(player, glassBackdrop, onDismiss = { player.sheet = null })
        }
        PlayerSheetHost(player.sheet == PlayerSheet.Audio) {
            AudioTrackSheet(player, glassBackdrop, onDismiss = { player.sheet = null })
        }



        player.downloadFor?.let { video ->
            DownloadQualitySheet(
                video = video,
                onDownloadStarted = { msg -> downloadNotice = msg },
                onDismiss = { player.downloadFor = null },
            )
        }

        MotionVisibility(
            visible = downloadNotice != null,
            enter = slideInVertically(tween(280, easing = Motion.Emphasized)) { it } + fadeIn(),
            exit = slideOutVertically(tween(200, easing = Motion.Emphasized)) { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navTop + (if (hasMini) MiniHeight + MiniGap else 0.dp) + 12.dp)
                .padding(horizontal = 20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(Corners.Sheet),
                color = c.surfaceContainerHighest,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(max = 420.dp),
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = null,
                        tint = c.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        downloadNotice.orEmpty(),
                        color = c.onSurface,
                        fontSize = TextSize.Body,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            tab = Tab.Downloads
                            downloadNotice = null
                            if (showPlayer) player.expanded = false
                        },
                    ) {
                        Text(I18n.t("ui_view", "VIEW"), fontWeight = FontWeight.Bold, color = c.primary, fontSize = TextSize.Body)
                    }
                }
            }
        }
        optionsFor?.let { video -> VideoOptionsSheet(video, player, onDismiss = { optionsFor = null }) }

        if (!showPlayer) {
            QueueMessage(player, Modifier.align(Alignment.BottomCenter).padding(bottom = navTop + (if (hasMini) MiniHeight + MiniGap else 0.dp) + 12.dp))
        }


        if (pip.active) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                sharedSurface(Modifier.fillMaxSize().aspectFit(player.videoAspect))
            }
        }

        }
    }
}

@Composable
private fun QueueMessage(player: PlayerState, modifier: Modifier) {
    val message = player.actionMessage ?: return
    LaunchedEffect(message) {
        kotlinx.coroutines.delay(2_000)
        player.actionMessage = null
    }
    val c = MaterialTheme.colorScheme
    Box(modifier.clip(RoundedCornerShape(50)).background(c.inverseSurface).padding(horizontal = 18.dp, vertical = 11.dp)) {
        Text(message, color = c.inverseOnSurface, fontWeight = FontWeight.Bold, fontSize = TextSize.Body)
    }
}






internal data class YouTubeLinkTarget(val videoId: String, val isShort: Boolean)

internal fun parseIncomingIntent(intent: Intent?): YouTubeLinkTarget? {
    if (intent == null) return null
    val raw = when (intent.action) {
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        Intent.ACTION_VIEW -> intent.dataString
        else -> intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT)
    } ?: return null
    return parseYouTubeLink(raw)
}

internal fun parseYouTubeLink(text: String): YouTubeLinkTarget? {
    if (text.isBlank()) return null
    val urlRegex = Regex("""(?i)\b(?:https?://|vnd\.youtube:)?(?:(?:www\.|m\.)?youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|live/|embed/|v/)|youtu\.be/)([\w-]{11})""")
    val match = urlRegex.find(text)
    if (match != null) {
        val videoId = match.groupValues[1]
        val isShort = text.contains("/shorts/", ignoreCase = true)
        return YouTubeLinkTarget(videoId, isShort)
    }
    if (text.matches(Regex("""^[\w-]{11}$"""))) {
        return YouTubeLinkTarget(text, false)
    }
    return null
}


/** What occupies the player stage: nothing, the mini player, or fullscreen. */
private enum class PlayerStageMode { None, Mini, Fullscreen }
