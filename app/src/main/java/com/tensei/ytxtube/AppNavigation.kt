package com.tensei.ytxtube

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

/**
 * Every back gesture rule in one place, in priority order.
 *
 * They used to sit inline in the app shell, where `BackHandler(enabled = showFullscreen)`
 * appeared twice and the order that decides which rule wins was only visible by reading
 * a 850-line function top to bottom. Compose gives the last enabled handler in
 * composition order the press, so the order below *is* the precedence: the most
 * specific overlay first, the app-exit fallback last.
 */
@Composable
fun AppBackHandlers(
    showFullscreen: Boolean,
    playerExpanded: Boolean,
    openSettings: Boolean,
    openAllSubscriptions: Boolean,
    openChannel: String?,
    openPlaylist: PlaylistRef?,
    openSearch: Boolean,
    signingIn: Boolean,
    shortsEntry: VideoItem?,
    updateVisible: Boolean,
    playerSheetOpen: Boolean,
    tab: Tab,
    isVideoPlaying: Boolean,
    videoAspect: Float,
    pipSupported: Boolean,
    onExitFullscreen: () -> Unit,
    onCollapsePlayer: () -> Unit,
    onCloseSettings: () -> Unit,
    onCloseAllSubscriptions: () -> Unit,
    onCloseTab: () -> Unit,
    onCloseSearch: () -> Unit,
    onClosePlaylist: () -> Unit,
    onCloseSignIn: () -> Unit,
    onCloseChannel: () -> Unit,
    onCloseShortsEntry: () -> Unit,
    onDismissUpdate: () -> Unit,
    onClosePlayerSheet: () -> Unit,
    onEnterPip: (Float) -> Boolean,
    onLeaveApp: () -> Unit,
) {
    val root = !playerExpanded && !openSettings && !openAllSubscriptions &&
        tab == Tab.Home && openPlaylist == null && openChannel == null &&
        !openSearch && !signingIn && !showFullscreen && shortsEntry == null && !updateVisible

    // Compose gives the press to the *last* enabled handler in composition order, so this
    // function composes from lowest precedence to highest: the app-exit fallback first,
    // modal overlays last. Sign-in and the update prompt come last because they block
    // everything under them.
    BackHandler(enabled = root) {
        if (isVideoPlaying && pipSupported) {
            val entered = onEnterPip(videoAspect)
            if (!entered) onLeaveApp()
        } else {
            onLeaveApp()
        }
    }
    BackHandler(
        enabled = !playerExpanded && tab != Tab.Home && openPlaylist == null &&
            openChannel == null && !openAllSubscriptions,
    ) { onCloseTab() }
    BackHandler(enabled = !playerExpanded && openAllSubscriptions && openChannel == null) {
        onCloseAllSubscriptions()
    }
    BackHandler(enabled = !playerExpanded && openSearch) { onCloseSearch() }
    BackHandler(enabled = !playerExpanded && openPlaylist != null) { onClosePlaylist() }
    BackHandler(enabled = !playerExpanded && openChannel != null) { onCloseChannel() }
    BackHandler(enabled = !playerExpanded && openSettings) { onCloseSettings() }
    BackHandler(enabled = !showFullscreen && playerExpanded) { onCollapsePlayer() }
    BackHandler(enabled = showFullscreen) { onExitFullscreen() }
    BackHandler(enabled = shortsEntry != null) { onCloseShortsEntry() }
    BackHandler(enabled = signingIn) { onCloseSignIn() }
    BackHandler(enabled = updateVisible) { onDismissUpdate() }
    // A player sheet is the topmost layer, so it takes the press before anything under it.
    BackHandler(enabled = playerSheetOpen) { onClosePlayerSheet() }
}
