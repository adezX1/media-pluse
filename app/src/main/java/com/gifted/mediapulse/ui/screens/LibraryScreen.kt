package com.gifted.mediapulse.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gifted.mediapulse.R
import com.gifted.mediapulse.data.local.VideoProgressEntity
import com.gifted.mediapulse.data.model.ActiveDownloadState
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.DeviceFolder
import com.gifted.mediapulse.data.model.DownloadMediaType
import com.gifted.mediapulse.data.model.DownloadStatus
import com.gifted.mediapulse.data.model.downloadKeyFor
import com.gifted.mediapulse.data.network.McowAudioApiClient
import com.gifted.mediapulse.data.model.FolderEntry
import com.gifted.mediapulse.data.model.TrackOrigin
import com.gifted.mediapulse.data.model.VideoItem
import com.gifted.mediapulse.playback.PlaybackUiState
import com.gifted.mediapulse.ui.components.DownloadChoiceDialog
import com.gifted.mediapulse.ui.components.TrackListItem
import com.gifted.mediapulse.ui.components.formatBytes
import com.gifted.mediapulse.ui.viewmodel.FolderBrowserState

/** Top-level Library tabs: Audio (default) and Video. */
private enum class LibraryMediaTab {
    AUDIO,
    VIDEO,
}

/**
 * Sub-tabs shown under both the Audio and Video primary tabs:
 * All / Downloaded / Device / Folder.
 */
private enum class LibraryFilterTab {
    ALL,
    DOWNLOADED,
    DEVICE,
    FOLDER,
}

/** MediaStore-scanned device audio (picked files have import_ ids). */
private val AudioTrack.isDeviceAudioFile: Boolean
    get() = origin == TrackOrigin.DEVICE && id.startsWith("device_")

/** Folder used to group an audio track in the Folder sub-tab. */
private val AudioTrack.libraryFolderName: String
    get() = folderName.ifBlank {
        when {
            origin == TrackOrigin.DOWNLOADED -> "MediaPulse Downloads"
            id.startsWith("import_") -> "Picked Files"
            else -> "Device Audio"
        }
    }

/** In-app downloaded video (Movies/MediaPulse), incl. MediaStore copies. */
private val VideoItem.isDownloadedVideo: Boolean
    get() = isSavedByApp

/** MediaStore-scanned device video that the app did not download. */
private val VideoItem.isDeviceVideoFile: Boolean
    get() = id.startsWith("devicevid_") && !isSavedByApp

private sealed interface PendingLibraryDelete {
    val title: String
    val message: String

    data class DownloadedAudio(val track: AudioTrack) : PendingLibraryDelete {
        override val title: String = track.title
        override val message: String = "Delete downloaded offline audio \"${track.title}\"?"
    }

    data class DeviceAudio(val track: AudioTrack) : PendingLibraryDelete {
        override val title: String = track.title
        override val message: String = "Permanently delete audio file \"${track.title}\" from device storage? This cannot be undone."
    }

    data class DeviceVideo(val video: VideoItem) : PendingLibraryDelete {
        override val title: String = video.title
        override val message: String = "Permanently delete video file \"${video.title}\" from device storage? This cannot be undone."
    }
}

@Composable
fun LibraryScreen(
    downloadedTracks: List<AudioTrack>,
    deviceTracks: List<AudioTrack>,
    deviceVideos: List<VideoItem>,
    deviceFolders: List<DeviceFolder>,
    videoProgressMap: Map<String, VideoProgressEntity>,
    folderBrowserState: FolderBrowserState,
    hasDevicePermission: Boolean,
    hasVideoPermission: Boolean,
    activeDownloads: Map<String, ActiveDownloadState>,
    downloadedVideoTrackIds: Set<String> = emptySet(),
    playbackState: PlaybackUiState,
    bottomInsetPadding: Int,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayTrackList: (List<AudioTrack>, Boolean) -> Unit,
    onScanDeviceAudio: () -> Unit,
    onImportDeviceFiles: () -> Unit,
    onRemoveImportedDeviceTrack: (AudioTrack) -> Unit,
    onPickVideoFiles: () -> Unit,
    onScanDeviceVideos: () -> Unit,
    onRemoveImportedVideo: (VideoItem) -> Unit,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    onLoadVideoThumbnail: suspend (String) -> Bitmap?,
    onOpenNewFolder: () -> Unit,
    onBrowseFolder: (DeviceFolder) -> Unit,
    onRemoveFolder: (DeviceFolder) -> Unit,
    onOpenSubFolder: (FolderEntry.SubFolder) -> Unit,
    onNavigateFolderUp: () -> Unit,
    onCloseFolderBrowser: () -> Unit,
    onRetryDownload: (ActiveDownloadState) -> Unit,
    onDownloadTrack: (AudioTrack) -> Unit = {},
    onDownloadVideo: (AudioTrack, String) -> Unit = { _, _ -> },
    onFetchAvailableQualities: suspend (AudioTrack) -> List<String> = { emptyList() },
    onCancelDownload: (String) -> Unit,
    onDismissFailedDownload: (String) -> Unit,
    onDeleteDownload: (AudioTrack) -> Unit,
    onDeleteDeviceAudio: (AudioTrack) -> Unit,
    onDeleteDeviceVideo: (VideoItem) -> Unit,
    onDeleteLibrarySelection: (List<AudioTrack>, List<VideoItem>) -> Unit = { _, _ -> },
    onExportMusic: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Default: Audio primary tab + All sub-tab.
    var selectedMediaTab by remember { mutableStateOf(LibraryMediaTab.AUDIO) }
    var selectedTab by remember { mutableStateOf(LibraryFilterTab.ALL) }
    var filterQuery by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<PendingLibraryDelete?>(null) }
    var downloadChoiceTrack by remember { mutableStateOf<AudioTrack?>(null) }
    var selectedAudioFolderGroup by remember { mutableStateOf<String?>(null) }
    var selectedVideoFolderGroup by remember { mutableStateOf<String?>(null) }

    // Multi-select delete: long-press an item to start, tap to toggle.
    var selectionMode by remember { mutableStateOf(false) }
    var selectedAudio by remember { mutableStateOf<Map<String, AudioTrack>>(emptyMap()) }
    var selectedVideos by remember { mutableStateOf<Map<String, VideoItem>>(emptyMap()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    val selectedCount = selectedAudio.size + selectedVideos.size

    fun clearSelection() {
        selectionMode = false
        selectedAudio = emptyMap()
        selectedVideos = emptyMap()
        showBatchDeleteConfirm = false
    }
    fun toggleSelectTrack(track: AudioTrack) {
        val key = libraryAudioSelectionKey(track)
        selectedAudio = if (key in selectedAudio) {
            selectedAudio - key
        } else {
            selectedAudio + (key to track)
        }
    }
    fun toggleSelectVideo(video: VideoItem) {
        selectedVideos = if (video.uri in selectedVideos) {
            selectedVideos - video.uri
        } else {
            selectedVideos + (video.uri to video)
        }
    }
    fun startSelectionWithTrack(track: AudioTrack) {
        selectionMode = true
        selectedAudio = selectedAudio + (libraryAudioSelectionKey(track) to track)
    }
    fun startSelectionWithVideo(video: VideoItem) {
        selectionMode = true
        selectedVideos = selectedVideos + (video.uri to video)
    }

    // Opening a picked folder lands on the Folder sub-tab of whichever
    // primary tab (Audio/Video) the user is currently on.
    LaunchedEffect(folderBrowserState.activeFolder) {
        if (folderBrowserState.activeFolder != null) {
            selectedTab = LibraryFilterTab.FOLDER
            selectedAudioFolderGroup = null
            selectedVideoFolderGroup = null
        }
    }

    // Audio: All = downloaded + device (MediaStore) + picked files,
    // deduped; Downloaded = in-app downloads; Device = MediaStore only.
    val allCombinedTracks = remember(downloadedTracks, deviceTracks) {
        // Downloaded first, then MediaStore device files, then picked
        // files, so a file known under two URIs (picked document URI
        // vs MediaStore URI) shows once, as its most specific kind.
        val ordered = downloadedTracks +
            deviceTracks.sortedByDescending { it.isDeviceAudioFile }
        ordered
            .distinctBy { it.sourceUrl }
            .distinctBy {
                if (it.fileSizeBytes > 0L) {
                    "audio:${it.title.lowercase().trim()}:${it.fileSizeBytes}"
                } else {
                    it.sourceUrl
                }
            }
    }
    val downloadedAudioTracks = remember(downloadedTracks) {
        downloadedTracks.distinctBy { it.sourceUrl }
    }
    val deviceAudioTracks = remember(deviceTracks) {
        deviceTracks.filter { it.isDeviceAudioFile }.distinctBy { it.sourceUrl }
    }
    val audioFolderGroups = remember(allCombinedTracks) {
        allCombinedTracks
            .groupBy { it.libraryFolderName }
            .map { (name, tracks) -> name to tracks.size }
            .sortedBy { it.first.lowercase() }
    }

    val tabTracks = remember(
        selectedTab,
        allCombinedTracks,
        downloadedAudioTracks,
        deviceAudioTracks,
    ) {
        when (selectedTab) {
            LibraryFilterTab.ALL -> allCombinedTracks
            LibraryFilterTab.DOWNLOADED -> downloadedAudioTracks
            LibraryFilterTab.DEVICE -> deviceAudioTracks
            LibraryFilterTab.FOLDER -> emptyList()
        }
    }

    // Video: All = downloaded + device (MediaStore) + picked files,
    // deduped by URI in the repository; Downloaded = in-app downloads
    // (Movies/MediaPulse); Device = MediaStore only.
    val downloadedVideos = remember(deviceVideos) {
        deviceVideos.filter { it.isDownloadedVideo }.distinctBy { it.uri }
    }
    val deviceOnlyVideos = remember(deviceVideos) {
        deviceVideos.filter { it.isDeviceVideoFile }.distinctBy { it.uri }
    }
    val allVideos = remember(deviceVideos) {
        // Downloaded first, then MediaStore device videos, then picked
        // files, deduped by URI and by title+size (picked document
        // URIs differ from MediaStore URIs for the same file).
        deviceVideos
            .sortedWith(
                compareByDescending<VideoItem> { it.isDownloadedVideo }
                    .thenByDescending { it.isDeviceVideoFile },
            )
            .distinctBy { it.uri }
            .distinctBy {
                if (it.fileSizeBytes > 0L) {
                    "video:${it.title.lowercase().trim()}:${it.fileSizeBytes}"
                } else {
                    it.uri
                }
            }
    }
    val videoFolderGroups = remember(allVideos) {
        allVideos
            .groupBy { it.folderName.ifBlank { "Device Videos" } }
            .map { (name, videos) -> name to videos.size }
            .sortedBy { it.first.lowercase() }
    }
    val tabVideos = remember(selectedTab, allVideos, downloadedVideos, deviceOnlyVideos) {
        when (selectedTab) {
            LibraryFilterTab.ALL -> allVideos
            LibraryFilterTab.DOWNLOADED -> downloadedVideos
            LibraryFilterTab.DEVICE -> deviceOnlyVideos
            LibraryFilterTab.FOLDER -> emptyList()
        }
    }

    val filteredTracks = remember(tabTracks, filterQuery) {
        if (filterQuery.isBlank()) {
            tabTracks
        } else {
            val q = filterQuery.trim().lowercase()
            tabTracks.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.libraryFolderName.lowercase().contains(q)
            }
        }
    }

    val filteredVideos = remember(tabVideos, filterQuery) {
        if (filterQuery.isBlank()) {
            tabVideos
        } else {
            val q = filterQuery.trim().lowercase()
            tabVideos.filter {
                it.title.lowercase().contains(q) || it.folderName.lowercase().contains(q)
            }
        }
    }

    // Items inside an opened folder group (Folder sub-tab).
    val audioGroupTracks = remember(allCombinedTracks, selectedAudioFolderGroup, filterQuery) {
        val group = selectedAudioFolderGroup ?: return@remember emptyList()
        val inGroup = allCombinedTracks.filter { it.libraryFolderName == group }
        if (filterQuery.isBlank()) {
            inGroup
        } else {
            val q = filterQuery.trim().lowercase()
            inGroup.filter {
                it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
            }
        }
    }
    val videoGroupVideos = remember(allVideos, selectedVideoFolderGroup, filterQuery) {
        val group = selectedVideoFolderGroup ?: return@remember emptyList()
        val inGroup = allVideos.filter { it.folderName.ifBlank { "Device Videos" } == group }
        if (filterQuery.isBlank()) {
            inGroup
        } else {
            val q = filterQuery.trim().lowercase()
            inGroup.filter {
                it.title.lowercase().contains(q) || it.folderName.lowercase().contains(q)
            }
        }
    }

    // Items visible right now, for Select all in selection mode.
    val visibleAudioForSelectAll: List<AudioTrack> = when {
        folderBrowserState.activeFolder != null ->
            folderBrowserState.entries.filterIsInstance<FolderEntry.AudioFile>()
                .map { it.track }
                .filter {
                    filterQuery.isBlank() ||
                        it.title.lowercase().contains(filterQuery.trim().lowercase())
                }
        selectedTab == LibraryFilterTab.FOLDER && selectedAudioFolderGroup != null ->
            audioGroupTracks
        selectedMediaTab == LibraryMediaTab.AUDIO -> filteredTracks
        else -> emptyList()
    }
    val visibleVideosForSelectAll: List<VideoItem> = when {
        folderBrowserState.activeFolder != null ->
            folderBrowserState.entries.filterIsInstance<FolderEntry.VideoFile>()
                .map { it.video }
                .filter {
                    filterQuery.isBlank() ||
                        it.title.lowercase().contains(filterQuery.trim().lowercase())
                }
        selectedTab == LibraryFilterTab.FOLDER && selectedVideoFolderGroup != null ->
            videoGroupVideos
        selectedMediaTab == LibraryMediaTab.VIDEO -> filteredVideos
        else -> emptyList()
    }

    val audioFolderCount = deviceFolders.size + audioFolderGroups.size
    val videoFolderCount = deviceFolders.size + videoFolderGroups.size

    val totalBytes = remember(allCombinedTracks, allVideos) {
        allCombinedTracks.sumOf { it.fileSizeBytes } + allVideos.sumOf { it.fileSizeBytes }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = (24 + bottomInsetPadding).dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header & Storage Pill
            item(key = "library_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Media Library",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = "${allCombinedTracks.size} audio • ${allVideos.size} videos • ${formatBytes(totalBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            // Primary tabs: Audio (default) / Video
            item(key = "library_media_tabs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedMediaTab == LibraryMediaTab.AUDIO,
                        onClick = {
                            // Same All/Downloaded/Device/Folder sub-tab
                            // carries across Audio <-> Video.
                            selectedMediaTab = LibraryMediaTab.AUDIO
                            filterQuery = ""
                            selectedAudioFolderGroup = null
                            selectedVideoFolderGroup = null
                            clearSelection()
                        },
                        label = { Text("Audio (${allCombinedTracks.size})") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("library_tab_audio"),
                    )
                    FilterChip(
                        selected = selectedMediaTab == LibraryMediaTab.VIDEO,
                        onClick = {
                            selectedMediaTab = LibraryMediaTab.VIDEO
                            filterQuery = ""
                            selectedAudioFolderGroup = null
                            selectedVideoFolderGroup = null
                            clearSelection()
                        },
                        label = { Text("Video (${allVideos.size})") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.VideoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("library_tab_video"),
                    )
                }
            }

            // Sub-tabs, the same on both primary tabs:
            // All / Downloaded / Device / Folder (scrollable row).
            item(key = "library_tabs") {
                val isAudio = selectedMediaTab == LibraryMediaTab.AUDIO
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LibrarySubTabChip(
                        label = "All (${if (isAudio) allCombinedTracks.size else allVideos.size})",
                        selected = selectedTab == LibraryFilterTab.ALL,
                        testTag = "library_tab_all",
                        onClick = {
                            selectedTab = LibraryFilterTab.ALL
                            selectedAudioFolderGroup = null
                            selectedVideoFolderGroup = null
                            clearSelection()
                        },
                    )
                    LibrarySubTabChip(
                        label = "Downloaded (${if (isAudio) downloadedAudioTracks.size else downloadedVideos.size})",
                        selected = selectedTab == LibraryFilterTab.DOWNLOADED,
                        testTag = "library_tab_downloaded",
                        onClick = {
                            selectedTab = LibraryFilterTab.DOWNLOADED
                            selectedAudioFolderGroup = null
                            selectedVideoFolderGroup = null
                            clearSelection()
                        },
                    )
                    LibrarySubTabChip(
                        label = "Device (${if (isAudio) deviceAudioTracks.size else deviceOnlyVideos.size})",
                        selected = selectedTab == LibraryFilterTab.DEVICE,
                        testTag = "library_tab_device",
                        onClick = {
                            selectedTab = LibraryFilterTab.DEVICE
                            selectedAudioFolderGroup = null
                            selectedVideoFolderGroup = null
                            clearSelection()
                        },
                    )
                    LibrarySubTabChip(
                        label = "Folder (${if (isAudio) audioFolderCount else videoFolderCount})",
                        selected = selectedTab == LibraryFilterTab.FOLDER,
                        testTag = "library_tab_folder",
                        onClick = {
                            selectedTab = LibraryFilterTab.FOLDER
                            clearSelection()
                        },
                    )
                }
            }

            if (selectedTab == LibraryFilterTab.FOLDER &&
                folderBrowserState.activeFolder == null &&
                ((selectedMediaTab == LibraryMediaTab.AUDIO && selectedAudioFolderGroup != null) ||
                    (selectedMediaTab == LibraryMediaTab.VIDEO && selectedVideoFolderGroup != null))
            ) {
                // An opened folder group: its items, with back navigation.
                if (selectedMediaTab == LibraryMediaTab.AUDIO) {
                    val groupName = selectedAudioFolderGroup.orEmpty()
                    item(key = "audio_folder_group_header") {
                        BackHandler { selectedAudioFolderGroup = null }
                        FolderGroupHeader(
                            folderName = groupName,
                            itemCountText = "${audioGroupTracks.size} audio tracks",
                            onBack = { selectedAudioFolderGroup = null },
                        )
                    }
                    if (audioGroupTracks.isNotEmpty()) {
                        item(key = "audio_folder_group_actions") {
                            AudioPlayAllRow(
                                tracks = audioGroupTracks,
                                onPlayTrackList = onPlayTrackList,
                            )
                        }
                    }
                    if (audioGroupTracks.isNotEmpty() || filterQuery.isNotEmpty()) {
                        item(key = "audio_folder_group_filter") {
                            FolderFilterField(
                                filterQuery = filterQuery,
                                onFilterQueryChanged = { filterQuery = it },
                                placeholder = "Filter this folder…",
                            )
                        }
                    }
                    if (audioGroupTracks.isEmpty()) {
                        item(key = "audio_folder_group_empty") {
                            LibraryEmptyCard(
                                title = "No Matching Audio",
                                text = "No audio in this folder matches your filter. Clear the filter to see everything in the folder.",
                            )
                        }
                    } else {
                        audioLibraryTrackItems(
                            tracks = audioGroupTracks,
                            playbackState = playbackState,
                            onPlayTrack = onPlayTrack,
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onShareTrack = onShareTrack,
                            onExportMusic = onExportMusic,
                            onRemoveImportedDeviceTrack = onRemoveImportedDeviceTrack,
                            onDeleteDownloadRequest = { track ->
                                pendingDelete = PendingLibraryDelete.DownloadedAudio(track)
                            },
                            onDeleteDeviceRequest = { track ->
                                pendingDelete = PendingLibraryDelete.DeviceAudio(track)
                            },
                            selectionMode = selectionMode,
                            selectedAudioKeys = selectedAudio.keys,
                            onToggleSelectTrack = { toggleSelectTrack(it) },
                            onLongPressTrack = { startSelectionWithTrack(it) },
                            downloadedVideoTrackIds = downloadedVideoTrackIds,
                            activeDownloads = activeDownloads,
                            onDownloadClick = { downloadChoiceTrack = it },
                        )
                    }
                } else {
                    val groupName = selectedVideoFolderGroup.orEmpty()
                    item(key = "video_folder_group_header") {
                        BackHandler { selectedVideoFolderGroup = null }
                        FolderGroupHeader(
                            folderName = groupName,
                            itemCountText = "${videoGroupVideos.size} videos",
                            onBack = { selectedVideoFolderGroup = null },
                        )
                    }
                    videoLibraryTabItems(
                        videos = videoGroupVideos,
                        hasVideoPermission = hasVideoPermission,
                        onScanDeviceVideos = onScanDeviceVideos,
                        filterQuery = filterQuery,
                        onFilterQueryChanged = { filterQuery = it },
                        onPickVideoFiles = onPickVideoFiles,
                        onOpenFolder = onOpenNewFolder,
                        onPlayVideo = onPlayVideo,
                        onRemoveVideo = onRemoveImportedVideo,
                        onDeleteDeviceVideo = { video ->
                            pendingDelete = PendingLibraryDelete.DeviceVideo(video)
                        },
                        onLoadThumbnail = onLoadVideoThumbnail,
                        selectionMode = selectionMode,
                        selectedVideoUris = selectedVideos.keys,
                        onToggleSelectVideo = { toggleSelectVideo(it) },
                        onLongPressVideo = { startSelectionWithVideo(it) },
                        showActions = false,
                        emptyTitle = "No Matching Videos",
                        emptyText = "No videos in this folder match your filter. Clear the filter to see everything in the folder.",
                    )
                }
            } else if (selectedTab == LibraryFilterTab.FOLDER) {
                // Folder list (opened folders + by-folder groups), or
                // the opened picked folder, filtered to this media type.
                val isAudio = selectedMediaTab == LibraryMediaTab.AUDIO
                folderBrowserTabItems(
                    folders = deviceFolders,
                    folderState = folderBrowserState,
                    videoProgressMap = videoProgressMap,
                    playbackState = playbackState,
                    onOpenNewFolder = onOpenNewFolder,
                    onBrowseFolder = onBrowseFolder,
                    onRemoveFolder = onRemoveFolder,
                    onOpenSubFolder = onOpenSubFolder,
                    onNavigateUp = onNavigateFolderUp,
                    onCloseFolder = onCloseFolderBrowser,
                    onPlayVideo = onPlayVideo,
                    onDeleteDeviceVideo = { video ->
                        pendingDelete = PendingLibraryDelete.DeviceVideo(video)
                    },
                    onPlayTrack = onPlayTrack,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onShareTrack = onShareTrack,
                    onDeleteDeviceTrack = { track ->
                        pendingDelete = PendingLibraryDelete.DeviceAudio(track)
                    },
                    onLoadThumbnail = onLoadVideoThumbnail,
                    groupedFolders = if (isAudio) audioFolderGroups else videoFolderGroups,
                    onOpenGroupedFolder = { name ->
                        filterQuery = ""
                        if (isAudio) {
                            selectedAudioFolderGroup = name
                        } else {
                            selectedVideoFolderGroup = name
                        }
                    },
                    showAudioFiles = isAudio,
                    showVideoFiles = !isAudio,
                    mediaLabel = if (isAudio) "audio" else "video",
                    filterQuery = filterQuery,
                    onFilterQueryChanged = { filterQuery = it },
                    selectionMode = selectionMode,
                    selectedAudioKeys = selectedAudio.keys,
                    selectedVideoUris = selectedVideos.keys,
                    onToggleSelectTrack = { toggleSelectTrack(it) },
                    onLongPressTrack = { startSelectionWithTrack(it) },
                    onToggleSelectVideo = { toggleSelectVideo(it) },
                    onLongPressVideo = { startSelectionWithVideo(it) },
                )
            } else if (selectedMediaTab == LibraryMediaTab.VIDEO) {
                videoLibraryTabItems(
                    videos = filteredVideos,
                    hasVideoPermission = hasVideoPermission,
                    onScanDeviceVideos = onScanDeviceVideos,
                    filterQuery = filterQuery,
                    onFilterQueryChanged = { filterQuery = it },
                    onPickVideoFiles = onPickVideoFiles,
                    onOpenFolder = onOpenNewFolder,
                    onPlayVideo = onPlayVideo,
                    onRemoveVideo = onRemoveImportedVideo,
                    onDeleteDeviceVideo = { video ->
                        pendingDelete = PendingLibraryDelete.DeviceVideo(video)
                    },
                    onLoadThumbnail = onLoadVideoThumbnail,
                    selectionMode = selectionMode,
                    selectedVideoUris = selectedVideos.keys,
                    onToggleSelectVideo = { toggleSelectVideo(it) },
                    onLongPressVideo = { startSelectionWithVideo(it) },
                    showActions = selectedTab != LibraryFilterTab.DOWNLOADED,
                    emptyTitle = when {
                        filterQuery.isNotBlank() -> "No Matching Videos"
                        selectedTab == LibraryFilterTab.DOWNLOADED -> "No Downloaded Videos Yet"
                        selectedTab == LibraryFilterTab.DEVICE && !hasVideoPermission ->
                            "No Device Videos Loaded"
                        selectedTab == LibraryFilterTab.DEVICE -> "No Device Videos Yet"
                        !hasVideoPermission -> "No Device Videos Loaded"
                        else -> "No Videos Yet"
                    },
                    emptyText = when {
                        filterQuery.isNotBlank() ->
                            "No videos match your filter. Clear the filter to see all videos in this tab."
                        selectedTab == LibraryFilterTab.DOWNLOADED ->
                            "Videos you download in the app appear here (Movies/MediaPulse). Download a video from a search result to see it here."
                        selectedTab == LibraryFilterTab.DEVICE && !hasVideoPermission ->
                            "Tap Scan Device Videos above and allow video access to see all videos on your phone here."
                        selectedTab == LibraryFilterTab.DEVICE ->
                            "No videos were found on your device. Tap Rescan Device above after adding videos to your phone."
                        !hasVideoPermission ->
                            "Tap Scan Device Videos above and allow video access to see all videos on your phone here, just like device audio. Videos you download in the app appear here too."
                        else ->
                            "Videos you download in the app appear here (Movies/MediaPulse), along with all videos on your device. You can also tap Pick Video Files or Open Folder."
                    },
                )
            } else {
                // Device Audio Actions (Scan Device + Import Files),
                // on the All and Device audio tabs.
                if (selectedTab != LibraryFilterTab.DOWNLOADED) {
                item(key = "device_actions_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onScanDeviceAudio,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("library_scan_device_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (hasDevicePermission) "Rescan Device" else "Scan Device Audio")
                    }
                    FilledTonalButton(
                        onClick = onImportDeviceFiles,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("library_import_files_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Audio Files")
                    }
                }
                }
                }

            // Play All / Shuffle Actions
            if (filteredTracks.isNotEmpty()) {
                item(key = "library_actions") {
                    AudioPlayAllRow(
                        tracks = filteredTracks,
                        onPlayTrackList = onPlayTrackList,
                    )
                }
            }
            if (tabTracks.isNotEmpty() || filterQuery.isNotEmpty()) {
                item(key = "library_filter") {
                    FolderFilterField(
                        filterQuery = filterQuery,
                        onFilterQueryChanged = { filterQuery = it },
                        placeholder = "Filter library audio…",
                    )
                }
            }

            // Active / Failed Buffer Transfers (All / Downloaded tabs)
            val showActiveDownloads = activeDownloads.isNotEmpty() &&
                selectedTab != LibraryFilterTab.DEVICE
            if (showActiveDownloads) {
                item(key = "active_downloads_header") {
                    Text(
                        text = "Active Buffer Transfers (${activeDownloads.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                items(activeDownloads.values.toList(), key = { "dl_${it.downloadKey}" }) { state ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (state.status == DownloadStatus.FAILED) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)
                            },
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.track.title + if (
                                            state.mediaType == DownloadMediaType.VIDEO
                                        ) {
                                            " (Video)"
                                        } else {
                                            " (Audio)"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val attemptSuffix = if (state.attempt > 1) {
                                        " (Attempt ${state.attempt}/${state.maxAttempts})"
                                    } else {
                                        ""
                                    }
                                    val statusText = when (state.status) {
                                        DownloadStatus.QUEUED -> "Queued — starts automatically when a slot frees$attemptSuffix"
                                        DownloadStatus.DOWNLOADING -> {
                                            val loaded = formatBytes(state.bytesDownloaded)
                                            if (state.totalBytes > 0L) {
                                                "$loaded / ${formatBytes(state.totalBytes)}$attemptSuffix"
                                            } else {
                                                "$loaded buffered$attemptSuffix"
                                            }
                                        }
                                        DownloadStatus.FAILED -> state.errorMessage ?: "Transfer failed"
                                        DownloadStatus.COMPLETED -> "Completed"
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (state.status == DownloadStatus.FAILED) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }

                                if (state.status == DownloadStatus.FAILED) {
                                    IconButton(onClick = { onRetryDownload(state) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "Retry download",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    IconButton(onClick = { onDismissFailedDownload(state.downloadKey) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Dismiss failed download",
                                        )
                                    }
                                } else {
                                    IconButton(onClick = { onCancelDownload(state.downloadKey) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cancel_download),
                                        )
                                    }
                                }
                            }

                            if (state.status == DownloadStatus.DOWNLOADING || state.status == DownloadStatus.QUEUED) {
                                val pct = state.progress
                                if (pct != null) {
                                    LinearProgressIndicator(
                                        progress = { pct },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp),
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Library Tracks List or Empty State
            if (filteredTracks.isEmpty() && !showActiveDownloads) {
                item(key = "empty_library") {
                    LibraryEmptyCard(
                        title = when {
                            filterQuery.isNotBlank() -> "No Matching Audio"
                            selectedTab == LibraryFilterTab.DEVICE && !hasDevicePermission ->
                                "No Device Audio Loaded"
                            selectedTab == LibraryFilterTab.DEVICE -> "No Device Audio Yet"
                            selectedTab == LibraryFilterTab.DOWNLOADED -> "No Downloads Yet"
                            else -> "No Audio Yet"
                        },
                        text = when {
                            filterQuery.isNotBlank() ->
                                "No audio matches your filter. Clear the filter to see all audio in this tab."
                            selectedTab == LibraryFilterTab.DEVICE && !hasDevicePermission ->
                                "Tap Scan Device Audio above and allow audio access to see music stored on your phone here."
                            selectedTab == LibraryFilterTab.DEVICE ->
                                "No audio was found on your device. Tap Rescan Device above after adding music to your phone. Files you pick appear under All and Folder."
                            selectedTab == LibraryFilterTab.DOWNLOADED ->
                                "Audio you download in the app appears here for offline playback. Tap the download button on any track to save it."
                            !hasDevicePermission ->
                                "Downloaded audio appears here. Tap Scan Device Audio above and allow audio access to also see music stored on your phone, or pick audio files."
                            else ->
                                "Downloaded and device audio appears here. Download a track, scan your device, or pick audio files to get started."
                        },
                    )
                }
            } else if (filteredTracks.isNotEmpty()) {
                audioLibraryTrackItems(
                    tracks = filteredTracks,
                    playbackState = playbackState,
                    onPlayTrack = onPlayTrack,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onShareTrack = onShareTrack,
                    onExportMusic = onExportMusic,
                    onRemoveImportedDeviceTrack = onRemoveImportedDeviceTrack,
                    onDeleteDownloadRequest = { track ->
                        pendingDelete = PendingLibraryDelete.DownloadedAudio(track)
                    },
                    onDeleteDeviceRequest = { track ->
                        pendingDelete = PendingLibraryDelete.DeviceAudio(track)
                    },
                    selectionMode = selectionMode,
                    selectedAudioKeys = selectedAudio.keys,
                    onToggleSelectTrack = { toggleSelectTrack(it) },
                    onLongPressTrack = { startSelectionWithTrack(it) },
                    downloadedVideoTrackIds = downloadedVideoTrackIds,
                    activeDownloads = activeDownloads,
                    onDownloadClick = { downloadChoiceTrack = it },
                )
            }
            }
        }
    }


    downloadChoiceTrack?.let { track ->
        DownloadChoiceDialog(
            track = track,
            isAudioDownloaded = track.origin == TrackOrigin.DOWNLOADED,
            isVideoDownloaded = downloadedVideoTrackIds.contains(track.id),
            audioDownloadState = activeDownloads[
                downloadKeyFor(track.id, DownloadMediaType.AUDIO)
            ],
            videoDownloadState = activeDownloads[
                downloadKeyFor(track.id, DownloadMediaType.VIDEO)
            ],
            onCancelDownload = { key ->
                downloadChoiceTrack = null
                onCancelDownload(key)
            },
            onDownloadAudio = {
                downloadChoiceTrack = null
                onDownloadTrack(track)
            },
            onDownloadVideo = { quality ->
                downloadChoiceTrack = null
                onDownloadVideo(track, quality)
            },
            onDismiss = { downloadChoiceTrack = null },
            onFetchAvailableQualities = onFetchAvailableQualities,
        )
    }

    if (selectionMode) {
        BackHandler { clearSelection() }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("library_selection_bar"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { clearSelection() },
                    modifier = Modifier.testTag("library_selection_close"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Exit selection",
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "$selectedCount selected",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        selectedAudio = selectedAudio +
                            visibleAudioForSelectAll.associateBy { libraryAudioSelectionKey(it) }
                        selectedVideos = selectedVideos +
                            visibleVideosForSelectAll.associateBy { it.uri }
                    },
                    modifier = Modifier.testTag("library_selection_select_all"),
                ) {
                    Text("Select all")
                }
                Button(
                    onClick = { if (selectedCount > 0) showBatchDeleteConfirm = true },
                    enabled = selectedCount > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("library_selection_delete"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete")
                }
            }
        }
        }
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("Delete $selectedCount item${if (selectedCount > 1) "s" else ""}?") },
            text = {
                Text(
                    "The selected ${selectedAudio.size} audio and ${selectedVideos.size} video " +
                        "item(s) will be permanently deleted from this device. " +
                        "Downloaded items are removed from MediaPulse downloads. " +
                        "This cannot be undone.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val audio = selectedAudio.values.toList()
                        val videos = selectedVideos.values.toList()
                        clearSelection()
                        onDeleteLibrarySelection(audio, videos)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("confirm_batch_delete_button"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showBatchDeleteConfirm = false },
                    modifier = Modifier.testTag("cancel_batch_delete_button"),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val confirmTarget = pendingDelete
    if (confirmTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete File") },
            text = { Text(confirmTarget.message) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDelete = null
                        when (confirmTarget) {
                            is PendingLibraryDelete.DownloadedAudio -> onDeleteDownload(confirmTarget.track)
                            is PendingLibraryDelete.DeviceAudio -> onDeleteDeviceAudio(confirmTarget.track)
                            is PendingLibraryDelete.DeviceVideo -> onDeleteDeviceVideo(confirmTarget.video)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("confirm_delete_file_button"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDelete = null },
                    modifier = Modifier.testTag("cancel_delete_file_button"),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}


/** One All / Downloaded / Device / Folder sub-tab chip. */
@Composable
private fun LibrarySubTabChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = Modifier.testTag(testTag),
    )
}

/** Play All / Shuffle row for a visible audio list. */
@Composable
private fun AudioPlayAllRow(
    tracks: List<AudioTrack>,
    onPlayTrackList: (List<AudioTrack>, Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = { onPlayTrackList(tracks, false) },
            modifier = Modifier
                .weight(1f)
                .testTag("library_play_all_button"),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Play All")
        }
        FilledTonalButton(
            onClick = { onPlayTrackList(tracks, true) },
            modifier = Modifier
                .weight(1f)
                .testTag("library_shuffle_button"),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Shuffle")
        }
    }
}

/** Header for an opened folder group, with back navigation. */
@Composable
private fun FolderGroupHeader(
    folderName: String,
    itemCountText: String,
    onBack: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("folder_group_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to folders",
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folderName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = itemCountText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("folder_group_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close folder",
                )
            }
        }
    }
}

/** Centred empty-state card used by the audio tabs. */
@Composable
private fun LibraryEmptyCard(
    title: String,
    text: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Audio rows shared by the All/Downloaded/Device tabs and an opened
 * folder group, so play/queue/share/remove/delete behave the same
 * in every tab. The playlist is the visible list.
 */
private fun LazyListScope.audioLibraryTrackItems(
    tracks: List<AudioTrack>,
    playbackState: PlaybackUiState,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit,
    onExportMusic: (AudioTrack) -> Unit,
    onRemoveImportedDeviceTrack: (AudioTrack) -> Unit,
    onDeleteDownloadRequest: (AudioTrack) -> Unit,
    onDeleteDeviceRequest: (AudioTrack) -> Unit,
    selectionMode: Boolean = false,
    selectedAudioKeys: Set<String> = emptySet(),
    onToggleSelectTrack: (AudioTrack) -> Unit = {},
    onLongPressTrack: (AudioTrack) -> Unit = {},
    downloadedVideoTrackIds: Set<String> = emptySet(),
    activeDownloads: Map<String, ActiveDownloadState> = emptyMap(),
    onDownloadClick: (AudioTrack) -> Unit = {},
) {
    items(tracks, key = { "${it.origin}_${it.id}" }) { track ->
        val isCurrent = playbackState.currentTrack?.id == track.id
        val isDownloaded = track.origin == TrackOrigin.DOWNLOADED
        // Downloaded audio of a YouTube item can still fetch its
        // video (and re-download audio) via the chooser.
        val canDownload = isDownloaded &&
            McowAudioApiClient.isYouTubeUrl(track.sourceUrl)
        TrackListItem(
            track = track,
            isCurrentTrack = isCurrent,
            isPlaying = isCurrent && playbackState.isPlaying,
            isAudioDownloaded = isDownloaded,
            isVideoDownloaded = downloadedVideoTrackIds.contains(track.id),
            downloadStates = listOfNotNull(
                activeDownloads[downloadKeyFor(track.id, DownloadMediaType.AUDIO)],
                activeDownloads[downloadKeyFor(track.id, DownloadMediaType.VIDEO)],
            ),
            canDownload = canDownload,
            onPlayClick = { onPlayTrack(track, tracks) },
            onDownloadClick = { if (canDownload) onDownloadClick(track) },
            onActiveDownloadClick = { if (canDownload) onDownloadClick(track) },
            onPlayNextClick = { onPlayNext(track) },
            onAddToQueueClick = { onAddToQueue(track) },
            onDeleteDownloadClick = if (isDownloaded) {
                { onDeleteDownloadRequest(track) }
            } else {
                null
            },
            onExportMusicClick = if (isDownloaded) ({ onExportMusic(track) }) else null,
            onShareClick = if (isDownloaded || track.origin == TrackOrigin.DEVICE) ({
                onShareTrack(track)
            }) else null,
            onRemoveDeviceImportClick = if (track.origin == TrackOrigin.DEVICE) ({
                onRemoveImportedDeviceTrack(track)
            }) else null,
            onDeleteDeviceFileClick = if (track.origin == TrackOrigin.DEVICE) ({
                onDeleteDeviceRequest(track)
            }) else null,
            isSelected = libraryAudioSelectionKey(track) in selectedAudioKeys,
            selectionMode = selectionMode,
            onToggleSelect = { onToggleSelectTrack(track) },
            onLongClick = { onLongPressTrack(track) },
        )
    }
}
