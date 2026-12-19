package com.gifted.mediapulse

import com.gifted.mediapulse.data.local.PreferencesRepository
import com.gifted.mediapulse.data.network.McowAudioApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McowAudioApiClientTest {

    private val client = McowAudioApiClient()

    @Test
    fun `normalizeBaseUrl fixes typo and trailing slash`() {
        assertEquals(
            "https://mcow.gifted.eu.cc/",
            PreferencesRepository.normalizeBaseUrl("htps://mcow.gifted.eu.cc"),
        )
        assertEquals(
            "https://mcow.gifted.eu.cc/",
            PreferencesRepository.normalizeBaseUrl("mcow.gifted.eu.cc"),
        )
    }

    @Test
    fun `build endpoints include yts yta and stream=true`() {
        val base = "https://mcow.gifted.eu.cc/"
        val yts = client.buildYtsUrl(base, "Spectre - Alan walker")
        assertEquals("https://mcow.gifted.eu.cc/api/yts?q=Spectre+-+Alan+walker", yts)

        val videoUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        val yta = client.buildYtaInfoUrl(base, videoUrl)
        assertEquals(
            "https://mcow.gifted.eu.cc/api/yta?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ",
            yta,
        )

        val stream = client.buildStreamBufferUrl(base, videoUrl)
        assertEquals(
            "https://mcow.gifted.eu.cc/api/yta?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ&stream=true",
            stream,
        )
    }

    @Test
    fun `youtube url regex matches watch, youtu_be, shorts, music, live and rejects plain queries`() {
        assertEquals(
            "60ItHLz5WEA",
            McowAudioApiClient.extractYouTubeVideoId("https://www.youtube.com/watch?v=60ItHLz5WEA"),
        )
        assertEquals(
            "60ItHLz5WEA",
            McowAudioApiClient.extractYouTubeVideoId("https://youtu.be/60ItHLz5WEA?si=abc123"),
        )
        assertEquals(
            "dQw4w9WgXcQ",
            McowAudioApiClient.extractYouTubeVideoId("https://youtube.com/shorts/dQw4w9WgXcQ?feature=share"),
        )
        assertEquals(
            "dQw4w9WgXcQ",
            McowAudioApiClient.extractYouTubeVideoId("m.youtube.com/watch?app=desktop&v=dQw4w9WgXcQ"),
        )
        assertEquals(
            "dQw4w9WgXcQ",
            McowAudioApiClient.extractYouTubeVideoId("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RD"),
        )
        assertEquals(
            "dQw4w9WgXcQ",
            McowAudioApiClient.extractYouTubeVideoId("yt.shorts/dQw4w9WgXcQ"),
        )
        assertEquals(
            "dQw4w9WgXcQ",
            McowAudioApiClient.extractYouTubeVideoId("https://www.youtube.com/live/dQw4w9WgXcQ"),
        )

        assertTrue(McowAudioApiClient.isYouTubeUrl("https://youtu.be/60ItHLz5WEA"))
        assertFalse(McowAudioApiClient.isYouTubeUrl("Spectre - Alan walker"))
        assertNull(McowAudioApiClient.extractYouTubeVideoId("Memories - Maroon 5"))
    }
}
