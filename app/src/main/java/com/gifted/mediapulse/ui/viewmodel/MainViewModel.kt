package com.gifted.mediapulse.ui.viewmodel

import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gifted.mediapulse.AppContainer
import com.gifted.mediapulse.BuildConfig
import com.gifted.mediapulse.data.download.AudioDownloadManager
import com.gifted.mediapulse.data.download.TikTokMediaDownloader
import com.gifted.mediapulse.data.local.AppSettings
import com.gifted.mediapulse.data.local.AppThemeMode
import com.gifted.mediapulse.data.local.VideoProgressEntity
import com.gifted.mediapulse.data.model.ActiveDownloadState
import com.gifted.mediapulse.data.model.DownloadMediaType
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.DeviceFolder
import com.gifted.mediapulse.data.model.FolderEntry
import com.gifted.mediapulse.data.model.ResolvedVideoStream
import com.gifted.mediapulse.data.model.TikTokPost
import com.gifted.mediapulse.data.model.TikTokSaveProgress
import com.gifted.mediapulse.data.model.TrackOrigin
import com.gifted.mediapulse.data.model.VideoItem
import com.gifted.mediapulse.data.network.AppUpdateChecker
import com.gifted.mediapulse.data.network.AppUpdateInfo
import com.gifted.mediapulse.data.network.AutoUpdatePolicy
import com.gifted.mediapulse.data.network.McowAudioApiClient
import com.gifted.mediapulse.data.network.NetworkErrorSanitizer
import com.gifted.mediapulse.data.network.NetworkMonitor
import com.gifted.mediapulse.data.network.TikWmApiClient
import com.gifted.mediapulse.data.network.YtGiftedApiClient
import com.gifted.mediapulse.data.network.UpdateCheckResult
import com.gifted.mediapulse.data.repository.AudioRepository
import com.gifted.mediapulse.playback.PlaybackControllerManager
import com.gifted.mediapulse.playback.PlaybackUiState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoverUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val attempt: Int = 1,
    val maxAttempts: Int = McowAudioApiClient.MAX_ATTEMPTS,
    val results: List<AudioTrack> = emptyList(),
    val hasSearched: Boolean = false,
    val errorMessage: String? = null,
)

data class TikTokUiState(
    val urlInput: String = "",
    val isLoading: Boolean = false,
    val post: TikTokPost? = null,
    val batchItems: List<TikTokPost> = emptyList(),
    val selectedPhotoIndices: Set<Int> = emptySet(),
    val isStreamingVideoPreview: Boolean = false,
    val useHdVideo: Boolean = true,
    val errorMessage: String? = null,
)

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val showDialog: Boolean = false,
    val statusMessage: String? = null,
)

data class FolderBrowserState(
    val activeFolder: DeviceFolder? = null,
    val breadcrumbs: List<Pair<String?, String>> = emptyList(),
    val entries: List<FolderEntry> = emptyList(),
    val isLoading: Boolean = false,
)

data class VideoPlayerSession(
    val playlist: List<VideoItem>,
    val initialIndex: Int,
)

data class PendingDeleteItem(
    val uri: String,
    val title: String,
)

/**
 * A batch delete waiting on the system consent dialog. Counts of
 * items already deleted / already failed ride along so the final
 * message can report honest totals for the whole selection.
 */
data class PendingSystemDelete(
    val intentSender: IntentSender,
    val items: List<PendingDeleteItem>,
    val alreadyDeleted: Int = 0,
    val alreadyFailed: Int = 0,
    val totalRequested: Int = items.size,
)

class MainViewModel(
    private val audioRepository: AudioRepository,
    private val downloadManager: AudioDownloadManager,
    private val playbackManager: PlaybackControllerManager,
    private val tikWmApiClient: TikWmApiClient,
    private val tikTokMediaDownloader: TikTokMediaDownloader,
    private val appUpdateChecker: AppUpdateChecker,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    private val _discoverState = MutableStateFlow(DiscoverUiState())
    val discoverState: StateFlow<DiscoverUiState> = _discoverState.asStateFlow()

    private val _tikTokState = MutableStateFlow(TikTokUiState())
    val tikTokState: StateFlow<TikTokUiState> = _tikTokState.asStateFlow()

    val tikTokSaveProgress: StateFlow<TikTokSaveProgress?> = tikTokMediaDownloader.saveProgress

    val downloadedTracks: StateFlow<List<AudioTrack>> = audioRepository.downloadedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Track ids with the VIDEO downloaded (separate from audio). */
    val downloadedVideoTrackIds: StateFlow<Set<String>> =
        audioRepository.downloadedVideoTrackIds
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val deviceTracks: StateFlow<List<AudioTrack>> = audioRepository.deviceTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deviceVideos: StateFlow<List<VideoItem>> = audioRepository.deviceVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deviceFolders: StateFlow<List<DeviceFolder>> = audioRepository.deviceFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val videoProgressMap: StateFlow<Map<String, VideoProgressEntity>> = audioRepository.videoProgressMap
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val hasDevicePermission: StateFlow<Boolean> = audioRepository.hasDevicePermission

    val hasVideoPermission: StateFlow<Boolean> = audioRepository.hasVideoPermission

    val searchHistory: StateFlow<List<String>> = audioRepository.searchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = audioRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val activeDownloads: StateFlow<Map<String, ActiveDownloadState>> = downloadManager.activeDownloads

    val playbackState: StateFlow<PlaybackUiState> = playbackManager.uiState

    private val _folderBrowserState = MutableStateFlow(FolderBrowserState())
    val folderBrowserState: StateFlow<FolderBrowserState> = _folderBrowserState.asStateFlow()

    private val _videoPlayerSession = MutableStateFlow<VideoPlayerSession?>(null)
    val videoPlayerSession: StateFlow<VideoPlayerSession?> = _videoPlayerSession.asStateFlow()

    private val _pendingSystemDelete = MutableStateFlow<PendingSystemDelete?>(null)
    val pendingSystemDelete: StateFlow<PendingSystemDelete?> = _pendingSystemDelete.asStateFlow()

    private val _updateState = MutableStateFlow(AppUpdateUiState())
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val events: SharedFlow<String> = _events.asSharedFlow()

    // Silent auto update-check bookkeeping (this app session only;
    // a fresh app open creates a new ViewModel and checks again).
    private var lastAutoUpdateCheckAtMillis: Long? = null
    private var updateCheckInFlight = false
    private var manualUpdateCheckRequested = false

    init {
        refreshDeviceAudio()
        // Silent check on app open, only when internet is available.
        maybeAutoCheckForUpdates()
        viewModelScope.launch {
            // If the app opened offline, check silently once
            // connectivity returns (throttled by AutoUpdatePolicy).
            networkMonitor.isOnline.collect { online ->
                if (online) maybeAutoCheckForUpdates()
            }
        }
        viewModelScope.launch {
            tikTokMediaDownloader.events.collect { msg ->
                _events.emit(msg)
            }
        }
        viewModelScope.launch {
            downloadManager.events.collect { msg ->
                // Video downloads land in Movies/MediaPulse; refresh so
                // they show up in the Library videos tab right away.
                audioRepository.refreshDeviceAudio()
                _events.emit(msg)
            }
        }
    }

    fun requiredAudioPermission(): String = audioRepository.requiredAudioPermission()

    fun requiredVideoPermission(): String = audioRepository.requiredVideoPermission()

    fun refreshDeviceAudio() {
        viewModelScope.launch {
            audioRepository.refreshDeviceAudio()
        }
    }

    fun importDeviceAudio(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = audioRepository.importDeviceAudioUris(uris)
            if (count > 0) {
                _events.tryEmit("Added $count audio file${if (count > 1) "s" else ""} to Library")
            }
        }
    }

    fun removeImportedAudio(track: AudioTrack) {
        viewModelScope.launch {
            audioRepository.removeImportedAudio(track.id)
            _events.tryEmit("Removed \"${track.title}\" from Library")
        }
    }

    fun deleteDeviceAudio(track: AudioTrack) {
        deleteLibrarySelection(audioTracks = listOf(track), videos = emptyList())
    }

    /**
     * Delete a mixed selection: downloaded audio (app files),
     * device audio and videos incl. downloaded videos
     * (Movies/MediaPulse). Device items that need consent go into a
     * single system request. Only verified deletions are counted as
     * deleted; the library lists refresh automatically afterwards.
     */
    fun deleteLibrarySelection(audioTracks: List<AudioTrack>, videos: List<VideoItem>) {
        if (audioTracks.isEmpty() && videos.isEmpty()) return
        val total = audioTracks.size + videos.size

        val current = playbackState.value.currentTrack
        if (current != null && audioTracks.any { it.id == current.id }) {
            playbackManager.pause()
        }
        val session = _videoPlayerSession.value
        if (session != null && videos.any { v -> session.playlist.any { it.uri == v.uri } }) {
            _videoPlayerSession.value = null
        }

        viewModelScope.launch {
            var deleted = 0
            var failed = 0

            // Downloaded audio: app-owned files, verified per track.
            val deviceItems = mutableListOf<PendingDeleteItem>()
            for (track in audioTracks) {
                if (track.origin == TrackOrigin.DOWNLOADED) {
                    if (downloadManager.deleteDownloadedTrack(track)) {
                        deleted++
                    } else {
                        failed++
                    }
                } else {
                    val uri = track.localFilePath?.takeIf { it.isNotBlank() }
                        ?: track.sourceUrl
                    if (uri.isBlank()) {
                        failed++
                    } else {
                        deviceItems.add(PendingDeleteItem(uri = uri, title = track.title))
                    }
                }
            }
            for (video in videos) {
                if (video.uri.isBlank() || video.uri.startsWith("http")) {
                    failed++
                } else {
                    deviceItems.add(PendingDeleteItem(uri = video.uri, title = video.title))
                }
            }

            val distinctDeviceItems = deviceItems.distinctBy { it.uri }
            if (distinctDeviceItems.isEmpty()) {
                reloadCurrentFolderIfOpen()
                audioRepository.refreshDeviceAudio()
                emitDeleteSummary(deleted = deleted, failed = failed, total = total)
                return@launch
            }

            val result = audioRepository.deleteDeviceMediaFiles(
                distinctDeviceItems.map { it.uri },
            )
            deleted += result.deletedUris.size
            failed += result.failed.size

            val sender = result.intentSender
            if (sender != null && result.pendingUris.isNotEmpty()) {
                val byUri = distinctDeviceItems.associateBy { it.uri }
                _pendingSystemDelete.value = PendingSystemDelete(
                    intentSender = sender,
                    items = result.pendingUris.mapNotNull { byUri[it] },
                    alreadyDeleted = deleted,
                    alreadyFailed = failed,
                    totalRequested = total,
                )
                // Final summary is emitted once consent resolves.
            } else {
                reloadCurrentFolderIfOpen()
                emitDeleteSummary(deleted = deleted, failed = failed, total = total)
            }
        }
    }

    private fun emitDeleteSummary(deleted: Int, failed: Int, total: Int) {
        val message = when {
            total == 1 && deleted == 1 -> "Deleted 1 item"
            deleted == total -> "Deleted $deleted items"
            deleted > 0 && failed > 0 ->
                "Deleted $deleted of $total items. $failed could not be deleted."
            deleted > 0 -> "Deleted $deleted of $total items"
            else -> "Could not delete ${if (total == 1) "this item" else "these $total items"}. " +
                "They are still on your device."
        }
        _events.tryEmit(message)
    }

    // Video & Folder Operations
    fun importDeviceVideos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = audioRepository.importDeviceVideoUris(uris)
            if (added.isNotEmpty()) {
                _events.tryEmit("Added ${added.size} video${if (added.size > 1) "s" else ""} to Library")
            }
        }
    }

    fun removeImportedVideo(video: VideoItem) {
        viewModelScope.launch {
            audioRepository.removeImportedVideo(video.id)
            _events.tryEmit("Removed \"${video.title}\" from Library")
        }
    }

    fun deleteDeviceVideo(video: VideoItem) {
        deleteLibrarySelection(audioTracks = emptyList(), videos = listOf(video))
    }

    fun onSystemDeleteConfirmed() {
        val pending = _pendingSystemDelete.value ?: return
        _pendingSystemDelete.value = null
        viewModelScope.launch {
            // The dialog said OK, but only count items verified gone.
            val verified = audioRepository.verifyAndCleanupDeleted(
                pending.items.map { it.uri },
            )
            reloadCurrentFolderIfOpen()
            val deleted = pending.alreadyDeleted + verified.size
            val failed = pending.alreadyFailed + (pending.items.size - verified.size)
            emitDeleteSummary(
                deleted = deleted,
                failed = failed,
                total = pending.totalRequested,
            )
        }
    }

    fun onSystemDeleteCancelled() {
        val pending = _pendingSystemDelete.value ?: return
        _pendingSystemDelete.value = null
        viewModelScope.launch {
            audioRepository.refreshDeviceAudio()
            reloadCurrentFolderIfOpen()
            val kept = pending.items.size
            val message = buildString {
                append("Delete cancelled. ")
                if (pending.alreadyDeleted > 0) {
                    append("${pending.alreadyDeleted} item${if (pending.alreadyDeleted > 1) "s" else ""} already deleted. ")
                }
                append("$kept item${if (kept > 1) "s" else ""} kept on your device.")
            }
            _events.tryEmit(message)
        }
    }

    private suspend fun reloadCurrentFolderIfOpen() {
        val browser = _folderBrowserState.value
        val active = browser.activeFolder ?: return
        val (docId, folderName) = browser.breadcrumbs.lastOrNull() ?: (null to active.name)
        val entries = audioRepository.listFolderContents(
            treeUri = active.treeUri,
            documentId = docId,
            folderName = folderName,
        )
        _folderBrowserState.update { cur ->
            if (cur.activeFolder?.treeUri == active.treeUri) {
                cur.copy(entries = entries, isLoading = false)
            } else {
                cur
            }
        }
    }

    fun openPickedFolder(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch {
            val folder = audioRepository.registerDeviceFolder(treeUri)
            if (folder != null) {
                browseFolder(folder)
            } else {
                _events.tryEmit("Could not open selected folder")
            }
        }
    }

    fun browseFolder(folder: DeviceFolder) {
        val crumbs = listOf<Pair<String?, String>>(null to folder.name)
        _folderBrowserState.value = FolderBrowserState(
            activeFolder = folder,
            breadcrumbs = crumbs,
            entries = emptyList(),
            isLoading = true,
        )
        viewModelScope.launch {
            val entries = audioRepository.listFolderContents(
                treeUri = folder.treeUri,
                documentId = null,
                folderName = folder.name,
            )
            _folderBrowserState.update { state ->
                if (state.activeFolder?.treeUri == folder.treeUri) {
                    state.copy(entries = entries, isLoading = false)
                } else {
                    state
                }
            }
        }
    }

    fun openSubFolder(subFolder: FolderEntry.SubFolder) {
        val currentFolder = _folderBrowserState.value.activeFolder ?: return
        val newCrumbs = _folderBrowserState.value.breadcrumbs + (subFolder.documentId to subFolder.name)
        _folderBrowserState.update {
            it.copy(
                breadcrumbs = newCrumbs,
                entries = emptyList(),
                isLoading = true,
            )
        }
        viewModelScope.launch {
            val entries = audioRepository.listFolderContents(
                treeUri = currentFolder.treeUri,
                documentId = subFolder.documentId,
                folderName = subFolder.name,
            )
            _folderBrowserState.update { state ->
                if (state.activeFolder?.treeUri == currentFolder.treeUri) {
                    state.copy(entries = entries, isLoading = false)
                } else {
                    state
                }
            }
        }
    }

    fun navigateFolderUp() {
        val state = _folderBrowserState.value
        val folder = state.activeFolder ?: return
        if (state.breadcrumbs.size <= 1) {
            closeFolderBrowser()
            return
        }
        val parentCrumbs = state.breadcrumbs.dropLast(1)
        val (targetDocId, targetName) = parentCrumbs.last()
        _folderBrowserState.update {
            it.copy(
                breadcrumbs = parentCrumbs,
                entries = emptyList(),
                isLoading = true,
            )
        }
        viewModelScope.launch {
            val entries = audioRepository.listFolderContents(
                treeUri = folder.treeUri,
                documentId = targetDocId,
                folderName = targetName,
            )
            _folderBrowserState.update { cur ->
                if (cur.activeFolder?.treeUri == folder.treeUri) {
                    cur.copy(entries = entries, isLoading = false)
                } else {
                    cur
                }
            }
        }
    }

    fun closeFolderBrowser() {
        _folderBrowserState.value = FolderBrowserState()
    }

    fun removeDeviceFolder(folder: DeviceFolder) {
        if (_folderBrowserState.value.activeFolder?.treeUri == folder.treeUri) {
            closeFolderBrowser()
        }
        viewModelScope.launch {
            audioRepository.removeDeviceFolder(folder.treeUri)
            _events.tryEmit("Removed folder \"${folder.name}\"")
        }
    }

    fun playVideo(video: VideoItem, playlist: List<VideoItem>) {
        playbackManager.pause()
        val effectivePlaylist = playlist.ifEmpty { listOf(video) }
        val idx = effectivePlaylist.indexOfFirst { it.uri == video.uri }.coerceAtLeast(0)
        _videoPlayerSession.value = VideoPlayerSession(
            playlist = effectivePlaylist,
            initialIndex = idx,
        )
    }

    fun closeVideoPlayer() {
        _videoPlayerSession.value = null
    }

    suspend fun loadVideoResumePosition(uri: String): Long =
        audioRepository.getVideoProgress(uri)?.lastPositionMs ?: 0L

    fun saveVideoProgress(uri: String, title: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            audioRepository.saveVideoProgress(uri, title, positionMs, durationMs)
        }
    }

    suspend fun loadVideoThumbnail(uri: String): Bitmap? =
        audioRepository.loadVideoThumbnail(uri)

    fun onQueryChanged(newQuery: String) {
        _discoverState.update { it.copy(query = newQuery) }
    }

    fun search(overrideQuery: String? = null) {
        val targetQuery = (overrideQuery ?: _discoverState.value.query).trim()
        if (targetQuery.isEmpty()) return

        val rawLinks = targetQuery.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(5)

        _discoverState.update {
            it.copy(
                query = targetQuery,
                isLoading = true,
                attempt = 1,
                maxAttempts = McowAudioApiClient.MAX_ATTEMPTS,
                errorMessage = null,
                hasSearched = true,
            )
        }

        viewModelScope.launch {
            if (rawLinks.size > 1 && rawLinks.all { McowAudioApiClient.isYouTubeUrl(it) }) {
                val resolvedBatch = mutableListOf<AudioTrack>()
                for (link in rawLinks) {
                    runCatching {
                        audioRepository.searchTracks(link) { _, _ -> }
                    }.onSuccess { list ->
                        list.firstOrNull()?.let { resolvedBatch.add(it) }
                    }
                }
                _discoverState.update {
                    it.copy(
                        isLoading = false,
                        results = resolvedBatch,
                        errorMessage = if (resolvedBatch.isEmpty()) "Could not resolve any of the provided YouTube links concurrently." else null,
                    )
                }
                if (resolvedBatch.isNotEmpty()) {
                    _events.tryEmit("Resolved ${resolvedBatch.size} concurrent YouTube tracks")
                }

            }

            runCatching {
                audioRepository.searchTracks(
                    query = targetQuery,
                    onAttempt = { attempt, max ->
                        _discoverState.update {
                            it.copy(attempt = attempt, maxAttempts = max)
                        }
                    },
                )
            }.onSuccess { tracks ->
                _discoverState.update {
                    it.copy(
                        isLoading = false,
                        results = tracks,
                        errorMessage = null,
                    )
                }
            }.onFailure { error ->
                val friendly = NetworkErrorSanitizer.userFriendlyMessage(
                    error = error,
                    fallback = "Unable to reach search service right now. Please try again.",
                    isOffline = !networkMonitor.isCurrentlyOnline(),
                )
                _discoverState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = friendly,
                    )
                }
            }
        }
    }

    fun clearSearch() {
        _discoverState.update { DiscoverUiState() }
    }

    fun deleteHistoryItem(query: String) {
        viewModelScope.launch {
            audioRepository.deleteSearchQuery(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            audioRepository.clearSearchHistory()
        }
    }

    // TikTok Tab Operations
    fun onTikTokUrlChanged(url: String) {
        _tikTokState.update { it.copy(urlInput = url) }
    }

    fun fetchTikTokPost(overrideUrl: String? = null) {
        val target = (overrideUrl ?: _tikTokState.value.urlInput).trim()
        if (target.isEmpty()) return

        val rawLinks = target.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(5)

        if (rawLinks.size > 1) {
            _tikTokState.update {
                it.copy(
                    urlInput = target,
                    isLoading = true,
                    errorMessage = null,
                    batchItems = emptyList(),
                    post = null,
                    isStreamingVideoPreview = false,
                )
            }
            viewModelScope.launch {
                val resolvedBatch = mutableListOf<TikTokPost>()
                for (link in rawLinks) {
                    runCatching {
                        tikWmApiClient.fetchPost(link)
                    }.onSuccess { post ->
                        resolvedBatch.add(post)
                    }
                }
                _tikTokState.update {
                    it.copy(
                        isLoading = false,
                        batchItems = resolvedBatch,
                        post = resolvedBatch.firstOrNull(),
                        selectedPhotoIndices = resolvedBatch.firstOrNull()?.slideImages?.indices?.toSet() ?: emptySet(),
                        errorMessage = if (resolvedBatch.isEmpty()) "Could not resolve any of the provided TikTok links." else null,
                    )
                }
                if (resolvedBatch.isNotEmpty()) {
                    _events.tryEmit("Successfully resolved ${resolvedBatch.size} concurrent TikTok links")
                }
            }
            return
        }

        _tikTokState.update {
            it.copy(
                urlInput = target,
                isLoading = true,
                errorMessage = null,
                batchItems = emptyList(),
                isStreamingVideoPreview = false,
            )
        }

        viewModelScope.launch {
            runCatching {
                tikWmApiClient.fetchPost(target)
            }.onSuccess { post ->
                val allIndices = post.slideImages.indices.toSet()
                _tikTokState.update {
                    it.copy(
                        isLoading = false,
                        post = post,
                        batchItems = listOf(post),
                        selectedPhotoIndices = allIndices,
                        errorMessage = null,
                    )
                }
            }.onFailure { error ->
                val friendly = NetworkErrorSanitizer.userFriendlyMessage(
                    error = error,
                    fallback = "Could not load TikTok media right now. Please try again.",
                    isOffline = !networkMonitor.isCurrentlyOnline(),
                )
                _tikTokState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = friendly,
                    )
                }
            }
        }
    }

    fun clearTikTokPost() {
        _tikTokState.update { TikTokUiState() }
    }

    fun setTikTokVideoPreview(streaming: Boolean) {
        if (streaming) playbackManager.pause()
        _tikTokState.update { it.copy(isStreamingVideoPreview = streaming) }
    }

    fun openTikTokVideoInProPlayer() {
        val state = _tikTokState.value
        val post = state.post ?: return
        val activeUrl = if (state.useHdVideo && !post.hdVideoUrl.isNullOrBlank()) {
            post.hdVideoUrl
        } else {
            post.videoUrl ?: post.hdVideoUrl ?: post.watermarkVideoUrl
        }
        if (activeUrl.isNullOrBlank()) {
            _events.tryEmit("No video stream available for this post")
            return
        }
        _tikTokState.update { it.copy(isStreamingVideoPreview = false) }
        val videoItem = VideoItem(
            id = "tiktok_${post.id}",
            title = post.title,
            uri = activeUrl,
            folderName = "TikTok Stream",
            durationMs = post.durationSeconds.toLong() * 1000L,
            durationText = McowAudioApiClient.formatSeconds(post.durationSeconds.toLong()),
        )
        playVideo(videoItem, listOf(videoItem))
    }

    fun setTikTokHdVideo(hd: Boolean) {
        _tikTokState.update { it.copy(useHdVideo = hd) }
    }

    fun togglePhotoSelection(index: Int) {
        _tikTokState.update { state ->
            val updated = state.selectedPhotoIndices.toMutableSet()
            if (!updated.add(index)) updated.remove(index)
            state.copy(selectedPhotoIndices = updated)
        }
    }

    fun selectAllPhotos() {
        val count = _tikTokState.value.post?.slideImages?.size ?: 0
        _tikTokState.update { it.copy(selectedPhotoIndices = (0 until count).toSet()) }
    }

    fun deselectAllPhotos() {
        _tikTokState.update { it.copy(selectedPhotoIndices = emptySet()) }
    }

    fun downloadSelectedTikTokPhotos() {
        val state = _tikTokState.value
        val post = state.post ?: return
        val selectedUrls = state.selectedPhotoIndices
            .sorted()
            .mapNotNull { post.slideImages.getOrNull(it) }
        if (selectedUrls.isEmpty()) {
            _events.tryEmit("Select at least one photo to save")
            return
        }
        tikTokMediaDownloader.downloadPhotos(post, selectedUrls)
        if (networkMonitor.isCurrentlyOnline()) {
            _events.tryEmit("Saving ${selectedUrls.size} photo${if (selectedUrls.size > 1) "s" else ""}…")
        }
    }

    fun downloadSingleTikTokPhoto(index: Int) {
        val post = _tikTokState.value.post ?: return
        val url = post.slideImages.getOrNull(index) ?: return
        tikTokMediaDownloader.downloadPhotos(post, listOf(url))
        if (networkMonitor.isCurrentlyOnline()) {
            _events.tryEmit("Saving slide photo ${index + 1}…")
        }
    }

    fun downloadTikTokVideo(hd: Boolean) {
        val post = _tikTokState.value.post ?: return
        val url = if (hd && !post.hdVideoUrl.isNullOrBlank()) {
            post.hdVideoUrl
        } else {
            post.videoUrl ?: post.hdVideoUrl ?: post.watermarkVideoUrl
        }
        if (url.isNullOrBlank()) {
            _events.tryEmit("No video stream available for this post")
            return
        }
        val label = if (hd && !post.hdVideoUrl.isNullOrBlank()) "HD Video" else "Video"
        tikTokMediaDownloader.downloadVideo(post, url, label)
        if (networkMonitor.isCurrentlyOnline()) {
            _events.tryEmit("Downloading $label…")
        }
    }

    fun streamTikTokAudio() {
        val post = _tikTokState.value.post ?: return
        val audioTrack = buildTikTokAudioTrack(post) ?: run {
            _events.tryEmit("No audio stream found for this TikTok post")
            return
        }
        _tikTokState.update { it.copy(isStreamingVideoPreview = false) }
        playTrack(audioTrack, listOf(audioTrack))
    }

    fun downloadTikTokAudio() {
        val post = _tikTokState.value.post ?: return
        val audioTrack = buildTikTokAudioTrack(post) ?: run {
            _events.tryEmit("No audio stream found for this TikTok post")
            return
        }
        downloadTrack(audioTrack)
    }

    private fun buildTikTokAudioTrack(post: TikTokPost): AudioTrack? {
        val audioUrl = post.audioUrl ?: return null
        return AudioTrack(
            id = "tiktok_audio_${post.id}",
            title = post.audioTitle,
            artist = post.audioAuthor,
            durationText = McowAudioApiClient.formatSeconds(post.durationSeconds.toLong()),
            durationSeconds = post.durationSeconds.toLong(),
            thumbnailUrl = post.coverUrl,
            sourceUrl = audioUrl,
            origin = TrackOrigin.ONLINE,
        )
    }

    // Audio Playback Controls
    fun playTrack(track: AudioTrack, queueContext: List<AudioTrack>) {
        val downloadedMap = downloadedTracks.value.associateBy { it.id }
        val resolvedQueue = queueContext.map { downloadedMap[it.id] ?: it }
        val resolvedTrack = downloadedMap[track.id] ?: track
        playbackManager.playTrack(resolvedTrack, resolvedQueue)
    }

    fun playTrackList(tracks: List<AudioTrack>, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val downloadedMap = downloadedTracks.value.associateBy { it.id }
        val resolved = tracks.map { downloadedMap[it.id] ?: it }
        val queue = if (shuffle) resolved.shuffled() else resolved
        playbackManager.playQueue(queue, 0)
    }

    fun playNext(track: AudioTrack) {
        val downloadedMap = downloadedTracks.value.associateBy { it.id }
        playbackManager.playNext(downloadedMap[track.id] ?: track)
        _events.tryEmit("Playing next: ${track.title}")
    }

    fun addToQueue(track: AudioTrack) {
        val downloadedMap = downloadedTracks.value.associateBy { it.id }
        playbackManager.addToQueue(downloadedMap[track.id] ?: track)
        _events.tryEmit("Added to queue: ${track.title}")
    }

    fun jumpToQueueIndex(index: Int) = playbackManager.jumpToQueueIndex(index)

    fun removeFromQueue(index: Int) = playbackManager.removeFromQueue(index)

    fun togglePlayPause() = playbackManager.togglePlayPause()

    fun pauseBackgroundAudio() = playbackManager.pause()

    /** Mini-player X: stop playback and dismiss the player entirely. */
    fun closePlayer() = playbackManager.stopAndClearPlayback()

    fun seekTo(positionMs: Long) = playbackManager.seekTo(positionMs)

    fun skipForward10s() = playbackManager.skipForward10s()

    fun skipBackward10s() = playbackManager.skipBackward10s()

    fun skipNext() = playbackManager.skipNext()

    fun skipPrevious() = playbackManager.skipPrevious()

    fun toggleShuffle() = playbackManager.toggleShuffle()

    fun cycleRepeatMode() = playbackManager.cycleRepeatMode()

    fun setPlaybackSpeed(speed: Float) = playbackManager.setPlaybackSpeed(speed)

    fun setSleepTimerMinutes(minutes: Int?) {
        playbackManager.setSleepTimerMinutes(minutes)
        if (minutes != null) {
            _events.tryEmit("Sleep timer set for $minutes min")
        } else {
            _events.tryEmit("Sleep timer turned off")
        }
    }

    fun clearPlaybackError() = playbackManager.clearError()

    fun downloadTrack(track: AudioTrack) {
        downloadManager.enqueueDownload(track)
        if (networkMonitor.isCurrentlyOnline()) {
            _events.tryEmit("Downloading \"${track.title}\"")
        } else {
            _events.tryEmit("No internet connection. Reconnect and tap retry in Library.")
        }
    }

    /**
     * Stream the video for a YouTube search result via yt.gifted.co.ke.
     * Quality defaults to 720p; the API falls back to the best available
     * quality when 720p is unavailable for that video.
     */
    fun streamVideo(
        track: AudioTrack,
        quality: String = YtGiftedApiClient.DEFAULT_QUALITY,
    ) {
        if (!networkMonitor.isCurrentlyOnline()) {
            _events.tryEmit("You're offline. Connect to stream video.")
            return
        }
        _events.tryEmit("Loading video ($quality)…")
        viewModelScope.launch {
            runCatching {
                audioRepository.resolveYtMedia(track, quality)
            }.onSuccess { info ->
                if (!info.streamVideoUrl.startsWith("http")) {
                    _events.tryEmit("No video stream available for this track")
                    return@onSuccess
                }
                val actualQuality = info.videoQuality.ifBlank { quality }
                val videoItem = VideoItem(
                    id = "yt_${track.id}",
                    title = track.title,
                    uri = info.streamVideoUrl,
                    folderName = "YouTube Stream • $actualQuality",
                    durationMs = (info.durationSeconds.takeIf { it > 0L }
                        ?: track.durationSeconds) * 1000L,
                    durationText = track.durationText.ifBlank {
                        McowAudioApiClient.formatSeconds(info.durationSeconds)
                    },
                    onlineSourceUrl = track.sourceUrl,
                    streamQuality = actualQuality,
                )
                playVideo(videoItem, listOf(videoItem))
            }.onFailure { error ->
                _events.tryEmit(
                    NetworkErrorSanitizer.userFriendlyMessage(
                        error = error,
                        fallback = "Could not load video stream right now. Please try again.",
                        isOffline = !networkMonitor.isCurrentlyOnline(),
                    ),
                )
            }
        }
    }

    /**
     * Resolve a fresh stream for the video already playing online, at a
     * new quality (in-player quality switch). Links expire in ~15
     * minutes, so this always resolves fresh; the API may return a
     * lower actual quality than requested (best-available fallback).
     * Throws on failure so the player can keep the current stream.
     */
    suspend fun resolveVideoStreamQuality(
        sourceUrl: String,
        quality: String,
    ): ResolvedVideoStream {
        if (!networkMonitor.isCurrentlyOnline()) {
            throw IllegalStateException("You're offline. Connect to switch quality.")
        }
        val info = audioRepository.resolveYtMedia(sourceUrl, quality)
        if (!info.streamVideoUrl.startsWith("http")) {
            throw IllegalStateException("No video stream available at $quality.")
        }
        return ResolvedVideoStream(
            streamUrl = info.streamVideoUrl,
            actualQuality = info.videoQuality.ifBlank { quality },
        )
    }

    /**
     * Download the video for a YouTube search result via yt.gifted.co.ke
     * at the chosen quality (720p default, best-available fallback).
     */
    /**
     * Per-video available qualities for the two-step stream/download
     * chooser. Only called after the user taps Stream video or
     * Download video; throws on failure so the dialog can fall back
     * to the standard quality list.
     */
    suspend fun fetchAvailableVideoQualities(track: AudioTrack): List<String> {
        if (!networkMonitor.isCurrentlyOnline()) {
            throw IllegalStateException("You're offline. Connect to load video qualities.")
        }
        return audioRepository.fetchAvailableVideoQualities(track)
    }

    fun downloadVideo(
        track: AudioTrack,
        quality: String = YtGiftedApiClient.DEFAULT_QUALITY,
    ) {
        downloadManager.enqueueVideoDownload(track, quality)
        if (networkMonitor.isCurrentlyOnline()) {
            _events.tryEmit("Downloading video ($quality) \"${track.title}\"")
        } else {
            _events.tryEmit("No internet connection. Reconnect and tap retry in Library.")
        }
    }

    /** Cancel one download by key (audio: track id, video: "video_<id>"). */
    fun cancelDownload(downloadKey: String) = downloadManager.cancelDownload(downloadKey)

    fun dismissFailedDownload(downloadKey: String) =
        downloadManager.dismissFailedDownload(downloadKey)

    /** Retry a failed download as the same media type it failed as. */
    fun retryDownload(state: ActiveDownloadState) {
        when (state.mediaType) {
            DownloadMediaType.AUDIO -> downloadTrack(state.track)
            DownloadMediaType.VIDEO -> downloadVideo(
                state.track,
                state.quality ?: YtGiftedApiClient.DEFAULT_QUALITY,
            )
        }
    }

    fun deleteDownload(track: AudioTrack) {
        deleteLibrarySelection(audioTracks = listOf(track), videos = emptyList())
    }

    fun exportToMusic(track: AudioTrack) {
        viewModelScope.launch {
            val result = downloadManager.exportToMusicFolder(track)
            _events.tryEmit(result.getOrElse { it.message ?: "Could not export audio." })
        }
    }

    suspend fun createShareIntent(track: AudioTrack): Intent? = downloadManager.createShareIntent(track)

    fun setDirectStreamBuffer(enabled: Boolean) {
        viewModelScope.launch {
            audioRepository.setUseDirectStreamBuffer(enabled)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            audioRepository.setThemeMode(mode)
        }
    }

    /**
     * Called when the app returns to the foreground. Silently
     * re-checks for updates if online and the throttle interval has
     * passed; otherwise does nothing (no UI, no toast).
     */
    fun onAppForegrounded() {
        maybeAutoCheckForUpdates()
    }

    private fun maybeAutoCheckForUpdates() {
        val now = System.currentTimeMillis()
        if (!AutoUpdatePolicy.shouldAutoCheck(
                nowMillis = now,
                lastAutoCheckAtMillis = lastAutoUpdateCheckAtMillis,
                isOnline = networkMonitor.isCurrentlyOnline(),
                isCheckInFlight = updateCheckInFlight,
            )
        ) {
            return
        }
        lastAutoUpdateCheckAtMillis = now
        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (updateCheckInFlight) {
            // A silent check is already running; a manual tap just
            // makes its result visible instead of starting a second.
            if (manual) {
                manualUpdateCheckRequested = true
                _updateState.update {
                    it.copy(isChecking = true, statusMessage = "Checking for updates…")
                }
            }
            return
        }
        updateCheckInFlight = true
        if (manual) {
            // Manual checks are visible; auto checks change no UI
            // unless an update is actually found.
            _updateState.update {
                it.copy(isChecking = true, statusMessage = "Checking for updates…")
            }
        }

        viewModelScope.launch {
            try {
                val result = appUpdateChecker.checkForUpdates(
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                )
                val effectiveManual = manual || manualUpdateCheckRequested
                when (result) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        val dismissedKey = audioRepository.getDismissedUpdateVersion()
                        val shouldShowPrompt = AutoUpdatePolicy.shouldShowUpdatePrompt(
                            manual = effectiveManual,
                            isMandatory = result.update.isMandatory,
                            dismissedVersionKey = dismissedKey,
                            updateVersionKey = result.update.versionKey,
                        )
                        _updateState.update {
                            it.copy(
                                isChecking = false,
                                availableUpdate = result.update,
                                showDialog = shouldShowPrompt,
                                statusMessage = "Update available: ${result.update.tagName}",
                            )
                        }
                        // If dismissed for this version: no dialog, but
                        // availableUpdate stays set so the Settings tab
                        // badge and Settings update section show it.
                    }

                    is UpdateCheckResult.UpToDate -> {
                        _updateState.update {
                            it.copy(
                                isChecking = false,
                                availableUpdate = null,
                                showDialog = false,
                                statusMessage = if (effectiveManual) {
                                    "Up to date (v${result.currentVersionName})"
                                } else {
                                    null
                                },
                            )
                        }
                        if (effectiveManual) {
                            _events.tryEmit(
                                "MediaPulse v${result.currentVersionName} is up to date",
                            )
                        }
                    }

                    is UpdateCheckResult.Error -> {
                        if (effectiveManual) {
                            val friendly = NetworkErrorSanitizer.sanitizeRawMessage(
                                raw = result.message,
                                fallback = "Could not check for updates right now.",
                                isOffline = !networkMonitor.isCurrentlyOnline(),
                            )
                            _updateState.update {
                                it.copy(isChecking = false, statusMessage = friendly)
                            }
                            _events.tryEmit(friendly)
                        } else {
                            // Silent: offline/failure shows nothing and
                            // keeps any previously found update visible.
                            _updateState.update { it.copy(isChecking = false) }
                        }
                    }
                }
            } finally {
                updateCheckInFlight = false
                manualUpdateCheckRequested = false
            }
        }
    }

    fun openUpdateDialogIfAvailable() {
        if (_updateState.value.availableUpdate == null) return
        _updateState.update { it.copy(showDialog = true) }
    }

    fun dismissUpdateLater() {
        val update = _updateState.value.availableUpdate
        _updateState.update { it.copy(showDialog = false) }
        if (update != null && !update.isMandatory) {
            viewModelScope.launch {
                audioRepository.setDismissedUpdateVersion(update.versionKey)
            }
        }
    }

    fun closeUpdateDialog() {
        _updateState.update { it.copy(showDialog = false) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                audioRepository = container.audioRepository,
                downloadManager = container.downloadManager,
                playbackManager = container.playbackManager,
                tikWmApiClient = container.tikWmApiClient,
                tikTokMediaDownloader = container.tikTokMediaDownloader,
                appUpdateChecker = container.appUpdateChecker,
                networkMonitor = container.networkMonitor,
            ) as T
        }
    }
}
