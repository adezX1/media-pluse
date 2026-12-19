package com.gifted.mediapulse.data.repository

import android.net.Uri
import com.gifted.mediapulse.data.local.AppSettings
import com.gifted.mediapulse.data.local.AudioDao
import com.gifted.mediapulse.data.local.BatchDeleteResult
import com.gifted.mediapulse.data.local.DeleteMediaResult
import com.gifted.mediapulse.data.local.DeviceAudioScanner
import com.gifted.mediapulse.data.local.DeviceMediaManager
import com.gifted.mediapulse.data.local.PreferencesRepository
import com.gifted.mediapulse.data.local.SearchHistoryEntity
import com.gifted.mediapulse.data.local.VideoProgressEntity
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.DeviceFolder
import com.gifted.mediapulse.data.model.FolderEntry
import com.gifted.mediapulse.data.model.TrackOrigin
import com.gifted.mediapulse.data.model.VideoItem
import com.gifted.mediapulse.data.network.McowAudioApiClient
import com.gifted.mediapulse.data.network.YtGiftedApiClient
import com.gifted.mediapulse.data.network.YtMediaInfo
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class AudioRepository(
    private val apiClient: McowAudioApiClient,
    private val ytGiftedApiClient: YtGiftedApiClient,
    private val audioDao: AudioDao,
    private val preferencesRepository: PreferencesRepository,
    private val deviceAudioScanner: DeviceAudioScanner,
    private val deviceMediaManager: DeviceMediaManager,
) {
    val downloadedTracks: Flow<List<AudioTrack>> =
        audioDao.observeDownloadedTracks().map { list -> list.map { it.toDomain() } }

    /**
     * Track ids whose VIDEO has been downloaded in-app. Kept separate
     * from [downloadedTracks] (audio) so each media type shows its own
     * downloaded tick and neither blocks downloading the other.
     */
    val downloadedVideoTrackIds: Flow<Set<String>> =
        audioDao.observeDownloadedVideos().map { list -> list.map { it.trackId }.toSet() }

    private val _mediaStoreTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _hasDevicePermission = MutableStateFlow(deviceAudioScanner.hasAudioPermission())
    val hasDevicePermission: StateFlow<Boolean> = _hasDevicePermission.asStateFlow()

    val deviceTracks: Flow<List<AudioTrack>> = combine(
        audioDao.observeImportedAudio().map { list -> list.map { it.toDomain() } },
        _mediaStoreTracks,
    ) { imported, scanned ->
        val seenUris = HashSet<String>(imported.size + scanned.size)
        buildList {
            for (item in imported) {
                if (seenUris.add(item.sourceUrl)) add(item)
            }
            for (item in scanned) {
                if (seenUris.add(item.sourceUrl)) add(item)
            }
        }
    }

    /**
     * URIs verified deleted this session. Scan snapshots are filtered
     * against this so a just-deleted item can never reappear from a
     * stale MediaStore scan; a fresh app start rescans from scratch.
     */
    private val _deletedUriTombstones = MutableStateFlow<Set<String>>(emptySet())

    private val _savedAppVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    private val _mediaStoreVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    private val _hasVideoPermission = MutableStateFlow(deviceAudioScanner.hasVideoPermission())
    val hasVideoPermission: StateFlow<Boolean> = _hasVideoPermission.asStateFlow()

    val videoProgressMap: Flow<Map<String, VideoProgressEntity>> =
        audioDao.observeAllVideoProgress().map { list ->
            list.associateBy { it.mediaUri }
        }

    /**
     * Library videos: picked/imported videos + in-app downloads
     * (Movies/MediaPulse) + all device videos from MediaStore,
     * deduped by URI (downloads appear in both of the last two).
     */
    val deviceVideos: Flow<List<VideoItem>> = combine(
        audioDao.observeImportedVideos(),
        _savedAppVideos,
        _mediaStoreVideos,
        videoProgressMap,
    ) { imported, appSaved, scanned, progressMap ->
        val seen = HashSet<String>(imported.size + appSaved.size + scanned.size)
        buildList {
            for (entity in imported) {
                if (seen.add(entity.contentUri)) {
                    add(entity.toDomain(progressMap[entity.contentUri]))
                }
            }
            for (item in appSaved + scanned) {
                if (seen.add(item.uri)) {
                    val prog = progressMap[item.uri]
                    add(
                        if (prog != null) {
                            item.copy(
                                lastPositionMs = prog.lastPositionMs,
                                lastDurationMs = prog.durationMs,
                            )
                        } else {
                            item
                        },
                    )
                }
            }
        }
    }

    val deviceFolders: Flow<List<DeviceFolder>> =
        audioDao.observeDeviceFolders().map { list -> list.map { it.toDomain() } }

    val searchHistory: Flow<List<String>> =
        audioDao.observeSearchHistory().map { list -> list.map { it.query } }

    val settingsFlow: Flow<AppSettings> = preferencesRepository.settingsFlow

    fun requiredAudioPermission(): String = deviceAudioScanner.requiredAudioPermission()

    fun requiredVideoPermission(): String = deviceAudioScanner.requiredVideoPermission()

    suspend fun refreshDeviceAudio() {
        val granted = deviceAudioScanner.hasAudioPermission()
        _hasDevicePermission.value = granted
        if (granted) {
            val tombstones = _deletedUriTombstones.value
            _mediaStoreTracks.value = deviceAudioScanner.scanMediaStoreAudio()
                .filter { it.sourceUrl !in tombstones }
        }
        val videoGranted = deviceAudioScanner.hasVideoPermission()
        _hasVideoPermission.value = videoGranted
        val tombstones = _deletedUriTombstones.value
        _mediaStoreVideos.value = if (videoGranted) {
            deviceAudioScanner.scanMediaStoreVideos().filter { it.uri !in tombstones }
        } else {
            emptyList()
        }
        _savedAppVideos.value = deviceMediaManager.scanOwnAppSavedVideos()
            .filter { it.uri !in tombstones }
    }

    suspend fun importDeviceAudioUris(uris: List<Uri>): Int {
        val entities = deviceAudioScanner.importDocumentUris(uris)
        entities.forEach { audioDao.upsertImportedAudio(it) }
        return entities.size
    }

    suspend fun removeImportedAudio(trackId: String) {
        audioDao.deleteImportedAudio(trackId)
    }

    suspend fun importDeviceVideoUris(uris: List<Uri>): List<VideoItem> {
        val entities = deviceMediaManager.importVideoUris(uris)
        entities.forEach { audioDao.upsertImportedVideo(it) }
        return entities.map { it.toDomain() }
    }

    suspend fun removeImportedVideo(videoId: String) {
        audioDao.deleteImportedVideo(videoId)
    }

    suspend fun deleteDeviceMediaFile(uriString: String): DeleteMediaResult {
        val result = deviceMediaManager.deleteMediaUri(uriString)
        if (result is DeleteMediaResult.Deleted) {
            cleanupDeletedDeviceUris(listOf(uriString))
        }
        return result
    }

    /**
     * Batch device delete with verification. Items deleted outright
     * are cleaned from the DB and the in-memory library lists at
     * once, then the device scan is refreshed automatically (no
     * manual rescan). Items in [BatchDeleteResult.pendingUris] still
     * need the system consent request.
     */
    suspend fun deleteDeviceMediaFiles(uriStrings: List<String>): BatchDeleteResult {
        val result = deviceMediaManager.deleteMediaUris(uriStrings)
        if (result.deletedUris.isNotEmpty()) {
            cleanupDeletedDeviceUris(result.deletedUris)
        }
        return result
    }

    suspend fun isMediaGone(uriString: String): Boolean =
        deviceMediaManager.isMediaGone(uriString)

    /**
     * After the system consent dialog returns OK: verify each URI is
     * actually gone, clean up only the verified ones, refresh the
     * library lists, and return the verified set. Anything still
     * present is reported back as not deleted by the caller.
     */
    suspend fun verifyAndCleanupDeleted(uriStrings: List<String>): Set<String> {
        val verified = uriStrings.filter { deviceMediaManager.isMediaGone(it) }.toSet()
        if (verified.isNotEmpty()) {
            cleanupDeletedDeviceUris(verified)
        } else {
            refreshDeviceAudio()
        }
        return verified
    }

    suspend fun cleanupDeletedDeviceUri(uriString: String) {
        cleanupDeletedDeviceUris(listOf(uriString))
    }

    suspend fun cleanupDeletedDeviceUris(uriStrings: Collection<String>) {
        if (uriStrings.isEmpty()) return
        val uris = uriStrings.toSet()
        _deletedUriTombstones.update { it + uris }
        // Remove from the visible library lists immediately, before
        // the automatic rescan below completes.
        _mediaStoreTracks.update { list -> list.filter { it.sourceUrl !in uris } }
        _mediaStoreVideos.update { list -> list.filter { it.uri !in uris } }
        _savedAppVideos.update { list -> list.filter { it.uri !in uris } }
        for (uri in uris) {
            audioDao.deleteImportedAudioByUri(uri)
            audioDao.deleteImportedVideoByUri(uri)
            audioDao.deleteVideoProgress(uri)
            // Deleting a downloaded video clears its per-type record,
            // so the item no longer shows the video-downloaded tick.
            audioDao.deleteDownloadedVideoByUri(uri)
        }
        refreshDeviceAudio()
    }

    suspend fun registerDeviceFolder(treeUri: Uri): DeviceFolder? {
        val entity = deviceMediaManager.registerFolderUri(treeUri) ?: return null
        audioDao.upsertDeviceFolder(entity)
        return entity.toDomain()
    }

    suspend fun removeDeviceFolder(treeUri: String) {
        audioDao.deleteDeviceFolder(treeUri)
    }

    suspend fun listFolderContents(
        treeUri: String,
        documentId: String? = null,
        folderName: String = "Folder",
    ): List<FolderEntry> = deviceMediaManager.listFolderContents(treeUri, documentId, folderName)

    suspend fun loadVideoThumbnail(uri: String) = deviceMediaManager.loadVideoThumbnail(uri)

    suspend fun getVideoProgress(mediaUri: String): VideoProgressEntity? =
        audioDao.getVideoProgress(mediaUri)

    suspend fun saveVideoProgress(mediaUri: String, title: String, positionMs: Long, durationMs: Long) {
        if (mediaUri.isBlank() || durationMs <= 0L) return
        audioDao.upsertVideoProgress(
            VideoProgressEntity(
                mediaUri = mediaUri,
                title = title,
                lastPositionMs = positionMs.coerceIn(0L, durationMs),
                durationMs = durationMs,
            ),
        )
    }

    suspend fun searchTracks(
        query: String,
        onAttempt: ((attempt: Int, maxAttempts: Int) -> Unit)? = null,
    ): List<AudioTrack> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val settings = preferencesRepository.settingsFlow.first()
        val results = if (McowAudioApiClient.isYouTubeUrl(clean)) {
            listOf(
                apiClient.resolveDirectYouTubeUrl(
                    baseUrl = settings.apiBaseUrl,
                    inputUrl = clean,
                    onAttempt = onAttempt,
                ),
            )
        } else {
            apiClient.searchTracks(
                baseUrl = settings.apiBaseUrl,
                query = clean,
                onAttempt = onAttempt,
            )
        }
        audioDao.upsertSearchQuery(SearchHistoryEntity(query = clean))
        return results
    }

    suspend fun resolvePlayableUri(track: AudioTrack): String {
        if (track.origin == TrackOrigin.DEVICE ||
            track.sourceUrl.startsWith("content://") ||
            track.sourceUrl.startsWith("file://")
        ) {
            return track.sourceUrl
        }

        // Prefer valid offline local file if downloaded and exists on disk
        val local = audioDao.getDownloadedTrackById(track.id)
        if (local != null) {
            val file = File(local.localFilePath)
            if (file.exists() && file.length() > 1024L) {
                return Uri.fromFile(file).toString()
            }
        }

        if (track.id.startsWith("tiktok_audio_") ||
            track.sourceUrl.contains("tikwm.com", ignoreCase = true)
        ) {
            return track.sourceUrl
        }

        // Otherwise stream audio via mcow first, falling back to
        // yt.gifted.co.ke when mcow cannot resolve the track.
        val settings = preferencesRepository.settingsFlow.first()
        return if (settings.useDirectStreamBuffer) {
            apiClient.buildStreamBufferUrl(settings.apiBaseUrl, track.sourceUrl)
        } else {
            runCatching {
                apiClient.resolveAudioInfo(settings.apiBaseUrl, track.sourceUrl).downloadUrl
            }.getOrElse {
                resolveYtAudioStreamUrl(track.sourceUrl)
                    ?: apiClient.buildStreamBufferUrl(settings.apiBaseUrl, track.sourceUrl)
            }
        }
    }

    /**
     * Resolve fresh yt.gifted.co.ke links for a YouTube track.
     * Used as the primary source for video and as the audio fallback
     * when mcow fails. Links expire in ~15 minutes; resolve at use time.
     */
    suspend fun resolveYtMedia(
        track: AudioTrack,
        quality: String = YtGiftedApiClient.DEFAULT_QUALITY,
    ): YtMediaInfo = resolveYtMedia(track.sourceUrl, quality)

    /** Same as above, from a bare YouTube page URL (in-player quality switch). */
    suspend fun resolveYtMedia(
        sourceUrl: String,
        quality: String = YtGiftedApiClient.DEFAULT_QUALITY,
    ): YtMediaInfo = ytGiftedApiClient.resolveMedia(sourceUrl, quality)

    /**
     * Qualities available for this specific video, from
     * results.availableQualities. Empty when the API does not report
     * them; throws when the request itself fails, so the quality
     * picker can show its standard fallback list with a note.
     */
    suspend fun fetchAvailableVideoQualities(track: AudioTrack): List<String> =
        resolveYtMedia(track).availableQualities

    suspend fun resolveYtAudioStreamUrl(sourceUrl: String): String? {
        if (!McowAudioApiClient.isYouTubeUrl(sourceUrl)) return null
        return runCatching {
            ytGiftedApiClient.resolveMedia(sourceUrl).streamAudioUrl
        }.getOrNull()?.takeIf { it.startsWith("http") }
    }

    suspend fun deleteSearchQuery(query: String) {
        audioDao.deleteSearchQuery(query)
    }

    suspend fun clearSearchHistory() {
        audioDao.clearSearchHistory()
    }

    suspend fun updateBaseUrl(url: String) = preferencesRepository.updateBaseUrl(url)

    suspend fun setUseDirectStreamBuffer(enabled: Boolean) =
        preferencesRepository.setUseDirectStreamBuffer(enabled)

    suspend fun setThemeMode(mode: com.gifted.mediapulse.data.local.AppThemeMode) =
        preferencesRepository.setThemeMode(mode)

    suspend fun getDismissedUpdateVersion(): String? =
        preferencesRepository.dismissedUpdateVersionFlow.first()

    suspend fun setDismissedUpdateVersion(versionKey: String?) =
        preferencesRepository.setDismissedUpdateVersion(versionKey)

    suspend fun resetSettings() = preferencesRepository.resetDefaults()
}
