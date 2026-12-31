package com.rawatube.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch


@Stable
class FeedState(
    private val scope: CoroutineScope,
    




    private val freshOnRefresh: Boolean = false,
    /** Where the last good first page is cached, so a cold start offline has something to show. */
    private val cacheKey: String? = null,
    private val loader: suspend (next: String?) -> FeedPage,
) {
    var videos by mutableStateOf<List<VideoItem>>(emptyList())
        private set
    /** Shorts shelf items carried by the first page (Home). */
    var shorts by mutableStateOf<List<VideoItem>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    var generation by mutableStateOf(0)
        private set

    var refreshing by mutableStateOf(false)
        private set
    private var next: String? = null
    private var loaded = false

    private val shown = HashSet<String>()
    private var job: Job? = null
    val hasMore get() = next != null

    fun ensureLoaded() {
        // Show the cached page immediately when there is nothing else yet, then load over it.
        // The flag stays false, so the network load still runs and replaces it.
        if (!loaded && videos.isEmpty()) {
            cacheKey?.let { key -> FeedCache.load(key).takeIf { it.isNotEmpty() }?.let { videos = it } }
        }
        if (!loaded && !loading) refresh()
    }

    /** Bumped on every load, so a superseded load cannot clear the state of the live one. */
    private var loadToken = 0

    fun refresh() {
        loaded = true
        loading = true
        refreshing = videos.isNotEmpty()
        error = null
        job?.cancel()
        val token = ++loadToken
        job = scope.launch {
            try {
                val page = if (freshOnRefresh && shown.isNotEmpty()) loadFresh() else loader(null)
                videos = page.videos
                cacheKey?.let { key -> FeedCache.save(key, page.videos) }
                if (page.shorts.isNotEmpty()) shorts = page.shorts
                next = page.next
                generation++
                if (freshOnRefresh) page.videos.forEach { v -> shown += v.id }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // A cancelled load (a refresh that superseded this one) is not a failure.
                throw e
            } catch (t: Throwable) {
                if (token == loadToken) error = friendly(t)
            } finally {
                // Always clear the flags. The old code rethrew the cancellation and left
                // `loading` true for good, and ensureLoaded() then refused to try again:
                // that is the spinner that never stopped after the connection dropped.
                if (token == loadToken) {
                    loading = false
                    refreshing = false
                }
            }
        }
    }

    fun loadMore() {
        val token = next ?: return
        if (loading) return
        loading = true
        error = null
        val mine = ++loadToken
        job = scope.launch {
            try {
                val page = loader(token)
                val seen = videos.mapTo(HashSet()) { it.id }
                val added = page.videos.filter { seen.add(it.id) }
                videos = videos + added
                if (freshOnRefresh) added.forEach { v -> shown += v.id }
                next = page.next
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (mine == loadToken) error = friendly(t)
            } finally {
                if (mine == loadToken) loading = false
            }
        }
    }

    /**
     * Called when the network comes back. The Arabic string the app already shipped
     * promises exactly this ("RawaTube will retry when the connection returns") and
     * nothing did it: the failed screen stayed failed until the user tapped.
     */
    fun retryAfterReconnect() {
        if (error == null) return
        if (videos.isEmpty()) refresh() else loadMore()
    }

    



    private suspend fun loadFresh(): FeedPage {
        val first = loader(null)
        val fresh = LinkedHashMap<String, VideoItem>()
        var token = first.next
        first.videos.filter { it.id !in shown }.forEach { fresh[it.id] = it }
        var pages = 1
        while (fresh.size < FRESH_TARGET && token != null && pages < FRESH_PAGES) {
            val page = loader(token)
            page.videos.filter { it.id !in shown }.forEach { fresh.putIfAbsent(it.id, it) }
            token = page.next
            pages++
        }
        if (fresh.isEmpty()) return first
        return FeedPage(fresh.values.toList(), token, shorts = first.shorts)
    }

    fun reset() {
        job?.cancel()
        shown.clear()
        videos = emptyList(); shorts = emptyList(); next = null; loaded = false; loading = false; error = null
    }

    private companion object {
        const val FRESH_TARGET = 16
        const val FRESH_PAGES = 2
    }

    private fun friendly(t: Throwable) = when (t) {
        is NotSignedInException -> I18n.t("ui_signed_out", "You're signed out.")
        else -> t.message?.takeIf { it.startsWith("YouTube") } ?: YouTube.friendlyError(t)
    }
}


@Stable
class LibraryData(scope: CoroutineScope) {

    val home = FeedState(scope, freshOnRefresh = true, cacheKey = "home") { InnerTube.homeFeed(it) }
    val subscriptions = FeedState(scope) {
        // Signed out: serve the on-device subscriptions imported from a
        // Takeout CSV (#45) instead of failing with "signed out".
        if (Account.signedIn) InnerTube.subscriptionsFeed(it)
        else if (it == null) LocalSubscriptions.feed()
        else FeedPage(emptyList(), null)
    }
    val history = FeedState(scope) { InnerTube.history(it) }

    /**
     * Held here, not in MusicScreen: the tab leaves the composition whenever another tab is
     * selected, and a remembered state inside it meant three requests and a spinner every
     * time the user came back to music.
     */
    val music = MusicFeedState(scope)
    var channels by mutableStateOf<List<ChannelRef>>(emptyList())
        private set
    var playlists by mutableStateOf<List<PlaylistRef>>(emptyList())
        private set
    private val scope = scope

    fun loadChannels() = scope.launch { runCatching { InnerTube.channels() }.onSuccess { channels = it } }
    fun loadPlaylists() = scope.launch { runCatching { InnerTube.playlists() }.onSuccess { playlists = it } }

    fun playlistFeed(id: String) = FeedState(scope) {
        if (id.startsWith(LocalPlaylists.ID_PREFIX)) {
            FeedPage(LocalPlaylists.videosFor(id), null)
        } else if (id == "MDL") {
            val items = Downloads.musicDownloads.map { it.toVideoItem() }
            FeedPage(items, null)
        } else if (id == "DL") {
            FeedPage(emptyList(), null)
        } else {
            InnerTube.playlist(id, it)
        }
    }

    fun reset() {
        home.reset(); subscriptions.reset(); history.reset(); music.reset()
        channels = emptyList(); playlists = emptyList()
    }
}






@Composable
fun rememberScrollToTop(signal: Int): LazyListState {
    val state = rememberLazyListState()
    val initial = remember { signal }
    LaunchedEffect(signal) { if (signal != initial) state.animateScrollToItem(0) }
    return state
}


@Composable
fun FeedList(
    feed: FeedState,
    contentPadding: PaddingValues,
    onOpen: (VideoItem) -> Unit,
    header: LazyListScope.() -> Unit = {},
    scrollToTop: Int = 0,
    pullToRefresh: Boolean = true,

    indicatorTop: Dp = 0.dp,

    videos: List<VideoItem>? = null,

    filterScrollKey: Any? = null,

    channelAvatarSeed: Map<String, String?> = emptyMap(),

    /** When non-empty, a YouTube-style Shorts shelf is woven into the list. */
    shortsShelf: List<VideoItem> = emptyList(),
    onOpenShort: (VideoItem) -> Unit = {},
) {
    val c = MaterialTheme.colorScheme
    // Reordering cards is decorative: the system "remove animations" setting turns it off.
    val reduced = rememberReducedMotion()
    val listVideos = videos ?: feed.videos
    val scope = rememberCoroutineScope()
    LaunchedEffect(listVideos, channelAvatarSeed) {
        ChannelAvatars.resolve(scope, listVideos, channelAvatarSeed)
    }
    val list = rememberScrollToTop(scrollToTop)

    // Jumping back to the top belongs to a real feed change: a refresh that bumps the
    // generation, or a different filter. A tab that was disposed and restored comes back
    // with its saved scroll position, and its first composition must not read the current
    // generation as a change, or every return would jump to the top.
    var seenGeneration by rememberSaveable { mutableStateOf(feed.generation) }
    var seenFilter by rememberSaveable { mutableStateOf(filterScrollKey?.toString().orEmpty()) }
    LaunchedEffect(feed.generation, filterScrollKey) {
        val filter = filterScrollKey?.toString().orEmpty()
        if (feed.generation != seenGeneration || filter != seenFilter) {
            seenGeneration = feed.generation
            seenFilter = filter
            list.scrollToItem(0)
        }
    }
    val nearEnd by remember {
        derivedStateOf {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= list.layoutInfo.totalItemsCount - 4
        }
    }
    val online = Connectivity.online
    LaunchedEffect(online) { if (online) feed.retryAfterReconnect() }
    LaunchedEffect(nearEnd, listVideos.size) { if (nearEnd && listVideos.isNotEmpty()) feed.loadMore() }
    PullToRefresh(enabled = pullToRefresh, refreshing = feed.refreshing, onRefresh = feed::refresh, topPadding = indicatorTop) {
    LazyColumn(state = list, contentPadding = contentPadding) {
        header()
        // YouTube weaves a Shorts shelf into Home after the first few
        // videos; mirror that instead of mixing Shorts in as video cards.
        val shelfAt = if (shortsShelf.isNotEmpty()) minOf(4, listVideos.size) else -1
        if (shelfAt >= 0) {
            items(listVideos.take(shelfAt), key = { it.id }, contentType = { "video" }) { video ->
                VideoCard(
                    video,
                    onClick = { onOpen(video) },
                    modifier = if (reduced) Modifier else Modifier.animateItem(),
                )
            }
            item(key = "shorts_shelf", contentType = "shorts_shelf") { ShortsShelf(shortsShelf, onOpenShort) }
            items(listVideos.drop(shelfAt), key = { it.id }, contentType = { "video" }) { video ->
                VideoCard(
                    video,
                    onClick = { onOpen(video) },
                    modifier = if (reduced) Modifier else Modifier.animateItem(),
                )
            }
        } else {
            items(listVideos, key = { it.id }, contentType = { "video" }) { video ->
                VideoCard(
                    video,
                    onClick = { onOpen(video) },
                    modifier = if (reduced) Modifier else Modifier.animateItem(),
                )
            }
        }
        when {
            feed.error != null && listVideos.isEmpty() -> item {
                EmptyState(
                    icon = Icons.Rounded.CloudOff,
                    title = I18n.t("feed_failed", "Couldn't load this"),
                    body = feed.error.orEmpty(),
                    action = { PillButton(I18n.t("ui_try_again", "Try again"), { feed.refresh() }) },
                )
            }
            feed.loading && listVideos.isEmpty() -> items(4, contentType = { "skeleton" }) { SkeletonCard() }
            // A page that failed mid-scroll used to be swallowed: the spinner kept turning
            // to the end of the list and nothing said the load had stopped.
            feed.error != null -> item(key = "loadMoreFailed") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        feed.error.orEmpty(),
                        color = c.onSurfaceVariant,
                        fontSize = TextSize.Body,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    PillButton(I18n.t("ui_try_again", "Try again"), { feed.loadMore() })
                }
            }
            feed.loading || feed.hasMore -> item {
                Box(Modifier.fillMaxWidth().padding(28.dp), Alignment.Center) {
                    CircularProgressIndicator(color = c.primary, strokeWidth = 4.dp, modifier = Modifier.size(32.dp))
                }
            }
        }
    }
    }
}





@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PullToRefresh(enabled: Boolean, refreshing: Boolean, onRefresh: () -> Unit, topPadding: Dp = 0.dp, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    val c = MaterialTheme.colorScheme
    val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        state = pull,
        indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = refreshing,
                containerColor = c.primaryContainer, color = c.onPrimaryContainer,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topPadding),
            )
        },
    ) { content() }
}


/** YouTube-style Shorts shelf for Home: a titled horizontal row of portrait cards. */
@Composable
fun ShortsShelf(shorts: List<VideoItem>, onOpenShort: (VideoItem) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.PlayCircle,
                contentDescription = null,
                tint = c.error,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                I18n.t("tab_shorts", "Shorts"),
                fontWeight = FontWeight.ExtraBold,
                fontSize = TextSize.Subtitle,
                color = c.onSurface,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shorts.take(8), key = { "shelf-" + it.id }, contentType = { "short" }) { short ->
                Column(
                    Modifier
                        .width(112.dp)
                        .pressable(pressedScale = 0.96f) { onOpenShort(short) },
                ) {
                    Thumbnail(short.thumbnail, Modifier.fillMaxWidth().aspectRatio(3f / 4f), radius = 12, videoId = short.id)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        short.title,
                        fontSize = TextSize.Secondary,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = c.onSurface,
                    )
                    if (short.views > 0) {
                        Text(
                            formatCount(short.views) + " " + I18n.t("views", "views"),
                            fontSize = TextSize.Secondary,
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
