package com.tensei.ytxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three caption formats YouTube hands back, in the shapes the player actually
 * receives them. Captions are all-or-nothing: a format that silently parses to an
 * empty list looks identical to a video with no captions at all.
 */
class SubtitleParserTest {

    @Test
    fun `webvtt cues keep their times and drop markup`() {
        val vtt = """
            WEBVTT

            00:00:01.000 --> 00:00:03.500
            Hello &amp; welcome

            00:00:04.000 --> 00:00:06.000
            Second <b>line</b>
        """.trimIndent()

        val cues = SubtitleParser.parse(vtt)

        assertEquals(2, cues.size)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
        assertEquals("Hello & welcome", cues[0].text)
        assertEquals("Second line", cues[1].text)
    }

    @Test
    fun `ttml with millisecond attributes is read as is`() {
        val ttml = """<p t="18640" d="3240">A line of speech</p>"""

        val cues = SubtitleParser.parse(ttml)

        assertEquals(1, cues.size)
        assertEquals(18_640L, cues[0].startMs)
        assertEquals(18_640L + 3_240L, cues[0].endMs)
        assertEquals("A line of speech", cues[0].text)
    }

    @Test
    fun `ttml with clock times converts to milliseconds`() {
        val ttml = """<p begin="00:00:18.640" end="00:00:21.880">Another line</p>"""

        val cues = SubtitleParser.parse(ttml)

        assertEquals(1, cues.size)
        assertEquals(18_640L, cues[0].startMs)
        assertEquals(21_880L, cues[0].endMs)
    }

    @Test
    fun `the older xml format reads seconds`() {
        val xml = """<text start="1.5" dur="2.0">Old format</text>"""

        val cues = SubtitleParser.parse(xml)

        assertEquals(1, cues.size)
        assertEquals(1_500L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
    }

    @Test
    fun `an empty or unknown payload parses to nothing instead of throwing`() {
        assertTrue(SubtitleParser.parse("").isEmpty())
        assertTrue(SubtitleParser.parse("   ").isEmpty())
        assertTrue(SubtitleParser.parse("not a caption file at all").isEmpty())
    }

    @Test
    fun `sponsorblock categories resolve by their api key and reject unknown ones`() {
        assertEquals(SponsorBlock.Category.Sponsor, SponsorBlock.Category.of("sponsor"))
        assertEquals(SponsorBlock.Category.MusicOffTopic, SponsorBlock.Category.of("music_offtopic"))
        assertEquals(null, SponsorBlock.Category.of("not_a_category"))
    }
}
