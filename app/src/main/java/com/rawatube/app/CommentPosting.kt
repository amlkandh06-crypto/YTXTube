package com.rawatube.app

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException











object CommentPosting {
    private class VideoParams(
        var createComment: String? = null,
        val reply: MutableMap<String, String> = HashMap(),

        val like: MutableMap<String, Pair<String?, String?>> = HashMap(),
        var next: String? = null,
        var started: Boolean = false,
    )

    private val cache = HashMap<String, VideoParams>()
    private val lock = Mutex()

    /**
     * First-page loads in flight, one per video. The mutex used to be held across the network
     * calls, so a reply or a like on any video waited for every page fetch happening anywhere
     * in the app. Network work now runs outside the lock; this gate only makes concurrent
     * callers for the same video wait for the one load instead of racing it.
     */
    private val firstPages = HashMap<String, CompletableDeferred<Unit>>()
    private const val MAX_PAGES = 8

    fun forget(videoId: String) { cache.remove(videoId) }

    suspend fun comment(videoId: String, text: String) = withContext(Dispatchers.IO) {
        Account.refreshConfigIfStale()
        val params = withVideoParams(videoId) { vp ->
            ensureFirstPage(videoId, vp)
            vp.createComment
        } ?: throw IOException(I18n.t("ui_comments_off", "Comments are turned off or can't be posted on this video."))
        checkPosted(
            InnerTube.post("comment/create_comment", JSONObject().put("commentText", text).put("createCommentParams", params)),
        )
    }

    suspend fun reply(videoId: String, threadId: String, text: String) = withContext(Dispatchers.IO) {
        val params = withVideoParams(videoId) { vp ->
            ensureFirstPage(videoId, vp)
            findReplyParams(vp, threadId)
        } ?: throw IOException(I18n.t("ui_reply_missing", "Couldn't find that comment to reply to. Try again."))
        checkPosted(
            InnerTube.post("comment/create_comment_reply", JSONObject().put("commentText", text).put("createReplyParams", params)),
        )
    }


    suspend fun setLiked(videoId: String, commentId: String, liked: Boolean) = withContext(Dispatchers.IO) {
        val action = withVideoParams(videoId) { vp ->
            ensureFirstPage(videoId, vp)
            var pages = 1
            while (true) {
                val cached = lock.withLock { vp.like[commentId] }
                if (cached != null || pages >= MAX_PAGES) break
                val token = lock.withLock { vp.next } ?: break
                val parsed = fetchPage(token)
                lock.withLock { applyPage(vp, parsed) }
                pages++
            }
            val (likeAction, unlikeAction) = lock.withLock { vp.like[commentId] } ?: (null to null)
            if (liked) likeAction else unlikeAction
        } ?: throw IOException(I18n.t("ui_like_missing", "Couldn't find that comment to like. Try again."))
        InnerTube.post("comment/perform_comment_action", JSONObject().put("actions", JSONArray().put(action)))
        Unit
    }

    /** Runs [block] on the cached params for [videoId]; the lock is held only around state. */
    private suspend fun <T> withVideoParams(videoId: String, block: suspend (VideoParams) -> T): T =
        block(lock.withLock { cache.getOrPut(videoId) { VideoParams() } })

    private suspend fun ensureFirstPage(videoId: String, vp: VideoParams) {
        val pending = lock.withLock {
            if (vp.started) {
                firstPages[videoId]?.let { it to false }
            } else {
                vp.started = true
                CompletableDeferred<Unit>().also { firstPages[videoId] = it } to true
            }
        } ?: return
        val (gate, owner) = pending
        if (!owner) {
            // Another caller is already fetching this page; wait for its result instead of
            // firing a second identical request.
            gate.await()
            return
        }
        try {
            val token = fetchFirstPage(videoId)
            if (token != null) {
                val parsed = fetchPage(token)
                lock.withLock { applyPage(vp, parsed) }
            }
            gate.complete(Unit)
        } catch (t: Throwable) {
            // A failed first page must not leave the video marked as started. It did, and every
            // comment, reply and like after one network failure then found no params and
            // reported the thread as closed until the app was restarted.
            lock.withLock { vp.started = false }
            gate.completeExceptionally(t)
            throw t
        } finally {
            lock.withLock { if (firstPages[videoId] === gate) firstPages.remove(videoId) }
        }
    }

    private fun fetchFirstPage(videoId: String): String? {
        val next = InnerTube.post("next", JSONObject().put("videoId", videoId))
        var token: String? = null
        next.forEachObject { obj ->
            if (token == null && obj.optString("sectionIdentifier") == "comment-item-section") {
                token = obj.collectStrings("token").firstOrNull()
            }
        }
        return token
    }

    private fun fetchPage(token: String) = parsePage(InnerTube.post("next", JSONObject().put("continuation", token)))

    /** Mutates [vp]; callers hold [lock]. */
    private fun applyPage(vp: VideoParams, parsed: ParsedPage) {
        if (vp.createComment == null) vp.createComment = parsed.createComment
        vp.reply.putAll(parsed.replyParams)
        vp.like.putAll(parsed.likeActions)
        vp.next = parsed.next
    }

    private suspend fun findReplyParams(vp: VideoParams, threadId: String): String? {
        var pages = 1
        while (true) {
            val cached = lock.withLock { vp.reply[threadId] }
            if (cached != null || pages >= MAX_PAGES) return cached
            val token = lock.withLock { vp.next } ?: return null
            val parsed = fetchPage(token)
            lock.withLock { applyPage(vp, parsed) }
            pages++
        }
    }

    internal class ParsedPage(
        val createComment: String?,
        val replyParams: Map<String, String>,

        val threadsWithToolbar: Set<String>,
        val likeActions: Map<String, Pair<String?, String?>> = emptyMap(),
        val next: String?,
    )

    internal fun parsePage(page: JSONObject): ParsedPage {

        val entities = HashMap<String, JSONObject>()

        page.forEachObject { obj ->
            val key = obj.optString("entityKey")
            val payload = obj.optJSONObject("payload")
            if (key.isNotEmpty() && payload != null) entities[key] = payload
        }
        val replies = HashMap<String, String>()
        val toolbars = HashSet<String>()
        val likes = HashMap<String, Pair<String?, String?>>()
        page.walk { key, obj ->
            if (key == "commentViewModel" && obj.has("commentId")) {
                val id = obj.optString("commentId")
                val toolbar = entities[obj.optString("toolbarSurfaceKey")] ?: return@walk
                toolbars += id
                toolbar.collectStrings("createReplyParams").firstOrNull()?.let { replies[id] = it }

                val likeAction = toolbar.optJSONObject("likeCommand")?.collectStrings("action")?.firstOrNull()
                val unlikeAction = toolbar.optJSONObject("unlikeCommand")?.collectStrings("action")?.firstOrNull()
                if (likeAction != null || unlikeAction != null) likes[id] = likeAction to unlikeAction
            }
        }


        var next: String? = null
        page.walk { key, obj ->
            if (key == "reloadContinuationItemsCommand" || key == "appendContinuationItemsAction") {
                val items = obj.optJSONArray("continuationItems") ?: return@walk
                if (!items.hasThreads()) return@walk
                items.optJSONObject(items.length() - 1)?.optJSONObject("continuationItemRenderer")
                    ?.collectStrings("token")?.firstOrNull()?.let { next = it }
            }
        }
        return ParsedPage(
            createComment = page.collectStrings("createCommentParams").firstOrNull(),
            replyParams = replies, threadsWithToolbar = toolbars, likeActions = likes, next = next,
        )
    }

    private fun JSONArray.hasThreads() = (0 until length()).any { optJSONObject(it)?.has("commentThreadRenderer") == true }

    private fun checkPosted(response: JSONObject) {
        val text = response.toString()
        if ("STATUS_FAILED" in text || !(text.contains("createCommentAction") || text.contains("createCommentReplyAction") || text.contains("STATUS_SUCCEEDED"))) {
            Log.w("RawaTube", "comment post response: ${text.take(600)}")
            throw IOException(I18n.t("ui_comment_rejected", "YouTube didn't accept the comment."))
        }
    }
}
