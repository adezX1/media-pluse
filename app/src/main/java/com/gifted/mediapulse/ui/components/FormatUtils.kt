package com.gifted.mediapulse.ui.components

import java.util.Locale

fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val mins = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

/**
 * The one file-size formatter used everywhere sizes are shown
 * (library rows, download progress/notifications, player, storage
 * stats): B/KB/MB below 1024 MB, GB from 1024 MB up (3972 MB shows
 * as 3.9 GB, never 3972 MB), TB from 1024 GB up.
 */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    val tb = gb / 1024.0
    return when {
        tb >= 1.0 -> formatSizeValue(tb, "TB")
        gb >= 1.0 -> formatSizeValue(gb, "GB")
        mb >= 1.0 -> formatSizeValue(mb, "MB")
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

private fun formatSizeValue(value: Double, unit: String): String =
    if (value >= 100.0) {
        String.format(Locale.US, "%.0f %s", value, unit)
    } else {
        String.format(Locale.US, "%.1f %s", value, unit)
    }
