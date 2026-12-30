package com.rawatube.app

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import org.schabi.newpipe.extractor.stream.VideoStream
import java.util.Locale

/**
 * Best-effort HDR gate.
 *
 * YouTube exposes HDR as 10-bit VP9 profile 2 and 10-bit AV1, and some videos as HEVC Main10. An
 * HDR rendition is only picked when three things agree: the screen can show HDR, a decoder for
 * that exact codec family is present with a 10-bit profile, and the user has not switched HDR off.
 *
 * Three things were wrong before:
 *
 *  - the capabilities were read once, in Application.onCreate. A TV that gets its HDMI display
 *    later, or a phone that switches to a different panel, kept the answer it had at boot;
 *  - every HEVC stream counted as HDR, because the codec check only looked at the "hev1"/"hvc1"
 *    prefix. Main-profile (8-bit) HEVC is not HDR, so those videos were offered as HDR and then
 *    went through the HDR path for nothing;
 *  - nothing re-checked when the window could not enter HDR colour mode.
 *
 * The screen and decoder answers are now re-read whenever the display set changes or the
 * configuration does, and [isSupported] reports what this device can do right now.
 *
 * What this does NOT fix: the video is drawn into a TextureView, which is an SDR surface, so even
 * a supported panel receives tone-mapped frames. Passing HDR through needs a SurfaceView, which
 * cannot be scaled by the player's expand/morph animation or moved into picture-in-picture the way
 * the shared texture is; that is a rendering rework, not a detection fix, and it is called out in
 * the report rather than half-done here.
 */
object HdrSupport {

    private const val TAG = "RawaTube"

    @Volatile
    private var displayHdr = false

    @Volatile
    private var vp9Hdr = false

    @Volatile
    private var av1Hdr = false

    @Volatile
    private var hevcHdr = false

    /** False when this build has no HDR path at all (below API 24). */
    @Volatile
    private var detectable = false

    @Volatile
    private var listening = false

    fun init(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            detectable = false
            return
        }
        detectable = true
        refresh(context)
        if (!listening) {
            listening = true
            // The display set changes when an HDMI/TV output appears or disappears, and that is
            // exactly when the answer has to be recomputed: the app used to keep the boot answer
            // for the whole session.
            runCatching {
                val manager = context.getSystemService(DisplayManager::class.java)
                manager?.registerDisplayListener(
                    object : DisplayManager.DisplayListener {
                        override fun onDisplayAdded(displayId: Int) = refresh(context)
                        override fun onDisplayRemoved(displayId: Int) = refresh(context)
                        override fun onDisplayChanged(displayId: Int) = refresh(context)
                    },
                    Handler(Looper.getMainLooper()),
                )
            }.onFailure { Log.w(TAG, "could not watch for display changes", it) }
            runCatching {
                context.applicationContext.registerComponentCallbacks(
                    object : android.content.ComponentCallbacks {
                        override fun onConfigurationChanged(newConfig: android.content.res.Configuration) = refresh(context)
                        override fun onLowMemory() = Unit
                    },
                )
            }
        }
    }

    /** Re-reads the screen and the decoders. Cheap enough to call when anything might have changed. */
    fun refresh(context: Context) {
        if (!detectable) return
        runCatching {
            @Suppress("DEPRECATION")
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.display
            else context.getSystemService(WindowManager::class.java)?.defaultDisplay
            val types = display?.hdrCapabilities?.supportedHdrTypes
            displayHdr = types != null && types.isNotEmpty()
            if (displayHdr) detectHdrDecoders() else {
                vp9Hdr = false
                av1Hdr = false
                hevcHdr = false
            }
        }.onFailure { Log.w(TAG, "HDR detection failed", it) }
    }

    /** True when this screen and at least one decoder can do HDR right now. */
    val isSupported: Boolean get() = detectable && displayHdr && (vp9Hdr || av1Hdr || hevcHdr)

    /** True when the screen itself can show HDR, whatever the decoders can do. */
    val displaySupportsHdr: Boolean get() = detectable && displayHdr

    /**
     * True for a 10-bit HDR rendition, independent of whether this screen can show it. HEVC only
     * counts at Main10: Main profile (8-bit) HEVC is ordinary SDR and used to be treated as HDR.
     */
    fun isHdrCodec(stream: VideoStream): Boolean {
        val codec = stream.codec?.lowercase(Locale.US).orEmpty()
        return when {
            codec.contains("vp9.2") || codec.contains("vp09.02") -> true
            codec.startsWith("av01") -> av1BitDepth(codec) >= 10
            codec.startsWith("hev1") || codec.startsWith("hvc1") -> hevcProfileIdc(codec) == 2
            else -> false
        }
    }

    /** True only for an HDR rendition this device can actually decode and display. */
    fun isHdr(stream: VideoStream): Boolean {
        if (!isSupported || !isHdrCodec(stream)) return false
        val codec = stream.codec?.lowercase(Locale.US).orEmpty()
        return when {
            codec.contains("vp9.2") || codec.contains("vp09.02") -> vp9Hdr
            codec.startsWith("av01") -> av1Hdr
            codec.startsWith("hev1") || codec.startsWith("hvc1") -> hevcHdr
            else -> false
        }
    }

    /** One line for the report and for the diagnostics row in Settings. */
    fun describe(): String = buildString {
        append(if (isSupported) "HDR ready" else "HDR off")
        append(" · screen=").append(if (displayHdr) "yes" else "no")
        append(" · vp9=").append(if (vp9Hdr) "yes" else "no")
        append(" · av1=").append(if (av1Hdr) "yes" else "no")
        append(" · hevc=").append(if (hevcHdr) "yes" else "no")
    }

    /**
     * AV1 codec strings look like "av01.0.08M.10": the fourth component is the bit depth.
     */
    private fun av1BitDepth(codec: String): Int =
        codec.split('.').getOrNull(3)?.take(2)?.toIntOrNull() ?: 0

    /**
     * HEVC codec strings look like "hev1.2.4.L120.B0": the second component is the profile idc,
     * and 2 is Main10 (10-bit). Anything else - including the common "hev1.1.6.L93.B0" Main
     * profile - is 8-bit and therefore not HDR.
     */
    private fun hevcProfileIdc(codec: String): Int =
        codec.split('.').getOrNull(1)?.toIntOrNull() ?: -1

    private fun detectHdrDecoders() {
        val codecs = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        }.getOrDefault(emptyArray())
        var vp9 = false
        var av1 = false
        var hevc = false
        for (codec in codecs) {
            if (codec.isEncoder) continue
            for (type in codec.supportedTypes) {
                val profiles = runCatching {
                    codec.getCapabilitiesForType(type).profileLevels.map { it.profile }.toSet()
                }.getOrDefault(emptySet())
                when (type) {
                    "video/x-vnd.on2.vp9" -> if (profiles.any { it in VP9_HDR_PROFILES }) vp9 = true
                    "video/av01" -> if (profiles.any { it in AV1_HDR_PROFILES }) av1 = true
                    "video/hevc" -> if (profiles.any { it in HEVC_HDR_PROFILES }) hevc = true
                }
            }
        }
        vp9Hdr = vp9
        av1Hdr = av1
        hevcHdr = hevc
    }

    private val VP9_HDR_PROFILES = setOf(
        MediaCodecInfo.CodecProfileLevel.VP9Profile2,
        MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR,
        MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus,
    )

    private val AV1_HDR_PROFILES = buildSet {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10)
            add(MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10)
            add(MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus)
        } else {
            add(2) // AV1ProfileMain10 value
        }
    }

    private val HEVC_HDR_PROFILES = setOf(
        MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10,
        MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10,
        MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus,
    )
}
