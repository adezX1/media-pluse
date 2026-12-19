package com.gifted.mediapulse

import com.gifted.mediapulse.data.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaVideoTest {

    @Test
    fun `percentPlayed calculates accurate percentage from duration and position`() {
        val video = VideoItem(
            id = "v1",
            title = "Sample",
            uri = "content://video/1",
            durationMs = 200_000L,
            lastPositionMs = 50_000L,
        )
        assertEquals(25, video.percentPlayed)
    }

    @Test
    fun `percentPlayed falls back to lastDurationMs when durationMs is zero`() {
        val video = VideoItem(
            id = "v2",
            title = "Fallback Dur",
            uri = "content://video/2",
            durationMs = 0L,
            lastPositionMs = 90_000L,
            lastDurationMs = 120_000L,
        )
        assertEquals(120_000L, video.effectiveDurationMs)
        assertEquals(75, video.percentPlayed)
    }

    @Test
    fun `percentPlayed clamps between 0 and 100 and handles zero duration`() {
        val zeroDur = VideoItem(
            id = "v3",
            title = "Zero",
            uri = "content://video/3",
            durationMs = 0L,
            lastPositionMs = 10_000L,
        )
        assertEquals(0, zeroDur.percentPlayed)

        val overMax = VideoItem(
            id = "v4",
            title = "Over",
            uri = "content://video/4",
            durationMs = 100_000L,
            lastPositionMs = 150_000L,
        )
        assertEquals(100, overMax.percentPlayed)
    }

    @Test
    fun `quality switch only supported for online streams with a source url`() {
        val online = VideoItem(
            id = "yt_1",
            title = "Online",
            uri = "https://yt.gifted.co.ke/stream",
            onlineSourceUrl = "https://www.youtube.com/watch?v=abc",
            streamQuality = "720p",
        )
        assertTrue(online.supportsQualitySwitch)

        val local = VideoItem(
            id = "v5",
            title = "Local",
            uri = "content://video/5",
        )
        assertFalse(local.supportsQualitySwitch)
    }
}
