package com.rawatube.app

/**
 * The two decisions the download engine has to get right, kept out of the IO so they can be
 * tested on the JVM without a device or a network.
 *
 * Both exist because the same mistake was possible in two places: trusting a file's length as a
 * measure of how much of it is real. The chunked transfer pre-allocates its file with
 * `setLength(total)`, so from the first second the file is full length and full of zeros.
 */
object DownloadIntegrity {

    /**
     * Where a transfer may resume from.
     *
     * A file that still has its chunk sidecar was pre-allocated by the chunked path, so its
     * length means nothing: resuming from it would read zeros as if they were downloaded bytes
     * and could mark a corrupt file complete. Such a file starts again from zero.
     */
    fun resumePoint(fileLength: Long, sidecarExists: Boolean): Long {
        if (sidecarExists) return 0L
        return fileLength.coerceAtLeast(0L)
    }

    /**
     * Whether a chunked transfer actually finished.
     *
     * [received] alone is not enough: it starts from the sidecar's own record of finished
     * chunks, so a sidecar that is wrong about them would make a partial file look complete.
     * Every chunk has to be in [chunksDone] as well.
     */
    fun chunkedTransferComplete(
        chunksDone: Collection<Int>,
        chunkCount: Int,
        received: Long,
        total: Long,
    ): Boolean {
        if (total <= 0L) return false
        if (received != total) return false
        if (chunkCount <= 0) return false
        val distinct = chunksDone.filter { it in 0 until chunkCount }.toSet()
        return distinct.size == chunkCount
    }
}
