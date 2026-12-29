package com.tensei.ytxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure decision logic that used to be untested: which tier a rendition belongs to,
 * how a thumbnail URL is read, and how a version string is compared. These are the
 * parts that break silently when YouTube changes a shape or someone edits a ladder.
 */
class QualityAndUrlTest {

    @Test
    fun landscapeIsSizedByHeight() {
        assertEquals(1080, qualityTier(1920, 1080))
        assertEquals(720, qualityTier(1280, 720))
    }

    @Test
    fun portraitShortsAreSizedByTheShortSide() {
        // A 1080x1920 Short is 1080p, not 2160p: the naive height read got this wrong.
        assertEquals(1080, qualityTier(1080, 1920))
        assertEquals(720, qualityTier(720, 1280))
    }

    @Test
    fun ultrawideIsSizedByTheHeightEquivalent() {
        // 2560x1080 is a 21:9 frame: 2560 * 9 / 16 = 1440, so it lands on the 1440 rung
        // rather than being read as a 1080p frame from its height alone.
        assertEquals(1440, qualityTier(2560, 1080))
        assertEquals(1080, qualityTier(1920, 800))
    }

    @Test
    fun unknownSizeIsTierZero() {
        assertEquals(0, qualityTier(0, 0))
        assertEquals(0, qualityTier(1920, 0))
    }

    @Test
    fun tierSnapsToTheNearestRung() {
        assertEquals(480, qualityTier(854, 480))
        assertEquals(1440, qualityTier(2560, 1440))
        assertEquals(4320, qualityTier(7680, 4320))
    }

    @Test
    fun videoIdIsReadFromAThumbnailUrl() {
        assertEquals(
            "dQw4w9WgXcQ",
            ytVideoIdFromThumbUrl("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg"),
        )
        assertNull(ytVideoIdFromThumbUrl("https://example.com/nothing.jpg"))
    }

    @Test
    fun lowRungThumbnailsAreRecognised() {
        assertTrue(isLowRungYtimgUrl("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"))
        assertTrue(isLowRungYtimgUrl("https://i.ytimg.com/vi/dQw4w9WgXcQ/default.jpg?sqp=abc"))
        assertFalse(isLowRungYtimgUrl("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg"))
    }

    @Test
    fun versionComparisonHandlesTagsAndSuffixes() {
        assertTrue(isNewerVersion("2.3.1", "2.3.0"))
        assertTrue(isNewerVersion("v2.4", "2.3.9"))
        assertTrue(isNewerVersion("3.0.0", "2.99.99"))
        assertFalse(isNewerVersion("2.3.0", "2.3.0"))
        assertFalse(isNewerVersion("2.2.9", "2.3.0"))
    }

    @Test
    fun channelIdIsOnlyTakenFromAChannelUrl() {
        val video = VideoItem(
            id = "dQw4w9WgXcQ",
            title = "t",
            channel = "c",
            channelUrl = "https://www.youtube.com/channel/UCabc123",
            thumbnail = null,
            avatar = null,
            durationSec = 60,
            views = 0,
            uploaded = null,
        )
        assertEquals("UCabc123", video.channelId())
        assertNull(video.copy(channelUrl = "https://www.youtube.com/@handle").channelId())
    }

    @Test
    fun shortsAreDetectedByFlagOrLength() {
        val base = VideoItem(
            id = "x",
            title = "t",
            channel = "c",
            channelUrl = null,
            thumbnail = null,
            avatar = null,
            durationSec = 60,
            views = 0,
            uploaded = null,
        )
        assertTrue(base.looksShort())
        assertTrue(base.copy(durationSec = 300, isShort = true).looksShort())
        assertFalse(base.copy(durationSec = 300).looksShort())
    }
}
