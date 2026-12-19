package com.gifted.mediapulse.data.network

import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Client for the user's own yt-dl API at https://yt.gifted.co.ke
 *
 * Used for:
 *  - YouTube video streaming/downloading (primary source for video)
 *  - Audio streaming/downloading fallback when the mcow API fails
 *
 * GET /api/dl?url=<youtube url>&quality=720p
 * Quality options: 240p / 480p / 720p (default) / 1080p / 2160p.
 * The API falls back to the best available quality when the requested
 * quality is unavailable for a video, and reports the actual quality
 * in results.video.quality. It also reports the qualities that exist
 * for that specific video in results.availableQualities (for example
 * ["144p", "240p", "360p", "720p"]); older responses may omit that
 * field, in which case [YtMediaInfo.availableQualities] is empty and
 * callers fall back to [FALLBACK_QUALITIES]. Returned file links
 * expire after ~15 minutes, so always resolve fresh links at
 * play/download time.
 */
data class YtMediaInfo(
    val title: String,
    val author: String,
    val durationSeconds: Long,
    val videoQuality: String,
    val videoFormat: String,
    val audioQuality: String,
    val audioFormat: String,
    val streamVideoUrl: String,
    val streamAudioUrl: String,
    val downloadVideoUrl: String,
    val downloadAudioUrl: String,
    /** Qualities available for this specific video, ascending; empty if the API did not report them. */
    val availableQualities: List<String> = emptyList(),
)

class YtGiftedApiClient(
    private val okHttpClient: OkHttpClient,
    private val isOnlineProvider: () -> Boolean = { true },
) {

    fun buildDlUrl(videoUrl: String, quality: String = DEFAULT_QUALITY): String {
        val encoded = URLEncoder.encode(videoUrl.trim(), "UTF-8")
        val safeQuality = quality.trim().lowercase().takeIf { it in KNOWN_QUALITIES }
            ?: DEFAULT_QUALITY
        return "${BASE_URL}api/dl?url=$encoded&quality=$safeQuality"
    }

    suspend fun resolveMedia(
        videoUrl: String,
        quality: String = DEFAULT_QUALITY,
    ): YtMediaInfo = withContext(Dispatchers.IO) {
        if (!isOnlineProvider()) {
            throw IOException("No internet connection. Check your Wi-Fi or mobile data and try again.")
        }
        val requestUrl = buildDlUrl(videoUrl, quality)
        var lastError: Throwable? = null
        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                val request = Request.Builder()
                    .url(requestUrl)
                    .header("Accept", "application/json")
                    .build()
                return@withContext okHttpClient.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IOException(
                            "Video service failed (HTTP ${response.code}): " +
                                extractErrorMessage(bodyString),
                        )
                    }
                    if (bodyString.isBlank()) {
                        throw IOException("Video service returned an empty response.")
                    }
                    parseMediaInfo(bodyString)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                lastError = t
                if (!isOnlineProvider()) {
                    throw IOException("No internet connection. Check your Wi-Fi or mobile data and try again.")
                }
                if (attempt < MAX_ATTEMPTS) delay(attempt * 700L)
            }
        }
        throw lastError ?: IOException("Video service is temporarily unavailable.")
    }

    fun parseMediaInfo(rawJson: String): YtMediaInfo {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) {
            throw IOException("Unexpected video metadata format.")
        }
        val root = JSONObject(trimmed)
        val results = root.optJSONObject("results")
            ?: throw IOException(extractErrorMessage(trimmed))

        val video = results.optJSONObject("video")
        val audio = results.optJSONObject("audio")
        val streaming = results.optJSONObject("streaming")
        val download = results.optJSONObject("download")

        val streamVideoUrl = streaming?.optString("videoUrl").orEmpty().trim()
        val streamAudioUrl = streaming?.optString("audioUrl").orEmpty().trim()
        val downloadVideoUrl = download?.optString("videoUrl").orEmpty().trim()
            .ifBlank { streamVideoUrl }
        val downloadAudioUrl = download?.optString("audioUrl").orEmpty().trim()
            .ifBlank { streamAudioUrl }

        if (!streamVideoUrl.startsWith("http") && !streamAudioUrl.startsWith("http")) {
            throw IOException("Video service returned no playable links.")
        }

        return YtMediaInfo(
            title = results.optString("title").trim(),
            author = results.optString("author").trim(),
            durationSeconds = results.optLong("duration", 0L).coerceAtLeast(0L),
            videoQuality = video?.optString("quality").orEmpty().trim(),
            videoFormat = video?.optString("format").orEmpty().trim().ifBlank { "mp4" },
            audioQuality = audio?.optString("quality").orEmpty().trim(),
            audioFormat = audio?.optString("format").orEmpty().trim().ifBlank { "m4a" },
            streamVideoUrl = streamVideoUrl,
            streamAudioUrl = streamAudioUrl,
            downloadVideoUrl = downloadVideoUrl,
            downloadAudioUrl = downloadAudioUrl,
            availableQualities = parseAvailableQualities(results),
        )
    }

    /**
     * Reads results.availableQualities when present. Anything that is
     * not a known quality label is dropped, duplicates are removed and
     * the result is sorted ascending, so callers can show it as-is.
     * A missing or malformed field yields an empty list (fallback).
     */
    private fun parseAvailableQualities(results: JSONObject): List<String> {
        val array = results.optJSONArray("availableQualities") ?: return emptyList()
        val qualities = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            val raw = array.optString(i).trim().lowercase()
            if (raw in KNOWN_QUALITIES) qualities.add(raw)
        }
        return qualities.sortedBy { qualityHeight(it) }
    }

    private fun extractErrorMessage(bodyString: String): String {
        val raw = try {
            val json = JSONObject(bodyString)
            json.optString("error")
                .ifBlank { json.optString("message") }
                .ifBlank { bodyString.take(140) }
        } catch (_: Exception) {
            bodyString.take(140)
        }
        return NetworkErrorSanitizer.sanitizeRawMessage(raw, "Video service request failed.")
    }

    companion object {
        const val BASE_URL = "https://yt.gifted.co.ke/"
        const val DEFAULT_QUALITY = "720p"
        const val MAX_ATTEMPTS = 3
        /** Standard ladder offered by the in-player quality switcher. */
        val SUPPORTED_QUALITIES = listOf("240p", "480p", "720p", "1080p", "2160p")

        /** Every quality label the API may report/request, incl. 144p/360p. */
        val KNOWN_QUALITIES = listOf(
            "144p", "240p", "360p", "480p", "720p", "1080p", "1440p", "2160p", "4320p",
        )

        /** Shown when the API does not report per-video qualities. */
        val FALLBACK_QUALITIES = listOf("240p", "480p", "720p", "1080p")

        fun qualityHeight(quality: String): Int =
            quality.trim().lowercase().removeSuffix("p").toIntOrNull() ?: 0

        /**
         * Quality to preselect in the quality picker: 720p when the
         * video has it, otherwise the best quality at or below 720p,
         * otherwise the best quality overall.
         */
        fun preferredQuality(availableQualities: List<String>): String {
            val known = availableQualities
                .map { it.trim().lowercase() }
                .filter { it in KNOWN_QUALITIES }
                .distinct()
            if (known.isEmpty()) return DEFAULT_QUALITY
            if (DEFAULT_QUALITY in known) return DEFAULT_QUALITY
            val atOrBelowDefault = known.filter { qualityHeight(it) <= qualityHeight(DEFAULT_QUALITY) }
            return (atOrBelowDefault.ifEmpty { known }).maxByOrNull { qualityHeight(it) }
                ?: DEFAULT_QUALITY
        }

        fun isYtGiftedUrl(url: String): Boolean =
            url.contains("yt.gifted.co.ke", ignoreCase = true)
    }
}
