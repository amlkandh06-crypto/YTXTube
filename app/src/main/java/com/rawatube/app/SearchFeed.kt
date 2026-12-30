package com.rawatube.app

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Search results as a paged list with filters.
 *
 * Search used to be a single request: [YouTube.search] returned one page, live streams were
 * dropped on the way in, and there was no way to ask for anything else. This keeps the pages
 * coming, keeps live results, and filters what is loaded.
 *
 * It also carries a load token, the same guard [FeedState] got: two searches in quick succession
 * (a tap and a keyboard submit) used to race, and the slower one wrote its results - or its
 * CancellationException, which `runCatching` used to swallow - over the newer one. Here a load
 * that is no longer the current one simply stops.
 */
@Stable
class SearchFeed(
    private val scope: CoroutineScope,
    private val loader: suspend (query: String, next: String?) -> FeedPage = { query, next ->
        YouTube.searchPage(query, next)
    },
) {
    /** What the user asked to see. Live is a filter, not an exclusion. */
    enum class Filter(val key: String, val english: String) {
        All("all", "All"),
        Videos("videos", "Videos"),
        Live("live", "Live"),
        Shorts("shorts", "Shorts");

        val label: String get() = I18n.t("search_filter_$key", english)
    }

    var query by mutableStateOf("")
        private set
    var filter by mutableStateOf(Filter.All)
        private set

    /** Every page loaded for [query], before the filter is applied. */
    var loaded by mutableStateOf<List<VideoItem>>(emptyList())
        private set

    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var next: String? = null
    private var job: Job? = null
    private var token = 0

    val hasMore: Boolean get() = next != null

    /** What the screen shows: the loaded pages with the current filter applied. */
    val results: List<VideoItem>
        get() = when (filter) {
            Filter.All -> loaded
            Filter.Videos -> loaded.filter { !it.isLive && !it.looksShort() }
            Filter.Live -> loaded.filter { it.isLive }
            Filter.Shorts -> loaded.filter { it.looksShort() && !it.isLive }
        }

    // Named chooseFilter, not setFilter: a Kotlin property `filter` already generates a
    // setFilter JVM method, so the two clashed at compile time.
    fun chooseFilter(value: Filter) {
        if (filter == value) return
        filter = value
        // A filter that empties the visible list while more pages exist should fetch, not sit on
        // "nothing found": the matching items may be on the next page.
        if (results.isEmpty() && hasMore) loadMore()
    }

    /** Starts a new search. A blank query clears the state. */
    fun search(text: String) {
        val clean = text.trim()
        job?.cancel()
        val mine = ++token
        query = clean
        loaded = emptyList()
        next = null
        error = null
        if (clean.isEmpty()) {
            loading = false
            return
        }
        loading = true
        job = scope.launch {
            try {
                val page = loader(clean, null)
                if (mine != token) return@launch
                loaded = page.videos
                next = page.next
            } catch (e: kotlinx.coroutines.CancellationException) {
                // A newer search replaced this one; that is not an error.
                throw e
            } catch (t: Throwable) {
                if (mine == token) error = YouTube.friendlyError(t)
            } finally {
                if (mine == token) loading = false
            }
        }
    }

    fun loadMore() {
        val page = next ?: return
        val q = query
        if (q.isEmpty() || loading) return
        val mine = ++token
        loading = true
        job = scope.launch {
            try {
                val more = loader(q, page)
                if (mine != token) return@launch
                val seen = loaded.mapTo(HashSet()) { it.id }
                loaded = loaded + more.videos.filter { seen.add(it.id) }
                next = more.next
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (mine == token) error = YouTube.friendlyError(t)
            } finally {
                if (mine == token) loading = false
            }
        }
    }

    fun retry() {
        if (query.isBlank()) return
        if (loaded.isEmpty()) search(query) else loadMore()
    }

    fun clear() {
        job?.cancel()
        token++
        query = ""
        loaded = emptyList()
        next = null
        error = null
        loading = false
    }
}
