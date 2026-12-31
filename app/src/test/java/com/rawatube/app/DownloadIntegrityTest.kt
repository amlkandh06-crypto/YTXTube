package com.rawatube.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two decisions that keep a corrupt download from being recorded as complete.
 *
 * These are the cases that were wrong or untested before: a pre-allocated file being trusted as
 * a resume point, and a sidecar that adds up to the total but does not cover every chunk.
 */
class DownloadIntegrityTest {

    @Test
    fun `a file with a chunk sidecar is never resumed from its length`() {
        // The chunked path pre-allocates with setLength(total), so a 500 MB file can hold 0 real
        // bytes and still measure 500 MB. Resuming from that length would read zeros.
        assertEquals(0L, DownloadIntegrity.resumePoint(500_000_000L, sidecarExists = true))
        assertEquals(0L, DownloadIntegrity.resumePoint(1L, sidecarExists = true))
    }

    @Test
    fun `a plain partial file resumes from its length`() {
        assertEquals(12_345L, DownloadIntegrity.resumePoint(12_345L, sidecarExists = false))
    }

    @Test
    fun `a missing file resumes from zero`() {
        assertEquals(0L, DownloadIntegrity.resumePoint(0L, sidecarExists = false))
        assertEquals(0L, DownloadIntegrity.resumePoint(-1L, sidecarExists = false))
    }

    @Test
    fun `chunked transfer is complete only when every chunk is in the sidecar`() {
        assertTrue(
            DownloadIntegrity.chunkedTransferComplete(listOf(0, 1, 2, 3), 4, 400L, 400L),
        )
        // Right total, but chunk 3 never landed: the file is not complete.
        assertFalse(
            DownloadIntegrity.chunkedTransferComplete(listOf(0, 1, 2), 4, 400L, 400L),
        )
        // Every chunk recorded, but the bytes do not add up.
        assertFalse(
            DownloadIntegrity.chunkedTransferComplete(listOf(0, 1, 2, 3), 4, 399L, 400L),
        )
    }

    @Test
    fun `duplicate and out of range chunk ids do not count twice`() {
        assertFalse(
            DownloadIntegrity.chunkedTransferComplete(listOf(0, 0, 1, 2, 9), 4, 400L, 400L),
        )
    }

    @Test
    fun `an unknown total is never complete`() {
        assertFalse(DownloadIntegrity.chunkedTransferComplete(listOf(0), 1, 0L, -1L))
        assertFalse(DownloadIntegrity.chunkedTransferComplete(listOf(0), 0, 0L, 0L))
    }
}
