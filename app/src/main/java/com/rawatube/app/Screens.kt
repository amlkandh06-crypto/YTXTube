package com.rawatube.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material3.contentColorFor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch







@Composable
private fun AnonHomeBanner(onSignIn: () -> Unit, onSearch: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.surfaceContainerLow)
            .clickable(onClick = onSignIn)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(32.dp))
        Column(Modifier.weight(1f)) {
            Text(I18n.t("ui_sign_in_for_recommendations", "Sign in for recommendations"), fontWeight = FontWeight.Medium, fontSize = TextSize.Body)
            Text(I18n.t("ui_showing_popular_videos_tap_to_personalis", "Showing popular videos · Tap to personalise"), color = c.onSurfaceVariant, fontSize = TextSize.Secondary)
        }
    }
}

enum class HomeFilter(val raw: String) {
    All("All"),
    Today("Today"),
    Videos("Videos"),
    Subscribed("Subscribed"),
    Live("Live");

    val label: String get() = when (this) {
        All -> I18n.t("filter_all", "All")
        Today -> I18n.t("filter_today", "Today")
        Videos -> I18n.t("filter_videos", "Videos")
        Subscribed -> I18n.t("filter_subscribed", "Subscribed")
        Live -> I18n.t("filter_live", "Live")
    }
}

@Composable
fun HomeFilterChips(
    selected: HomeFilter,
    onSelect: (HomeFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The horizontal padding is content padding, not a modifier padding. As a modifier it
    // shrank the scrolling viewport, so a chip that ran past the edge was chopped off 16dp
    // inside the screen with a gutter beside it; now the row scrolls edge to edge and the
    // chips are cut where the screen ends, the way every other row in the app does it.
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(HomeFilter.entries) { filter ->
            AppChip(filter.label, filter == selected, onClick = { onSelect(filter) })
        }
    }
}

@Composable
fun HomeScreen(
    lib: LibraryData,
    contentPadding: PaddingValues,
    onOpen: (VideoItem) -> Unit,
    onSearch: () -> Unit,
    onSignIn: () -> Unit,
    onAccount: () -> Unit,
    onOpenShorts: (VideoItem) -> Unit = {},
    scrollToTop: Int = 0,
) {
    val signedIn = Account.signedIn
    // Saveable so the chosen filter survives the tab leaving and re-entering the
    // composition, which is what keeps the restored scroll position pointing at the same list.
    var activeFilter by rememberSaveable { mutableStateOf(HomeFilter.All) }
    LaunchedEffect(signedIn) {
        if (lib.home.videos.isEmpty()) lib.home.ensureLoaded()
        if (signedIn && lib.channels.isEmpty()) lib.loadChannels()
    }
    LaunchedEffect(activeFilter) {
        if (activeFilter == HomeFilter.Subscribed && lib.channels.isEmpty()) {
            lib.loadChannels()
        }
    }
    val filteredVideos = remember(lib.home.videos, activeFilter, lib.channels) {
        when (activeFilter) {
            HomeFilter.All -> null
            HomeFilter.Today -> lib.home.videos.filter {
                val up = it.uploaded?.lowercase().orEmpty()
                up.contains("hour") || up.contains("minute") || up.contains("second") || up.contains("just now") || up.contains("1 day") || up == "today"
            }
            HomeFilter.Videos -> lib.home.videos.filter { !it.isLive }
            HomeFilter.Subscribed -> {
                val channelNames = lib.channels.map { it.name.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
                val channelIds = lib.channels.map { it.id.trim() }.filter { it.isNotBlank() }.toSet()
                lib.home.videos.filter { video ->
                    val vidId = video.channelId()
                    val author = video.channel.trim().lowercase()
                    (vidId != null && channelIds.contains(vidId)) ||
                        channelNames.contains(author) ||
                        lib.channels.any { video.fromChannel(it) }
                }
            }
            HomeFilter.Live -> lib.home.videos.filter { it.isLive }
        }
    }
    CollapsingHeaderLayout(
        resetKey = scrollToTop to (lib.home.generation to activeFilter),
        header = {
            Column(Modifier.fillMaxWidth()) {
                ScreenHeader(title = "RawaTube", brandMark = true) { HeaderActions(onSearch, onAccount) }
                HomeFilterChips(selected = activeFilter, onSelect = { activeFilter = it })
            }
        },
    ) { top ->
        when {
            filteredVideos != null && filteredVideos.isEmpty() && !lib.home.loading -> {
                Box(Modifier.fillMaxSize().padding(contentPadding.withTop(top))) {
                    EmptyState(
                        icon = if (activeFilter == HomeFilter.Subscribed) Icons.Rounded.Subscriptions else Icons.Rounded.TravelExplore,
                        // Built from the translated filter name instead of gluing English
                        // words around it, which read as "No all videos" in an Arabic UI.
                        title = I18n.t("ui_no_filtered_videos", "No videos here") + " · " + activeFilter.label,
                        body = if (activeFilter == HomeFilter.Subscribed)
                            I18n.t("ui_no_sub_videos", "No videos from your subscribed channels were found in the current home feed.")
                        else
                            "There are no ${activeFilter.label.lowercase()} videos in your home feed right now.",
                        action = { PillButton(I18n.t("show_all", "Show all"), { activeFilter = HomeFilter.All }) },
                    )
                }
            }
            else -> FeedList(
                feed = lib.home,
                contentPadding = contentPadding.withTop(top),
                onOpen = onOpen,
                scrollToTop = scrollToTop,
                indicatorTop = top,
                videos = filteredVideos,
                filterScrollKey = activeFilter,
                shortsShelf = if (activeFilter == HomeFilter.All) lib.home.shorts else emptyList(),
                onOpenShort = onOpenShorts,
                header = {
                    if (!signedIn) {
                        item(key = "anon_banner") {
                            AnonHomeBanner(onSignIn = onSignIn, onSearch = onSearch)
                        }
                    }
                },
            )
        }
    }
}

enum class SubFilter(val key: String, val default: String) {
    Videos("ui_filter_videos", "Videos"),
    Live("ui_filter_live", "Live"),
    Community("ui_filter_community", "Community");

    // Resolved on every read, not once at class load: an enum constant built from I18n.t in
    // its constructor keeps whatever language was active when the class was first touched.
    val label: String get() = I18n.t(key, default)
}

@Composable
fun SubFilterChips(
    selected: SubFilter,
    onSelect: (SubFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SubFilter.entries.forEach { filter ->
            AppChip(filter.label, filter == selected, onClick = { onSelect(filter) })
        }
    }
}

@Composable
private fun SubscriptionsChannelStrip(
    channels: List<ChannelRef>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onAll: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 10.dp),
    ) {
        items(channels, key = { it.id }) { ch ->
            val selected = ch.id == selectedId
            Column(
                Modifier
                    .width(68.dp)
                    .pressable { onSelect(if (selected) null else ch.id) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ChannelAvatar(ch.avatar, ch.name, size = 56, selected = selected, ringSlot = true)
                Spacer(Modifier.height(6.dp))
                Text(
                    ch.name,
                    fontSize = TextSize.Secondary,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item(key = "all_channels_action") {
            Column(
                Modifier
                    .width(68.dp)
                    .pressable(onClick = onAll),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(c.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Subscriptions,
                        contentDescription = "All channels",
                        tint = c.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(I18n.t("ui_all", "All"),
                    fontSize = TextSize.Secondary,
                    fontWeight = FontWeight.SemiBold,
                    color = c.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun AllSubscriptionsScreen(
    channels: List<ChannelRef>,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val openChannel = LocalChannelOpener.current
    Box(Modifier.fillMaxSize().background(c.surface)) {
        Column(Modifier.fillMaxSize()) {
            BackScreenHeader(onBack = onBack) {
                Text(I18n.t("ui_all_subscriptions", "All subscriptions"),
                    modifier = Modifier.weight(1f),
                    fontFamily = RoundedHeavy,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = TextSize.Display,
                    letterSpacing = if (LanguageSettings.isArabic) 0.sp else (-0.8).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            LazyColumn(contentPadding = contentPadding) {
                items(channels, key = { it.id }) { ch ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(onClick = { openChannel(ch.url) })
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChannelAvatar(ch.avatar, ch.name, size = 48)
                        Spacer(Modifier.width(14.dp))
                        Text(
                            ch.name,
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.Medium,
                            fontSize = TextSize.Subtitle,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(
    lib: LibraryData,
    contentPadding: PaddingValues,
    onOpen: (VideoItem) -> Unit,
    onOpenPlaylist: (PlaylistRef) -> Unit,
    onOpenChannel: (String) -> Unit = {},
    onOpenAllSubscriptions: () -> Unit = {},
    onOpenSubscriptions: () -> Unit = {},
    onSearch: () -> Unit,
    onSignIn: () -> Unit,
    onAccount: () -> Unit,
    scrollToTop: Int = 0,
    onOpenShorts: (VideoItem) -> Unit = {},
) {
    val signedIn = Account.signedIn
    LaunchedEffect(signedIn) {
        WatchHistory.load()
        LocalPlaylists.load()
        // The row below reads LocalSubscriptions.channels. Nothing loaded them outside the
        // subscriptions screen, so the row said "import" even with 300 channels on disk.
        LocalSubscriptions.load()
        if (signedIn) {
            lib.history.ensureLoaded()
            if (lib.playlists.isEmpty()) lib.loadPlaylists()
            if (lib.channels.isEmpty()) lib.loadChannels()
        }
    }
    CollapsingHeaderLayout(
        resetKey = scrollToTop to lib.history.generation,
        header = { ScreenHeader(title = I18n.t("tab_library", "Library")) { HeaderActions(onSearch, onAccount) } },
    ) { top ->
        PullToRefresh(
            enabled = signedIn,
            refreshing = lib.history.refreshing,
            onRefresh = { lib.history.refresh(); lib.loadPlaylists(); lib.loadChannels() },
            topPadding = top,
        ) {
        LazyColumn(state = rememberScrollToTop(scrollToTop), contentPadding = contentPadding.withTop(top)) {
            // The on-device subscriptions had no entry point at all: the store could import
            // a Takeout CSV and build a feed, and nothing in the UI ever opened it.
            item(key = "localSubscriptions") {
                val count = LocalSubscriptions.channels.size
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(Corners.Card))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .pressable(onClick = onOpenSubscriptions)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Subscriptions,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            I18n.t("subscriptions", "Subscriptions"),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = TextSize.Body,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                        )
                        Text(
                            if (count == 0) {
                                I18n.t("subs_import_hint", "Import your YouTube subscriptions from a Takeout file")
                            } else {
                                String.format(
                                    java.util.Locale.US,
                                    I18n.t("subs_channel_count", "%d channels on this device"),
                                    count,
                                )
                            },
                            fontSize = TextSize.Secondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.NavigateNext,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (!signedIn) {
                // Local on-device history (#54): videos played while signed out
                // are recorded by WatchHistory and shown here.
                if (WatchHistory.videos.isNotEmpty()) {
                    item(key = "localHistoryTitle") { SectionTitle(I18n.t("history", "History")) }
                    item(key = "localHistory") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(WatchHistory.videos.take(20), key = { "lh-" + it.id }) { video -> HistoryCard(video) { onOpen(video) } }
                        }
                    }
                }
                if (LocalPlaylists.refs().isNotEmpty()) {
                    item(key = "localPlaylistsTitle") { SectionTitle("Playlists") }
                    items(LocalPlaylists.refs().chunked(2), key = { row -> row.joinToString { it.id } }) { row ->
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { pl -> PlaylistTile(pl, Modifier.weight(1f)) { onOpenPlaylist(pl) } }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                item {
                    EmptyState(
                        icon = Icons.Rounded.VideoLibrary,
                        title = I18n.t("library_your_library", "Your library"),
                        body = I18n.t(
                            "library_signin_body",
                            "Sign in with Google for your history, Watch later, liked videos and playlists.",
                        ),
                        action = { PillButton("Sign in with Google", onSignIn) },
                    )
                }
                return@LazyColumn
            }
            // History comes from the YouTube account feed (FEhistory),
            // videos and Shorts together as YouTube shows them, and it is
            // NOT capped: the row pages in older history via the feed's
            // continuation as it nears the end, so old entries show too.
            // On-device plays merge in front (instant, always current).
            val mergedHistory = (WatchHistory.videos + lib.history.videos).distinctBy { it.id }
            item(key = "historyTitle") { SectionTitle(I18n.t("history", "History")) }
            item(key = "history") {
                when {
                    mergedHistory.isNotEmpty() -> LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(mergedHistory, key = { "h-" + it.id }) { video ->
                            if (video.looksShort()) {
                                SavedShortCard(video) { onOpenShorts(video) }
                            } else {
                                HistoryCard(video) { onOpen(video) }
                            }
                        }
                        if (lib.history.hasMore) {
                            item(key = "historyMore") {
                                LaunchedEffect(mergedHistory.size) {
                                    lib.history.loadMore()
                                }
                                Box(Modifier.size(72.dp), Alignment.Center) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 4.dp, modifier = Modifier.size(28.dp))
                                }
                            }
                        }
                    }
                    lib.history.loading -> SkeletonFeed(rows = 2)
                    lib.history.error != null -> EmptyState(
                        icon = Icons.Rounded.CloudOff,
                        title = I18n.t("feed_failed", "Couldn't load this"),
                        body = lib.history.error.orEmpty(),
                        action = { PillButton(I18n.t("ui_try_again", "Try again"), { lib.history.refresh() }) },
                    )
                    else -> EmptyState(
                        icon = Icons.Rounded.History,
                        title = I18n.t("library_nothing_watched", "Nothing watched yet."),
                        body = I18n.t(
                            "library_nothing_watched_body",
                            "Videos you watch will show up here.",
                        ),
                    )
                }
            }

            if (lib.channels.isNotEmpty()) {
                item(key = "subscriptionsTitle") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SectionTitle(I18n.t("subscriptions", "Subscriptions"), modifier = Modifier.padding(0.dp))
                        Text(I18n.t("ui_all", "All"),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = TextSize.Body,
                            modifier = Modifier
                                .clip(RoundedCornerShape(Corners.Chip))
                                .clickable { onOpenAllSubscriptions() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                item(key = "subscriptions") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(lib.channels, key = { "sub-" + it.id }) { ch ->
                            Column(
                                modifier = Modifier
                                    .width(68.dp)
                                    .clickable { ch.url?.let(onOpenChannel) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                ChannelAvatar(ch.avatar, ch.name, size = 56)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    ch.name,
                                    fontSize = TextSize.Secondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "playlistsTitle") { SectionTitle("Playlists") }
            // Playlists sit right under History so the cards are always
            // visible without scrolling past Subscriptions. The old pinned
            // The old "Music Downloads" entry stays gone; local on-device
            // playlists join the account ones, deduped by id.
            val pinned = listOf(
                PlaylistRef("WL", I18n.t("ui_watch_later", "Watch later"), null, null),
                PlaylistRef("LL", I18n.t("ui_liked_videos", "Liked videos"), null, null),
            ) + LocalPlaylists.refs()
            items((pinned + lib.playlists).distinctBy { it.id }.chunked(2), key = { row -> "pl-" + row.joinToString { it.id } }) { row ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { pl -> PlaylistTile(pl, Modifier.weight(1f)) { onOpenPlaylist(pl) } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }

        }
        }
    }
}

@Composable
private fun SavedShortCard(video: VideoItem, onClick: () -> Unit) {
    Column(Modifier.width(108.dp).pressable(pressedScale = 0.97f, onClick = onClick)) {
        Thumbnail(
            video.thumbnail,
            Modifier.fillMaxWidth().aspectRatio(9f / 16f),
            radius = 12,
            videoId = video.id,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            video.title,
            fontSize = TextSize.Secondary,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 15.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (video.views >= 0) {
            Text(
                "${formatCount(video.views)} views",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TextSize.Caption,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HistoryCard(video: VideoItem, onClick: () -> Unit) {
    val menu = LocalVideoMenu.current
    Column(Modifier.width(168.dp).prefetchOnPress(video.id).pressable(pressedScale = 0.97f, onLongClick = { menu(video) }, onClick = onClick)) {
        Box {
            Thumbnail(video.thumbnail, Modifier.fillMaxWidth().aspectRatio(16f / 9f), radius = 12)
            DurationPill(video.durationSec, Modifier.align(Alignment.BottomEnd).padding(6.dp), small = true)
        }
        Spacer(Modifier.height(7.dp))
        Text(video.title, fontSize = TextSize.Body, fontWeight = FontWeight.Bold, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlaylistTile(playlist: PlaylistRef, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(Corners.Sheet)
    val (icon, tone) = when (playlist.id) {
        "WL" -> Icons.Rounded.WatchLater to c.primaryContainer
        "MDL" -> Icons.Rounded.MusicNote to c.tertiaryContainer
        "LL" -> Icons.Rounded.ThumbUp to c.secondaryContainer
        "DL" -> Icons.Rounded.Download to c.secondaryContainer
        else -> Icons.AutoMirrored.Rounded.PlaylistPlay to c.secondaryContainer
    }
    Column(
        modifier = modifier
            // A minimum, not a fixed height: at a large system font the title and the count
            // were cut off inside the card.
            .heightIn(min = 132.dp)
            .pressable(pressedScale = 0.97f, onClick = onClick)
            .clip(shape)
            .background(c.surfaceContainerLow)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        if (playlist.thumbnail != null) {
            Thumbnail(playlist.thumbnail, Modifier.size(width = 72.dp, height = 44.dp), radius = 12)
        } else {
            Box(Modifier.size(52.dp).clip(CookieShape).background(tone), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = contentColorFor(tone))
            }
        }
        Column {
            Text(playlist.title, fontWeight = FontWeight.ExtraBold, fontSize = TextSize.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            playlist.subtitle?.let { Text(it, color = c.onSurfaceVariant, fontSize = TextSize.Secondary, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
    }
}


@Composable
fun PlaylistScreen(
    playlist: PlaylistRef,
    feed: FeedState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    channelAvatarSeed: Map<String, String?> = emptyMap(),
) {
    LaunchedEffect(playlist.id) { feed.ensureLoaded() }
    val avatarSeed = remember(channelAvatarSeed) { channelAvatarSeed }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
    CollapsingHeaderLayout(
        resetKey = feed.generation,
        header = {
        BackScreenHeader(onBack = onBack) {
            Text(
                playlist.title,
                modifier = Modifier.weight(1f),
                fontFamily = RoundedHeavy, fontWeight = FontWeight.ExtraBold, fontSize = TextSize.Display, letterSpacing = if (LanguageSettings.isArabic) 0.sp else (-0.8).sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        },
    ) { top ->
        if (feed.videos.isEmpty() && !feed.loading && feed.error == null && !feed.hasMore) {
            val icon = if (playlist.id == "DL") Icons.Rounded.Download else Icons.Rounded.VideoLibrary
            val title = if (playlist.id == "DL") I18n.t("ui_no_downloads", "No downloads yet") else I18n.t("ui_nothing_here", "Nothing here yet")
            val body = if (playlist.id == "DL") I18n.t("ui_downloaded_here", "Downloaded videos will appear here.") else I18n.t("ui_playlist_empty", "Videos you add to this playlist will show up here.")
            Box(Modifier.padding(top = top)) { EmptyState(icon, title, body) }
        } else {
            FeedList(feed, contentPadding.withTop(top), onOpen, indicatorTop = top, channelAvatarSeed = avatarSeed)
        }
    }
    }
}

@Stable
class SearchState(private val scope: CoroutineScope) {
    /**
     * The paged search behind this screen: it owns the request, the pages, the load token and
     * the filter. The screen reads it through the properties below, so nothing else had to
     * change to gain paging and filters.
     */
    val feed = SearchFeed(scope)

    var query by mutableStateOf("")
        private set
    var submitted by mutableStateOf("")
        private set
    var suggestions by mutableStateOf<List<String>>(emptyList())
        private set
    var suggestionsLoading by mutableStateOf(false)
        private set
    var generation by mutableStateOf(0)
        private set
    private var suggestJob: Job? = null

    /** The same idea for suggestions, which have their own job and spinner. */
    private var suggestToken = 0

    /** What the screen shows, and what it shows while loading: the feed's own state. */
    val results: List<VideoItem> get() = feed.results
    val loading: Boolean get() = feed.loading
    val error: String? get() = feed.error
    val hasMore: Boolean get() = feed.hasMore

    fun reset() {
        suggestJob?.cancel()
        feed.clear()
        query = ""
        submitted = ""
        suggestions = emptyList()
        suggestionsLoading = false
    }

    fun updateQuery(text: String) {
        query = text
        suggestJob?.cancel()
        if (text.isBlank()) {
            suggestions = emptyList()
            suggestionsLoading = false
            if (submitted.isNotEmpty() || results.isNotEmpty() || error != null || loading) {
                submitted = ""
                feed.clear()
            }
            return
        }
        val token = ++suggestToken
        suggestJob = scope.launch {
            delay(220)
            suggestionsLoading = true
            try {
                val found = YouTube.searchSuggestions(text)
                if (token != suggestToken) return@launch
                suggestions = found
            } catch (c: kotlinx.coroutines.CancellationException) {
                // The next keystroke cancels this one. That is control flow, not a failure, and
                // the cancelled job must not clear the newer request's spinner or its results.
                throw c
            } catch (t: Throwable) {
                if (token == suggestToken) suggestions = emptyList()
            } finally {
                if (token == suggestToken) suggestionsLoading = false
            }
        }
    }

    fun submit() {
        val q = query.trim()
        if (q.isEmpty()) return
        SearchHistory.add(q)
        suggestJob?.cancel()
        suggestions = emptyList()
        suggestionsLoading = false
        submitted = q
        generation++
        feed.search(q)
    }

    /** The next page, called when the list reaches its end. */
    fun loadMore() = feed.loadMore()
}

@Composable
fun SearchScreen(
    state: SearchState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    scrollToTop: Int = 0,
) {
    val c = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    val searchFocus = remember { FocusRequester() }
    // TV: after a search is submitted, D-pad focus must land somewhere —
    // it used to be cleared, leaving the remote dead on the results page.
    val resultsFocus = remember { FocusRequester() }
    var fieldFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) { SearchHistory.init(context) }
    fun showSearchKeyboard() {
        scope.launch {
            delay(80)
            runCatching { searchFocus.requestFocus() }
            keyboard?.show()
            // TV IMEs can attach slowly; without a second nudge the remote
            // keyboard sometimes never appears even though the field is up.
            if (TvMode.isTv) {
                delay(350)
                runCatching { searchFocus.requestFocus() }
                keyboard?.show()
            }
        }
    }
    LaunchedEffect(Unit) { showSearchKeyboard() }



    fun submit() {
        // A pasted YouTube link was searched as text, so a valid video URL came back as
        // "no results". Anything the parser recognises opens instead of searching.
        val link = parseYouTubeLink(state.query.trim())
        if (link is YouTubeLinkTarget.Video) {
            state.updateQuery("")
            focus.clearFocus(force = true)
            keyboard?.hide()
            onOpen(
                VideoItem(
                    id = link.videoId,
                    title = "",
                    channel = "",
                    channelUrl = null,
                    thumbnail = "https://i.ytimg.com/vi/${link.videoId}/hqdefault.jpg",
                    avatar = null,
                    durationSec = 0L,
                    views = 0L,
                    uploaded = null,
                ),
            )
            return
        }
        focus.clearFocus(force = true)
        keyboard?.hide()
        view.postDelayed({
            view.context.getSystemService(InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
        }, 120)
        state.submit()
        if (TvMode.isTv) {
            // Hand the remote to the results/suggestions so videos can be
            // selected right after searching; Up from the first row returns
            // to the search field to re-edit the query.
            scope.launch {
                delay(150)
                runCatching { resultsFocus.requestFocus() }
                delay(650)
                runCatching { resultsFocus.requestFocus() }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(c.surface).overlayTouchBlock()) {

    CollapsingHeaderLayout(
        resetKey = scrollToTop to state.generation,
        header = {
            BackScreenHeader(onBack = onBack) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .background(c.surfaceContainerHigh)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = c.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (state.query.isEmpty()) {
                            Text(I18n.t("ui_search_youtube", "Search YouTube"),
                                color = c.onSurfaceVariant,
                                fontSize = TextSize.Subtitle,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = state::updateQuery,
                            singleLine = true,
                            textStyle = TextStyle(color = c.onSurface, fontSize = TextSize.Subtitle, fontWeight = FontWeight.SemiBold),
                            cursorBrush = SolidColor(c.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submit() }, onDone = { submit() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                // The field had no label at all: a screen reader read an
                                // empty edit box and nothing said what it was for.
                                .semantics {
                                    contentDescription = I18n.t("ui_search_youtube", "Search YouTube")
                                }
                                .focusRequester(searchFocus)
                                .onFocusChanged { fieldFocused = it.isFocused }
                                .onPreviewKeyEvent { e ->
                                    // TV: Down leaves the field for the
                                    // suggestions/results (the remote had no
                                    // way out of the text field before).
                                    if (TvMode.isTv && e.type == KeyEventType.KeyDown) {
                                        when (e.key) {
                                            Key.DirectionDown -> { focus.moveFocus(FocusDirection.Down); return@onPreviewKeyEvent true }
                                            Key.DirectionUp -> { focus.moveFocus(FocusDirection.Up); return@onPreviewKeyEvent true }
                                            else -> Unit
                                        }
                                    }
                                    if (e.key == Key.Enter || e.key == Key.NumPadEnter) {
                                        if (e.type == KeyEventType.KeyDown) submit()
                                        true
                                    } else false
                                },
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        Box(
                            modifier = Modifier.size(40.dp).minimumInteractiveComponentSize().pressable {
                                state.updateQuery("")
                                showSearchKeyboard()
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Close, "Clear", tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
                    }
                }
            }
        },
    ) { top ->
        val draft = state.query.isNotBlank() &&
            (state.submitted.isEmpty() || state.query.trim() != state.submitted.trim())
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(resultsFocus)
                .focusGroup(),
        ) {
        Box(Modifier.padding(top = if (!draft && state.results.isNotEmpty() && state.error == null) 0.dp else top)) {
        when {
            draft -> {
                val matchingHistory = SearchHistory.queries.filter {
                    it.contains(state.query.trim(), ignoreCase = true)
                }
                val nonHistorySuggestions = state.suggestions.filterNot { s ->
                    matchingHistory.any { it.equals(s, ignoreCase = true) }
                }

                if (state.suggestionsLoading && state.suggestions.isEmpty() && matchingHistory.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(top = 32.dp), Alignment.Center) {
                        CircularProgressIndicator(color = c.primary, strokeWidth = 4.dp, modifier = Modifier.size(32.dp))
                    }
                } else if (state.suggestions.isEmpty() && matchingHistory.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.Search,
                        title = I18n.t("search_keep_typing", "Keep typing"),
                        body = I18n.t("search_suggestions_body", "Suggestions appear as you enter a search."),
                    )
                } else {
                    LazyColumn(contentPadding = contentPadding) {
                        items(matchingHistory, key = { "hist-$it" }) { query ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressable {
                                        state.updateQuery(query)
                                        submit()
                                    }
                                    .padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.History,
                                    I18n.t("ui_recent_search", "Recent search"),
                                    tint = c.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    query,
                                    fontSize = TextSize.Subtitle,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(36.dp).minimumInteractiveComponentSize()
                                        .pressable { SearchHistory.remove(query) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Close, "Remove", tint = c.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        items(nonHistorySuggestions, key = { "sug-$it" }) { suggestion ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressable {
                                        state.updateQuery(suggestion)
                                        submit()
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.Search,
                                    null,
                                    tint = c.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    suggestion,
                                    fontSize = TextSize.Subtitle,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            state.loading && state.results.isEmpty() -> SkeletonFeed(rows = 4)
            state.error != null -> EmptyState(
                icon = Icons.Rounded.CloudOff,
                title = I18n.t("search_failed", "Search didn't load"),
                body = state.error.orEmpty(),
                action = { PillButton(I18n.t("ui_try_again", "Try again"), { state.submit() }) },
            )
            state.submitted.isEmpty() -> {
                val history = SearchHistory.queries
                if (history.isNotEmpty()) {
                    LazyColumn(contentPadding = contentPadding) {
                        item(key = "historyHeader") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(I18n.t("ui_recent_searches", "Recent searches"),
                                    fontFamily = RoundedHeavy,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = TextSize.Subtitle,
                                    color = c.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .pressable { SearchHistory.clear() }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(I18n.t("ui_clear_all", "Clear all"),
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = TextSize.Secondary,
                                        color = c.primary,
                                    )
                                }
                            }
                        }
                        items(history, key = { "hist-$it" }) { query ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressable {
                                        state.updateQuery(query)
                                        submit()
                                    }
                                    .padding(start = 20.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.History,
                                    null,
                                    tint = c.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    query,
                                    fontSize = TextSize.Body,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(36.dp).minimumInteractiveComponentSize()
                                        .pressable { SearchHistory.remove(query) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Close, "Remove", tint = c.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                } else {
                    EmptyState(
                        icon = Icons.Rounded.TravelExplore,
                        title = I18n.t("ui_search_youtube", "Search YouTube"),
                        body = I18n.t("ui_search_sub", "Results play straight away, with no ads and no sign-in."),
                    )
                }
            }
            state.results.isEmpty() -> EmptyState(
                icon = Icons.Rounded.History,
                title = I18n.t("ui_nothing_found", "Nothing found"),
                body = "No videos matched “${state.submitted}”.",
            )
            else -> {
                val list = rememberScrollToTop(scrollToTop)
                LaunchedEffect(state.generation) { list.scrollToItem(0) }
                LazyColumn(state = list, contentPadding = contentPadding.withTop(top)) {
                // The filter row sits above the results: live streams are kept now, so there is
                // something for it to filter, and the feed loads more when a filter empties it.
                item(key = "searchFilters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SearchFeed.Filter.entries.forEach { filter ->
                            AppChip(
                                filter.label,
                                state.feed.filter == filter,
                                onClick = { state.feed.chooseFilter(filter) },
                            )
                        }
                    }
                }
                items(state.results, key = { it.id }) { video ->
                    VideoCard(video, onClick = {
                        val currentQuery = state.submitted.trim().ifEmpty { state.query.trim() }
                        if (currentQuery.isNotEmpty()) {
                            SearchHistory.add(currentQuery)
                        }
                        onOpen(video)
                    })
                }
                if (state.hasMore) {
                    item(key = "searchLoadMore") {
                        // Asking for the next page when the end of the list composes: no scroll
                        // listener, and it cannot fire twice for the same page.
                        LaunchedEffect(state.results.size) { state.loadMore() }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = c.primary,
                            )
                        }
                    }
                }
            }
            }
        }
        }
        }
    }
    }
}
