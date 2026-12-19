package com.gifted.mediapulse.data.network

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

enum class UpdateSource {
    MANIFEST_JSON,
    GITHUB_RELEASES_API,
}

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val tagName: String,
    val title: String,
    val changelog: List<String>,
    val apkUrl: String,
    val releaseNotesUrl: String,
    val isMandatory: Boolean,
    val source: UpdateSource,
) {
    val versionKey: String
        get() = "${versionCode}_${AppUpdateChecker.normalizeVersion(versionName)}"
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(val update: AppUpdateInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersionName: String, val currentVersionCode: Int) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

private class HttpStatusException(val code: Int, message: String) : IOException(message)

class AppUpdateChecker(
    private val okHttpClient: OkHttpClient,
    private val manifestUrls: List<String> = DEFAULT_UPDATE_MANIFEST_URLS,
    private val releasesApiUrl: String = DEFAULT_GITHUB_RELEASES_API_URL,
    private val releasesListApiUrl: String = DEFAULT_GITHUB_RELEASES_LIST_API_URL,
    private val isOnlineProvider: () -> Boolean = { true },
) {

    suspend fun checkForUpdates(
        currentVersionCode: Int,
        currentVersionName: String,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (!isOnlineProvider()) {
            return@withContext UpdateCheckResult.Error(
                "No internet connection. Check your Wi-Fi or mobile data and try again.",
            )
        }

        var manifestError: Throwable? = null
        var manifestParsed = false
        var saw404Only = false

        // 1. Check repository update.json manifests (main -> master fallback)
        for (url in manifestUrls) {
            val manifestResult = runCatching { fetchRawText(url) }
                .mapCatching { body -> parseUpdateJson(body) }

            val info = manifestResult.getOrNull()
            if (info != null) {
                manifestParsed = true
                if (isNewerUpdate(currentVersionCode, currentVersionName, info)) {
                    return@withContext UpdateCheckResult.UpdateAvailable(info)
                }
                break
            } else {
                val err = manifestResult.exceptionOrNull()
                manifestError = err
                if (err is HttpStatusException && err.code == 404) {
                    saw404Only = true
                    continue
                }
                break
            }
        }

        // 2. Check GitHub Releases latest API, falling back to /releases?per_page=5 on 404
        // (GitHub returns 404 for /releases/latest when a repo has 0 releases or only pre-releases)
        val latestResult = runCatching { fetchRawText(releasesApiUrl) }
            .mapCatching { body -> parseGitHubReleaseJson(body) }

        latestResult.getOrNull()?.let { info ->
            return@withContext if (isNewerUpdate(currentVersionCode, currentVersionName, info)) {
                UpdateCheckResult.UpdateAvailable(info)
            } else {
                UpdateCheckResult.UpToDate(
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                )
            }
        }

        val latestErr = latestResult.exceptionOrNull()
        if (latestErr is HttpStatusException && latestErr.code == 404) {
            val listResult = runCatching { fetchRawText(releasesListApiUrl) }
            val listBody = listResult.getOrNull()
            if (listBody != null) {
                val latestListRelease = parseGitHubReleasesArrayFirst(listBody)
                return@withContext if (latestListRelease != null &&
                    isNewerUpdate(currentVersionCode, currentVersionName, latestListRelease)
                ) {
                    UpdateCheckResult.UpdateAvailable(latestListRelease)
                } else {
                    UpdateCheckResult.UpToDate(
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode,
                    )
                }
            }
            val listErr = listResult.exceptionOrNull()
            if (manifestParsed) {
                return@withContext UpdateCheckResult.UpToDate(
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                )
            }
            if ((listErr is HttpStatusException && listErr.code == 404) &&
                (saw404Only || manifestError == null)
            ) {
                return@withContext UpdateCheckResult.UpToDate(
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                )
            }
            val msg = NetworkErrorSanitizer.userFriendlyMessage(
                error = listErr ?: latestErr ?: manifestError,
                fallback = "Unable to check for updates right now.",
                isOffline = !isOnlineProvider(),
            )
            return@withContext UpdateCheckResult.Error(msg)
        }

        if (manifestParsed) {
            return@withContext UpdateCheckResult.UpToDate(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
            )
        }

        val msg = NetworkErrorSanitizer.userFriendlyMessage(
            error = latestErr ?: manifestError,
            fallback = "Unable to check for updates right now.",
            isOffline = !isOnlineProvider(),
        )
        UpdateCheckResult.Error(msg)
    }

    private fun fetchRawText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MediaPulse-Android")
            .header("Accept", "application/vnd.github+json, application/json")
            .header("Cache-Control", "no-cache")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, "HTTP ${response.code} from update source")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) {
                throw IOException("Empty update response")
            }
            return body
        }
    }

    companion object {
        const val REPO_OWNER = "mauricegift"
        const val REPO_NAME = "media-pulse"
        const val DEFAULT_UPDATE_MANIFEST_URL =
            "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/update.json"
        val DEFAULT_UPDATE_MANIFEST_URLS = listOf(
            "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/update.json",
            "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/master/update.json",
        )
        const val DEFAULT_GITHUB_RELEASES_API_URL =
            "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
        const val DEFAULT_GITHUB_RELEASES_LIST_API_URL =
            "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=5"
        const val DEFAULT_RELEASES_PAGE_URL =
            "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"

        fun parseUpdateJson(rawJson: String): AppUpdateInfo {
            val root = JSONObject(rawJson)
            val versionCode = root.optInt("versionCode", 0)
            val rawVersionName = root.optString("versionName", "").trim()
            val rawTagName = root.optString("tagName", "").trim()
            val versionName = normalizeVersion(
                rawVersionName.ifBlank { rawTagName },
            )
            val tagName = rawTagName.ifBlank { "v$versionName" }
            val title = root.optString("title", "").trim()
                .ifBlank { "MediaPulse $tagName" }
            val apkUrl = root.optString("apkUrl", "").trim()
                .ifBlank { root.optString("downloadUrl", "").trim() }
                .ifBlank { DEFAULT_RELEASES_PAGE_URL }
            val releaseNotesUrl = root.optString("releaseNotesUrl", "").trim()
                .ifBlank { DEFAULT_RELEASES_PAGE_URL }
            val mandatory = root.optBoolean("mandatory", false)
            val changelog = parseChangelogField(root)

            return AppUpdateInfo(
                versionCode = versionCode,
                versionName = versionName,
                tagName = tagName,
                title = title,
                changelog = changelog,
                apkUrl = apkUrl,
                releaseNotesUrl = releaseNotesUrl,
                isMandatory = mandatory,
                source = UpdateSource.MANIFEST_JSON,
            )
        }

        fun parseGitHubReleasesArrayFirst(rawJsonArray: String): AppUpdateInfo? {
            val arr = JSONArray(rawJsonArray)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                return parseGitHubReleaseJson(obj.toString())
            }
            return null
        }

        fun parseGitHubReleaseJson(rawJson: String): AppUpdateInfo {
            val root = JSONObject(rawJson)
            val tagName = root.optString("tag_name", "").trim()
            val versionName = normalizeVersion(tagName)
            val title = root.optString("name", "").trim()
                .ifBlank { "MediaPulse ${tagName.ifBlank { versionName }}" }
            val htmlUrl = root.optString("html_url", "").trim()
                .ifBlank { DEFAULT_RELEASES_PAGE_URL }
            val bodyText = root.optString("body", "").trim()
            val changelog = bodyText.lines()
                .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
                .filter { it.isNotBlank() }
                .take(8)

            var apkUrl: String? = null
            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "").lowercase()
                    val downloadUrl = asset.optString("browser_download_url", "").trim()
                    if (name.endsWith(".apk") && downloadUrl.isNotBlank()) {
                        apkUrl = downloadUrl
                        break
                    }
                }
            }

            return AppUpdateInfo(
                versionCode = 0,
                versionName = versionName,
                tagName = tagName.ifBlank { "v$versionName" },
                title = title,
                changelog = changelog,
                apkUrl = apkUrl ?: htmlUrl,
                releaseNotesUrl = htmlUrl,
                isMandatory = false,
                source = UpdateSource.GITHUB_RELEASES_API,
            )
        }

        fun isNewerUpdate(
            currentVersionCode: Int,
            currentVersionName: String,
            candidate: AppUpdateInfo,
        ): Boolean {
            if (candidate.versionCode > 0 && candidate.versionCode > currentVersionCode) {
                return true
            }
            if (candidate.versionCode > 0 && candidate.versionCode < currentVersionCode) {
                return false
            }
            return compareVersions(candidate.versionName, currentVersionName) > 0
        }

        fun compareVersions(remote: String, current: String): Int {
            val rParts = parseVersionParts(remote)
            val cParts = parseVersionParts(current)
            if (rParts.isEmpty() && cParts.isEmpty()) return 0
            val maxLen = maxOf(rParts.size, cParts.size)
            for (i in 0 until maxLen) {
                val r = rParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (r != c) return r.compareTo(c)
            }
            return 0
        }

        fun normalizeVersion(raw: String): String {
            return raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .trim()
        }

        private fun parseVersionParts(version: String): List<Int> {
            val cleaned = normalizeVersion(version)
                .substringBefore('-')
                .substringBefore('+')
            if (cleaned.isBlank()) return emptyList()
            return cleaned.split('.')
                .mapNotNull { segment ->
                    segment.filter { it.isDigit() }.toIntOrNull()
                }
        }

        private fun parseChangelogField(root: JSONObject): List<String> {
            val arr: JSONArray? = root.optJSONArray("changelog")
            if (arr != null) {
                return buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i, "").trim()
                        if (item.isNotBlank()) add(item)
                    }
                }
            }
            val single = root.optString("changelog", "").trim()
                .ifBlank { root.optString("releaseNotes", "").trim() }
            if (single.isBlank()) return emptyList()
            return single.lines()
                .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
                .filter { it.isNotBlank() }
        }
    }
}
