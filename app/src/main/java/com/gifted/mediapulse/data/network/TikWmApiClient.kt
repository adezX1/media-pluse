package com.gifted.mediapulse.data.network

import com.gifted.mediapulse.data.model.TikTokPost
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class TikWmApiClient(
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
    private val isOnlineProvider: () -> Boolean = { true },
) {

    fun normalizeTikTokUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""

        // Extract the first URL if share-sheet text surrounded the link
        val extracted = URL_EXTRACT_REGEX.find(trimmed)?.value ?: trimmed

        // Canonicalize noisy share-sheet tracking parameters on full video/photo links
        val canonicalMatch = CANONICAL_TIKTOK_REGEX.find(extracted)
        if (canonicalMatch != null) {
            val handle = canonicalMatch.groupValues[1]
            val type = canonicalMatch.groupValues[2].lowercase()
            val id = canonicalMatch.groupValues[3]
            return "https://www.tiktok.com/@$handle/$type/$id"
        }

        return extracted
    }

    fun buildResolveUrl(tikTokUrl: String): String {
        val clean = normalizeTikTokUrl(tikTokUrl)
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return "https://www.tikwm.com/api/?url=$encoded&hd=1"
    }

    suspend fun fetchPost(tikTokUrl: String): TikTokPost = withContext(Dispatchers.IO) {
        val rawExtracted = URL_EXTRACT_REGEX.find(tikTokUrl.trim())?.value ?: tikTokUrl.trim()
        val normalizedUrl = normalizeTikTokUrl(tikTokUrl)
        if (normalizedUrl.isEmpty()) {
            throw IOException("Please enter a TikTok post URL.")
        }

        if (!isOnlineProvider()) {
            throw IOException("No internet connection. Check your Wi-Fi or mobile data and try again.")
        }

        // Respect TikWM's ~1 request/second rate limit across retries and fallback strategies
        val candidates = buildList {
            add(normalizedUrl to true) // Primary: POST https://www.tikwm.com/api/ with canonical URL
            add(normalizedUrl to false) // Fallback 1: GET https://www.tikwm.com/api/?url=...&hd=1
            if (rawExtracted != normalizedUrl && rawExtracted.isNotBlank()) {
                add(rawExtracted to true) // Fallback 2: POST with full raw link if canonical was rejected
            }
        }

        var lastError: Throwable? = null
        for ((index, candidate) in candidates.withIndex()) {
            val (targetUrl, usePost) = candidate
            try {
                val request = if (usePost) {
                    val body = FormBody.Builder()
                        .add("url", targetUrl)
                        .add("hd", "1")
                        .build()
                    Request.Builder()
                        .url("https://www.tikwm.com/api/")
                        .post(body)
                        .header("Accept", "application/json, text/plain, */*")
                        .header("Origin", "https://www.tikwm.com")
                        .header("Referer", "https://www.tikwm.com/")
                        .header("User-Agent", BROWSER_USER_AGENT)
                        .build()
                } else {
                    Request.Builder()
                        .url(buildResolveUrl(targetUrl))
                        .get()
                        .header("Accept", "application/json, text/plain, */*")
                        .header("Origin", "https://www.tikwm.com")
                        .header("Referer", "https://www.tikwm.com/")
                        .header("User-Agent", BROWSER_USER_AGENT)
                        .build()
                }

                return@withContext okHttpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.code == 429) {
                        throw IOException("Rate limited by media resolver. Retrying…")
                    }
                    if (!response.isSuccessful) {
                        throw IOException("TikTok lookup failed (HTTP ${response.code}).")
                    }
                    if (body.isBlank()) {
                        throw IOException("Empty response from media service.")
                    }
                    parseResponse(body)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                lastError = t
                if (!isOnlineProvider()) {
                    throw IOException("No internet connection. Check your Wi-Fi or mobile data and try again.")
                }
                if (index < candidates.lastIndex) {
                    // > 1.5s delay avoids TikWM's "Free Api Limit: 1 request/second."
                    delay(1500L)
                }
            }
        }
        throw lastError ?: IOException("Unable to fetch TikTok post.")
    }

    fun parseResponse(rawJson: String): TikTokPost {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) {
            throw IOException("TikTok service returned an unexpected response. Please try again.")
        }

        val root = JSONObject(trimmed)
        val code = root.optInt("code", -1)
        if (code != 0) {
            val rawMsg = optCleanString(root, "msg")
            val msg = NetworkErrorSanitizer.sanitizeRawMessage(
                rawMsg,
                "Unable to resolve this TikTok link.",
            )
            throw IOException(msg)
        }
        val data = root.optJSONObject("data")
            ?: throw IOException("No media details found for this TikTok URL.")

        val id = optCleanString(data, "id").ifBlank {
            McowAudioApiClient.sha256Short(trimmed)
        }
        val title = optCleanString(data, "title").ifBlank { "TikTok Post" }
        val duration = data.optInt("duration", 0)
        val cover = resolveMediaUrl(
            optCleanString(data, "cover")
                .ifBlank { optCleanString(data, "origin_cover") }
                .ifBlank { optCleanString(data, "ai_dynamic_cover") },
        ).orEmpty()

        val authorObj = data.optJSONObject("author")
        val authorName = optCleanString(authorObj, "nickname")
            .ifBlank { optCleanString(authorObj, "unique_id") }
            .ifBlank { "TikTok Creator" }
        val authorHandle = optCleanString(authorObj, "unique_id").let {
            if (it.isNotBlank()) "@$it" else ""
        }
        val authorAvatar = resolveMediaUrl(optCleanString(authorObj, "avatar")).orEmpty()

        val musicInfo = data.optJSONObject("music_info")
        val audioUrl = resolveMediaUrl(
            optCleanString(data, "music").ifBlank { optCleanString(musicInfo, "play") },
        )
        val audioTitle = optCleanString(musicInfo, "title").ifBlank { "$title Audio" }
        val audioAuthor = optCleanString(musicInfo, "author").ifBlank { authorName }

        val imagesArray = data.optJSONArray("images")
        val slideImages = buildList {
            if (imagesArray != null) {
                for (i in 0 until imagesArray.length()) {
                    val objUrl = imagesArray.optJSONObject(i)?.let { optCleanString(it, "url") }
                    val rawStr = if (imagesArray.isNull(i)) "" else imagesArray.optString(i)
                    val imgUrl = resolveMediaUrl(objUrl?.takeIf { it.isNotBlank() } ?: rawStr)
                    if (!imgUrl.isNullOrBlank()) add(imgUrl)
                }
            }
        }

        val playUrl = if (slideImages.isEmpty()) resolveMediaUrl(optCleanString(data, "play")) else null
        val hdUrl = if (slideImages.isEmpty()) resolveMediaUrl(optCleanString(data, "hdplay")) else null
        val wmUrl = if (slideImages.isEmpty()) resolveMediaUrl(optCleanString(data, "wmplay")) else null

        return TikTokPost(
            id = id,
            title = title,
            authorName = authorName,
            authorHandle = authorHandle,
            authorAvatarUrl = authorAvatar,
            coverUrl = cover,
            durationSeconds = duration,
            videoUrl = playUrl,
            hdVideoUrl = hdUrl,
            watermarkVideoUrl = wmUrl,
            audioUrl = audioUrl,
            audioTitle = audioTitle,
            audioAuthor = audioAuthor,
            slideImages = slideImages,
        )
    }

    private fun optCleanString(obj: JSONObject?, key: String): String {
        if (obj == null || obj.isNull(key)) return ""
        val value = obj.optString(key, "").trim()
        return if (value.equals("null", ignoreCase = true)) "" else value
    }

    private fun resolveMediaUrl(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank() || clean.equals("null", ignoreCase = true)) return null
        return when {
            clean.startsWith("http://") || clean.startsWith("https://") -> clean
            clean.startsWith("//") -> "https:$clean"
            clean.startsWith("/") -> "https://www.tikwm.com$clean"
            else -> null
        }
    }

    companion object {
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val URL_EXTRACT_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
        private val CANONICAL_TIKTOK_REGEX = Regex(
            """https?://(?:www\.|m\.)?tiktok\.com/@([^/?#\s]+)/(video|photo)/(\d+)""",
            RegexOption.IGNORE_CASE,
        )
    }
}
