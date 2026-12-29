package com.rawatube.app.potoken

import android.util.Log
import android.webkit.CookieManager
import com.rawatube.app.RawaTubeApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class PoTokenGenerator {
  private val TAG = "PoTokenGenerator"

  private val webViewSupported by lazy { runCatching { CookieManager.getInstance() }.isSuccess }
  private var webViewBadImpl = false

  private val webPoTokenGenLock = Mutex()
  private var webPoTokenSessionId: String? = null
  private var webPoTokenStreamingPot: String? = null
  private var webPoTokenGenerator: PoTokenWebView? = null

  fun initialize() {
    if (!webViewSupported || webViewBadImpl) return
    kotlinx.coroutines.GlobalScope.launch(Dispatchers.Main) {
      try {
        webPoTokenGenLock.withLock {
          if (webPoTokenGenerator == null) {
            Log.d(TAG, "Pre-initializing PoTokenWebView in background...")
            webPoTokenSessionId = "init-" + System.currentTimeMillis()
            webPoTokenGenerator =
              PoTokenWebView.getNewPoTokenGenerator(RawaTubeApplication.appContext)
            webPoTokenStreamingPot = webPoTokenGenerator!!.generatePoToken(webPoTokenSessionId!!)
          }
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to pre-initialize PoTokenWebView", e)
      }
    }
  }

  fun getWebClientPoToken(videoId: String, sessionId: String): PoTokenResult? {
    Log.d(TAG, "getWebClientPoToken called: videoId=$videoId, sessionId=$sessionId")
    Log.d(TAG, "WebView state: supported=$webViewSupported, badImpl=$webViewBadImpl")
    if (!webViewSupported || webViewBadImpl) {
      Log.d(TAG, "WebView not available: supported=$webViewSupported, badImpl=$webViewBadImpl")
      return null
    }

    return try {
      Log.d(TAG, "Calling runBlocking to generate poToken (timeout=${POTOKEN_TIMEOUT_MS}ms)...")
      runBlocking {
        withTimeout(POTOKEN_TIMEOUT_MS) {
          getWebClientPoToken(videoId, sessionId, forceRecreate = false)
        }
      }
    } catch (e: TimeoutCancellationException) {
      Log.w(TAG, "poToken generation timed out after ${POTOKEN_TIMEOUT_MS}ms; proceeding without PoToken")
      teardownAsync()
      null
    } catch (e: Exception) {
      Log.e(TAG, "poToken generation exception: ${e.javaClass.simpleName}: ${e.message}", e)
      when (e) {
        is BadWebViewException -> {
          Log.e(TAG, "Could not obtain poToken because WebView is broken", e)
          webViewBadImpl = true
          null
        }
        else -> throw e
      }
    }
  }

  /**
   * Closes and forgets the WebView without blocking the caller.
   *
   * The timeout path used to run a second runBlocking that hopped to Dispatchers.Main to
   * close the WebView: called from the main thread that deadlocks (the block waits for a
   * looper that is waiting for the block), and from any other thread it blocked the caller
   * for up to another full timeout. The teardown is fire-and-forget now, and it only
   * discards the instance it actually closed so a generator created in the meantime survives.
   */
  private fun teardownAsync() {
    GlobalScope.launch(Dispatchers.Main) {
      webPoTokenGenLock.withLock {
        val doomed = webPoTokenGenerator ?: return@withLock
        try {
          doomed.close()
        } catch (closeEx: Exception) {
          Log.e(TAG, "Exception closing PoTokenWebView during timeout cleanup", closeEx)
        }
        if (webPoTokenGenerator === doomed) {
          webPoTokenGenerator = null
          webPoTokenStreamingPot = null
          webPoTokenSessionId = null
        }
      }
    }
  }

  private companion object {
    const val POTOKEN_TIMEOUT_MS = 8_000L
  }

  private suspend fun getWebClientPoToken(
    videoId: String,
    sessionId: String,
    forceRecreate: Boolean
  ): PoTokenResult {
    Log.d(TAG, "Web poToken requested: videoId=$videoId, sessionId=$sessionId")

    val (poTokenGenerator, streamingPot, hasBeenRecreated) =
      webPoTokenGenLock.withLock {
        val shouldRecreate =
          forceRecreate ||
            webPoTokenGenerator == null ||
            webPoTokenGenerator!!.isExpired ||
            webPoTokenSessionId != sessionId

        if (shouldRecreate) {
          Log.d(TAG, "Creating new PoTokenWebView (forceRecreate=$forceRecreate)")
          webPoTokenSessionId = sessionId

          withContext(Dispatchers.Main) { webPoTokenGenerator?.close() }


          webPoTokenGenerator = PoTokenWebView.getNewPoTokenGenerator(RawaTubeApplication.appContext)



          webPoTokenStreamingPot = webPoTokenGenerator!!.generatePoToken(webPoTokenSessionId!!)
          Log.d(TAG, "Streaming poToken generated for sessionId=${webPoTokenSessionId?.take(20)}...")
        }

        Triple(webPoTokenGenerator!!, webPoTokenStreamingPot!!, shouldRecreate)
      }

    val playerPot =
      try {
        poTokenGenerator.generatePoToken(videoId)
      } catch (throwable: Throwable) {
        if (hasBeenRecreated) {
          throw throwable
        } else {
          Log.e(TAG, "Failed to obtain poToken, retrying", throwable)
          return getWebClientPoToken(videoId = videoId, sessionId = sessionId, forceRecreate = true)
        }
      }

    Log.d(TAG, "poToken generated successfully: session=${streamingPot.take(20)}..., video=${playerPot.take(20)}...")

    return PoTokenResult(
      playerRequestPoToken = playerPot,
      streamingDataPoToken = streamingPot,
    )
  }
}
