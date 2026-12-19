package com.gifted.mediapulse.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.DeviceFolder
import com.gifted.mediapulse.data.model.TrackOrigin
import com.gifted.mediapulse.data.model.VideoItem
import com.gifted.mediapulse.data.network.McowAudioApiClient

@Entity(tableName = "downloaded_tracks")
data class DownloadedTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val durationText: String,
    val durationSeconds: Long,
    val thumbnailUrl: String,
    val sourceUrl: String,
    val localFilePath: String,
    val fileSizeBytes: Long,
    val mimeType: String,
    val downloadedAtMillis: Long = System.currentTimeMillis(),
) {
    fun toDomain(): AudioTrack = AudioTrack(
        id = id,
        title = title,
        artist = artist,
        durationText = durationText,
        durationSeconds = durationSeconds,
        thumbnailUrl = thumbnailUrl,
        sourceUrl = sourceUrl,
        localFilePath = localFilePath,
        fileSizeBytes = fileSizeBytes,
        mimeType = mimeType,
        origin = TrackOrigin.DOWNLOADED,
        folderName = "MediaPulse Downloads",
    )
}

@Entity(tableName = "imported_audio")
data class ImportedAudioEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val durationText: String,
    val durationSeconds: Long,
    val contentUri: String,
    val fileSizeBytes: Long,
    val mimeType: String,
    val importedAtMillis: Long = System.currentTimeMillis(),
) {
    fun toDomain(): AudioTrack = AudioTrack(
        id = id,
        title = title,
        artist = artist,
        durationText = durationText,
        durationSeconds = durationSeconds,
        thumbnailUrl = "",
        sourceUrl = contentUri,
        localFilePath = contentUri,
        fileSizeBytes = fileSizeBytes,
        mimeType = mimeType,
        origin = TrackOrigin.DEVICE,
        folderName = folderNameFromContentUri(contentUri) ?: "Picked Files",
    )
}

/**
 * Best-effort parent folder name from a picked-file content URI, e.g.
 * ".../document/primary%3AMusic%2Fsong.mp3" -> "Music". Returns null
 * when the URI does not carry a usable path (grouped as picked files).
 */
internal fun folderNameFromContentUri(contentUri: String): String? {
    val rawPath = when {
        contentUri.contains("/document/") -> contentUri.substringAfterLast("/document/")
        contentUri.startsWith("/") -> contentUri
        contentUri.startsWith("file://") -> contentUri.removePrefix("file://")
        else -> return null
    }
    val decoded = rawPath
        .replace("%3A", ":", ignoreCase = true)
        .replace("%2F", "/", ignoreCase = true)
        .replace("%20", " ", ignoreCase = true)
    val path = decoded.substringAfter(':', decoded)
    val parent = path.substringBeforeLast('/', "")
    val folder = parent.substringAfterLast('/').trim()
    return folder.takeIf { it.isNotBlank() && it != "0" }
}

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "video_progress")
data class VideoProgressEntity(
    @PrimaryKey val mediaUri: String,
    val title: String,
    val lastPositionMs: Long,
    val durationMs: Long,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "imported_videos")
data class ImportedVideoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val folderName: String,
    val durationMs: Long,
    val contentUri: String,
    val fileSizeBytes: Long,
    val mimeType: String,
    val importedAtMillis: Long = System.currentTimeMillis(),
) {
    fun toDomain(progress: VideoProgressEntity? = null): VideoItem {
        val dur = if (durationMs > 0L) durationMs else (progress?.durationMs ?: 0L)
        return VideoItem(
            id = id,
            title = title,
            uri = contentUri,
            folderName = folderName,
            durationMs = dur,
            durationText = McowAudioApiClient.formatSeconds((dur / 1000L).coerceAtLeast(0L)),
            fileSizeBytes = fileSizeBytes,
            mimeType = mimeType,
            lastPositionMs = progress?.lastPositionMs ?: 0L,
            lastDurationMs = progress?.durationMs ?: dur,
            isSavedByApp = false,
        )
    }
}

@Entity(tableName = "device_folders")
data class DeviceFolderEntity(
    @PrimaryKey val treeUri: String,
    val folderName: String,
    val addedAtMillis: Long = System.currentTimeMillis(),
) {
    fun toDomain(): DeviceFolder = DeviceFolder(
        treeUri = treeUri,
        name = folderName,
        addedAtMillis = addedAtMillis,
    )
}

/**
 * Record of a video downloaded in-app (Movies/MediaPulse), keyed by
 * the source track id. This is the video half of the per-media-type
 * downloaded state: the audio half is [DownloadedTrackEntity]. The
 * two are independent, so downloading one never marks the other as
 * downloaded. [mediaUri] is the MediaStore URI (or file path pre-Q)
 * so deleting the video from the Library can clear this record.
 */
@Entity(tableName = "downloaded_videos")
data class DownloadedVideoEntity(
    @PrimaryKey val trackId: String,
    val title: String,
    val quality: String,
    val mediaUri: String,
    val downloadedAtMillis: Long = System.currentTimeMillis(),
)
