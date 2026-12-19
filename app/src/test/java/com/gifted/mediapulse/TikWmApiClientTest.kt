package com.gifted.mediapulse

import com.gifted.mediapulse.data.network.TikWmApiClient
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TikWmApiClientTest {

    private val client = TikWmApiClient()

    @Test
    fun `buildResolveUrl encodes standard, short, and photo TikTok URLs`() {
        val standardUrl = "https://www.tiktok.com/@tiktok/video/7294008498996284715"
        assertEquals(
            "https://www.tikwm.com/api/?url=https%3A%2F%2Fwww.tiktok.com%2F%40tiktok%2Fvideo%2F7294008498996284715&hd=1",
            client.buildResolveUrl(standardUrl),
        )

        val shortUrl = "https://vt.tiktok.com/ZSNkXy123/"
        assertEquals(
            "https://www.tikwm.com/api/?url=https%3A%2F%2Fvt.tiktok.com%2FZSNkXy123%2F&hd=1",
            client.buildResolveUrl("  $shortUrl  "),
        )

        val photoUrl = "https://www.tiktok.com/@creator/photo/7345678901234567890?is_from_webapp=1"
        assertEquals(
            "https://www.tikwm.com/api/?url=https%3A%2F%2Fwww.tiktok.com%2F%40creator%2Fphoto%2F7345678901234567890&hd=1",
            client.buildResolveUrl(photoUrl),
        )
    }

    @Test
    fun `normalizeTikTokUrl strips long share parameters and surrounding text`() {
        val longVideo = "https://www.tiktok.com/@big_zash/video/7718303220795231508?_r=1&u_code=f5m86mdfh8k39a"
        assertEquals(
            "https://www.tiktok.com/@big_zash/video/7718303220795231508",
            client.normalizeTikTokUrl(longVideo),
        )

        val longSlide = "Check this out https://www.tiktok.com/@userlegalhustler9/photo/7720006747196460309?_r=1&aweme_type=150&pic_cnt=3"
        assertEquals(
            "https://www.tiktok.com/@userlegalhustler9/photo/7720006747196460309",
            client.normalizeTikTokUrl(longSlide),
        )
    }

    @Test
    fun `parseResponse extracts video, HD video, relative paths, and audio metadata`() {
        val json = """
            {
              "code": 0,
              "msg": "success",
              "data": {
                "id": "7294008498996284715",
                "title": "Sunset vibes in Nairobi",
                "duration": 28,
                "cover": "/video/cover/7294008498996284715.jpg",
                "play": "/video/media/play/7294008498996284715.mp4",
                "hdplay": "https://cdn.tikwm.com/video/hd/7294008498996284715.mp4",
                "wmplay": "/video/media/wm/7294008498996284715.mp4",
                "music": "/video/music/7294008498996284715.mp3",
                "music_info": {
                  "title": "Original Sound - Sunset",
                  "author": "DJ Pulse"
                },
                "author": {
                  "unique_id": "nairobi_clips",
                  "nickname": "Nairobi Clips",
                  "avatar": "//p16-sign.tiktokcdn.com/avatar.jpg"
                }
              }
            }
        """.trimIndent()

        val post = client.parseResponse(json)
        assertEquals("7294008498996284715", post.id)
        assertEquals("Sunset vibes in Nairobi", post.title)
        assertEquals(28, post.durationSeconds)
        assertFalse(post.isSlideshow)
        assertEquals("https://www.tikwm.com/video/cover/7294008498996284715.jpg", post.coverUrl)
        assertEquals("https://www.tikwm.com/video/media/play/7294008498996284715.mp4", post.videoUrl)
        assertEquals("https://cdn.tikwm.com/video/hd/7294008498996284715.mp4", post.hdVideoUrl)
        assertEquals("https://www.tikwm.com/video/media/wm/7294008498996284715.mp4", post.watermarkVideoUrl)
        assertEquals("https://www.tikwm.com/video/music/7294008498996284715.mp3", post.audioUrl)
        assertEquals("Original Sound - Sunset", post.audioTitle)
        assertEquals("DJ Pulse", post.audioAuthor)
        assertEquals("Nairobi Clips", post.authorName)
        assertEquals("@nairobi_clips", post.authorHandle)
        assertEquals("https://p16-sign.tiktokcdn.com/avatar.jpg", post.authorAvatarUrl)
    }

    @Test
    fun `parseResponse handles photo slideshow posts with multiple images and audio`() {
        val json = """
            {
              "code": 0,
              "msg": "success",
              "data": {
                "id": "7345678901234567890",
                "title": "Mountain photo dump",
                "duration": 0,
                "cover": "https://cdn.tikwm.com/cover.jpg",
                "play": "https://cdn.tikwm.com/music_only.mp3",
                "music": "https://cdn.tikwm.com/audio/7345678901234567890.mp3",
                "images": [
                  "https://cdn.tikwm.com/slides/1.jpeg",
                  "/slides/2.jpeg",
                  "https://cdn.tikwm.com/slides/3.jpeg"
                ],
                "music_info": {
                  "title": "Memories - Maroon 5",
                  "author": "Maroon 5",
                  "play": "https://cdn.tikwm.com/audio/fallback.mp3"
                },
                "author": {
                  "unique_id": "alpine_shots",
                  "nickname": "Alpine Shots"
                }
              }
            }
        """.trimIndent()

        val post = client.parseResponse(json)
        assertTrue(post.isSlideshow)
        assertEquals(3, post.slideImages.size)
        assertEquals("https://cdn.tikwm.com/slides/1.jpeg", post.slideImages[0])
        assertEquals("https://www.tikwm.com/slides/2.jpeg", post.slideImages[1])
        assertEquals("https://cdn.tikwm.com/slides/3.jpeg", post.slideImages[2])
        assertNull(post.videoUrl)
        assertNull(post.hdVideoUrl)
        assertEquals("https://cdn.tikwm.com/audio/7345678901234567890.mp3", post.audioUrl)
        assertEquals("Memories - Maroon 5", post.audioTitle)
    }

    @Test(expected = IOException::class)
    fun `parseResponse throws IOException on API failure code`() {
        client.parseResponse("""{"code": -1, "msg": "Url parsing is failed!"}""")
    }

    @Test
    fun `fetchPost with empty url throws clear error`() = runBlocking {
        var thrown: Throwable? = null
        try {
            client.fetchPost("   ")
        } catch (t: Throwable) {
            thrown = t
        }
        assertNotNull(thrown)
        assertTrue(thrown is IOException)
    }

    @Test
    fun `live tikwm probe across multiple TikTok URLs if network is reachable`() = runBlocking {
        val sampleUrls = listOf(
            "https://www.tiktok.com/@big_zash/video/7718303220795231508?_r=1",
            "https://www.tiktok.com/@userlegalhustler9/photo/7720006747196460309?_r=1",
        )
        for (url in sampleUrls) {
            try {
                val post = client.fetchPost(url)
                assertTrue(post.id.isNotBlank())
                assertTrue(
                    "Expected video, slideshow images, or audio URL for $url",
                    post.videoUrl != null || post.isSlideshow || post.audioUrl != null,
                )
            } catch (_: IOException) {
                // Sandbox or offline runner may block external network calls; parsing is verified above.
            }
        }
    }
}
