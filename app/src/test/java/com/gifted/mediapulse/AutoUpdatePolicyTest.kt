package com.gifted.mediapulse

import com.gifted.mediapulse.data.network.AppUpdateChecker
import com.gifted.mediapulse.data.network.AutoUpdatePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoUpdatePolicyTest {

    @Test
    fun `fresh app open checks when online`() {
        assertTrue(
            AutoUpdatePolicy.shouldAutoCheck(
                nowMillis = 1_000_000L,
                lastAutoCheckAtMillis = null,
                isOnline = true,
                isCheckInFlight = false,
            ),
        )
    }

    @Test
    fun `offline or already checking never auto checks`() {
        assertFalse(
            AutoUpdatePolicy.shouldAutoCheck(
                nowMillis = 1_000_000L,
                lastAutoCheckAtMillis = null,
                isOnline = false,
                isCheckInFlight = false,
            ),
        )
        assertFalse(
            AutoUpdatePolicy.shouldAutoCheck(
                nowMillis = 1_000_000L,
                lastAutoCheckAtMillis = null,
                isOnline = true,
                isCheckInFlight = true,
            ),
        )
    }

    @Test
    fun `foreground recheck is throttled within a session`() {
        val last = 1_000_000L
        assertFalse(
            AutoUpdatePolicy.shouldAutoCheck(
                nowMillis = last + 60_000L,
                lastAutoCheckAtMillis = last,
                isOnline = true,
                isCheckInFlight = false,
            ),
        )
        assertTrue(
            AutoUpdatePolicy.shouldAutoCheck(
                nowMillis = last + AutoUpdatePolicy.FOREGROUND_RECHECK_INTERVAL_MS,
                lastAutoCheckAtMillis = last,
                isOnline = true,
                isCheckInFlight = false,
            ),
        )
    }

    @Test
    fun `prompt shows once per version unless manual or mandatory`() {
        assertTrue(
            AutoUpdatePolicy.shouldShowUpdatePrompt(
                manual = false,
                isMandatory = false,
                dismissedVersionKey = null,
                updateVersionKey = "4_1.0.3",
            ),
        )
        assertFalse(
            AutoUpdatePolicy.shouldShowUpdatePrompt(
                manual = false,
                isMandatory = false,
                dismissedVersionKey = "4_1.0.3",
                updateVersionKey = "4_1.0.3",
            ),
        )
        // A newer version than the dismissed one prompts again.
        assertTrue(
            AutoUpdatePolicy.shouldShowUpdatePrompt(
                manual = false,
                isMandatory = false,
                dismissedVersionKey = "4_1.0.3",
                updateVersionKey = "5_1.0.4",
            ),
        )
        assertTrue(
            AutoUpdatePolicy.shouldShowUpdatePrompt(
                manual = true,
                isMandatory = false,
                dismissedVersionKey = "4_1.0.3",
                updateVersionKey = "4_1.0.3",
            ),
        )
        assertTrue(
            AutoUpdatePolicy.shouldShowUpdatePrompt(
                manual = false,
                isMandatory = true,
                dismissedVersionKey = "4_1.0.3",
                updateVersionKey = "4_1.0.3",
            ),
        )
    }

    @Test
    fun `update json newer than installed is detected by version code`() {
        val candidate = AppUpdateChecker.parseUpdateJson(
            """{"versionCode": 4, "versionName": "1.0.3", "tagName": "v1.0.3",
               "changelog": ["Fixes"]}""",
        )
        assertTrue(AppUpdateChecker.isNewerUpdate(3, "1.0.2", candidate))
        assertFalse(AppUpdateChecker.isNewerUpdate(4, "1.0.3", candidate))
    }
}
