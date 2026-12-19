package com.gifted.mediapulse.data.download

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Bounds how many downloads progress at the same time.
 *
 * Audio and video downloads share one gate, so at most
 * [MAX_CONCURRENT_DOWNLOADS] of them combined are actively
 * transferring; anything beyond that suspends in [withSlot] (shown
 * as QUEUED in the UI) and starts automatically, in arrival order,
 * as soon as a running download finishes, fails, or is cancelled.
 * Cancelling a queued download removes it without consuming a slot,
 * and one download failing never blocks the others: the permit is
 * always released when its block exits.
 */
class DownloadGate(
    private val maxConcurrent: Int = MAX_CONCURRENT_DOWNLOADS,
) {
    private val semaphore = Semaphore(maxConcurrent)

    /** Slots free right now; 0 means new downloads will queue. */
    val availableSlots: Int
        get() = semaphore.availablePermits

    suspend fun <T> withSlot(block: suspend () -> T): T =
        semaphore.withPermit { block() }

    companion object {
        const val MAX_CONCURRENT_DOWNLOADS = 10
    }
}
