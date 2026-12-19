package com.gifted.mediapulse

import com.gifted.mediapulse.data.download.DownloadGate
import com.gifted.mediapulse.data.model.DownloadMediaType
import com.gifted.mediapulse.data.model.downloadKeyFor
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadGateTest {

    @Test
    fun `audio and video keys for same track never collide`() {
        assertEquals("abc", downloadKeyFor("abc", DownloadMediaType.AUDIO))
        assertEquals("video_abc", downloadKeyFor("abc", DownloadMediaType.VIDEO))
    }

    @Test
    fun `at most 10 downloads progress at once and the rest queue`() = runTest {
        val gate = DownloadGate()
        assertEquals(10, DownloadGate.MAX_CONCURRENT_DOWNLOADS)

        val running = AtomicInteger(0)
        val maxRunning = AtomicInteger(0)
        val release = CompletableDeferred<Unit>()
        val started = AtomicInteger(0)

        val jobs = (1..15).map {
            async {
                gate.withSlot {
                    started.incrementAndGet()
                    val now = running.incrementAndGet()
                    maxRunning.updateAndGet { max -> maxOf(max, now) }
                    release.await()
                    running.decrementAndGet()
                }
            }
        }

        // Let every coroutine reach the gate.
        testScheduler.advanceUntilIdle()
        assertEquals(10, started.get())
        assertEquals(0, gate.availableSlots)

        release.complete(Unit)
        jobs.awaitAll()
        assertEquals(15, started.get())
        assertTrue("max concurrent was ${maxRunning.get()}", maxRunning.get() <= 10)
        assertEquals(10, gate.availableSlots)
    }

    @Test
    fun `queued download starts when a slot frees and failure does not block others`() =
        runTest {
          supervisorScope {
            val gate = DownloadGate(maxConcurrent = 2)
            val releaseFirst = CompletableDeferred<Unit>()
            val order = mutableListOf<String>()

            val first = async {
                gate.withSlot {
                    order += "first-start"
                    releaseFirst.await()
                    throw IllegalStateException("boom")
                }
            }
            val releaseSecond = CompletableDeferred<Unit>()
            val second = async {
                gate.withSlot {
                    order += "second"
                    releaseSecond.await()
                }
            }
            val third = async {
                gate.withSlot { order += "third" }
            }

            testScheduler.advanceUntilIdle()
            // Two slots: first + second run, third is still queued.
            assertEquals(listOf("first-start", "second"), order)

            releaseFirst.complete(Unit)
            runCatching { first.await() }
            // First failing freed its slot, so third starts even
            // though second is still running.
            testScheduler.advanceUntilIdle()
            assertEquals(listOf("first-start", "second", "third"), order)
            releaseSecond.complete(Unit)
            second.await()
            third.await()
            assertEquals(2, gate.availableSlots)
          }
        }

    @Test
    fun `cancelling a queued download does not consume a slot`() = runTest {
        val gate = DownloadGate(maxConcurrent = 1)
        val release = CompletableDeferred<Unit>()
        val runningJob = async { gate.withSlot { release.await() } }
        val queuedJob = async { gate.withSlot { } }
        testScheduler.advanceUntilIdle()
        assertEquals(0, gate.availableSlots)

        queuedJob.cancel()
        testScheduler.advanceUntilIdle()
        assertEquals(0, gate.availableSlots)

        release.complete(Unit)
        runningJob.await()
        assertEquals(1, gate.availableSlots)
    }
}
