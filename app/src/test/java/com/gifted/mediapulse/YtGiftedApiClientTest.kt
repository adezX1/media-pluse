package com.gifted.mediapulse

import com.gifted.mediapulse.data.network.YtGiftedApiClient
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YtGiftedApiClientTest {

    private val client = YtGiftedApiClient(OkHttpClient())

    @Test
    fun buildDlUrlDefaultsTo720p() {
        val url = client.buildDlUrl("https://www.youtube.com/watch?v=aqz-KE-bpKQ")
        assertTrue(url.startsWith("https://yt.gifted.co.ke/api/dl?url="))
        assertTrue(url.endsWith("&quality=720p"))
    }

    @Test
    fun buildDlUrlRejectsUnknownQuality() {
        val url = client.buildDlUrl("https://www.youtube.com/watch?v=aqz-KE-bpKQ", "999p")
        assertTrue(url.endsWith("&quality=720p"))
    }

    @Test
    fun buildDlUrlAcceptsAvailableQualitiesBelow720p() {
        assertTrue(
            client.buildDlUrl("https://www.youtube.com/watch?v=aqz-KE-bpKQ", "144p")
                .endsWith("&quality=144p"),
        )
        assertTrue(
            client.buildDlUrl("https://www.youtube.com/watch?v=aqz-KE-bpKQ", "360p")
                .endsWith("&quality=360p"),
        )
    }

    @Test
    fun preferredQualityPicks720pOrBestAtOrBelow() {
        assertEquals(
            "720p",
            YtGiftedApiClient.preferredQuality(listOf("144p", "360p", "720p", "1080p")),
        )
        assertEquals(
            "480p",
            YtGiftedApiClient.preferredQuality(listOf("144p", "240p", "480p", "1080p")),
        )
        // Nothing at or below 720p: best overall wins.
        assertEquals(
            "2160p",
            YtGiftedApiClient.preferredQuality(listOf("1080p", "2160p")),
        )
        assertEquals("720p", YtGiftedApiClient.preferredQuality(emptyList()))
    }

    @Test
    fun parseMediaInfoReadsAvailableQualities() {
        val json = """
            {
              "creator": "Gifted Tech",
              "results": {
                "title": "Example",
                "author": "Someone",
                "duration": 60,
                "availableQualities": ["720p", "144p", "360p", "720p", "bogus"],
                "video": {"quality": "720p", "format": "mp4"},
                "streaming": {
                  "videoUrl": "https://yt.gifted.co.ke/api/file/abc/video",
                  "audioUrl": "https://yt.gifted.co.ke/api/file/abc/audio"
                },
                "download": {
                  "videoUrl": "https://yt.gifted.co.ke/api/file/abc/video?download=true",
                  "audioUrl": "https://yt.gifted.co.ke/api/file/abc/audio?download=true"
                }
              }
            }
        """.trimIndent()
        val info = client.parseMediaInfo(json)
        assertEquals(listOf("144p", "360p", "720p"), info.availableQualities)
    }

    @Test
    fun parseMediaInfoReadsStreamingAndDownloadLinks() {
        val json = """
            {
              "creator": "Gifted Tech",
              "results": {
                "title": "Big Buck Bunny",
                "author": "Blender",
                "duration": 635,
                "video": {"quality": "720p", "format": "mp4"},
                "audio": {"quality": "131kbps", "format": "m4a"},
                "streaming": {
                  "videoUrl": "https://yt.gifted.co.ke/api/file/abc/video",
                  "audioUrl": "https://yt.gifted.co.ke/api/file/abc/audio"
                },
                "download": {
                  "videoUrl": "https://yt.gifted.co.ke/api/file/abc/video?download=true",
                  "audioUrl": "https://yt.gifted.co.ke/api/file/abc/audio?download=true"
                }
              }
            }
        """.trimIndent()
        val info = client.parseMediaInfo(json)
        assertEquals("Big Buck Bunny", info.title)
        assertEquals("720p", info.videoQuality)
        assertEquals("https://yt.gifted.co.ke/api/file/abc/video", info.streamVideoUrl)
        assertEquals("https://yt.gifted.co.ke/api/file/abc/audio", info.streamAudioUrl)
        assertTrue(info.downloadVideoUrl.endsWith("download=true"))
        assertTrue(info.downloadAudioUrl.endsWith("download=true"))
        // Older responses without availableQualities parse as empty,
        // so the quality picker uses its standard fallback list.
        assertTrue(info.availableQualities.isEmpty())
    }
}
