package com.gifted.mediapulse.data.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.TrackOrigin
import com.gifted.mediapulse.data.model.VideoItem
import com.gifted.mediapulse.data.network.McowAudioApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeviceAudioScanner(private val context: Context) {

    fun requiredAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, requiredAudioPermission()) ==
            PackageManager.PERMISSION_GRANTED

    fun requiredVideoPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun hasVideoPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, requiredVideoPermission()) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * All device videos from MediaStore, mirroring [scanMediaStoreAudio].
     * In-app downloads (Movies/MediaPulse) are included naturally and
     * flagged [VideoItem.isSavedByApp]; the repository dedupes by URI.
     */
    suspend fun scanMediaStoreVideos(): List<VideoItem> = withContext(Dispatchers.IO) {
        if (!hasVideoPermission()) return@withContext emptyList()

        val videos = mutableListOf<VideoItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relativePathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        mediaId,
                    )
                    val rawName = cursor.getString(nameCol).orEmpty()
                    val title = rawName.substringBeforeLast('.').ifBlank { "Video" }
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val mime = cursor.getString(mimeCol)?.takeIf { it.isNotBlank() }
                        ?: "video/mp4"
                    val relativePath = if (relativePathCol >= 0) {
                        cursor.getString(relativePathCol).orEmpty()
                    } else {
                        ""
                    }
                    val bucket = if (bucketCol >= 0) {
                        cursor.getString(bucketCol).orEmpty()
                    } else {
                        ""
                    }
                    val folderName = relativePath.trim('/').ifBlank {
                        bucket.ifBlank { "Device Videos" }
                    }

                    videos.add(
                        VideoItem(
                            id = "devicevid_$mediaId",
                            title = title,
                            uri = contentUri.toString(),
                            folderName = folderName,
                            durationMs = durationMs,
                            durationText = McowAudioApiClient.formatSeconds(durationMs / 1000L),
                            fileSizeBytes = size,
                            mimeType = mime,
                            isSavedByApp = relativePath.contains("MediaPulse"),
                        ),
                    )
                }
            }
        }
        videos
    }

    suspend fun scanMediaStoreAudio(): List<AudioTrack> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission()) return@withContext emptyList()

        val tracks = mutableListOf<AudioTrack>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.IS_MUSIC,
            MediaStore.Audio.Media.BUCKET_DISPLAY_NAME,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf("3000")
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val bucketCol = cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                val relativePathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        mediaId,
                    )
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Audio Track"
                    val rawArtist = cursor.getString(artistCol).orEmpty()
                    val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") {
                        "Device Audio"
                    } else {
                        rawArtist
                    }
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val durationSec = durationMs / 1000L
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val mime = cursor.getString(mimeCol)?.takeIf { it.isNotBlank() } ?: "audio/mpeg"
                    val relativePath = if (relativePathCol >= 0) {
                        cursor.getString(relativePathCol).orEmpty()
                    } else {
                        ""
                    }
                    val bucket = if (bucketCol >= 0) {
                        cursor.getString(bucketCol).orEmpty()
                    } else {
                        ""
                    }
                    val folderName = relativePath.trim('/').ifBlank {
                        bucket.ifBlank { "Device Audio" }
                    }
                    val albumId = cursor.getLong(albumCol)
                    val albumArtUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            albumId,
                        ).toString()
                    } else {
                        ""
                    }

                    tracks.add(
                        AudioTrack(
                            id = "device_$mediaId",
                            title = title,
                            artist = artist,
                            durationText = McowAudioApiClient.formatSeconds(durationSec),
                            durationSeconds = durationSec,
                            thumbnailUrl = albumArtUri,
                            sourceUrl = contentUri.toString(),
                            localFilePath = contentUri.toString(),
                            fileSizeBytes = size,
                            mimeType = mime,
                            origin = TrackOrigin.DEVICE,
                            folderName = folderName,
                        ),
                    )
                }
            }
        }
        tracks
    }

    suspend fun importDocumentUris(uris: List<Uri>): List<ImportedAudioEntity> =
        withContext(Dispatchers.IO) {
            uris.mapNotNull { uri ->
                runCatching {
                    try {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    } catch (_: SecurityException) {
                        try {
                            context.contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        } catch (_: SecurityException) {
                            // Some providers don't support persistable grants; URI remains readable in session
                        }
                    }

                    var displayName = "Audio File"
                    var fileSize = 0L
                    context.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0) {
                                displayName = cursor.getString(nameIdx)
                                    ?.substringBeforeLast('.')
                                    ?.takeIf { it.isNotBlank() }
                                    ?: displayName
                            }
                            if (sizeIdx >= 0) {
                                fileSize = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                            }
                        }
                    }

                    var metaTitle = displayName
                    var metaArtist = "Device File"
                    var durationSec = 0L
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                            ?.takeIf { it.isNotBlank() }
                            ?.let { metaTitle = it }
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                            ?.takeIf { it.isNotBlank() }
                            ?.let { metaArtist = it }
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull()
                            ?.let { durationSec = (it / 1000L).coerceAtLeast(0L) }
                    } catch (_: Exception) {
                        // Fall back to OpenableColumns metadata
                    } finally {
                        runCatching { retriever.release() }
                    }

                    val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
                    ImportedAudioEntity(
                        id = "import_${McowAudioApiClient.sha256Short(uri.toString())}",
                        title = metaTitle,
                        artist = metaArtist,
                        durationText = McowAudioApiClient.formatSeconds(durationSec),
                        durationSeconds = durationSec,
                        contentUri = uri.toString(),
                        fileSizeBytes = fileSize,
                        mimeType = mime,
                    )
                }.getOrNull()
            }
        }
}
