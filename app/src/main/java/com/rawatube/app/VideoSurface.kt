package com.rawatube.app

import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player


val LocalVideoSurface = androidx.compose.runtime.staticCompositionLocalOf<@Composable (Modifier) -> Unit> { { m -> VideoSurface(null, m) } }


val NoVideoSurface: @Composable (Modifier) -> Unit = {}











object SharedVideoTexture {
    var texture: SurfaceTexture? = null
        private set
    var surface: Surface? = null
        private set

    var version by mutableIntStateOf(0)
        private set

    private var consumers = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val releaseTask = Runnable { if (consumers == 0) release() }

    /**
     * A consumer arrived. Cancels a pending release, so switching tabs does not tear the
     * texture down between two screens that both want it.
     */
    fun attach() {
        consumers++
        main.removeCallbacks(releaseTask)
    }

    /** The last consumer left: release after a grace period, unless one comes back. */
    fun detach() {
        consumers = (consumers - 1).coerceAtLeast(0)
        if (consumers == 0) {
            main.removeCallbacks(releaseTask)
            main.postDelayed(releaseTask, 1_000L)
        }
    }

    /** Releases the texture and the surface. Safe to call more than once. */
    fun release() {
        runCatching { surface?.release() }
        runCatching { texture?.release() }
        surface = null
        texture = null
        version++
    }

    fun adopt(view: TextureView, fresh: SurfaceTexture) {
        val kept = texture
        if (kept == null) {
            texture = fresh
            surface = Surface(fresh)
            version++
        } else if (kept !== fresh) {

            runCatching { view.setSurfaceTexture(kept) }
                .onFailure { Log.w("RawaTube", "couldn't re-attach the video texture", it) }
        }
    }
}





@Composable
fun VideoSurface(player: Player?, modifier: Modifier = Modifier) {
    DisposableEffect(Unit) {
        SharedVideoTexture.attach()
        onDispose { SharedVideoTexture.detach() }
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply {

                SharedVideoTexture.texture?.let { runCatching { setSurfaceTexture(it) } }
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) = SharedVideoTexture.adopt(this@apply, st)
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = st !== SharedVideoTexture.texture
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = AvSync.onFrameDrawn()
                }
                addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {

                        val kept = SharedVideoTexture.texture ?: return
                        if (surfaceTexture !== kept) runCatching { setSurfaceTexture(kept) }
                    }
                    override fun onViewDetachedFromWindow(v: View) {}
                })
            }
        },
    )
    val version = SharedVideoTexture.version
    LaunchedEffect(player, version) {
        val surface = SharedVideoTexture.surface ?: return@LaunchedEffect
        player?.setVideoSurface(surface)
    }
}
