package com.gifted.mediapulse

import com.gifted.mediapulse.data.network.AppUpdateChecker
import com.gifted.mediapulse.data.network.UpdateCheckResult
import com.gifted.mediapulse.data.network.UpdateSource
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun parseUpdateJson_readsFieldsAndChangelogArray() {
        val raw = """
            {
              "versionCode": 2,
              "versionName": "1.1.0",
              "tagName": "v1.1.0",
              "mandatory": false,
              "title": "MediaPulse v1.1.0",
              "changelog": [
                "Improved TikTok carousel downloads",
                "Faster stream buffer recovery"
              ],
              "apkUrl": "https://github.com/mauricegift/media-pulse/releases/download/v1.1.0/app-release.apk",
              "releaseNotesUrl": "https://github.com/mauricegift/media-pulse/releases/tag/v1.1.0"
            }
        """.trimIndent()

        val parsed = AppUpdateChecker.parseUpdateJson(raw)
        assertEquals(2, parsed.versionCode)
        assertEquals("1.1.0", parsed.versionName)
        assertEquals("v1.1.0", parsed.tagName)
        assertFalse(parsed.isMandatory)
        assertEquals(2, parsed.changelog.size)
        assertEquals(
            "https://github.com/mauricegift/media-pulse/releases/download/v1.1.0/app-release.apk",
            parsed.apkUrl,
        )
        assertEquals(UpdateSource.MANIFEST_JSON, parsed.source)
    }

    @Test
    fun parseGitHubReleaseJson_picksApkAssetAndParsesBullets() {
        val raw = """
            {
              "tag_name": "v1.2.0",
              "name": "MediaPulse 1.2.0",
              "html_url": "https://github.com/mauricegift/media-pulse/releases/tag/v1.2.0",
              "body": "- Added batch slideshow downloader\n* Fixed player controls",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/mauricegift/media-pulse/releases/download/v1.2.0/checksums.txt"
                },
                {
                  "name": "MediaPulse-v1.2.0-release.apk",
                  "browser_download_url": "https://github.com/mauricegift/media-pulse/releases/download/v1.2.0/MediaPulse-v1.2.0-release.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateChecker.parseGitHubReleaseJson(raw)
        assertEquals("1.2.0", parsed.versionName)
        assertEquals("v1.2.0", parsed.tagName)
        assertEquals(
            "https://github.com/mauricegift/media-pulse/releases/download/v1.2.0/MediaPulse-v1.2.0-release.apk",
            parsed.apkUrl,
        )
        assertEquals(
            listOf("Added batch slideshow downloader", "Fixed player controls"),
            parsed.changelog,
        )
        assertEquals(UpdateSource.GITHUB_RELEASES_API, parsed.source)
    }

    @Test
    fun isNewerUpdate_handlesVersionCodeAndSemanticVersions() {
        val same = AppUpdateChecker.parseUpdateJson(
            """{"versionCode": 1, "versionName": "1.0"}""",
        )
        assertFalse(AppUpdateChecker.isNewerUpdate(1, "1.0", same))

        val higherCode = AppUpdateChecker.parseUpdateJson(
            """{"versionCode": 2, "versionName": "1.0.1"}""",
        )
        assertTrue(AppUpdateChecker.isNewerUpdate(1, "1.0", higherCode))

        val releaseApiNewerSemver = AppUpdateChecker.parseGitHubReleaseJson(
            """{"tag_name": "v1.10.0"}""",
        )
        assertTrue(AppUpdateChecker.isNewerUpdate(1, "1.2.0", releaseApiNewerSemver))

        val releaseApiOlderSemver = AppUpdateChecker.parseGitHubReleaseJson(
            """{"tag_name": "v1.0.0"}""",
        )
        assertFalse(AppUpdateChecker.isNewerUpdate(1, "1.0", releaseApiOlderSemver))
    }

    @Test
    fun checkForUpdates_fallsBackFromMain404ToMasterAndHandlesEmptyReleasesList() = runTest {
        val client = mockOkHttpClient { url ->
            when {
                url.endsWith("/main/update.json") -> 404 to "{}"
                url.endsWith("/master/update.json") -> 200 to """
                    {"versionCode": 3, "versionName": "3.0", "tagName": "v3.0"}
                """.trimIndent()
                url.endsWith("/releases/latest") -> 404 to """{"message":"Not Found"}"""
                url.contains("/releases?per_page=") -> 200 to "[]"
                else -> 404 to ""
            }
        }
        val checker = AppUpdateChecker(
            okHttpClient = client,
            isOnlineProvider = { true },
        )

        val sameVersion = checker.checkForUpdates(currentVersionCode = 3, currentVersionName = "3.0")
        assertTrue(sameVersion is UpdateCheckResult.UpToDate)

        val olderVersion = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "2.0")
        assertTrue(olderVersion is UpdateCheckResult.UpdateAvailable)
        assertEquals("3.0", (olderVersion as UpdateCheckResult.UpdateAvailable).update.versionName)
    }

    @Test
    fun checkForUpdates_picksPreReleaseWhenLatest404AndHandlesAll404WithoutLeakingUrls() = runTest {
        val preReleaseClient = mockOkHttpClient { url ->
            when {
                url.contains("update.json") -> 404 to ""
                url.endsWith("/releases/latest") -> 404 to """{"message":"Not Found"}"""
                url.contains("/releases?per_page=") -> 200 to """
                    [{"tag_name": "v4.0", "draft": false, "name": "MediaPulse v4.0 Beta"}]
                """.trimIndent()
                else -> 404 to ""
            }
        }
        val preReleaseResult = AppUpdateChecker(preReleaseClient) { true }
            .checkForUpdates(currentVersionCode = 3, currentVersionName = "3.0")
        assertTrue(preReleaseResult is UpdateCheckResult.UpdateAvailable)
        assertEquals("v4.0", (preReleaseResult as UpdateCheckResult.UpdateAvailable).update.tagName)

        val all404Client = mockOkHttpClient { _ -> 404 to """{"message":"Not Found"}""" }
        val all404Result = AppUpdateChecker(all404Client) { true }
            .checkForUpdates(currentVersionCode = 3, currentVersionName = "3.0")
        assertTrue(all404Result is UpdateCheckResult.UpToDate)
    }

    @Test
    fun defaultUrls_pointAtMediaPulseRepo_and101IsNewerThan100() {
        assertEquals(
            "https://raw.githubusercontent.com/mauricegift/media-pulse/main/update.json",
            AppUpdateChecker.DEFAULT_UPDATE_MANIFEST_URL,
        )
        assertEquals(
            "https://api.github.com/repos/mauricegift/media-pulse/releases/latest",
            AppUpdateChecker.DEFAULT_GITHUB_RELEASES_API_URL,
        )
        val v101 = AppUpdateChecker.parseUpdateJson(
            """{"versionCode": 2, "versionName": "1.0.1", "tagName": "v1.0.1"}""",
        )
        assertTrue(AppUpdateChecker.isNewerUpdate(1, "1.0.0", v101))
        assertFalse(AppUpdateChecker.isNewerUpdate(2, "1.0.1", v101))
    }

    private fun mockOkHttpClient(handler: (String) -> Pair<Int, String>): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val (code, body) = handler(request.url.toString())
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "Not Found")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
        return OkHttpClient.Builder().addInterceptor(interceptor).build()
    }
}
