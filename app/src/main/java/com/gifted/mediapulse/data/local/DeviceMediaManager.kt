package com.gifted.mediapulse.data.local

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.FolderEntry
import com.gifted.mediapulse.data.model.TrackOrigin
import com.gifted.mediapulse.data.model.VideoItem
import com.gifted.mediapulse.data.network.McowAudioApiClient
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface DeleteMediaResult {
    data object Deleted : DeleteMediaResult
    data class NeedsUserPermission(val intentSender: IntentSender) : DeleteMediaResult
    data class Failed(val message: String) : DeleteMediaResult
}

class DeviceMediaManager(private val context: Context) {

    private val thumbCache = object : LruCache<String, Bitmap>(32) {}

    suspend fun importVideoUris(uris: List<Uri>): List<ImportedVideoEntity> =
        withContext(Dispatchers.IO) {
            uris.mapNotNull { uri ->
                runCatching {
                    takeReadPermission(uri)

                    var displayName = "Video File"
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

                    var durationMs = 0L
                    var title = displayName
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                            ?.takeIf { it.isNotBlank() }
                            ?.let { title = it }
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull()
                            ?.let { durationMs = it.coerceAtLeast(0L) }
                    } catch (_: Exception) {
                        // Fall back cleanly
                    } finally {
                        runCatching { retriever.release() }
                    }

                    val mime = context.contentResolver.getType(uri) ?: "video/mp4"
                    ImportedVideoEntity(
                        id = "vid_${McowAudioApiClient.sha256Short(uri.toString())}",
                        title = title,
                        folderName = folderNameFromContentUri(uri.toString()) ?: "Device Videos",
                        durationMs = durationMs,
                        contentUri = uri.toString(),
                        fileSizeBytes = fileSize,
                        mimeType = mime,
                    )
                }.getOrNull()
            }
        }

    suspend fun scanOwnAppSavedVideos(): List<VideoItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext emptyList()
        val items = mutableListOf<VideoItem>()
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.RELATIVE_PATH,
        )
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("%MediaPulse%")
        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        mediaId,
                    )
                    val rawName = cursor.getString(nameCol).orEmpty()
                    val title = rawName.substringBeforeLast('.').ifBlank { "Saved Video" }
                    val durationMs = cursor.getLong(durCol).coerceAtLeast(0L)
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val mime = cursor.getString(mimeCol)?.takeIf { it.isNotBlank() } ?: "video/mp4"

                    items.add(
                        VideoItem(
                            id = "appvid_$mediaId",
                            title = title,
                            uri = uri.toString(),
                            folderName = "Movies/MediaPulse",
                            durationMs = durationMs,
                            durationText = McowAudioApiClient.formatSeconds(durationMs / 1000L),
                            fileSizeBytes = size,
                            mimeType = mime,
                            isSavedByApp = true,
                        ),
                    )
                }
            }
        }
        items
    }

    suspend fun registerFolderUri(treeUri: Uri): DeviceFolderEntity? = withContext(Dispatchers.IO) {
        runCatching {
            takeReadPermission(treeUri)
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            var folderName = treeDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Folder" }

            context.contentResolver.query(
                rootDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    if (idx >= 0) {
                        cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { folderName = it }
                    }
                }
            }

            DeviceFolderEntity(
                treeUri = treeUri.toString(),
                folderName = folderName,
            )
        }.getOrNull()
    }

    suspend fun listFolderContents(
        treeUriString: String,
        parentDocumentId: String? = null,
        folderDisplayName: String = "Folder",
    ): List<FolderEntry> = withContext(Dispatchers.IO) {
        val treeUri = Uri.parse(treeUriString)
        val docId = parentDocumentId ?: runCatching {
            DocumentsContract.getTreeDocumentId(treeUri)
        }.getOrNull() ?: return@withContext emptyList()

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        val folders = mutableListOf<FolderEntry.SubFolder>()
        val videos = mutableListOf<FolderEntry.VideoFile>()
        val audios = mutableListOf<FolderEntry.AudioFile>()

        runCatching {
            context.contentResolver.query(
                childrenUri,
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext()) {
                    if (idIdx < 0 || nameIdx < 0) continue
                    val childDocId = cursor.getString(idIdx) ?: continue
                    val displayName = cursor.getString(nameIdx) ?: "Media"
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        folders.add(
                            FolderEntry.SubFolder(
                                treeUri = treeUriString,
                                documentId = childDocId,
                                name = displayName,
                            ),
                        )
                        continue
                    }

                    val itemUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
                    val ext = displayName.substringAfterLast('.', "").lowercase()
                    val cleanTitle = displayName.substringBeforeLast('.').ifBlank { displayName }

                    when {
                        mime.startsWith("video/") || ext in VIDEO_EXTENSIONS -> {
                            videos.add(
                                FolderEntry.VideoFile(
                                    VideoItem(
                                        id = "fvid_${McowAudioApiClient.sha256Short(itemUri.toString())}",
                                        title = cleanTitle,
                                        uri = itemUri.toString(),
                                        folderName = folderDisplayName,
                                        fileSizeBytes = size,
                                        mimeType = mime.ifBlank { "video/mp4" },
                                    ),
                                ),
                            )
                        }

                        mime.startsWith("audio/") || ext in AUDIO_EXTENSIONS -> {
                            audios.add(
                                FolderEntry.AudioFile(
                                    AudioTrack(
                                        id = "faud_${McowAudioApiClient.sha256Short(itemUri.toString())}",
                                        title = cleanTitle,
                                        artist = folderDisplayName,
                                        durationText = "",
                                        durationSeconds = 0L,
                                        thumbnailUrl = "",
                                        sourceUrl = itemUri.toString(),
                                        localFilePath = itemUri.toString(),
                                        fileSizeBytes = size,
                                        mimeType = mime.ifBlank { "audio/mpeg" },
                                        origin = TrackOrigin.DEVICE,
                                        folderName = folderDisplayName,
                                    ),
                                ),
                            )
                        }
                    }
                }
            }
        }

        folders.sortedBy { it.name.lowercase() } +
            videos.sortedBy { it.video.title.lowercase() } +
            audios.sortedBy { it.track.title.lowercase() }
    }

    suspend fun loadVideoThumbnail(uriString: String): Bitmap? {
        thumbCache.get(uriString)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, Uri.parse(uriString))
                    val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(
                            1_000_000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            360,
                            240,
                        )
                    } else {
                        retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                    if (bmp != null) thumbCache.put(uriString, bmp)
                    bmp
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        }
    }

    suspend fun deleteMediaUri(uriString: String): DeleteMediaResult = withContext(Dispatchers.IO) {
        if (uriString.isBlank()) return@withContext DeleteMediaResult.Failed("Invalid file location.")

        if (uriString.startsWith("/") || uriString.startsWith("file://")) {
            val path = if (uriString.startsWith("file://")) Uri.parse(uriString).path else uriString
            val file = path?.let { File(it) }
            if (file == null || !file.exists()) return@withContext DeleteMediaResult.Deleted
            return@withContext if (file.delete()) {
                DeleteMediaResult.Deleted
            } else {
                DeleteMediaResult.Failed("Could not delete this file from device storage.")
            }
        }

        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return@withContext DeleteMediaResult.Failed("Invalid file URI.")

        if (DocumentsContract.isDocumentUri(context, uri)) {
            val docResult = runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            }
            if (docResult.getOrNull() == true) {
                return@withContext DeleteMediaResult.Deleted
            }
            val err = docResult.exceptionOrNull()
            if (err is FileNotFoundException) {
                return@withContext DeleteMediaResult.Deleted
            }
            // Some picker URIs are backed by MediaStore DocumentsProvider ("com.android.providers.media.documents")
            if (uri.authority == "com.android.providers.media.documents") {
                resolveMediaStoreUriFromDocument(uri)?.let { mediaUri ->
                    return@withContext deleteMediaStoreUri(mediaUri)
                }
            }
            if (err is SecurityException) {
                return@withContext DeleteMediaResult.Failed(
                    "Write access was not granted for this file or folder. Re-open it from Folders or delete via your Files app.",
                )
            }
            return@withContext DeleteMediaResult.Failed(
                "This file provider does not allow deleting directly from apps.",
            )
        }

        deleteMediaStoreUri(uri)
    }

    private fun resolveMediaStoreUriFromDocument(uri: Uri): Uri? {
        val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val parts = docId.split(":", limit = 2)
        if (parts.size != 2) return null
        val id = parts[1].toLongOrNull() ?: return null
        val base = when (parts[0]) {
            "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else -> return null
        }
        return ContentUris.withAppendedId(base, id)
    }

    private fun deleteMediaStoreUri(uri: Uri): DeleteMediaResult {
        try {
            val deletedRows = context.contentResolver.delete(uri, null, null)
            if (deletedRows > 0) {
                return DeleteMediaResult.Deleted
            }
        } catch (rse: RecoverableSecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return DeleteMediaResult.NeedsUserPermission(rse.userAction.actionIntent.intentSender)
            }
        } catch (_: SecurityException) {
            // Handled via MediaStore.createDeleteRequest on Android 11+
        } catch (_: IllegalArgumentException) {
            return DeleteMediaResult.Deleted
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return try {
                val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                DeleteMediaResult.NeedsUserPermission(pendingIntent.intentSender)
            } catch (_: IllegalArgumentException) {
                DeleteMediaResult.Deleted
            } catch (_: SecurityException) {
                DeleteMediaResult.Failed("System denied delete permission for this file.")
            } catch (_: Exception) {
                DeleteMediaResult.Failed("Could not request delete permission for this file.")
            }
        }

        return DeleteMediaResult.Failed("External storage delete permission is required on this Android version.")
    }

    private fun takeReadPermission(uri: Uri) {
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
                // Provider may only grant transient session permission
            }
        }
    }

    companion object {
        private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v", "ts")
        private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus")
    }
}
