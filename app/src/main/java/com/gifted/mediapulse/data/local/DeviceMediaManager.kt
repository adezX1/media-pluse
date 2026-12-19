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

/**
 * Outcome of a batch delete. [deletedUris] are verified gone (file
 * absent / MediaStore query empty). [pendingUris] still exist and need
 * the single system consent request in [intentSender] (Android 11+).
 * [failed] maps URI -> reason for items that could not be deleted and
 * cannot be consented (e.g. a picked file whose provider grants no
 * write access and that cannot be resolved to a MediaStore entry).
 * Nothing is ever reported deleted without verification.
 */
data class BatchDeleteResult(
    val deletedUris: Set<String> = emptySet(),
    val pendingUris: List<String> = emptyList(),
    val intentSender: IntentSender? = null,
    val failed: Map<String, String> = emptyMap(),
)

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

    /**
     * True only when the item is verifiably gone: the file no longer
     * exists, or querying the content URI returns no row. Unknown /
     * inaccessible states count as NOT gone, so callers never report a
     * false success.
     */
    suspend fun isMediaGone(uriString: String): Boolean = withContext(Dispatchers.IO) {
        isMediaGoneBlocking(uriString)
    }

    internal fun isMediaGoneBlocking(uriString: String): Boolean {
        if (uriString.isBlank()) return false
        if (uriString.startsWith("/") || uriString.startsWith("file://")) {
            val path = if (uriString.startsWith("file://")) {
                runCatching { Uri.parse(uriString).path }.getOrNull()
            } else {
                uriString
            }
            val file = path?.let { File(it) } ?: return false
            return !file.exists()
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return try {
            context.contentResolver.query(uri, arrayOf("_id"), null, null, null)?.use { cursor ->
                !cursor.moveToFirst()
            } ?: true
        } catch (_: FileNotFoundException) {
            true
        } catch (_: IllegalArgumentException) {
            // Unknown URI shape: only call it gone if the provider also
            // cannot open it. A SecurityException means it exists but
            // is not ours to read, i.e. not gone.
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { false } ?: true
            } catch (_: FileNotFoundException) {
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteMediaUri(uriString: String): DeleteMediaResult {
        val batch = deleteMediaUris(listOf(uriString))
        return when {
            uriString in batch.deletedUris -> DeleteMediaResult.Deleted
            batch.intentSender != null ->
                DeleteMediaResult.NeedsUserPermission(batch.intentSender)
            else -> DeleteMediaResult.Failed(
                batch.failed[uriString] ?: "Could not delete this file from device storage.",
            )
        }
    }

    /**
     * Delete many items, verifying each one. App-owned MediaStore
     * entries (downloaded videos in Movies/MediaPulse, exported audio
     * in Music/MediaPulse) and plain files delete directly. Other
     * apps' MediaStore entries are collected into ONE
     * MediaStore.createDeleteRequest consent (Android 11+) instead of
     * prompting per file.
     */
    suspend fun deleteMediaUris(uriStrings: List<String>): BatchDeleteResult =
        withContext(Dispatchers.IO) {
            val deleted = LinkedHashSet<String>()
            val failed = LinkedHashMap<String, String>()
            // Original URI string -> MediaStore URI needing consent.
            val consentTargets = LinkedHashMap<String, Uri>()
            var recoverableSender: IntentSender? = null

            for (uriString in uriStrings.distinct()) {
                if (uriString.isBlank()) {
                    failed[uriString] = "Invalid file location."
                    continue
                }
                if (isMediaGoneBlocking(uriString)) {
                    deleted.add(uriString)
                    continue
                }

                if (uriString.startsWith("/") || uriString.startsWith("file://")) {
                    val path = if (uriString.startsWith("file://")) {
                        runCatching { Uri.parse(uriString).path }.getOrNull()
                    } else {
                        uriString
                    }
                    val file = path?.let { File(it) }
                    if (file == null) {
                        failed[uriString] = "Invalid file location."
                    } else {
                        runCatching { file.delete() }
                        if (!file.exists()) {
                            deleted.add(uriString)
                        } else {
                            // A real path under shared storage may still
                            // be deletable via its MediaStore entry.
                            val mediaUri = resolveMediaStoreUriFromPath(file.absolutePath)
                            if (mediaUri != null) {
                                consentTargets[uriString] = mediaUri
                            } else {
                                failed[uriString] =
                                    "Could not delete this file from device storage."
                            }
                        }
                    }
                    continue
                }

                val uri = runCatching { Uri.parse(uriString) }.getOrNull()
                if (uri == null) {
                    failed[uriString] = "Invalid file URI."
                    continue
                }

                if (DocumentsContract.isDocumentUri(context, uri)) {
                    val docResult = runCatching {
                        DocumentsContract.deleteDocument(context.contentResolver, uri)
                    }
                    if (docResult.getOrNull() == true && isMediaGoneBlocking(uriString)) {
                        deleted.add(uriString)
                        continue
                    }
                    if (isMediaGoneBlocking(uriString)) {
                        deleted.add(uriString)
                        continue
                    }
                    // Picked files often grant read-only access, so
                    // deleteDocument fails even though the file is a
                    // normal MediaStore item. Resolve it and let the
                    // system consent flow delete it.
                    val mediaUri = resolveMediaStoreUriFromDocument(uri)
                        ?: resolveMediaStoreUriFromExternalStorageDocument(uri)
                    if (mediaUri != null) {
                        when (val direct = tryDirectMediaStoreDelete(mediaUri)) {
                            DirectDelete.DELETED -> deleted.add(uriString)
                            DirectDelete.NEEDS_CONSENT -> consentTargets[uriString] = mediaUri
                            is DirectDelete.Recoverable -> {
                                if (recoverableSender == null) {
                                    recoverableSender = direct.intentSender
                                }
                                consentTargets[uriString] = mediaUri
                            }
                            DirectDelete.FAILED -> consentTargets[uriString] = mediaUri
                        }
                    } else {
                        failed[uriString] =
                            "Write access was not granted for this file. " +
                            "Re-open its folder from Library > Folder, or delete it in your Files app."
                    }
                    continue
                }

                // Plain MediaStore (or other content) URI.
                when (val direct = tryDirectMediaStoreDelete(uri)) {
                    DirectDelete.DELETED -> deleted.add(uriString)
                    DirectDelete.NEEDS_CONSENT -> consentTargets[uriString] = uri
                    is DirectDelete.Recoverable -> {
                        if (recoverableSender == null) recoverableSender = direct.intentSender
                        consentTargets[uriString] = uri
                    }
                    DirectDelete.FAILED -> {
                        if (isMediaGoneBlocking(uriString)) {
                            deleted.add(uriString)
                        } else {
                            consentTargets[uriString] = uri
                        }
                    }
                }
            }

            if (consentTargets.isEmpty()) {
                return@withContext BatchDeleteResult(deletedUris = deleted, failed = failed)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Drop targets that vanished in the meantime; asking
                // consent for a missing URI makes createDeleteRequest
                // throw, which used to be misreported as "Deleted".
                val stillThere = consentTargets.filter { (original, _) ->
                    !isMediaGoneBlocking(original)
                }
                stillThere.keys.let { keys ->
                    consentTargets.keys.filter { it !in keys }.forEach { deleted.add(it) }
                }
                if (stillThere.isEmpty()) {
                    return@withContext BatchDeleteResult(deletedUris = deleted, failed = failed)
                }
                val sender = runCatching {
                    MediaStore.createDeleteRequest(
                        context.contentResolver,
                        stillThere.values.distinct(),
                    ).intentSender
                }.getOrNull()
                if (sender != null) {
                    return@withContext BatchDeleteResult(
                        deletedUris = deleted,
                        pendingUris = stillThere.keys.toList(),
                        intentSender = sender,
                        failed = failed,
                    )
                }
                stillThere.keys.forEach {
                    failed[it] = "System denied delete permission for this file."
                }
                return@withContext BatchDeleteResult(deletedUris = deleted, failed = failed)
            }

            // Android 10: a RecoverableSecurityException carries a
            // single-item consent intent. Only usable for one item.
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q &&
                recoverableSender != null && consentTargets.size == 1
            ) {
                return@withContext BatchDeleteResult(
                    deletedUris = deleted,
                    pendingUris = consentTargets.keys.toList(),
                    intentSender = recoverableSender,
                    failed = failed,
                )
            }

            consentTargets.keys.forEach {
                failed[it] = "Deleting other apps' files needs Android 11 or newer. " +
                    "Delete this file in your Files app."
            }
            BatchDeleteResult(deletedUris = deleted, failed = failed)
        }

    private sealed interface DirectDelete {
        data object DELETED : DirectDelete
        data object NEEDS_CONSENT : DirectDelete
        data object FAILED : DirectDelete
        data class Recoverable(val intentSender: IntentSender) : DirectDelete
    }

    /** Direct delete attempt; DELETED only when verified gone. */
    private fun tryDirectMediaStoreDelete(uri: Uri): DirectDelete {
        return try {
            val rows = context.contentResolver.delete(uri, null, null)
            when {
                rows > 0 && isMediaGoneBlocking(uri.toString()) -> DirectDelete.DELETED
                isMediaGoneBlocking(uri.toString()) -> DirectDelete.DELETED
                else -> DirectDelete.NEEDS_CONSENT
            }
        } catch (rse: RecoverableSecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                DirectDelete.Recoverable(rse.userAction.actionIntent.intentSender)
            } else {
                DirectDelete.NEEDS_CONSENT
            }
        } catch (_: SecurityException) {
            DirectDelete.NEEDS_CONSENT
        } catch (_: IllegalArgumentException) {
            if (isMediaGoneBlocking(uri.toString())) DirectDelete.DELETED else DirectDelete.FAILED
        } catch (_: Exception) {
            DirectDelete.FAILED
        }
    }

    private fun resolveMediaStoreUriFromDocument(uri: Uri): Uri? {
        if (uri.authority != "com.android.providers.media.documents") return null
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

    /**
     * "primary:Music/song.mp3" (external-storage documents, e.g. files
     * picked from the Files app) -> its MediaStore audio/video entry,
     * matched by relative path + display name.
     */
    private fun resolveMediaStoreUriFromExternalStorageDocument(uri: Uri): Uri? {
        if (uri.authority != "com.android.externalstorage.documents") return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val path = docId.substringAfter(':', "")
        if (path.isBlank() || !path.contains('/')) return null
        val dir = path.substringBeforeLast('/') + "/"
        val name = path.substringAfterLast('/')
        if (name.isBlank()) return null
        return queryMediaStoreByPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, dir, name)
            ?: queryMediaStoreByPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, dir, name)
    }

    private fun resolveMediaStoreUriFromPath(absolutePath: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val markers = listOf(
            "/storage/emulated/0/",
            "/sdcard/",
        )
        val relative = markers.firstNotNullOfOrNull { marker ->
            absolutePath.substringAfter(marker, "").takeIf { it.isNotBlank() && it != absolutePath }
        } ?: return null
        if (!relative.contains('/')) return null
        val dir = relative.substringBeforeLast('/') + "/"
        val name = relative.substringAfterLast('/')
        return queryMediaStoreByPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, dir, name)
            ?: queryMediaStoreByPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, dir, name)
    }

    private fun queryMediaStoreByPath(collection: Uri, relativeDir: String, name: String): Uri? {
        return runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND " +
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(relativeDir, name),
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    ContentUris.withAppendedId(collection, cursor.getLong(0))
                } else {
                    null
                }
            }
        }.getOrNull()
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
