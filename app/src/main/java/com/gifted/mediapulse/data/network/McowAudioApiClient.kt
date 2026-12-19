package com.gifted.mediapulse.data.network

import com.gifted.mediapulse.data.local.PreferencesRepository
import com.gifted.mediapulse.data.model.AudioStreamInfo
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.TrackOrigin
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

class McowAudioApiClient(
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
    val downloadOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1, Protocol.HTTP_2))
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build(),
    private val isOnlineProvider: () -> Boolean = { true },
) {

    fun buildStreamBufferUrl(baseUrl: String, videoUrl: String): String {
        val base = PreferencesRepository.normalizeBaseUrl(baseUrl)
        val encoded = URLEncoder.encode(videoUrl.trim(), "UTF-8")
        return "${base}api/yta?url=$encoded&stream=true"
    }

    fun buildYtaInfoUrl(baseUrl: String, videoUrl: String): String {
        val base = PreferencesRepository.normalizeBaseUrl(baseUrl)
        val encoded = URLEncoder.encode(videoUrl.trim(), "UTF-8")
        return "${base}api/yta?url=$encoded"
    }

    fun buildYtsUrl(baseUrl: String, query: String): String {
        val base = PreferencesRepository.normalizeBaseUrl(baseUrl)
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return "${base}api/yts?q=$encoded"
    }

    suspend fun searchTracks(
        baseUrl: String,
        query: String,
        onAttempt: ((attempt: Int, maxAttempts: Int) -> Unit)? = null,
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        val requestUrl = buildYtsUrl(baseUrl, trimmed)
        retryWithBackoff(maxAttempts = MAX_ATTEMPTS, onAttempt = onAttempt) {
            val request = Request.Builder()
                .url(requestUrl)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Search failed (HTTP ${response.code}): ${extractErrorMessage(bodyString)}")
                }
                if (bodyString.isBlank()) {
                    throw IOException("Search returned an empty response.")
                }
                parseSearchResults(bodyString)
            }
        }
    }

    suspend fun resolveDirectYouTubeUrl(
        baseUrl: String,
        inputUrl: String,
        onAttempt: ((attempt: Int, maxAttempts: Int) -> Unit)? = null,
    ): AudioTrack = withContext(Dispatchers.IO) {
        val videoId = extractYouTubeVideoId(inputUrl)
            ?: throw IOException("Unsupported YouTube URL format.")
        val canonicalUrl = canonicalYouTubeUrl(videoId)
        val info = resolveAudioInfo(baseUrl, canonicalUrl, onAttempt)

        // Optional lightweight search lookup to enrich duration/views without failing the direct URL
        val metadataMatch = runCatching {
            val request = Request.Builder()
                .url(buildYtsUrl(baseUrl, videoId))
                .header("Accept", "application/json")
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                parseSearchResults(body).firstOrNull { it.id == videoId }
                    ?: parseSearchResults(body).firstOrNull()
            }
        }.getOrNull()

        AudioTrack(
            id = videoId,
            title = info.title.ifBlank { metadataMatch?.title.orEmpty() }
                .ifBlank { "YouTube Media ($videoId)" },
            artist = info.artist.ifBlank { metadataMatch?.artist.orEmpty() }
                .ifBlank { "YouTube Media" },
            durationText = metadataMatch?.durationText.orEmpty(),
            durationSeconds = metadataMatch?.durationSeconds ?: 0L,
            thumbnailUrl = info.thumbnailUrl
                .ifBlank { metadataMatch?.thumbnailUrl.orEmpty() }
                .ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            sourceUrl = canonicalUrl,
            viewsText = metadataMatch?.viewsText.orEmpty(),
            publishedAgo = metadataMatch?.publishedAgo.orEmpty(),
            origin = TrackOrigin.ONLINE,
        )
    }

    suspend fun resolveAudioInfo(
        baseUrl: String,
        videoUrl: String,
        onAttempt: ((attempt: Int, maxAttempts: Int) -> Unit)? = null,
    ): AudioStreamInfo = withContext(Dispatchers.IO) {
        val normalizedBase = PreferencesRepository.normalizeBaseUrl(baseUrl)
        val infoUrl = buildYtaInfoUrl(normalizedBase, videoUrl)
        val streamBufferUrl = buildStreamBufferUrl(normalizedBase, videoUrl)

        retryWithBackoff(maxAttempts = MAX_ATTEMPTS, onAttempt = onAttempt) {
            val request = Request.Builder()
                .url(infoUrl)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Audio resolve failed (HTTP ${response.code}): ${extractErrorMessage(bodyString)}")
                }
                if (bodyString.isBlank()) {
                    throw IOException("Audio endpoint returned an empty response.")
                }
                parseAudioStreamInfo(bodyString, streamBufferUrl, normalizedBase)
            }
        }
    }

    fun openStreamCall(url: String): Response {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", TikWmApiClient.BROWSER_USER_AGENT)
        if (url.contains("tikwm", ignoreCase = true) || url.contains("tiktok", ignoreCase = true)) {
            builder.header("Referer", "https://www.tikwm.com/")
        }
        return downloadOkHttpClient.newCall(builder.build()).execute()
    }

    private suspend fun <T> retryWithBackoff(
        maxAttempts: Int,
        onAttempt: ((attempt: Int, maxAttempts: Int) -> Unit)? = null,
        block: suspend () -> T,
    ): T {
        if (!isOnlineProvider()) {
            throw IOException("No internet connection. Check your Wi-Fi or mobile data and try again.")
        }
        var lastError: Throwable? = null
        for (attempt in 1..maxAttempts) {
            onAttempt?.invoke(attempt, maxAttempts)
            try {
                return block()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                lastError = t
                if (!isOnlineProvider()) {
                    throw IOException("No internet connection. Check your Wi-Fi or mobile data and try again.")
                }
                if (attempt < maxAttempts) {
                    delay(attempt * 600L)
                }
            }
        }
        throw lastError ?: IOException("Service is temporarily unavailable.")
    }

    fun parseAudioStreamInfo(
        rawJson: String,
        fallbackStreamUrl: String,
        baseUrl: String = "",
    ): AudioStreamInfo {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) {
            throw IOException("Unexpected audio metadata format.")
        }
        val root = JSONObject(trimmed)
        if (root.has("success") && !root.optBoolean("success", true)) {
            throw IOException(extractErrorMessage(trimmed))
        }

        val payload = root.optJSONObject("result")
            ?: root.optJSONObject("data")
            ?: root.optJSONObject("audio")
            ?: root

        val dlUrl = listOf(
            "download_url",
            "downloadUrl",
            "dl_url",
            "dl",
            "dlLink",
            "download",
            "mp3",
            "stream_url",
            "streamUrl",
            "audio_url",
            "audioUrl",
            "url",
            "link",
        ).firstNotNullOfOrNull { key ->
            resolveHttpUrl(payload.optString(key), baseUrl)
                ?: resolveHttpUrl(root.optString(key), baseUrl)
        } ?: fallbackStreamUrl

        val title = payload.optString("title").ifBlank { root.optString("title") }
        val artist = extractArtist(payload).ifBlank { extractArtist(root) }
        val thumb = extractThumbnail(payload).ifBlank { extractThumbnail(root) }
        val quality = payload.optString("quality")
            .ifBlank { payload.optString("bitrate") }
            .ifBlank { root.optString("quality") }
        val sizeText = payload.optString("size")
            .ifBlank { payload.optString("fileSize") }
            .ifBlank { root.optString("size") }
        val format = payload.optString("format").ifBlank { payload.optString("ext") }
        val mime = when {
            format.contains("m4a", ignoreCase = true) || format.contains("mp4", ignoreCase = true) -> "audio/mp4"
            format.contains("opus", ignoreCase = true) || format.contains("webm", ignoreCase = true) -> "audio/webm"
            else -> "audio/mpeg"
        }

        return AudioStreamInfo(
            title = title,
            artist = artist,
            downloadUrl = dlUrl,
            streamUrl = fallbackStreamUrl,
            thumbnailUrl = thumb,
            quality = quality,
            fileSizeText = sizeText,
            mimeType = mime,
        )
    }

    private fun resolveHttpUrl(raw: String?, baseUrl: String): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return null
        return when {
            clean.startsWith("http://") || clean.startsWith("https://") -> clean
            clean.startsWith("//") -> "https:$clean"
            clean.startsWith("/") && baseUrl.isNotBlank() -> {
                val normalized = PreferencesRepository.normalizeBaseUrl(baseUrl).trimEnd('/')
                "$normalized$clean"
            }
            else -> null
        }
    }

    private fun parseSearchResults(rawJson: String): List<AudioTrack> {
        val trimmed = rawJson.trim()
        val array: JSONArray = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val root = JSONObject(trimmed)
                if (root.has("success") && !root.optBoolean("success", true)) {
                    throw IOException(extractErrorMessage(trimmed))
                }
                root.optJSONArray("results")
                    ?: root.optJSONArray("result")
                    ?: root.optJSONArray("data")
                    ?: root.optJSONArray("videos")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONObject("data")?.let { nested ->
                        nested.optJSONArray("results")
                            ?: nested.optJSONArray("videos")
                            ?: nested.optJSONArray("items")
                    }
                    ?: root.optJSONObject("result")?.let { nested ->
                        nested.optJSONArray("results")
                            ?: nested.optJSONArray("videos")
                            ?: nested.optJSONArray("items")
                    }
                    ?: JSONArray()
            }
            else -> throw IOException("Invalid search response format.")
        }

        val list = ArrayList<AudioTrack>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val type = obj.optString("type").lowercase()
            if (type.isNotBlank() && type != "video" && type != "song" && type != "track") {
                if (type == "channel" || type == "playlist") continue
            }

            val title = obj.optString("title")
                .ifBlank { obj.optString("name") }
                .trim()
            if (title.isBlank()) continue

            val videoId = obj.optString("videoId")
                .ifBlank { obj.optString("id") }
                .trim()

            var sourceUrl = obj.optString("url")
                .ifBlank { obj.optString("videoUrl") }
                .ifBlank { obj.optString("link") }
                .trim()
            if (sourceUrl.isBlank() && videoId.isNotBlank()) {
                sourceUrl = "https://www.youtube.com/watch?v=$videoId"
            }
            if (sourceUrl.isBlank()) continue

            val stableId = videoId.ifBlank { sha256Short(sourceUrl) }
            val artist = extractArtist(obj).ifBlank { "Unknown Artist" }
            val (durationText, durationSeconds) = extractDuration(obj)
            val thumbnailUrl = extractThumbnail(obj)
            val viewsText = extractViews(obj)
            val publishedAgo = obj.optString("ago")
                .ifBlank { obj.optString("published") }
                .ifBlank { obj.optString("uploaded") }
                .ifBlank { obj.optString("uploadDate") }

            list.add(
                AudioTrack(
                    id = stableId,
                    title = title,
                    artist = artist,
                    durationText = durationText,
                    durationSeconds = durationSeconds,
                    thumbnailUrl = thumbnailUrl,
                    sourceUrl = sourceUrl,
                    viewsText = viewsText,
                    publishedAgo = publishedAgo,
                    origin = TrackOrigin.ONLINE,
                )
            )
        }
        return list
    }

    private fun extractArtist(obj: JSONObject): String {
        val authorObj = obj.optJSONObject("author")
        if (authorObj != null) {
            return authorObj.optString("name")
                .ifBlank { authorObj.optString("title") }
                .trim()
        }
        val channelObj = obj.optJSONObject("channel")
        if (channelObj != null) {
            return channelObj.optString("name")
                .ifBlank { channelObj.optString("title") }
                .trim()
        }
        return obj.optString("author")
            .ifBlank { obj.optString("channel") }
            .ifBlank { obj.optString("artist") }
            .ifBlank { obj.optString("uploader") }
            .trim()
    }

    private fun extractThumbnail(obj: JSONObject): String {
        val direct = obj.optString("thumbnail")
            .ifBlank { obj.optString("image") }
            .ifBlank { obj.optString("thumb") }
            .ifBlank { obj.optString("cover") }
        if (direct.startsWith("http")) return direct

        val thumbsArray = obj.optJSONArray("thumbnails")
        if (thumbsArray != null && thumbsArray.length() > 0) {
            val last = thumbsArray.optJSONObject(thumbsArray.length() - 1)
            val url = last?.optString("url").orEmpty()
            if (url.startsWith("http")) return url
        }
        return ""
    }

    private fun extractDuration(obj: JSONObject): Pair<String, Long> {
        val durObj = obj.optJSONObject("duration")
        if (durObj != null) {
            val secs = durObj.optLong("seconds", 0L)
            val text = durObj.optString("timestamp")
                .ifBlank { durObj.optString("label") }
                .ifBlank { formatSeconds(secs) }
            return text to secs
        }

        val timestamp = obj.optString("timestamp")
            .ifBlank { obj.optString("duration") }
            .trim()
        val secondsField = obj.optLong("seconds", -1L).let {
            if (it >= 0L) it else obj.optLong("durationSeconds", -1L)
        }

        if (timestamp.isNotBlank() && timestamp.all { it.isDigit() }) {
            val secs = timestamp.toLongOrNull() ?: 0L
            return formatSeconds(secs) to secs
        }
        if (timestamp.contains(":")) {
            val parsedSecs = if (secondsField >= 0L) secondsField else parseClockDuration(timestamp)
            return timestamp to parsedSecs
        }
        if (secondsField >= 0L) {
            return formatSeconds(secondsField) to secondsField
        }
        return "" to 0L
    }

    private fun extractViews(obj: JSONObject): String {
        val raw = obj.opt("views") ?: return ""
        return when (raw) {
            is Number -> formatCompactCount(raw.toLong())
            is String -> raw.trim()
            else -> ""
        }
    }

    private fun extractErrorMessage(bodyString: String): String {
        val raw = try {
            val json = JSONObject(bodyString)
            json.optString("message")
                .ifBlank { json.optString("error") }
                .ifBlank { bodyString.take(140) }
        } catch (_: Exception) {
            bodyString.take(140)
        }
        return NetworkErrorSanitizer.sanitizeRawMessage(raw, "Media service request failed.")
    }

    companion object {
        const val MAX_ATTEMPTS = 5

        private val YOUTUBE_URL_REGEX = Regex(
            """^(?:https?://)?(?:www\.|m\.|music\.)?(?:youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|live/|embed/|v/)|youtu\.be/|yt\.shorts/)([A-Za-z0-9_-]{11})(?:[?&#/].*)?$""",
            RegexOption.IGNORE_CASE,
        )

        fun extractYouTubeVideoId(input: String): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null
            return YOUTUBE_URL_REGEX.matchEntire(trimmed)?.groupValues?.getOrNull(1)
        }

        fun isYouTubeUrl(input: String): Boolean = extractYouTubeVideoId(input) != null

        fun canonicalYouTubeUrl(videoId: String): String =
            "https://www.youtube.com/watch?v=$videoId"

        fun sha256Short(input: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
            return bytes.take(8).joinToString("") { "%02x".format(it) }
        }

        fun formatSeconds(totalSeconds: Long): String {
            if (totalSeconds <= 0L) return "0:00"
            val hours = totalSeconds / 3600
            val mins = (totalSeconds % 3600) / 60
            val secs = totalSeconds % 60
            return if (hours > 0) {
                "%d:%02d:%02d".format(hours, mins, secs)
            } else {
                "%d:%02d".format(mins, secs)
            }
        }

        private fun parseClockDuration(clock: String): Long {
            val parts = clock.split(":").mapNotNull { it.trim().toLongOrNull() }
            return when (parts.size) {
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> 0L
            }
        }

        private fun formatCompactCount(count: Long): String {
            return when {
                count >= 1_000_000_000L -> "%.1fB views".format(count / 1_000_000_000.0)
                count >= 1_000_000L -> "%.1fM views".format(count / 1_000_000.0)
                count >= 1_000L -> "%.1fK views".format(count / 1_000.0)
                count > 0L -> "$count views"
                else -> ""
            }
        }
    }
}
