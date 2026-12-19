package com.gifted.mediapulse.data.model

data class VideoItem(
    val id: String,
    val title: String,
    val uri: String,
    val folderName: String = "Device",
    val durationMs: Long = 0L,
    val durationText: String = "",
    val fileSizeBytes: Long = 0L,
    val mimeType: String = "video/mp4",
    val lastPositionMs: Long = 0L,
    val lastDurationMs: Long = 0L,
    val isSavedByApp: Boolean = false,
    /**
     * For online YouTube streams only: the original YouTube page URL,
     * kept so the player can resolve a fresh stream at another quality.
     * Null for local/offline videos (and other online sources), which
     * hides the in-player quality switcher for them.
     */
    val onlineSourceUrl: String? = null,
    /** Actual quality of an online stream as reported by the API, e.g. "720p". */
    val streamQuality: String? = null,
) {
    val supportsQualitySwitch: Boolean
        get() = !onlineSourceUrl.isNullOrBlank()

    val effectiveDurationMs: Long
        get() = if (durationMs > 0L) durationMs else lastDurationMs

    val percentPlayed: Int
        get() {
            val dur = effectiveDurationMs
            if (dur <= 0L || lastPositionMs <= 0L) return 0
            return ((lastPositionMs * 100L) / dur).toInt().coerceIn(0, 100)
        }
}

/** A freshly resolved online video stream at a (possibly fallback) quality. */
data class ResolvedVideoStream(
    val streamUrl: String,
    val actualQuality: String,
)

data class DeviceFolder(
    val treeUri: String,
    val name: String,
    val addedAtMillis: Long,
)

sealed interface FolderEntry {
    data class SubFolder(
        val treeUri: String,
        val documentId: String,
        val name: String,
    ) : FolderEntry

    data class VideoFile(val video: VideoItem) : FolderEntry

    data class AudioFile(val track: AudioTrack) : FolderEntry
}
