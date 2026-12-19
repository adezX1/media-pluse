package com.gifted.mediapulse.data.network

/**
 * Decision logic for silent update checks, kept pure for unit tests.
 *
 * Rules:
 * - A fresh app open (new process/session) always checks, if online.
 * - Returning to the foreground in the same session re-checks only
 *   after [FOREGROUND_RECHECK_INTERVAL_MS], so switching apps does
 *   not hammer the update manifest.
 * - Offline or already-checking means no check, and auto checks
 *   never surface errors or "up to date" UI.
 * - A found update prompts once per version: if the user dismissed
 *   that version, later auto checks stay silent (the Settings badge
 *   and Settings update section still show it). Mandatory updates
 *   and manual checks always prompt.
 */
object AutoUpdatePolicy {

    /** Minimum gap between auto checks within one app session. */
    const val FOREGROUND_RECHECK_INTERVAL_MS: Long = 6 * 60 * 60 * 1000L

    fun shouldAutoCheck(
        nowMillis: Long,
        lastAutoCheckAtMillis: Long?,
        isOnline: Boolean,
        isCheckInFlight: Boolean,
        minIntervalMillis: Long = FOREGROUND_RECHECK_INTERVAL_MS,
    ): Boolean {
        if (!isOnline || isCheckInFlight) return false
        val last = lastAutoCheckAtMillis ?: return true
        return nowMillis - last >= minIntervalMillis
    }

    fun shouldShowUpdatePrompt(
        manual: Boolean,
        isMandatory: Boolean,
        dismissedVersionKey: String?,
        updateVersionKey: String,
    ): Boolean =
        manual || isMandatory || dismissedVersionKey != updateVersionKey
}
