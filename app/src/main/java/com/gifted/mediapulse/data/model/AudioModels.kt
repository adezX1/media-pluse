package com.gifted.mediapulse.data.model

enum class TrackOrigin {
    ONLINE,
    DOWNLOADED,
    DEVICE,
}

data class AudioTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationText: String,
    val durationSeconds: Long,
    val thumbnailUrl: String,
    val sourceUrl: String,
    val viewsText: String = "",
    val publishedAgo: String = "",
    val localFilePath: String? = null,
    val fileSizeBytes: Long = 0L,
    val mimeType: String = "audio/mpeg",
    val origin: TrackOrigin = TrackOrigin.ONLINE,
    /**
     * Folder this track belongs to for Library folder grouping, e.g.
     * "Music", "Download" or "MediaPulse Downloads". Blank for online
     * tracks that do not live in a folder.
     */
    val folderName: String = "",
) {
    val isDownloaded: Boolean
        get() = !localFilePath.isNullOrBlank() && origin != TrackOrigin.DEVICE

    val isDeviceFile: Boolean
        get() = origin == TrackOrigin.DEVICE
}

data class AudioStreamInfo(
    val title: String,
    val artist: String,
    val downloadUrl: String,
    val streamUrl: String,
    val thumbnailUrl: String,
    val quality: String,
    val fileSizeText: String,
    val mimeType: String,
)

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

/**
 * Which kind of file a download produces. Downloaded/active state is
 * tracked per media type: saving the audio of an item must never lock
 * out downloading its video (or the other way round).
 */
enum class DownloadMediaType {
    AUDIO,
    VIDEO,
}

/**
 * Unique key for one download of one item in one media type. Audio
 * keeps the bare track id (existing notification/cancel ids), video
 * is prefixed, so the two never collide in the active-downloads map,
 * the job registry, or notification ids.
 */
fun downloadKeyFor(trackId: String, mediaType: DownloadMediaType): String =
    when (mediaType) {
        DownloadMediaType.AUDIO -> trackId
        DownloadMediaType.VIDEO -> "video_$trackId"
    }

data class ActiveDownloadState(
    val track: AudioTrack,
    val status: DownloadStatus,
    val mediaType: DownloadMediaType = DownloadMediaType.AUDIO,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val progress: Float? = null,
    val attempt: Int = 1,
    val maxAttempts: Int = 5,
    val errorMessage: String? = null,
    /** Requested video quality, kept so a failed video can retry as-is. */
    val quality: String? = null,
) {
    val downloadKey: String
        get() = downloadKeyFor(track.id, mediaType)

    val isActive: Boolean
        get() = status == DownloadStatus.QUEUED || status == DownloadStatus.DOWNLOADING
}
